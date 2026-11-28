package app.haven.health.ui;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.hardware.biometrics.BiometricManager;
import android.hardware.biometrics.BiometricPrompt;
import android.health.connect.HealthConnectManager;
import android.net.Uri;
import android.os.Bundle;
import android.os.CancellationSignal;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.InputStream;
import java.io.OutputStream;
import java.util.Arrays;

import app.haven.health.HavenApp;
import app.haven.health.data.Store;
import app.haven.health.security.RecordCipher;
import app.haven.health.security.Vault;
import app.haven.health.sync.HealthSync;
import app.haven.health.sync.PhoneSteps;

public final class MainActivity extends Activity {
    static final int REQ_HC = 11, REQ_ACTIVITY = 12, REQ_CAMERA = 13, REQ_BODY = 14;
    static final int REQ_SAVE_BACKUP = 21, REQ_OPEN_BACKUP = 22, REQ_SAVE_CSV = 23;

    /** Lock this long after leaving the app. Longer while a system picker or permission screen is open. */
    private static final long LOCK_AFTER_MS = 60_000, LOCK_AFTER_PICKER_MS = 180_000;

    final Handler main = new Handler(Looper.getMainLooper());
    Ui ui;
    HavenApp app;
    private FrameLayout root;
    private LinearLayout shell;
    private ScrollView scroll;
    private LinearLayout navBar;
    private TextView statusLine;
    private int tab = 0;
    private boolean expectingResult = false;
    private boolean prompting = false;
    private volatile boolean unlocking = false;
    private volatile boolean syncing = false;
    private Screens screens;
    private android.graphics.Insets insetBars = android.graphics.Insets.NONE, insetIme = android.graphics.Insets.NONE;

    char[] pendingPassphrase; // held only between passphrase entry and the file picker result

    private final Runnable lockRunnable = new Runnable() {
        @Override public void run() { lock(); }
    };

