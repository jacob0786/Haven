package app.haven.health.ui;

import android.app.Activity;
import android.os.Bundle;
import android.view.View;
import android.view.WindowInsets;
import android.widget.LinearLayout;
import android.widget.ScrollView;

/** Privacy policy. Shown by Health Connect when you review Haven's permissions. */
public final class PrivacyActivity extends Activity {
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        app.haven.health.HavenApp.of(this).applyScreenshotPolicy(getWindow());
        Ui ui = new Ui(this);
        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(ui.bg);
        sv.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            @Override public WindowInsets onApplyWindowInsets(View v, WindowInsets in) {
                android.graphics.Insets i = in.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                v.setPadding(i.left, i.top, i.right, i.bottom);
                return WindowInsets.CONSUMED;
            }
        });
        LinearLayout col = ui.vcol();
        col.setPadding(ui.dp(24), ui.dp(24), ui.dp(24), ui.dp(40));
        col.addView(ui.title("Haven privacy policy"));
        col.addView(ui.space(16));
        String[][] sections = {
                {"What Haven reads", "With your permission, Haven reads activity, heart, sleep, workout, body and vitals data from Health Connect on this phone. That data usually comes from your Galaxy Watch through Samsung Health. Haven can also use the phone's step counter, heart-rate sensor or camera when you switch those features on."},
                {"Why", "To show your own health dashboard, trends, sleep analysis and readiness score. Nothing else."},
                {"Where it goes", "Nowhere. Haven has no internet permission, so Android blocks every connection it might try to make. There are no accounts, no analytics, no ads and no cloud sync."},
                {"How it's protected", "Records are encrypted with AES-256 using a key kept in the phone's secure hardware, and that key only works after you unlock with your fingerprint, face or PIN. Android cloud backup is turned off. You can block screenshots of Haven in Settings."},
                {"Camera", "For a pulse check, camera frames are reduced to a single brightness number in memory and then discarded. No photos or video are ever stored."},
                {"Your control", "You can revoke access at any time in Health Connect or Android settings. Settings → Delete all Haven data erases everything Haven stored, including its encryption key. Exports happen only when you ask, to a location you choose."},
                {"Changes to your data", "Haven only reads from Health Connect. It never writes, edits or deletes your Samsung Health or Health Connect data."},
        };
        for (String[] s : sections) {
            col.addView(ui.heading(s[0]));
            col.addView(ui.space(4));
            col.addView(ui.body(s[1]));
            col.addView(ui.space(18));
        }
        sv.addView(col);
        setContentView(sv);
    }
}
