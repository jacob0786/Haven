package app.haven.health.sensors;

import android.content.Context;
import android.graphics.ImageFormat;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.hardware.camera2.CameraAccessException;
import android.hardware.camera2.CameraCaptureSession;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraDevice;
import android.hardware.camera2.CameraManager;
import android.hardware.camera2.CaptureRequest;
import android.hardware.camera2.params.StreamConfigurationMap;
import android.media.Image;
import android.media.ImageReader;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.util.Range;
import android.util.Size;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import app.haven.health.sensors.Ppg;
import app.haven.health.sensors.Stats;

/**
 * Spot heart-rate measurement from phone hardware:
 *  - camera mode: fingertip over rear camera + torch (photoplethysmography)
 *  - sensor mode: the phone's own heart-rate sensor, if it has one
 * Frames are analysed in memory and discarded; no image is ever saved.
 */
public final class PulseMeter {
    public static final int SECONDS = 20;

    public interface Listener {
        void onProgress(int secondsLeft, boolean fingerDetected, double signal);
        void onResult(int bpm, String message);
        void onError(String message);
    }

    private final Context ctx;
    private final Handler main = new Handler(Looper.getMainLooper());
    private HandlerThread thread;
    private Handler bg;
    private CameraDevice camera;
    private CameraCaptureSession session;
    private ImageReader reader;
    private SensorManager sensorManager;
    private SensorEventListener sensorListener;
    private volatile boolean running;

    public PulseMeter(Context ctx) { this.ctx = ctx.getApplicationContext(); }

    // ------------------------------------------------------------------ hardware HR sensor

    public static boolean hasHeartSensor(Context c) {
        SensorManager sm = c.getSystemService(SensorManager.class);
        return sm != null && sm.getDefaultSensor(Sensor.TYPE_HEART_RATE) != null;
    }

    public void startSensor(final Listener l) {
        sensorManager = ctx.getSystemService(SensorManager.class);
        Sensor s = sensorManager == null ? null : sensorManager.getDefaultSensor(Sensor.TYPE_HEART_RATE);
        if (s == null) { l.onError("This phone has no heart-rate sensor."); return; }
        running = true;
        final List<Double> vals = new ArrayList<>();
        final long t0 = System.currentTimeMillis();
        sensorListener = new SensorEventListener() {
            @Override public void onSensorChanged(SensorEvent e) {
                if (!running) return;
                boolean ok = e.accuracy >= SensorManager.SENSOR_STATUS_ACCURACY_LOW && e.values[0] > 25;
                if (ok) vals.add((double) e.values[0]);
                final int left = SECONDS - (int) ((System.currentTimeMillis() - t0) / 1000);
                final boolean okF = ok;
                final double v = e.values[0];
                main.post(new Runnable() { @Override public void run() { l.onProgress(Math.max(0, left), okF, v); } });
                if (left <= 0) finishSensor(l, vals);
            }
            @Override public void onAccuracyChanged(Sensor sensor, int accuracy) {}
        };
        sensorManager.registerListener(sensorListener, s, SensorManager.SENSOR_DELAY_NORMAL);
        main.postDelayed(new Runnable() { @Override public void run() { if (running) finishSensor(l, vals); } }, (SECONDS + 3) * 1000L);
    }

    private void finishSensor(final Listener l, List<Double> vals) {
        if (!running) return;
        stop();
        double[] a = new double[vals.size()];
        for (int i = 0; i < a.length; i++) a[i] = vals.get(i);
        final double med = Stats.median(a);
        main.post(new Runnable() { @Override public void run() {
            if (Double.isNaN(med)) l.onError("No reading. Cover the sensor with your fingertip and keep still.");
            else l.onResult((int) Math.round(med), "Pulse " + Math.round(med) + " bpm");
        } });
    }

    // ------------------------------------------------------------------ camera PPG

    public static boolean hasCameraFlash(Context c) {
        try {
            return backCameraWithFlash(c.getSystemService(CameraManager.class)) != null;
        } catch (Exception e) {
            return false;
        }
    }

