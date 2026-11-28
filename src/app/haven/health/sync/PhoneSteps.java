package app.haven.health.sync;

import android.Manifest;
import android.app.job.JobInfo;
import android.app.job.JobScheduler;
import android.content.ComponentName;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.os.Handler;
import android.os.HandlerThread;
import android.provider.Settings;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;

import org.json.JSONObject;

import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

import app.haven.health.data.Store;
import app.haven.health.logic.Fmt;
import app.haven.health.logic.StepLedger;

/**
 * Phone pedometer. A background job samples the hardware step counter every 15 minutes while
 * the app is locked. Pending totals are kept in a small "inbox" encrypted with a separate
 * Keystore key that needs no unlock (so the job can write), then moved into the main
 * vault the next time you unlock Haven.
 */
public final class PhoneSteps {
    private static final int JOB_ID = 4201;
    private static final String PREFS = "haven_phone";
    private static final String INBOX_ALIAS = "haven_sensor_inbox_v1";
    private static final Object LOCK = new Object();

    private PhoneSteps() {}

    public static boolean hasSensor(Context c) {
        SensorManager sm = c.getSystemService(SensorManager.class);
        return sm != null && sm.getDefaultSensor(Sensor.TYPE_STEP_COUNTER) != null;
    }

    public static boolean permitted(Context c) {
        return c.checkSelfPermission(Manifest.permission.ACTIVITY_RECOGNITION) == PackageManager.PERMISSION_GRANTED;
    }

    public static boolean enabled(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("enabled", false);
    }

    public static void setEnabled(Context c, boolean on) {
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("enabled", on).apply();
        JobScheduler js = c.getSystemService(JobScheduler.class);
        if (js == null) return;
        if (on) {
            JobInfo job = new JobInfo.Builder(JOB_ID, new ComponentName(c, StepJobService.class))
                    .setPeriodic(15 * 60 * 1000L)
                    .setPersisted(true)
                    .build();
            js.schedule(job);
        } else {
            js.cancel(JOB_ID);
            synchronized (LOCK) {
                c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove("inbox").apply();
            }
        }
    }

    /** Reads the counter once and adds the steps since the last reading to today's bucket. */
    public static void sample(Context c) {
        if (!enabled(c) || !permitted(c) || !hasSensor(c)) return;
        long counter = readCounter(c, 8000);
        if (counter < 0) return;
        int boot = Settings.Global.getInt(c.getContentResolver(), Settings.Global.BOOT_COUNT, 0);
        synchronized (LOCK) {
            StepLedger l = load(c);
            l.record(counter, boot, Fmt.key(LocalDate.now()));
            save(c, l);
        }
    }

    /** Moves pending totals into the unlocked vault. Returns today's phone steps. */
    public static void drainInto(Context c, Store store) {
        synchronized (LOCK) {
            StepLedger l = load(c);
            TreeMap<String, Long> pending = l.drain();
            if (pending.isEmpty()) return;
            Map<String, JSONObject> vals = new HashMap<>();
            Map<String, Long> ts = new HashMap<>();
            try {
                for (Map.Entry<String, Long> e : pending.entrySet()) {
                    JSONObject cur = store.get(Store.PHONE, e.getKey());
                    long prev = cur == null ? 0 : cur.optLong("steps", 0);
                    JSONObject j = new JSONObject();
                    j.put("steps", prev + e.getValue());
                    vals.put(e.getKey(), j);
                    ts.put(e.getKey(), Fmt.parseKey(e.getKey()).toEpochDay() * 86400000L);
                }
                store.putAll(Store.PHONE, vals, ts);
                save(c, l); // only clear the inbox after the vault write succeeded
            } catch (Exception ignored) {
                // Vault locked or write failed: keep the inbox for next time.
            }
        }
    }

    private static long readCounter(Context c, long timeoutMs) {
        SensorManager sm = c.getSystemService(SensorManager.class);
        if (sm == null) return -1;
        Sensor s = sm.getDefaultSensor(Sensor.TYPE_STEP_COUNTER);
        if (s == null) return -1;
        final AtomicLong value = new AtomicLong(-1);
        final CountDownLatch latch = new CountDownLatch(1);
        HandlerThread ht = new HandlerThread("haven-steps");
        ht.start();
        SensorEventListener l = new SensorEventListener() {
            @Override public void onSensorChanged(SensorEvent e) {
                value.set((long) e.values[0]);
                latch.countDown();
            }
            @Override public void onAccuracyChanged(Sensor sensor, int accuracy) {}
        };
        try {
            sm.registerListener(l, s, SensorManager.SENSOR_DELAY_NORMAL, new Handler(ht.getLooper()));
            latch.await(timeoutMs, TimeUnit.MILLISECONDS);
        } catch (InterruptedException ignored) {
            Thread.currentThread().interrupt();
        } finally {
            sm.unregisterListener(l);
            ht.quitSafely();
        }
        return value.get();
    }

    // ---------------------------------------------------------------- inbox encryption

    private static StepLedger load(Context c) {
        String enc = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("inbox", null);
        if (enc == null) return new StepLedger();
        try {
            byte[] all = Base64.decode(enc, Base64.NO_WRAP);
            Cipher ci = Cipher.getInstance("AES/GCM/NoPadding");
            ci.init(Cipher.DECRYPT_MODE, inboxKey(), new GCMParameterSpec(128, all, 0, 12));
            byte[] plain = ci.doFinal(all, 12, all.length - 12);
            return StepLedger.parse(new String(plain, StandardCharsets.UTF_8));
        } catch (Exception e) {
            return new StepLedger();
        }
    }

    private static void save(Context c, StepLedger l) {
        try {
            Cipher ci = Cipher.getInstance("AES/GCM/NoPadding");
            ci.init(Cipher.ENCRYPT_MODE, inboxKey());
            byte[] ct = ci.doFinal(l.serialise().getBytes(StandardCharsets.UTF_8));
            byte[] iv = ci.getIV();
            byte[] all = new byte[iv.length + ct.length];
            System.arraycopy(iv, 0, all, 0, iv.length);
            System.arraycopy(ct, 0, all, iv.length, ct.length);
            c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                    .putString("inbox", Base64.encodeToString(all, Base64.NO_WRAP)).commit();
        } catch (Exception ignored) {
            // If the inbox key is unavailable we simply skip this sample.
        }
    }

    private static SecretKey inboxKey() throws Exception {
        KeyStore ks = KeyStore.getInstance("AndroidKeyStore");
        ks.load(null);
        if (ks.containsAlias(INBOX_ALIAS)) return (SecretKey) ks.getKey(INBOX_ALIAS, null);
        KeyGenerator kg = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
        kg.init(new KeyGenParameterSpec.Builder(INBOX_ALIAS, KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build());
        return kg.generateKey();
    }

    public static void destroy(Context c) {
        setEnabled(c, false);
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().clear().commit();
        try {
            KeyStore ks = KeyStore.getInstance("AndroidKeyStore");
            ks.load(null);
            if (ks.containsAlias(INBOX_ALIAS)) ks.deleteEntry(INBOX_ALIAS);
        } catch (Exception ignored) { /* already gone */ }
    }
}