    // ------------------------------------------------------------------ lifecycle

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        app = HavenApp.of(this);
        app.applyScreenshotPolicy(getWindow());
        ui = new Ui(this);
        screens = new Screens(this);
        getWindow().setStatusBarColor(0x00000000);
        getWindow().setNavigationBarColor(0x00000000);
        root = new FrameLayout(this);
        root.setBackgroundColor(ui.bg);
        root.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            @Override public WindowInsets onApplyWindowInsets(View v, WindowInsets in) {
                insetBars = in.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                insetIme = in.getInsets(WindowInsets.Type.ime());
                applyInsets();
                return WindowInsets.CONSUMED;
            }
        });
        setContentView(root);
        if (!ui.dark) {
            android.view.WindowInsetsController ic = getWindow().getInsetsController();
            if (ic != null) ic.setSystemBarsAppearance(
                    android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS | android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS,
                    android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS | android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS);
        }
        if (b != null) tab = b.getInt("tab", 0);
        showLastCrash();
    }

    /** If Haven crashed last time, show the error so it can be reported. Stored only on this phone. */
    private void showLastCrash() {
        final String report = HavenApp.takeCrashReport(this);
        if (report == null) return;
        show(dialog().setTitle("Haven closed unexpectedly last time")
                .setMessage("This error report contains no health data. Copy it and send it to whoever maintains your app.\n\n"
                        + (report.length() > 1500 ? report.substring(0, 1500) + "…" : report))
                .setPositiveButton("Copy report", new android.content.DialogInterface.OnClickListener() {
                    @Override public void onClick(android.content.DialogInterface d, int w) {
                        android.content.ClipboardManager cm = getSystemService(android.content.ClipboardManager.class);
                        if (cm != null) cm.setPrimaryClip(android.content.ClipData.newPlainText("Haven error report", report));
                        toast("Report copied");
                    }
                })
                .setNegativeButton("Dismiss", null));
    }

    @Override protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putInt("tab", tab);
    }

    @Override protected void onStart() {
        super.onStart();
        app.applyScreenshotPolicy(getWindow());
        main.removeCallbacks(lockRunnable);
        if (!app.store().isOpen() && !prompting && !unlocking) showLock(true);
    }

    @Override protected void onStop() {
        super.onStop();
        if (isChangingConfigurations()) return;
        screens.stopPulse(); // release camera, torch and sensors when leaving the app
        main.postDelayed(lockRunnable, expectingResult ? LOCK_AFTER_PICKER_MS : LOCK_AFTER_MS);
    }

    @Override protected void onDestroy() {
        super.onDestroy();
        if (isFinishing()) { main.removeCallbacks(lockRunnable); lock(); }
    }

    @Override public void onBackPressed() {
        if (app.store().isOpen() && tab != 0 && tab < 5) { selectTab(0); return; }
        if (tab == 5) { selectTab(0); return; }
        super.onBackPressed();
    }

    /** Wipes the in-memory key and decrypted data, and shows the lock screen. */
    void lock() {
        screens.stopPulse();
        clearPassphrase();
        app.store().close();
        if (!isFinishing() && !isDestroyed()) showLock(false);
    }

    /**
     * Edge-to-edge layout. With the main shell showing, the bottom bar's own background extends
     * under the gesture/button area (its content sits above it); the keyboard pushes content up.
     */
    private void applyInsets() {
        int bottomBars = insetBars.bottom, ime = insetIme.bottom;
        boolean shellShown = navBar != null && navBar.getParent() != null && shell != null && shell.getParent() == root;
        if (shellShown) {
            boolean keyboard = ime > bottomBars;
            root.setPadding(insetBars.left, insetBars.top, insetBars.right, keyboard ? ime : 0);
            navBar.setVisibility(keyboard ? View.GONE : View.VISIBLE);
            navBar.setPadding(ui.dp(6), ui.dp(6), ui.dp(6), ui.dp(6) + (keyboard ? 0 : bottomBars));
        } else {
            root.setPadding(insetBars.left, insetBars.top, insetBars.right, Math.max(bottomBars, ime));
        }
    }

    // ------------------------------------------------------------------ lock screens

    private void showLock(boolean autoPrompt) {
        Vault v = app.vault();
        root.removeAllViews();
        LinearLayout col = ui.vcol();
        col.setGravity(Gravity.CENTER_HORIZONTAL);
        col.setPadding(ui.dp(32), ui.dp(80), ui.dp(32), ui.dp(32));

        col.addView(new Charts.Ring(this, ui, 1f, ui.primary, 5), ui.lp(ui.dp(72), ui.dp(72)));
        col.addView(ui.space(28));
        TextView t = ui.title("Haven");
        t.setGravity(Gravity.CENTER);
        col.addView(t);
        col.addView(ui.space(8));

        if (!v.isDeviceSecure()) {
            TextView m = ui.body("Haven encrypts your health data with a key that only unlocks with your fingerprint, face or phone PIN. Set a screen lock on this phone to continue.");
            m.setGravity(Gravity.CENTER);
            col.addView(m);
            col.addView(ui.space(28));
            col.addView(ui.button("Open screen lock settings", true, new View.OnClickListener() {
                @Override public void onClick(View x) { safeStart(new Intent(Settings.ACTION_SECURITY_SETTINGS)); }
            }), ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            col.addView(ui.space(12));
            col.addView(ui.button("I've set one, continue", false, new View.OnClickListener() {
                @Override public void onClick(View x) { showLock(true); }
            }), ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        } else {
            boolean first = !v.isInitialised();
            TextView m = ui.body(first
                    ? "Your private health space. Everything stays on this phone, encrypted, and this app has no internet access at all.\n\nUnlock once to create your encryption key."
                    : "Locked to keep your health data private.");
            m.setGravity(Gravity.CENTER);
            m.setTextColor(ui.muted);
            col.addView(m);
            col.addView(ui.space(32));
            col.addView(ui.button(first ? "Create my private vault" : "Unlock", true, new View.OnClickListener() {
                @Override public void onClick(View x) { prompt(); }
            }), ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            if (autoPrompt && !first) main.postDelayed(new Runnable() { @Override public void run() { prompt(); } }, 250);
        }
        ScrollView sv = new ScrollView(this);
        sv.addView(col);
        root.addView(sv);
        navBar = null; shell = null;
        applyInsets();
    }

    private void showInvalidated() {
        root.removeAllViews();
        LinearLayout col = ui.vcol();
        col.setPadding(ui.dp(28), ui.dp(64), ui.dp(28), ui.dp(28));
        col.addView(ui.title("Your encryption key was reset"));
        col.addView(ui.space(12));
        col.addView(ui.body("Android destroyed Haven's key because the phone's screen lock was removed or changed. This protects your data from anyone who resets your lock, but it means the stored records can no longer be read.\n\nStart fresh, then restore your latest encrypted backup from Settings if you have one. Your watch data will sync again from Health Connect."));
        col.addView(ui.space(28));
        col.addView(ui.button("Start fresh", true, new View.OnClickListener() {
            @Override public void onClick(View x) { wipeEverything(); }
        }), ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        ScrollView sv = new ScrollView(this);
        sv.addView(col);
        root.addView(sv);
        navBar = null; shell = null;
        applyInsets();
    }

    private void prompt() {
        if (prompting || unlocking || app.store().isOpen()) return;
        try {
            showPrompt();
        } catch (RuntimeException e) {
            prompting = false;
            toast("Couldn't show the unlock prompt: " + e.getMessage());
        }
    }

    private void showPrompt() {
        int auth = BiometricManager.Authenticators.BIOMETRIC_STRONG | BiometricManager.Authenticators.DEVICE_CREDENTIAL;
        BiometricManager bm = getSystemService(BiometricManager.class);
        if (bm != null && bm.canAuthenticate(auth) != BiometricManager.BIOMETRIC_SUCCESS && !app.vault().isDeviceSecure()) {
            showLock(false);
            return;
        }
        prompting = true;
        BiometricPrompt p = new BiometricPrompt.Builder(this)
                .setTitle("Unlock Haven")
                .setSubtitle("Use your fingerprint, face or phone PIN")
                .setAllowedAuthenticators(auth)
                .setConfirmationRequired(false)
                .build();
        p.authenticate(new CancellationSignal(), getMainExecutor(), new BiometricPrompt.AuthenticationCallback() {
            @Override public void onAuthenticationSucceeded(BiometricPrompt.AuthenticationResult r) {
                prompting = false;
                unlocking = true;
                openVault();
            }
            @Override public void onAuthenticationError(int code, CharSequence msg) {
                prompting = false;
                if (code != BiometricPrompt.BIOMETRIC_ERROR_USER_CANCELED && code != BiometricPrompt.BIOMETRIC_ERROR_CANCELED) toast(msg.toString());
            }
        });
    }

    private void openVault() {
        app.io().execute(new Runnable() {
            @Override public void run() {
                try {
                    RecordCipher c = app.vault().unlock();
                    app.store().open(c);
                    PhoneSteps.drainInto(MainActivity.this, app.store());
                    final int bad = app.store().corruptRows();
                    main.post(new Runnable() { @Override public void run() {
                        unlocking = false;
                        showMain();
                        if (bad > 0) toast(bad + " unreadable records were skipped");
                        autoSync();
                    } });
                } catch (Vault.InvalidatedException e) {
                    main.post(new Runnable() { @Override public void run() { unlocking = false; showInvalidated(); } });
                } catch (Vault.NeedsAuthException e) {
                    main.post(new Runnable() { @Override public void run() { unlocking = false; toast("Unlock took too long. Try again."); } });
                } catch (final Exception e) {
                    main.post(new Runnable() { @Override public void run() { unlocking = false; toast("Couldn't open your vault: " + e.getMessage()); } });
                }
            }
        });
    }

    // ------------------------------------------------------------------ main shell

    private void showMain() {
        root.removeAllViews();
        shell = ui.vcol();

        LinearLayout top = ui.hrow();
        top.setPadding(ui.dp(20), ui.dp(10), ui.dp(8), ui.dp(4));
        LinearLayout brand = ui.vcol();
        brand.addView(ui.text("Haven", 20, ui.ink, Ui.SANS_MEDIUM));
        statusLine = ui.caption("");
        brand.addView(statusLine);
        top.addView(brand, ui.weight(1));
        TextView lockBtn = ui.text("Lock", 14, ui.primary, Ui.SANS_MEDIUM);
        lockBtn.setPadding(ui.dp(12), ui.dp(12), ui.dp(12), ui.dp(12));
        lockBtn.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { lock(); } });
        lockBtn.setContentDescription("Lock Haven now");
        top.addView(lockBtn);
        TextView settings = ui.text("Settings", 14, ui.primary, Ui.SANS_MEDIUM);
        settings.setPadding(ui.dp(12), ui.dp(12), ui.dp(12), ui.dp(12));
        settings.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { selectTab(5); } });
        top.addView(settings);
        shell.addView(top);

        scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        shell.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));

        View divider = new View(this);
        divider.setBackgroundColor(ui.line);
        shell.addView(divider, ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, ui.dp(0.75f))));
        navBar = ui.hrow();
        navBar.setBackgroundColor(ui.surface);
        navBar.setGravity(android.view.Gravity.TOP);
        shell.addView(navBar, ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(shell);
        applyInsets();
        root.requestApplyInsets();
        updateStatus();
        selectTab(tab);
    }

    void selectTab(int t) {
        tab = t;
        if (scroll == null || !app.store().isOpen()) return;
        buildNav();
        scroll.removeAllViews();
        View content;
        switch (t) {
            case 1: content = screens.trends(); break;
            case 2: content = screens.sleep(); break;
            case 3: content = screens.activity(); break;
            case 4: content = screens.log(); break;
            case 5: content = screens.settings(); break;
            default: content = screens.today(); break;
        }
        scroll.addView(content);
        scroll.scrollTo(0, 0);
    }

    void refresh() {
        if (scroll == null || !app.store().isOpen()) return;
        int y = scroll.getScrollY();
        selectTab(tab);
        final int yy = y;
        scroll.post(new Runnable() { @Override public void run() { scroll.scrollTo(0, yy); } });
    }

    private void buildNav() {
        navBar.removeAllViews();
        String[] names = {"Today", "Trends", "Sleep", "Activity", "Log"};
        for (int i = 0; i < names.length; i++) {
            final int idx = i;
            boolean sel = i == tab;
            int color = sel ? ui.primary : ui.muted;
            LinearLayout item = ui.vcol();
            item.setGravity(android.view.Gravity.CENTER_HORIZONTAL);
            item.setPadding(0, ui.dp(4), 0, ui.dp(4));
            // Selected tab gets a soft pill behind its icon.
            FrameLayout pill = new FrameLayout(this);
            pill.setBackground(ui.round(sel ? Ui.alpha(ui.primary, ui.dark ? 0.22f : 0.14f) : 0x00000000, ui.dp(16), 0, 0));
            pill.addView(new NavIcon(this, i, color, sel), new FrameLayout.LayoutParams(ui.dp(24), ui.dp(24), android.view.Gravity.CENTER));
            item.addView(pill, ui.lp(ui.dp(56), ui.dp(32)));
            TextView l = ui.text(names[i], 12, color, sel ? Ui.SANS_MEDIUM : Ui.SANS);
            l.setSingleLine(true);
            l.setMaxLines(1);
            l.setEllipsize(android.text.TextUtils.TruncateAt.END);
            l.setGravity(android.view.Gravity.CENTER);
            l.setIncludeFontPadding(false);
            l.setPadding(0, ui.dp(4), 0, 0);
            item.addView(l, ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            item.setMinimumHeight(ui.dp(56));
            item.setClickable(true);
            item.setFocusable(true);
            item.setBackground(new android.graphics.drawable.RippleDrawable(
                    android.content.res.ColorStateList.valueOf(Ui.alpha(ui.primary, 0.12f)), null, null));
            item.setContentDescription(names[i] + (sel ? ", selected" : ""));
            item.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { selectTab(idx); } });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
            navBar.addView(item, lp);
        }
    }

    void updateStatus() {
        if (statusLine == null) return;
        if (syncing) { statusLine.setText("Syncing your watch data…"); return; }
        long last = new HealthSync(this, app.store()).lastSync();
        if (last == 0) statusLine.setText("Not synced yet");
        else statusLine.setText("Synced " + android.text.format.DateUtils.getRelativeTimeSpanString(last, System.currentTimeMillis(), 60_000));
    }

    // ------------------------------------------------------------------ sync

    private void autoSync() {
        HealthSync hs = new HealthSync(this, app.store());
        if (hs.grantedCount() > 0 && System.currentTimeMillis() - hs.lastSync() > 20 * 60_000L) sync(0, false);
    }

    void sync(final int fullDays, final boolean announce) {
        if (syncing) return;
        syncing = true;
        updateStatus();
        app.io().execute(new Runnable() {
            @Override public void run() {
                PhoneSteps.sample(MainActivity.this);
                PhoneSteps.drainInto(MainActivity.this, app.store());
                final HealthSync.Result r = new HealthSync(MainActivity.this, app.store()).run(fullDays, new HealthSync.Progress() {
                    @Override public void step(final String what) {
                        main.post(new Runnable() { @Override public void run() { if (statusLine != null) statusLine.setText(what + "…"); } });
                    }
                });
                main.post(new Runnable() { @Override public void run() {
                    syncing = false;
                    updateStatus();
                    refresh();
                    if (!r.errors.isEmpty()) toast("Synced with issues: " + r.errors.get(0));
                    else if (announce) toast("Synced " + r.summary());
                } });
            }
        });
    }

    boolean isSyncing() { return syncing; }

    // ------------------------------------------------------------------ permissions

    void requestHealthPermissions() {
        String[] all = HealthSync.PERMISSIONS;
        if (permissionDefined(HealthSync.HISTORY)) {
            // Only ask for history access where this phone's Health Connect knows that permission;
            // an unknown permission can make the whole request fail on some Android 14 builds.
            all = Arrays.copyOf(HealthSync.PERMISSIONS, HealthSync.PERMISSIONS.length + 1);
            all[all.length - 1] = HealthSync.HISTORY;
        }
        expectingResult = true;
        try {
            requestPermissions(all, REQ_HC);
        } catch (Exception e) {
            openHealthConnectSettings();
        }
    }

    private boolean permissionDefined(String perm) {
        try { getPackageManager().getPermissionInfo(perm, 0); return true; }
        catch (PackageManager.NameNotFoundException e) { return false; }
    }

    void openHealthConnectSettings() {
        Intent i = new Intent(HealthConnectManager.ACTION_MANAGE_HEALTH_PERMISSIONS);
        i.putExtra(Intent.EXTRA_PACKAGE_NAME, getPackageName());
        expectingResult = true;
        if (!safeStart(i)) safeStart(new Intent("android.health.connect.action.HEALTH_HOME_SETTINGS"));
    }

    void openSamsungHealth() {
        Intent i = getPackageManager().getLaunchIntentForPackage(HealthSync.SAMSUNG_HEALTH);
        if (i == null) toast("Samsung Health isn't installed");
        else safeStart(i);
    }

    void requestRuntime(String perm, int code) {
        expectingResult = true;
        requestPermissions(new String[]{perm}, code);
    }

    boolean has(String perm) { return checkSelfPermission(perm) == PackageManager.PERMISSION_GRANTED; }

    @Override public void onRequestPermissionsResult(int code, String[] perms, int[] results) {
        expectingResult = false;
        if (code == REQ_HC) {
            int n = new HealthSync(this, app.store()).grantedCount();
            if (n == 0) toast("No health permissions were granted. You can allow them any time in Settings.");
            else sync(0, true);
            refresh();
        } else if (code == REQ_ACTIVITY) {
            boolean ok = has(Manifest.permission.ACTIVITY_RECOGNITION);
            PhoneSteps.setEnabled(this, ok);
            if (ok) { app.io().execute(new Runnable() { @Override public void run() { PhoneSteps.sample(MainActivity.this); } }); toast("Phone step counting is on"); }
            refresh();
        } else if (code == REQ_CAMERA) {
            if (has(Manifest.permission.CAMERA)) screens.startPulse(false);
        } else if (code == REQ_BODY) {
            if (has(Manifest.permission.BODY_SENSORS)) screens.startPulse(true);
        }
    }

    // ------------------------------------------------------------------ files (Storage Access Framework)

    void pickSaveBackup(char[] passphrase) {
        pendingPassphrase = passphrase;
        Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("application/octet-stream");
        i.putExtra(Intent.EXTRA_TITLE, "haven-backup-" + java.time.LocalDate.now() + ".haven");
        expectingResult = true;
        try { startActivityForResult(i, REQ_SAVE_BACKUP); } catch (ActivityNotFoundException e) { toast("No file picker available"); clearPassphrase(); }
    }

    void pickOpenBackup() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("*/*");
        expectingResult = true;
        try { startActivityForResult(i, REQ_OPEN_BACKUP); } catch (ActivityNotFoundException e) { toast("No file picker available"); }
    }

    void pickSaveCsv() {
        Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("text/csv");
        i.putExtra(Intent.EXTRA_TITLE, "haven-daily-" + java.time.LocalDate.now() + ".csv");
        expectingResult = true;
        try { startActivityForResult(i, REQ_SAVE_CSV); } catch (ActivityNotFoundException e) { toast("No file picker available"); }
    }

    @Override protected void onActivityResult(int code, int result, Intent data) {
        super.onActivityResult(code, result, data);
        expectingResult = false;
        if (result != RESULT_OK || data == null || data.getData() == null) { clearPassphrase(); return; }
        if (!app.store().isOpen()) { toast("Haven locked while the file picker was open. Unlock and try again."); clearPassphrase(); return; }
        Uri uri = data.getData();
        if (code == REQ_SAVE_BACKUP) screens.writeBackup(uri, pendingPassphrase);
        else if (code == REQ_OPEN_BACKUP) screens.askRestorePassphrase(uri);
        else if (code == REQ_SAVE_CSV) screens.writeCsv(uri);
        pendingPassphrase = null; // ownership passed to the writer, which clears it
    }

    void clearPassphrase() {
        if (pendingPassphrase != null) Arrays.fill(pendingPassphrase, '\0');
        pendingPassphrase = null;
    }

    OutputStream openOut(Uri u) throws java.io.FileNotFoundException {
        OutputStream o = getContentResolver().openOutputStream(u, "wt");
        if (o == null) throw new java.io.FileNotFoundException("Couldn't open the file");
        return o;
    }

    InputStream openIn(Uri u) throws java.io.FileNotFoundException {
        InputStream in = getContentResolver().openInputStream(u);
        if (in == null) throw new java.io.FileNotFoundException("Couldn't open the file");
        return in;
    }

    // ------------------------------------------------------------------ wipe

    void wipeEverything() {
        app.store().wipe(this);
        app.vault().destroy();
        PhoneSteps.destroy(this);
        new HealthSync(this, app.store()).forget();
        app.settings().edit().clear().commit();
        app.resetStore();
        tab = 0;
        toast("All Haven data was deleted");
        showLock(false);
    }

    // ------------------------------------------------------------------ helpers

    boolean safeStart(Intent i) {
        try { startActivity(i); return true; } catch (ActivityNotFoundException | SecurityException e) { return false; }
    }

    void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_LONG).show(); }

    AlertDialog.Builder dialog() {
        return new AlertDialog.Builder(this, ui.dark ? android.R.style.Theme_DeviceDefault_Dialog_Alert : android.R.style.Theme_DeviceDefault_Light_Dialog_Alert);
    }

    /** Dialogs follow the same screenshot setting as the app. */
    AlertDialog show(AlertDialog.Builder b) {
        AlertDialog d = b.create();
        if (d.getWindow() != null) app.applyScreenshotPolicy(d.getWindow());
        d.show();
        return d;
    }

    Store store() { return app.store(); }
}