    private static String backCameraWithFlash(CameraManager cm) throws CameraAccessException {
        if (cm == null) return null;
        for (String id : cm.getCameraIdList()) {
            CameraCharacteristics ch = cm.getCameraCharacteristics(id);
            Integer facing = ch.get(CameraCharacteristics.LENS_FACING);
            Boolean flash = ch.get(CameraCharacteristics.FLASH_INFO_AVAILABLE);
            if (facing != null && facing == CameraCharacteristics.LENS_FACING_BACK && Boolean.TRUE.equals(flash)) return id;
        }
        return null;
    }

    public void startCamera(final Listener l) {
        final CameraManager cm = ctx.getSystemService(CameraManager.class);
        final String id;
        final CameraCharacteristics ch;
        try {
            id = backCameraWithFlash(cm);
            if (id == null) { l.onError("No rear camera with a flash was found."); return; }
            ch = cm.getCameraCharacteristics(id);
        } catch (Exception e) {
            l.onError("Camera unavailable: " + e.getMessage());
            return;
        }
        thread = new HandlerThread("haven-ppg");
        thread.start();
        bg = new Handler(thread.getLooper());
        running = true;

        StreamConfigurationMap map = ch.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP);
        Size size = new Size(320, 240);
        if (map != null) {
            Size[] sizes = map.getOutputSizes(ImageFormat.YUV_420_888);
            if (sizes != null && sizes.length > 0) {
                Size best = null;
                for (Size s : sizes) {
                    long px = (long) s.getWidth() * s.getHeight();
                    if (px >= 160 * 120 && (best == null || px < (long) best.getWidth() * best.getHeight())) best = s;
                }
                if (best != null) size = best;
            }
        }
        final Range<Integer> fps = pickFps(ch.get(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES));
        final List<double[]> samples = new ArrayList<>();
        reader = ImageReader.newInstance(size.getWidth(), size.getHeight(), ImageFormat.YUV_420_888, 3);
        reader.setOnImageAvailableListener(new ImageReader.OnImageAvailableListener() {
            long firstTs = -1;
            long lastUi = 0;
            @Override public void onImageAvailable(ImageReader r) {
                Image img = r.acquireLatestImage();
                if (img == null) return;
                try {
                    if (!running) return;
                    double[] yv = means(img);
                    double red = yv[0] + 1.402 * (yv[1] - 128);
                    boolean finger = yv[1] > 145 && yv[0] > 25; // strongly red and lit = covered by finger
                    if (firstTs < 0) firstTs = img.getTimestamp();
                    double t = (img.getTimestamp() - firstTs) / 1e9;
                    if (finger) samples.add(new double[]{t, red});
                    final int left = (int) Math.max(0, SECONDS - t);
                    final boolean f = finger;
                    final double sig = red;
                    long now = System.currentTimeMillis();
                    if (now - lastUi > 120) {
                        lastUi = now;
                        main.post(new Runnable() { @Override public void run() { l.onProgress(left, f, sig); } });
                    }
                    if (t >= SECONDS) finishCamera(l, samples);
                } finally {
                    img.close();
                }
            }
        }, bg);

