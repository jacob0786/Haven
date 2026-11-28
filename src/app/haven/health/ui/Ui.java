package app.haven.health.ui;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.content.res.ColorStateList;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Design tokens and view factories. The whole UI is built in code from these, so the look is
 * consistent and the app needs no UI libraries.
 *
 * Palette: cool mist ground, slate ink, deep teal identity, and one colour per body system
 * (energy saffron, heart rose, sleep indigo, water blue) so charts read at a glance.
 */
public final class Ui {
    public final Context c;
    public final boolean dark;
    public final int bg, surface, raised, ink, muted, line, primary, onPrimary;
    public final int energy, heart, sleep, water, good, warn, bad;

    public static final Typeface SANS = Typeface.create("sans-serif", Typeface.NORMAL);
    public static final Typeface SANS_MEDIUM = Typeface.create("sans-serif-medium", Typeface.NORMAL);
    public static final Typeface CONDENSED = Typeface.create("sans-serif-condensed", Typeface.NORMAL);
    public static final Typeface CONDENSED_LIGHT = Typeface.create("sans-serif-condensed-light", Typeface.NORMAL);

    public Ui(Context c) {
        this.c = c;
        dark = (c.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        if (dark) {
            bg = 0xFF0F1A1D; surface = 0xFF172427; raised = 0xFF1F2F33; ink = 0xFFE6EEEC; muted = 0xFF93A5A8;
            line = 0xFF2A3B3F; primary = 0xFF3CC2B0; onPrimary = 0xFF06211D;
            energy = 0xFFF2B036; heart = 0xFFF06A82; sleep = 0xFF9A9EF5; water = 0xFF5AB0EE;
            good = 0xFF5CCB8A; warn = 0xFFF2B036; bad = 0xFFF06A82;
        } else {
            bg = 0xFFEDF1F0; surface = 0xFFFFFFFF; raised = 0xFFF5F8F7; ink = 0xFF17262B; muted = 0xFF5B6B6F;
            line = 0xFFD6DEDC; primary = 0xFF0F6E64; onPrimary = 0xFFFFFFFF;
            energy = 0xFFC77A00; heart = 0xFFC2364F; sleep = 0xFF4A4FB0; water = 0xFF1F74B5;
            good = 0xFF2E8B57; warn = 0xFFB86E00; bad = 0xFFC2364F;
        }
    }

    public int dp(float v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, c.getResources().getDisplayMetrics()));
    }

    public static int alpha(int color, float a) {
        return Color.argb(Math.round(a * 255), Color.red(color), Color.green(color), Color.blue(color));
    }

    // ---------------------------------------------------------------- text

    public TextView text(CharSequence s, float sp, int color, Typeface tf) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        t.setTypeface(tf);
        t.setLineSpacing(0, 1.15f);
        return t;
    }

    public TextView title(CharSequence s) { return text(s, 26, ink, SANS_MEDIUM); }
    public TextView heading(CharSequence s) { return text(s, 17, ink, SANS_MEDIUM); }
    public TextView body(CharSequence s) { return text(s, 15, ink, SANS); }
    public TextView caption(CharSequence s) { return text(s, 13, muted, SANS); }

    /** Big numeral + unit, e.g. "8,432" "steps". */
    public LinearLayout figure(String value, String unit, int color, float sp) {
        LinearLayout row = hrow();
        row.setGravity(Gravity.BOTTOM);
        TextView v = text(value, sp, color, CONDENSED);
        v.setIncludeFontPadding(false);
        row.addView(v);
        if (unit != null && !unit.isEmpty()) {
            TextView u = text(" " + unit, 14, muted, SANS);
            u.setPadding(0, 0, 0, dp(3));
            row.addView(u);
        }
        return row;
    }

    // ---------------------------------------------------------------- layout

    public LinearLayout vcol() {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    public LinearLayout hrow() {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.HORIZONTAL);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }

    public LinearLayout.LayoutParams lp(int w, int h) { return new LinearLayout.LayoutParams(w, h); }

    public LinearLayout.LayoutParams weight(float w) {
        return new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, w);
    }

    public View space(int dpH) {
        View v = new View(c);
        v.setLayoutParams(new LinearLayout.LayoutParams(1, dp(dpH)));
        return v;
    }

    public View hairline() {
        View v = new View(c);
        v.setBackgroundColor(line);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(0.75f)));
        p.topMargin = dp(10); p.bottomMargin = dp(10);
        v.setLayoutParams(p);
        return v;
    }

    /**
     * Surfaces: primary content sits on large-radius panels; secondary tiles get a smaller radius
     * and no border, so hierarchy shows in shape rather than shadows.
     */
    public LinearLayout panel() {
        LinearLayout p = vcol();
        p.setBackground(round(surface, dp(22), 0, 0));
        p.setPadding(dp(18), dp(16), dp(18), dp(18));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(12);
        p.setLayoutParams(lp);
        return p;
    }

    public LinearLayout tile(int tint) {
        LinearLayout p = vcol();
        p.setBackground(round(alpha(tint, dark ? 0.14f : 0.09f), dp(14), 0, 0));
        p.setPadding(dp(14), dp(12), dp(14), dp(14));
        return p;
    }

    public GradientDrawable round(int fill, int radius, int strokeW, int stroke) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(radius);
        if (strokeW > 0) g.setStroke(strokeW, stroke);
        return g;
    }

    // ---------------------------------------------------------------- controls

    public TextView button(String label, boolean filled, View.OnClickListener l) {
        TextView b = text(label, 15, filled ? onPrimary : primary, SANS_MEDIUM);
        b.setGravity(Gravity.CENTER);
        b.setMinHeight(dp(48));
        b.setPadding(dp(20), dp(10), dp(20), dp(10));
        GradientDrawable shape = round(filled ? primary : 0x00000000, dp(24), filled ? 0 : dp(1.25f), primary);
        b.setBackground(new RippleDrawable(ColorStateList.valueOf(alpha(filled ? onPrimary : primary, 0.2f)), shape, null));
        b.setClickable(true);
        b.setFocusable(true);
        b.setOnClickListener(l);
        return b;
    }

    public TextView chip(String label, boolean selected, View.OnClickListener l) {
        TextView b = text(label, 14, selected ? onPrimary : ink, selected ? SANS_MEDIUM : SANS);
        b.setGravity(Gravity.CENTER);
        b.setMinHeight(dp(40));
        b.setPadding(dp(16), dp(6), dp(16), dp(6));
        GradientDrawable shape = round(selected ? primary : surface, dp(20), selected ? 0 : dp(1), line);
        b.setBackground(new RippleDrawable(ColorStateList.valueOf(alpha(primary, 0.2f)), shape, null));
        b.setClickable(true);
        b.setFocusable(true);
        b.setOnClickListener(l);
        return b;
    }

    /** A full-width tappable row with a label and secondary text. */
    public LinearLayout actionRow(String label, String detail, View.OnClickListener l) {
        LinearLayout r = vcol();
        r.setPadding(dp(2), dp(12), dp(2), dp(12));
        r.setMinimumHeight(dp(48));
        r.addView(body(label));
        if (detail != null) r.addView(caption(detail));
        if (l != null) { // informational rows stay non-interactive
            r.setBackground(new RippleDrawable(ColorStateList.valueOf(alpha(primary, 0.15f)), null, round(0xFFFFFFFF, dp(8), 0, 0)));
            r.setClickable(true);
            r.setFocusable(true);
            r.setOnClickListener(l);
        }
        return r;
    }

    public EditText number(String hint, boolean decimal) {
        EditText e = field(hint);
        e.setInputType(InputType.TYPE_CLASS_NUMBER | (decimal ? InputType.TYPE_NUMBER_FLAG_DECIMAL : 0));
        return e;
    }

    public EditText field(String hint) {
        EditText e = new EditText(c);
        e.setHint(hint);
        e.setTextColor(ink);
        e.setHintTextColor(muted);
        e.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        e.setBackground(round(raised, dp(12), dp(1), line));
        e.setPadding(dp(14), dp(12), dp(14), dp(12));
        e.setMinHeight(dp(48));
        // Keep typed health data out of the keyboard's learning and cloud suggestions.
        e.setImeOptions(android.view.inputmethod.EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
        return e;
    }

    public EditText password(String hint) {
        EditText e = field(hint);
        e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        return e;
    }
}
