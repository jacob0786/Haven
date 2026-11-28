package app.haven.health.sensors;

import java.util.ArrayList;
import java.util.List;

/**
 * Camera photoplethysmography: estimates pulse from the brightness of a fingertip held over the
 * camera with the flash on. Each heartbeat pushes blood into the fingertip and slightly darkens
 * the image. Pure JVM, unit tested with synthetic signals.
 */
public final class Ppg {
    private Ppg() {}

    public static final class Reading {
        public final int bpm;          // -1 when rejected
        public final int beats;
        public final double quality;   // 0..1
        public final String message;
        Reading(int bpm, int beats, double quality, String message) {
            this.bpm = bpm; this.beats = beats; this.quality = quality; this.message = message;
        }
    }

    /**
     * @param t     sample timestamps in seconds (increasing)
     * @param v     mean frame brightness per sample
     * @param mean  overall frame brightness check: a covered, flash-lit lens is bright and red
     */
    public static Reading analyse(double[] t, double[] v) {
        int n = Math.min(t.length, v.length);
        if (n < 60) return new Reading(-1, 0, 0, "Too few frames. Hold still for the full 20 seconds.");
        double dur = t[n - 1] - t[0];
        if (dur < 8) return new Reading(-1, 0, 0, "Recording was too short.");
        double fs = (n - 1) / dur;

        // 1. Detrend with a ~1 s moving average (removes pressure drift and auto-exposure).
        int w = Math.max(3, (int) Math.round(fs));
        double[] d = new double[n];
        for (int i = 0; i < n; i++) {
            int a = Math.max(0, i - w / 2), b = Math.min(n - 1, i + w / 2);
            double s = 0;
            for (int j = a; j <= b; j++) s += v[j];
            d[i] = v[i] - s / (b - a + 1);
        }
        // 2. Invert (beats darken the image) and smooth lightly (~0.15 s).
        int sw = Math.max(1, (int) Math.round(fs * 0.15));
        double[] x = new double[n];
        for (int i = 0; i < n; i++) {
            int a = Math.max(0, i - sw / 2), b = Math.min(n - 1, i + sw / 2);
            double s = 0;
            for (int j = a; j <= b; j++) s += -d[j];
            x[i] = s / (b - a + 1);
        }
        // Ignore the first second while exposure settles.
        int start = Math.min(n - 1, (int) Math.round(fs));
        double amp = 0;
        for (int i = start; i < n; i++) amp += Math.abs(x[i]);
        amp /= Math.max(1, n - start);
        if (amp < 1e-6) return new Reading(-1, 0, 0, "No pulse signal. Cover the camera and flash fully with your fingertip.");

        // 3. Peak detection: local maxima above a threshold, at least 0.33 s apart (max 180 bpm).
        double thr = amp * 0.5;
        double minGap = 0.33;
        List<Double> peaks = new ArrayList<>();
        for (int i = start + 1; i < n - 1; i++) {
            if (x[i] > thr && x[i] >= x[i - 1] && x[i] > x[i + 1]) {
                if (!peaks.isEmpty() && t[i] - peaks.get(peaks.size() - 1) < minGap) {
                    continue;
                }
                peaks.add(t[i]);
            }
        }
        if (peaks.size() < 6) return new Reading(-1, peaks.size(), 0, "Couldn't find a steady pulse. Rest your finger lightly and keep still.");

        double[] iv = new double[peaks.size() - 1];
        for (int i = 1; i < peaks.size(); i++) iv[i - 1] = peaks.get(i) - peaks.get(i - 1);
        double med = Stats.median(iv);
        // Keep intervals within 30% of the median (drop missed or doubled beats).
        int good = 0; double sum = 0;
        for (double d1 : iv) if (Math.abs(d1 - med) <= 0.3 * med) { good++; sum += d1; }
        double q = (double) good / iv.length;
        if (good < 5 || q < 0.6) return new Reading(-1, peaks.size(), q, "The reading was unsteady. Try again, pressing gently.");
        double bpm = 60.0 / (sum / good);
        if (bpm < 40 || bpm > 180) return new Reading(-1, peaks.size(), q, "Reading out of range. Try again.");
        return new Reading((int) Math.round(bpm), peaks.size(), q, "Pulse " + Math.round(bpm) + " bpm");
    }
}