        try {
            cm.openCamera(id, new CameraDevice.StateCallback() {
                @Override public void onOpened(CameraDevice cam) {
                    camera = cam;
                    try {
                        final CaptureRequest.Builder rb = cam.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW);
                        rb.addTarget(reader.getSurface());
                        rb.set(CaptureRequest.CONTROL_MODE, CaptureRequest.CONTROL_MODE_AUTO);
                        rb.set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON);
                        rb.set(CaptureRequest.FLASH_MODE, CaptureRequest.FLASH_MODE_TORCH);
                        if (fps != null) rb.set(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, fps);
                        @SuppressWarnings("deprecation")
                        CameraCaptureSession.StateCallback cb = new CameraCaptureSession.StateCallback() {
                            @Override public void onConfigured(CameraCaptureSession s) {
                                session = s;
                                try { s.setRepeatingRequest(rb.build(), null, bg); }
                                catch (Exception e) { fail(l, "Couldn't start the camera: " + e.getMessage()); }
                            }
                            @Override public void onConfigureFailed(CameraCaptureSession s) { fail(l, "Camera setup failed."); }
                        };
                        createSession(cam, cb);
                    } catch (Exception e) {
                        fail(l, "Couldn't start the camera: " + e.getMessage());
                    }
                }
                @Override public void onDisconnected(CameraDevice cam) { fail(l, "Camera was disconnected."); }
                @Override public void onError(CameraDevice cam, int error) { fail(l, "Camera error " + error + ". Close other camera apps and try again."); }
            }, bg);
        } catch (SecurityException e) {
            fail(l, "Camera permission is needed for this check.");
        } catch (Exception e) {
            fail(l, "Camera unavailable: " + e.getMessage());
        }
    }

    @SuppressWarnings("deprecation")
    private void createSession(CameraDevice cam, CameraCaptureSession.StateCallback cb) throws CameraAccessException {
        cam.createCaptureSession(Arrays.asList(reader.getSurface()), cb, bg);
    }

    private static Range<Integer> pickFps(Range<Integer>[] ranges) {
        if (ranges == null) return null;
        Range<Integer> best = null;
        for (Range<Integer> r : ranges) {
            if (r.getUpper() > 30) continue;
            if (best == null || r.getUpper() > best.getUpper()
                    || (r.getUpper().equals(best.getUpper()) && r.getLower() > best.getLower())) best = r;
        }
        return best;
    }

    /** Mean of Y and V (Cr) over the central region, sampling every 4th pixel. */
    private static double[] means(Image img) {
        Image.Plane[] p = img.getPlanes();
        int w = img.getWidth(), h = img.getHeight();
        double y = planeMean(p[0], w, h, 1);
        double v = p.length > 2 ? planeMean(p[2], w / 2, h / 2, 2) : 128;
        return new double[]{y, v};
    }

    private static double planeMean(Image.Plane pl, int w, int h, int sub) {
        ByteBuffer b = pl.getBuffer();
        int rs = pl.getRowStride(), ps = pl.getPixelStride();
        int x0 = w / 4, x1 = w * 3 / 4, y0 = h / 4, y1 = h * 3 / 4;
        int step = Math.max(1, 4 / sub);
        long sum = 0; int n = 0;
        for (int yy = y0; yy < y1; yy += step) {
            int row = yy * rs;
            for (int xx = x0; xx < x1; xx += step) {
                int idx = row + xx * ps;
                if (idx >= b.limit()) break;
                sum += b.get(idx) & 0xFF;
                n++;
            }
        }
        return n == 0 ? 0 : (double) sum / n;
    }

    private void finishCamera(final Listener l, List<double[]> samples) {
        if (!running) return;
        stop();
        double[] t = new double[samples.size()], v = new double[samples.size()];
        for (int i = 0; i < t.length; i++) { t[i] = samples.get(i)[0]; v[i] = samples.get(i)[1]; }
        final Ppg.Reading r = Ppg.analyse(t, v);
        main.post(new Runnable() { @Override public void run() {
            if (r.bpm > 0) l.onResult(r.bpm, r.message); else l.onError(r.message);
        } });
    }

    private void fail(final Listener l, final String msg) {
        if (!running) return;
        stop();
        main.post(new Runnable() { @Override public void run() { l.onError(msg); } });
    }

    /** Releases the camera, torch and sensors. Safe to call repeatedly. */
    public void stop() {
        running = false;
        try { if (session != null) session.close(); } catch (Exception ignored) { /* closing */ }
        try { if (camera != null) camera.close(); } catch (Exception ignored) { /* closing */ }
        try { if (reader != null) reader.close(); } catch (Exception ignored) { /* closing */ }
        session = null; camera = null; reader = null;
        if (sensorManager != null && sensorListener != null) sensorManager.unregisterListener(sensorListener);
        sensorListener = null;
        if (thread != null) { thread.quitSafely(); thread = null; }
    }
}
