package app.haven.health;

import android.app.Application;
import android.content.Context;
import android.content.SharedPreferences;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import app.haven.health.data.Store;
import app.haven.health.security.Vault;

public final class HavenApp extends Application {
    private Vault vault;
    private Store store;
    private final ExecutorService io = Executors.newSingleThreadExecutor();

    private static final String CRASH_FILE = "last_crash.txt";

    @Override public void onCreate() {
        super.onCreate();
        installCrashRecorder();
        vault = new Vault(this);
        store = new Store(this);
    }

    /**
     * Records the stack trace of a crash to a private file (never sent anywhere), so the next launch
     * can show it. Stack traces hold code locations and error messages, not health records.
     */
    private void installCrashRecorder() {
        final Thread.UncaughtExceptionHandler previous = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler(new Thread.UncaughtExceptionHandler() {
            @Override public void uncaughtException(Thread t, Throwable e) {
                try {
                    java.io.StringWriter sw = new java.io.StringWriter();
                    sw.write("Haven " + versionName() + " on Android " + android.os.Build.VERSION.RELEASE
                            + " (" + android.os.Build.MANUFACTURER + " " + android.os.Build.MODEL + ")\nThread: " + t.getName() + "\n");
                    e.printStackTrace(new java.io.PrintWriter(sw));
                    java.io.FileOutputStream out = openFileOutput(CRASH_FILE, MODE_PRIVATE);
                    try { out.write(sw.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8)); } finally { out.close(); }
                } catch (Throwable ignored) {
                    // Recording is best effort; never mask the original crash.
                }
                if (previous != null) previous.uncaughtException(t, e);
            }
        });
    }

    /** Returns and deletes the last crash report, or null. */
    public static String takeCrashReport(Context c) {
        java.io.File f = new java.io.File(c.getFilesDir(), CRASH_FILE);
        if (!f.exists()) return null;
        try {
            byte[] b = java.nio.file.Files.readAllBytes(f.toPath());
            return new String(b, java.nio.charset.StandardCharsets.UTF_8);
        } catch (java.io.IOException e) {
            return null;
        } finally {
            f.delete();
        }
    }

    private String versionName() {
        try { return getPackageManager().getPackageInfo(getPackageName(), 0).versionName; } catch (Exception e) { return "?"; }
    }

    public static HavenApp of(Context c) { return (HavenApp) c.getApplicationContext(); }

    public Vault vault() { return vault; }
    public Store store() { return store; }
    public ExecutorService io() { return io; }

    /** Recreates the store after a wipe. */
    public void resetStore() { store = new Store(this); }

    // ---------------------------------------------------------------- goals (not sensitive)

    public SharedPreferences settings() { return getSharedPreferences("haven_settings", MODE_PRIVATE); }

    /** Screenshots are allowed by default; Settings can block them (FLAG_SECURE). */
    public boolean blockScreenshots() { return settings().getBoolean("block_screenshots", false); }

    public void setBlockScreenshots(boolean on) { settings().edit().putBoolean("block_screenshots", on).apply(); }

    public void applyScreenshotPolicy(android.view.Window w) {
        if (w == null) return;
        if (blockScreenshots()) w.addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE);
        else w.clearFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE);
    }

    public int goalSteps() { return settings().getInt("goal_steps", 8000); }
    public int goalActiveKcal() { return settings().getInt("goal_kcal", 400); }
    public int goalSleepMin() { return settings().getInt("goal_sleep", 480); }
    public int goalWaterMl() { return settings().getInt("goal_water", 2000); }
}
