package app.haven.health.ui;

import android.Manifest;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.UUID;

import app.haven.health.data.Query;
import app.haven.health.data.Store;
import app.haven.health.logic.Fmt;
import app.haven.health.logic.Scores;
import app.haven.health.logic.Stats;
import app.haven.health.security.BackupCrypto;
import app.haven.health.sync.HealthSync;
import app.haven.health.sync.PhoneSteps;
import app.haven.health.sync.PulseMeter;

/** Builds each screen's view tree from the decrypted in-memory store. */
final class Screens {
    private static final int MATCH = ViewGroup.LayoutParams.MATCH_PARENT, WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;
    private final MainActivity a;
    private final Ui ui;
    private final ZoneId zone = ZoneId.systemDefault();

    private String trendMetric = "steps";
    private int trendDays = 30;
    private int nightOffset = 0;
    private PulseMeter pulse;
    private TextView pulseStatus;
    private Charts.Ring pulseRing;

    Screens(MainActivity a) { this.a = a; this.ui = a.ui; }

    private Store s() { return a.store(); }
    private LocalDate day0() { return LocalDate.now(zone); }

    private LinearLayout page() {
        LinearLayout p = ui.vcol();
        p.setPadding(ui.dp(16), ui.dp(8), ui.dp(16), ui.dp(28));
        return p;
    }

    private LinearLayout.LayoutParams full() { return ui.lp(MATCH, WRAP); }

    // =================================================================== TODAY

    View today() {
        LinearLayout p = page();
        LocalDate t = day0();
        p.addView(ui.caption(t.format(DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.getDefault()))));
        p.addView(ui.space(10));

        HealthSync hs = new HealthSync(a, s());
        if (hs.grantedCount() == 0) p.addView(connectPanel());

        p.addView(readinessPanel(t));

        // Tiles in two columns
        double steps = Query.value(s(), Store.DAY, "steps", t);
        double kcal = Query.value(s(), Store.DAY, "active_kcal", t);
        JSONObject night = Query.nights(s()).get(Fmt.key(t));
        double asleep = night == null ? Double.NaN : night.optDouble("asleep", Double.NaN);
        double rhr = Query.value(s(), Store.DAY, "rhr", t);
        if (Double.isNaN(rhr)) rhr = Query.value(s(), Store.DAY, "rhr", t.minusDays(1));
        double hrv = Query.value(s(), Store.DAY, "hrv", t);
        double spo2 = Query.value(s(), Store.DAY, "spo2", t);
        if (Double.isNaN(spo2)) spo2 = Query.value(s(), Store.DAY, "spo2", t.minusDays(1));
        double water = waterOn(t);
        double phone = Query.value(s(), Store.PHONE, "steps", t);

        LinearLayout row1 = ui.hrow();
        row1.addView(goalTile("Steps", Fmt.count(steps), "of " + Fmt.count(a.app.goalSteps()), steps / a.app.goalSteps(), ui.primary), tileLp(true));
        row1.addView(goalTile("Active energy", Fmt.count(kcal), "kcal of " + a.app.goalActiveKcal(), kcal / a.app.goalActiveKcal(), ui.energy), tileLp(false));
        p.addView(row1, full());
        p.addView(ui.space(10));
        LinearLayout row2 = ui.hrow();
        row2.addView(goalTile("Sleep", Fmt.duration(asleep), "of " + Fmt.duration(a.app.goalSleepMin()), asleep / a.app.goalSleepMin(), ui.sleep), tileLp(true));
        row2.addView(waterTile(water), tileLp(false));
        p.addView(row2, full());
        p.addView(ui.space(10));
        LinearLayout row3 = ui.hrow();
        row3.addView(statTile("Resting heart rate", Fmt.num(rhr, 0), "bpm", ui.heart), tileLp(true));
        row3.addView(statTile("Heart rate variability", Fmt.num(hrv, 0), "ms", ui.heart), tileLp(false));
        p.addView(row3, full());
        p.addView(ui.space(10));
        LinearLayout row4 = ui.hrow();
        row4.addView(statTile("Blood oxygen", Fmt.num(spo2, 0), "%", ui.water), tileLp(true));
        if (PhoneSteps.enabled(a)) row4.addView(statTile("Phone steps", Fmt.count(phone), "today", ui.primary), tileLp(false));
        else row4.addView(statTile("Distance", Fmt.km(Query.value(s(), Store.DAY, "dist_m", t)), "", ui.primary), tileLp(false));
        p.addView(row4, full());
        p.addView(ui.space(12));

        p.addView(heartTodayPanel(t));

        // This week
        LinearLayout wk = ui.panel();
        wk.addView(ui.heading("Steps this week"));
        double[] w = Query.series(s(), Store.DAY, "steps", t, 7);
        wk.addView(ui.caption("Average " + Fmt.count(Stats.mean(w)) + " a day, goal met on " + countAtLeast(w, a.app.goalSteps()) + " of 7 days"));
        wk.addView(ui.space(10));
        wk.addView(new Charts.Bars(a, ui, w, dayLabels(t, 7), a.app.goalSteps(), ui.primary), ui.lp(MATCH, ui.dp(130)));
        p.addView(wk);
        return p;
    }

    private View connectPanel() {
        LinearLayout c = ui.panel();
        c.setBackground(ui.round(Ui.alpha(ui.primary, ui.dark ? 0.16f : 0.08f), ui.dp(22), 0, 0));
        c.addView(ui.heading("Connect your Galaxy Watch"));
        c.addView(ui.space(6));
        c.addView(ui.body("Your watch sends data to Samsung Health, which shares it with Health Connect on this phone. Haven reads it from there, so nothing passes through the internet."));
        c.addView(ui.space(10));
        c.addView(ui.caption("1. In Samsung Health, open Settings, then Health Connect, and allow it to share your data.\n2. Allow Haven to read it below."));
        c.addView(ui.space(14));
        c.addView(ui.button("Allow Haven to read health data", true, new View.OnClickListener() {
            @Override public void onClick(View v) { a.requestHealthPermissions(); }
        }), full());
        c.addView(ui.space(8));
        c.addView(ui.button("Open Samsung Health", false, new View.OnClickListener() {
            @Override public void onClick(View v) { a.openSamsungHealth(); }
        }), full());
        return c;
    }

    private View readinessPanel(LocalDate t) {
        Scores.Result r = Query.readiness(s(), t, a.app.goalSleepMin());
        LinearLayout panel = ui.panel();
        LinearLayout top = ui.hrow();
        FrameLayout ringBox = new FrameLayout(a);
        int color = r.score < 0 ? ui.muted : r.score >= 70 ? ui.primary : r.score >= 45 ? ui.energy : ui.heart;
        ringBox.addView(new Charts.Ring(a, ui, r.score < 0 ? 0 : r.score / 100f, color, 9), new FrameLayout.LayoutParams(MATCH, MATCH));
        TextView num = ui.text(r.score < 0 ? "–" : String.valueOf(r.score), 52, ui.ink, Ui.CONDENSED_LIGHT);
        num.setGravity(Gravity.CENTER);
        num.setIncludeFontPadding(false);
        ringBox.addView(num, new FrameLayout.LayoutParams(MATCH, MATCH, Gravity.CENTER));
        ringBox.setContentDescription(r.score < 0 ? "Readiness not available yet" : "Readiness " + r.score + " out of 100");
        top.addView(ringBox, ui.lp(ui.dp(132), ui.dp(132)));
        LinearLayout txt = ui.vcol();
        txt.setPadding(ui.dp(18), 0, 0, 0);
        txt.addView(ui.caption("Readiness"));
        txt.addView(ui.text(r.summary, 19, ui.ink, Ui.SANS_MEDIUM));
        top.addView(txt, ui.weight(1));
        panel.addView(top);
        if (!r.parts.isEmpty()) {
            panel.addView(ui.space(14));
            for (Scores.Part part : r.parts) panel.addView(partRow(part, color));
        }
        if (r.score < 0) {
            panel.addView(ui.space(8));
            panel.addView(ui.caption("Readiness compares tonight's heart-rate variability, resting heart rate and sleep with your own last two weeks. It appears after about three nights with your watch on."));
        }
        return panel;
    }

    private View partRow(Scores.Part p, int color) {
        LinearLayout r = ui.vcol();
        r.setPadding(0, ui.dp(5), 0, ui.dp(5));
        LinearLayout line = ui.hrow();
        line.addView(ui.text(p.name, 14, ui.ink, Ui.SANS), ui.weight(1));
        line.addView(ui.text(String.valueOf(p.score), 14, ui.ink, Ui.SANS_MEDIUM));
        r.addView(line);
        r.addView(new Charts.Stack(a, ui, new double[]{p.score, 100 - p.score}, new int[]{color, Ui.alpha(color, 0.15f)}), ui.lp(MATCH, ui.dp(5)));
        TextView d = ui.caption(p.detail);
        d.setTextSize(12);
        r.addView(d);
        return r;
    }

    private LinearLayout.LayoutParams tileLp(boolean left) {
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(0, MATCH, 1);
        if (left) l.rightMargin = ui.dp(5); else l.leftMargin = ui.dp(5);
        return l;
    }

    private View goalTile(String label, String value, String sub, double progress, int color) {
        LinearLayout t = ui.tile(color);
        LinearLayout top = ui.hrow();
        LinearLayout txt = ui.vcol();
        txt.addView(ui.caption(label));
        TextView v = ui.text(value, 26, ui.ink, Ui.CONDENSED);
        v.setIncludeFontPadding(false);
        txt.addView(v);
        txt.addView(ui.caption(sub));
        top.addView(txt, ui.weight(1));
        top.addView(new Charts.Ring(a, ui, (float) (Double.isNaN(progress) ? 0 : progress), color, 4.5f), ui.lp(ui.dp(34), ui.dp(34)));
        t.addView(top);
        t.setContentDescription(label + " " + value + " " + sub);
        return t;
    }

    private View statTile(String label, String value, String unit, int color) {
        LinearLayout t = ui.tile(color);
        t.addView(ui.caption(label));
        t.addView(ui.figure(value, unit, ui.ink, 26));
        t.setContentDescription(label + " " + value + " " + unit);
        return t;
    }

    private View waterTile(final double water) {
        LinearLayout t = ui.tile(ui.water);
        LinearLayout top = ui.hrow();
        LinearLayout txt = ui.vcol();
        txt.addView(ui.caption("Water"));
        TextView v = ui.text(Double.isNaN(water) ? "0" : Fmt.count(water), 26, ui.ink, Ui.CONDENSED);
        v.setIncludeFontPadding(false);
        txt.addView(v);
        txt.addView(ui.caption("ml of " + Fmt.count(a.app.goalWaterMl())));
        top.addView(txt, ui.weight(1));
        TextView plus = ui.text("+250", 14, ui.water, Ui.SANS_MEDIUM);
        plus.setGravity(Gravity.CENTER);
        plus.setMinWidth(ui.dp(48)); plus.setMinHeight(ui.dp(48));
        plus.setBackground(ui.round(Ui.alpha(ui.water, 0.15f), ui.dp(24), 0, 0));
        plus.setContentDescription("Add 250 millilitres of water");
        plus.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View x) { addLog("water", 250, Double.NaN, null); } });
        top.addView(plus);
        t.addView(top);
        return t;
    }

    private View heartTodayPanel(LocalDate t) {
        LinearLayout hp = ui.panel();
        hp.addView(ui.heading("Heart rate today"));
        JSONObject day = s().get(Store.DAY, Fmt.key(t));
        JSONArray curve = day == null ? null : day.optJSONArray("hr_curve");
        double[] v = new double[96];
        Arrays.fill(v, Double.NaN);
        if (curve != null) for (int i = 0; i < Math.min(96, curve.length()); i++) { double x = curve.optDouble(i, -1); if (x > 0) v[i] = x; }
        double mn = Query.value(s(), Store.DAY, "hr_min", t), av = Query.value(s(), Store.DAY, "hr_avg", t), mx = Query.value(s(), Store.DAY, "hr_max", t);
        hp.addView(ui.caption("Low " + Fmt.num(mn, 0) + ", average " + Fmt.num(av, 0) + ", high " + Fmt.num(mx, 0) + " bpm"));
        hp.addView(ui.space(8));
        String[] labels = new String[96];
        labels[0] = "00:00"; labels[24] = "06:00"; labels[48] = "12:00"; labels[72] = "18:00";
        hp.addView(new Charts.Line(a, ui, v, labels, ui.heart, true), ui.lp(MATCH, ui.dp(140)));
        return hp;
    }

    private double waterOn(LocalDate d) {
        double hc = Query.value(s(), Store.DAY, "water_ml", d);
        double logged = Query.logSum(s(), "water", d);
        if (Double.isNaN(hc)) return logged;
        if (Double.isNaN(logged)) return hc;
        return hc + logged;
    }

    // =================================================================== TRENDS

    private static final String[][] METRICS = {
            {"steps", "Steps", "bars"}, {"active_kcal", "Active energy", "bars"}, {"sleep", "Sleep", "bars"},
            {"rhr", "Resting heart rate", "line"}, {"hrv", "HRV", "line"}, {"hr_avg", "Average heart rate", "line"},
            {"spo2", "Blood oxygen", "line"}, {"weight", "Weight", "line"}, {"water", "Water", "bars"},
            {"bp", "Blood pressure", "line"}, {"glucose", "Glucose", "line"}, {"dist_m", "Distance", "bars"},
            {"floors", "Floors", "bars"}, {"phone_steps", "Phone steps", "bars"}, {"resp", "Breathing rate", "line"},
            {"vo2", "VO2 max", "line"},
    };

    View trends() {
        LinearLayout p = page();
        p.addView(ui.title("Trends"));
        p.addView(ui.space(12));
        p.addView(chipRow(METRICS, trendMetric));
        p.addView(ui.space(8));
        LinearLayout ranges = ui.hrow();
        for (final int d : new int[]{7, 30, 90}) {
            TextView c = ui.chip(d + " days", d == trendDays, new View.OnClickListener() {
                @Override public void onClick(View v) { trendDays = d; a.refresh(); }
            });
            LinearLayout.LayoutParams l = ui.lp(WRAP, WRAP); l.rightMargin = ui.dp(8);
            ranges.addView(c, l);
        }
        p.addView(ranges);
        p.addView(ui.space(12));

        String[] meta = metric(trendMetric);
        LocalDate t = day0();
        double[] v = trendSeries(trendMetric, t, trendDays);
        int color = colorFor(trendMetric);
        double goal = goalFor(trendMetric);

        LinearLayout panel = ui.panel();
        panel.addView(ui.heading(meta[1]));
        String unit = unitFor(trendMetric);
        panel.addView(ui.figure(fmtMetric(trendMetric, Stats.mean(v)), unit + " average", ui.ink, 34));
        panel.addView(ui.space(10));
        String[] labels = trendDays == 7 ? dayLabels(t, 7) : sparseLabels(t, trendDays);
        if ("bars".equals(meta[2])) panel.addView(new Charts.Bars(a, ui, v, labels, goal, color), ui.lp(MATCH, ui.dp(180)));
        else panel.addView(new Charts.Line(a, ui, v, labels, color, false), ui.lp(MATCH, ui.dp(180)));
        if ("bp".equals(trendMetric)) {
            panel.addView(ui.space(6));
            panel.addView(ui.caption("Diastolic"));
            panel.addView(new Charts.Line(a, ui, bpSeries(t, trendDays, false), labels, Ui.alpha(color, 0.6f), false), ui.lp(MATCH, ui.dp(120)));
        }
        panel.addView(ui.hairline());
        LinearLayout stats = ui.hrow();
        stats.addView(miniStat("Lowest", fmtMetric(trendMetric, Stats.min(v))), ui.weight(1));
        stats.addView(miniStat("Highest", fmtMetric(trendMetric, Stats.max(v))), ui.weight(1));
        stats.addView(miniStat("Days with data", String.valueOf(Stats.count(v))), ui.weight(1));
        panel.addView(stats);
        double slope = Stats.slope(v);
        if (!Double.isNaN(slope) && Stats.count(v) >= 5) {
            double perWeek = slope * 7;
            String dir = Math.abs(perWeek) < Math.abs(Stats.mean(v)) * 0.01 ? "Holding steady" : (perWeek > 0 ? "Rising" : "Falling");
            panel.addView(ui.space(10));
            panel.addView(ui.caption(dir + ": about " + fmtMetric(trendMetric, Math.abs(perWeek)) + " " + unit + " per week over this period"));
        }
        if (!Double.isNaN(goal)) {
            panel.addView(ui.caption("Goal met on " + countAtLeast(v, goal) + " days, current streak " + Stats.streak(v, goal)));
        }
        p.addView(panel);
        return p;
    }

    private View chipRow(String[][] items, String selected) {
        android.widget.HorizontalScrollView hs = new android.widget.HorizontalScrollView(a);
        hs.setHorizontalScrollBarEnabled(false);
        LinearLayout row = ui.hrow();
        for (final String[] m : items) {
            TextView c = ui.chip(m[1], m[0].equals(selected), new View.OnClickListener() {
                @Override public void onClick(View v) { trendMetric = m[0]; a.refresh(); }
            });
            LinearLayout.LayoutParams l = ui.lp(WRAP, WRAP); l.rightMargin = ui.dp(8);
            row.addView(c, l);
        }
        hs.addView(row);
        return hs;
    }

    private String[] metric(String id) {
        for (String[] m : METRICS) if (m[0].equals(id)) return m;
        return METRICS[0];
    }

    private double[] trendSeries(String id, LocalDate t, int days) {
        switch (id) {
            case "sleep": {
                double[] v = Query.sleepSeries(s(), "asleep", t, days);
                for (int i = 0; i < v.length; i++) v[i] = v[i] / 60.0;
                return v;
            }
            case "weight": return mergeLog(Query.series(s(), Store.DAY, "weight_kg", t, days), "weight", t, days);
            case "glucose": return mergeLog(Query.series(s(), Store.DAY, "glucose", t, days), "glucose", t, days);
            case "bp": return bpSeries(t, days, true);
            case "water": {
                double[] v = new double[days];
                for (int i = 0; i < days; i++) v[i] = waterOn(t.minusDays(days - 1 - i));
                return v;
            }
            case "phone_steps": return Query.series(s(), Store.PHONE, "steps", t, days);
            case "dist_m": {
                double[] v = Query.series(s(), Store.DAY, "dist_m", t, days);
                for (int i = 0; i < v.length; i++) v[i] = v[i] / 1000.0;
                return v;
            }
            default: return Query.series(s(), Store.DAY, id, t, days);
        }
    }

    /** Manual log entries override missing watch values for the same day. */
    private double[] mergeLog(double[] base, String type, LocalDate t, int days) {
        TreeMap<String, JSONObject> latest = new TreeMap<>();
        for (JSONObject o : s().list(Store.LOG)) {
            if (!type.equals(o.optString("type"))) continue;
            String d = o.optString("day");
            JSONObject cur = latest.get(d);
            if (cur == null || o.optLong("ts") > cur.optLong("ts")) latest.put(d, o);
        }
        for (int i = 0; i < days; i++) {
            JSONObject o = latest.get(Fmt.key(t.minusDays(days - 1 - i)));
            if (o != null) base[i] = o.optDouble("value", base[i]);
        }
        return base;
    }

    private double[] bpSeries(LocalDate t, int days, boolean systolic) {
        double[] v = Query.series(s(), Store.DAY, systolic ? "sys" : "dia", t, days);
        TreeMap<String, JSONObject> latest = new TreeMap<>();
        for (JSONObject o : s().list(Store.LOG)) {
            if (!"bp".equals(o.optString("type"))) continue;
            JSONObject cur = latest.get(o.optString("day"));
            if (cur == null || o.optLong("ts") > cur.optLong("ts")) latest.put(o.optString("day"), o);
        }
        for (int i = 0; i < days; i++) {
            JSONObject o = latest.get(Fmt.key(t.minusDays(days - 1 - i)));
            if (o != null) v[i] = o.optDouble(systolic ? "value" : "value2", v[i]);
        }
        return v;
    }

    private int colorFor(String id) {
        switch (id) {
            case "active_kcal": case "floors": return ui.energy;
            case "sleep": return ui.sleep;
            case "rhr": case "hrv": case "hr_avg": case "bp": return ui.heart;
            case "spo2": case "water": case "resp": return ui.water;
            default: return ui.primary;
        }
    }

    private double goalFor(String id) {
        switch (id) {
            case "steps": return a.app.goalSteps();
            case "active_kcal": return a.app.goalActiveKcal();
            case "sleep": return a.app.goalSleepMin() / 60.0;
            case "water": return a.app.goalWaterMl();
            default: return Double.NaN;
        }
    }

    private String unitFor(String id) {
        switch (id) {
            case "steps": case "phone_steps": return "steps";
            case "active_kcal": return "kcal";
            case "sleep": return "hours";
            case "rhr": case "hr_avg": return "bpm";
            case "hrv": return "ms";
            case "spo2": return "%";
            case "weight": return "kg";
            case "water": return "ml";
            case "bp": return "mmHg";
            case "glucose": return "mmol/L";
            case "dist_m": return "km";
            case "floors": return "floors";
            case "resp": return "breaths/min";
            case "vo2": return "ml/kg/min";
            default: return "";
        }
    }

    private String fmtMetric(String id, double v) {
        switch (id) {
            case "sleep": case "weight": case "glucose": case "dist_m": case "resp": case "vo2": return Fmt.num(v, 1);
            case "steps": case "phone_steps": case "active_kcal": case "water": return Fmt.count(v);
            default: return Fmt.num(v, 0);
        }
    }

    private View miniStat(String label, String value) {
        LinearLayout c = ui.vcol();
        c.addView(ui.caption(label));
        c.addView(ui.text(value, 18, ui.ink, Ui.CONDENSED));
        return c;
    }

    // =================================================================== SLEEP

    View sleep() {
        LinearLayout p = page();
        p.addView(ui.title("Sleep"));
        p.addView(ui.space(12));
        TreeMap<String, JSONObject> nights = Query.nights(s());
        LocalDate t = day0();
        if (nights.isEmpty()) {
            LinearLayout e = ui.panel();
            e.addView(ui.heading("No sleep recorded yet"));
            e.addView(ui.space(6));
            e.addView(ui.body("Wear your Galaxy Watch to bed. Samsung Health tracks your sleep stages and shares them with Health Connect, and Haven picks them up the next time you open it."));
            p.addView(e);
            return p;
        }
        List<String> keys = new java.util.ArrayList<>(nights.descendingKeySet());
        if (nightOffset >= keys.size()) nightOffset = keys.size() - 1;
        if (nightOffset < 0) nightOffset = 0;
        String key = keys.get(nightOffset);
        JSONObject n = nights.get(key);
        Scores.Result sc = Query.sleepScore(n, a.app.goalSleepMin());

        LinearLayout nav = ui.hrow();
        TextView prev = ui.chip("Earlier", false, new View.OnClickListener() { @Override public void onClick(View v) { nightOffset++; a.refresh(); } });
        prev.setEnabled(nightOffset < keys.size() - 1);
        prev.setAlpha(prev.isEnabled() ? 1f : 0.4f);
        TextView next = ui.chip("Later", false, new View.OnClickListener() { @Override public void onClick(View v) { nightOffset--; a.refresh(); } });
        next.setEnabled(nightOffset > 0);
        next.setAlpha(next.isEnabled() ? 1f : 0.4f);
        TextView label = ui.text("Night ending " + Fmt.dayLabel(Fmt.parseKey(key), t).toLowerCase(Locale.getDefault()), 15, ui.ink, Ui.SANS_MEDIUM);
        label.setGravity(Gravity.CENTER);
        nav.addView(prev);
        nav.addView(label, ui.weight(1));
        nav.addView(next);
        p.addView(nav);
        p.addView(ui.space(12));

        LinearLayout panel = ui.panel();
        LinearLayout top = ui.hrow();
        FrameLayout ring = new FrameLayout(a);
        ring.addView(new Charts.Ring(a, ui, sc.score < 0 ? 0 : sc.score / 100f, ui.sleep, 7), new FrameLayout.LayoutParams(MATCH, MATCH));
        TextView num = ui.text(sc.score < 0 ? "–" : String.valueOf(sc.score), 36, ui.ink, Ui.CONDENSED_LIGHT);
        num.setGravity(Gravity.CENTER);
        ring.addView(num, new FrameLayout.LayoutParams(MATCH, MATCH, Gravity.CENTER));
        ring.setContentDescription("Sleep score " + sc.score);
        top.addView(ring, ui.lp(ui.dp(96), ui.dp(96)));
        LinearLayout info = ui.vcol();
        info.setPadding(ui.dp(16), 0, 0, 0);
        info.addView(ui.caption("Sleep score"));
        info.addView(ui.text(sc.summary, 17, ui.ink, Ui.SANS_MEDIUM));
        long st = n.optLong("start"), en = n.optLong("end");
        info.addView(ui.caption(Fmt.duration(n.optDouble("asleep", Double.NaN)) + " asleep, "
                + Fmt.hhmm(Instant.ofEpochMilli(st).atZone(zone).toLocalTime()) + " to " + Fmt.hhmm(Instant.ofEpochMilli(en).atZone(zone).toLocalTime())));
        top.addView(info, ui.weight(1));
        panel.addView(top);
        panel.addView(ui.space(16));
        panel.addView(new Charts.Hypnogram(a, ui, st, en, Query.stages(n)), ui.lp(MATCH, ui.dp(132)));

        if (n.has("deep")) {
            panel.addView(ui.space(14));
            double[] parts = {n.optDouble("deep"), n.optDouble("light"), n.optDouble("rem"), n.optDouble("awake", 0)};
            int[] cols = {ui.sleep, Ui.alpha(ui.sleep, 0.4f), Ui.alpha(ui.sleep, 0.65f), ui.energy};
            panel.addView(new Charts.Stack(a, ui, parts, cols), ui.lp(MATCH, ui.dp(10)));
            panel.addView(ui.space(10));
            String[] names = {"Deep", "Light", "REM", "Awake"};
            LinearLayout leg = ui.hrow();
            for (int i = 0; i < 4; i++) {
                LinearLayout c = ui.vcol();
                View dot = new View(a);
                dot.setBackground(ui.round(cols[i], ui.dp(4), 0, 0));
                c.addView(dot, ui.lp(ui.dp(16), ui.dp(6)));
                c.addView(ui.caption(names[i]));
                c.addView(ui.text(Fmt.duration(parts[i]), 15, ui.ink, Ui.SANS_MEDIUM));
                leg.addView(c, ui.weight(1));
            }
            panel.addView(leg);
        }
        if (!sc.parts.isEmpty()) {
            panel.addView(ui.hairline());
            for (Scores.Part part : sc.parts) panel.addView(partRow(part, ui.sleep));
        }
        p.addView(panel);

        LinearLayout hist = ui.panel();
        hist.addView(ui.heading("Last 14 nights"));
        double[] h = Query.sleepSeries(s(), "asleep", t, 14);
        for (int i = 0; i < h.length; i++) h[i] /= 60.0;
        hist.addView(ui.caption("Average " + Fmt.duration(Stats.mean(h) * 60) + " asleep, goal met on " + countAtLeast(h, a.app.goalSleepMin() / 60.0) + " nights"));
        hist.addView(ui.space(8));
        hist.addView(new Charts.Bars(a, ui, h, sparseLabels(t, 14), a.app.goalSleepMin() / 60.0, ui.sleep), ui.lp(MATCH, ui.dp(140)));
        p.addView(hist);
        return p;
    }

    // =================================================================== ACTIVITY

    View activity() {
        LinearLayout p = page();
        p.addView(ui.title("Activity"));
        p.addView(ui.space(12));
        LocalDate t = day0();
        LinearLayout wk = ui.panel();
        wk.addView(ui.heading("Active energy this week"));
        double[] e = Query.series(s(), Store.DAY, "active_kcal", t, 7);
        double[] ex = Query.series(s(), Store.DAY, "exercise_min", t, 7);
        double exSum = 0; for (double d : ex) if (!Double.isNaN(d)) exSum += d;
        wk.addView(ui.caption(Fmt.duration(exSum) + " of exercise this week"));
        wk.addView(ui.space(8));
        wk.addView(new Charts.Bars(a, ui, e, dayLabels(t, 7), a.app.goalActiveKcal(), ui.energy), ui.lp(MATCH, ui.dp(130)));
        p.addView(wk);

        List<JSONObject> ws = Query.workouts(s());
        LinearLayout list = ui.panel();
        list.addView(ui.heading("Workouts"));
        if (ws.isEmpty()) {
            list.addView(ui.space(6));
            list.addView(ui.body("Workouts you record on your Galaxy Watch appear here after Samsung Health shares them."));
        }
        int shown = 0;
        for (JSONObject w : ws) {
            if (shown++ >= 40) break;
            if (shown > 1) list.addView(ui.hairline());
            else list.addView(ui.space(8));
            long st = w.optLong("start"), en = w.optLong("end");
            LocalDate d = Instant.ofEpochMilli(st).atZone(zone).toLocalDate();
            String name = w.has("title") ? w.optString("title") : Fmt.exerciseName(w.optInt("type"));
            LinearLayout row = ui.hrow();
            LinearLayout left = ui.vcol();
            left.addView(ui.text(name, 16, ui.ink, Ui.SANS_MEDIUM));
            left.addView(ui.caption(Fmt.dayLabel(d, t) + ", " + Fmt.hhmm(Instant.ofEpochMilli(st).atZone(zone).toLocalTime())));
            row.addView(left, ui.weight(1));
            row.addView(ui.text(Fmt.duration((en - st) / 60000.0), 18, ui.ink, Ui.CONDENSED));
            list.addView(row);
            StringBuilder sb = new StringBuilder();
            if (w.has("hr_avg")) sb.append("Avg ").append(w.optLong("hr_avg")).append(" bpm");
            if (w.has("hr_max")) sb.append(sb.length() > 0 ? ", max " : "Max ").append(w.optLong("hr_max")).append(" bpm");
            if (w.has("kcal")) sb.append(sb.length() > 0 ? ", " : "").append(w.optLong("kcal")).append(" kcal");
            if (w.has("dist_m")) sb.append(sb.length() > 0 ? ", " : "").append(Fmt.km(w.optDouble("dist_m")));
            if (sb.length() > 0) list.addView(ui.caption(sb.toString()));
        }
        p.addView(list);
        return p;
    }

    // =================================================================== LOG

    View log() {
        LinearLayout p = page();
        p.addView(ui.title("Log"));
        p.addView(ui.caption("Entries you add here stay in Haven only."));
        p.addView(ui.space(12));

        LinearLayout quick = ui.panel();
        quick.addView(ui.heading("Water"));
        quick.addView(ui.caption(Fmt.count(Double.isNaN(waterOn(day0())) ? 0 : waterOn(day0())) + " ml today"));
        quick.addView(ui.space(8));
        LinearLayout wr = ui.hrow();
        for (final int ml : new int[]{150, 250, 500}) {
            LinearLayout.LayoutParams l = ui.lp(WRAP, WRAP); l.rightMargin = ui.dp(8);
            wr.addView(ui.chip("+" + ml + " ml", false, new View.OnClickListener() { @Override public void onClick(View v) { addLog("water", ml, Double.NaN, null); } }), l);
        }
        quick.addView(wr);
        p.addView(quick);

        LinearLayout meas = ui.panel();
        meas.addView(ui.heading("Add a measurement"));
        meas.addView(ui.space(8));
        meas.addView(ui.actionRow("Weight", latestText("weight", "kg"), new View.OnClickListener() { @Override public void onClick(View v) { askNumber("Weight", "kg", "weight", 20, 400, true); } }));
        meas.addView(ui.actionRow("Blood pressure", latestBp(), new View.OnClickListener() { @Override public void onClick(View v) { askBp(); } }));
        meas.addView(ui.actionRow("Blood glucose", latestText("glucose", "mmol/L"), new View.OnClickListener() { @Override public void onClick(View v) { askNumber("Blood glucose", "mmol/L", "glucose", 1, 35, true); } }));
        meas.addView(ui.actionRow("Note", "How you feel, symptoms, anything", new View.OnClickListener() { @Override public void onClick(View v) { askNote(); } }));
        meas.addView(ui.space(8));
        meas.addView(ui.caption("Mood"));
        LinearLayout mood = ui.hrow();
        String[] moods = {"Low", "Meh", "Okay", "Good", "Great"};
        for (int i = 0; i < moods.length; i++) {
            final int m = i + 1;
            LinearLayout.LayoutParams l = ui.lp(0, WRAP); l.weight = 1; l.rightMargin = ui.dp(4);
            mood.addView(ui.chip(moods[i], false, new View.OnClickListener() { @Override public void onClick(View v) { addLog("mood", m, Double.NaN, null); } }), l);
        }
        meas.addView(mood);
        p.addView(meas);

        p.addView(pulsePanel());

        LinearLayout recent = ui.panel();
        recent.addView(ui.heading("Recent entries"));
        List<JSONObject> logs = Query.logs(s(), 30);
        if (logs.isEmpty()) { recent.addView(ui.space(4)); recent.addView(ui.caption("Nothing logged yet.")); }
        for (final JSONObject o : logs) {
            LinearLayout row = ui.hrow();
            row.setPadding(0, ui.dp(8), 0, ui.dp(8));
            LinearLayout txt = ui.vcol();
            txt.addView(ui.body(describeLog(o)));
            txt.addView(ui.caption(Fmt.dayLabel(Fmt.parseKey(o.optString("day", Fmt.key(day0()))), day0()) + ", "
                    + Fmt.hhmm(Instant.ofEpochMilli(o.optLong("ts")).atZone(zone).toLocalTime())));
            row.addView(txt, ui.weight(1));
            TextView del = ui.text("Delete", 14, ui.bad, Ui.SANS_MEDIUM);
            del.setPadding(ui.dp(12), ui.dp(12), ui.dp(4), ui.dp(12));
            del.setContentDescription("Delete " + describeLog(o));
            del.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) {
                s().delete(Store.LOG, o.optString("id"));
                a.refresh();
            } });
            row.addView(del);
            recent.addView(row);
        }
        p.addView(recent);
        return p;
    }

    private String describeLog(JSONObject o) {
        String type = o.optString("type");
        double v = o.optDouble("value", Double.NaN);
        switch (type) {
            case "water": return "Water, " + Fmt.count(v) + " ml";
            case "weight": return "Weight, " + Fmt.num(v, 1) + " kg";
            case "glucose": return "Glucose, " + Fmt.num(v, 1) + " mmol/L";
            case "bp": return "Blood pressure, " + Fmt.num(v, 0) + "/" + Fmt.num(o.optDouble("value2", Double.NaN), 0) + " mmHg";
            case "mood": { String[] m = {"Low", "Meh", "Okay", "Good", "Great"}; int i = (int) v - 1; return "Mood, " + (i >= 0 && i < 5 ? m[i] : "?"); }
            case "pulse": return "Pulse check, " + Fmt.num(v, 0) + " bpm (" + o.optString("note", "phone") + ")";
            case "note": return o.optString("note");
            default: return type;
        }
    }

    private String latestText(String type, String unit) {
        JSONObject o = Query.latestLog(s(), type);
        return o == null ? "Not logged yet" : "Last " + Fmt.num(o.optDouble("value"), 1) + " " + unit;
    }

    private String latestBp() {
        JSONObject o = Query.latestLog(s(), "bp");
        return o == null ? "Not logged yet" : "Last " + Fmt.num(o.optDouble("value"), 0) + "/" + Fmt.num(o.optDouble("value2"), 0) + " mmHg";
    }

    void addLog(String type, double value, double value2, String note) {
        try {
            long ts = System.currentTimeMillis();
            String id = ts + "-" + UUID.randomUUID().toString().substring(0, 8);
            JSONObject o = new JSONObject();
            o.put("id", id); o.put("type", type); o.put("ts", ts); o.put("day", Fmt.key(day0()));
            if (!Double.isNaN(value)) o.put("value", value);
            if (!Double.isNaN(value2)) o.put("value2", value2);
            if (note != null) o.put("note", note);
            s().put(Store.LOG, id, ts, o);
            a.refresh();
        } catch (Exception e) {
            a.toast("Couldn't save: " + (s().isOpen() ? e.getMessage() : "Haven is locked"));
        }
    }

    private void askNumber(String title, String unit, final String type, final double min, final double max, boolean decimal) {
        final EditText in = ui.number(unit, decimal);
        LinearLayout box = dialogBox(in);
        a.show(a.dialog().setTitle(title).setView(box)
                .setPositiveButton("Save", new DialogInterface.OnClickListener() { @Override public void onClick(DialogInterface d, int w) {
                    double v = parse(in.getText().toString());
                    if (Double.isNaN(v) || v < min || v > max) { a.toast("Enter a value between " + Fmt.num(min, 0) + " and " + Fmt.num(max, 0)); return; }
                    addLog(type, v, Double.NaN, null);
                } })
                .setNegativeButton("Cancel", null));
    }

    private void askBp() {
        final EditText sys = ui.number("Systolic (top)", false);
        final EditText dia = ui.number("Diastolic (bottom)", false);
        LinearLayout box = dialogBox(sys);
        box.addView(ui.space(8));
        box.addView(dia, full());
        a.show(a.dialog().setTitle("Blood pressure").setView(box)
                .setPositiveButton("Save", new DialogInterface.OnClickListener() { @Override public void onClick(DialogInterface d, int w) {
                    double s1 = parse(sys.getText().toString()), d1 = parse(dia.getText().toString());
                    if (Double.isNaN(s1) || Double.isNaN(d1) || s1 < 60 || s1 > 260 || d1 < 30 || d1 > 160 || d1 >= s1) {
                        a.toast("Check the numbers: systolic 60–260, diastolic 30–160 and lower than systolic"); return;
                    }
                    addLog("bp", s1, d1, null);
                } })
                .setNegativeButton("Cancel", null));
    }

    private void askNote() {
        final EditText in = ui.field("Write a note");
        in.setMinLines(3);
        in.setGravity(Gravity.TOP);
        in.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE | android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        LinearLayout box = dialogBox(in);
        a.show(a.dialog().setTitle("Note").setView(box)
                .setPositiveButton("Save", new DialogInterface.OnClickListener() { @Override public void onClick(DialogInterface d, int w) {
                    String t = in.getText().toString().trim();
                    if (t.isEmpty()) return;
                    if (t.length() > 2000) t = t.substring(0, 2000);
                    addLog("note", Double.NaN, Double.NaN, t);
                } })
                .setNegativeButton("Cancel", null));
    }

    private LinearLayout dialogBox(View first) {
        LinearLayout box = ui.vcol();
        box.setPadding(ui.dp(22), ui.dp(8), ui.dp(22), 0);
        box.addView(first, full());
        return box;
    }

    private static double parse(String s) {
        try { return Double.parseDouble(s.trim().replace(',', '.')); } catch (Exception e) { return Double.NaN; }
    }

    // ------------------------------------------------------------------ pulse check

    private View pulsePanel() {
        LinearLayout panel = ui.panel();
        panel.addView(ui.heading("Check your pulse with this phone"));
        panel.addView(ui.space(4));
        boolean sensor = PulseMeter.hasHeartSensor(a);
        boolean cam = PulseMeter.hasCameraFlash(a);
        panel.addView(ui.caption(sensor
                ? "This phone has a heart-rate sensor. Rest a fingertip on it for 20 seconds."
                : "Cover the rear camera and flash with your fingertip and keep still for 20 seconds. The camera image is analysed in memory and never saved. This is a spot check, not a medical device."));
        panel.addView(ui.space(12));
        LinearLayout row = ui.hrow();
        FrameLayout ringBox = new FrameLayout(a);
        pulseRing = new Charts.Ring(a, ui, 0, ui.heart, 5);
        ringBox.addView(pulseRing, new FrameLayout.LayoutParams(MATCH, MATCH));
        row.addView(ringBox, ui.lp(ui.dp(56), ui.dp(56)));
        pulseStatus = ui.body("Ready");
        pulseStatus.setPadding(ui.dp(14), 0, 0, 0);
        row.addView(pulseStatus, ui.weight(1));
        panel.addView(row);
        panel.addView(ui.space(12));
        if (sensor) {
            panel.addView(ui.button("Measure with heart-rate sensor", true, new View.OnClickListener() { @Override public void onClick(View v) {
                if (a.has(Manifest.permission.BODY_SENSORS)) startPulse(true); else a.requestRuntime(Manifest.permission.BODY_SENSORS, MainActivity.REQ_BODY);
            } }), full());
            panel.addView(ui.space(8));
        }
        if (cam) {
            panel.addView(ui.button("Measure with camera", !sensor, new View.OnClickListener() { @Override public void onClick(View v) {
                if (a.has(Manifest.permission.CAMERA)) startPulse(false); else a.requestRuntime(Manifest.permission.CAMERA, MainActivity.REQ_CAMERA);
            } }), full());
        }
        if (!sensor && !cam) panel.addView(ui.caption("This phone has neither a heart-rate sensor nor a rear camera flash."));
        return panel;
    }

    void startPulse(boolean useSensor) {
        if (pulse != null) pulse.stop();
        if (a.store().isOpen() && pulseStatus == null) { a.selectTab(4); }
        pulse = new PulseMeter(a);
        final String method = useSensor ? "phone sensor" : "camera";
        PulseMeter.Listener l = new PulseMeter.Listener() {
            @Override public void onProgress(int left, boolean finger, double signal) {
                if (pulseStatus == null) return;
                pulseStatus.setText(finger ? "Measuring… " + left + " s" : "Place your fingertip over the " + (method.equals("camera") ? "camera and flash" : "sensor"));
                updatePulseRing((PulseMeter.SECONDS - left) / (float) PulseMeter.SECONDS);
            }
            @Override public void onResult(int bpm, String message) {
                pulse = null;
                addLog("pulse", bpm, Double.NaN, method);
                a.toast(message + " saved to your log");
            }
            @Override public void onError(String message) {
                pulse = null;
                if (pulseStatus != null) pulseStatus.setText(message);
                updatePulseRing(0);
            }
        };
        if (pulseStatus != null) pulseStatus.setText("Starting…");
        if (useSensor) pulse.startSensor(l); else pulse.startCamera(l);
    }

    private void updatePulseRing(float progress) {
        if (pulseRing == null) return;
        ViewGroup parent = (ViewGroup) pulseRing.getParent();
        if (parent == null) return;
        parent.removeView(pulseRing);
        pulseRing = new Charts.Ring(a, ui, progress, ui.heart, 5);
        parent.addView(pulseRing, new FrameLayout.LayoutParams(MATCH, MATCH));
    }

    void stopPulse() { if (pulse != null) { pulse.stop(); pulse = null; } }

    // =================================================================== SETTINGS

    View settings() {
        stopPulse();
        pulseStatus = null;
        LinearLayout p = page();
        p.addView(ui.title("Settings"));
        p.addView(ui.space(12));

        // Watch connection
        HealthSync hs = new HealthSync(a, s());
        int granted = hs.grantedCount();
        LinearLayout conn = ui.panel();
        conn.addView(ui.heading("Galaxy Watch connection"));
        conn.addView(ui.caption("Galaxy Watch → Samsung Health → Health Connect → Haven, all on this phone"));
        conn.addView(ui.space(6));
        conn.addView(ui.body(granted + " of " + HealthSync.PERMISSIONS.length + " data types allowed"));
        conn.addView(ui.actionRow("Allow health data access", "Choose which data Haven may read", click(new Runnable() { public void run() { a.requestHealthPermissions(); } })));
        conn.addView(ui.actionRow("Manage in Health Connect", "Review or revoke access at any time", click(new Runnable() { public void run() { a.openHealthConnectSettings(); } })));
        conn.addView(ui.actionRow("Open Samsung Health", "Settings → Health Connect lets Samsung Health share your watch data", click(new Runnable() { public void run() { a.openSamsungHealth(); } })));
        conn.addView(ui.actionRow(a.isSyncing() ? "Syncing…" : "Sync now", "Reads new data since the last sync", click(new Runnable() { public void run() { a.sync(0, true); } })));
        conn.addView(ui.actionRow("Re-import last 90 days", "Health Connect only shares older data if you allowed history access", click(new Runnable() { public void run() { a.sync(90, true); } })));
        p.addView(conn);

        // Phone sensors
        LinearLayout ps = ui.panel();
        ps.addView(ui.heading("Phone sensors"));
        boolean stepSensor = PhoneSteps.hasSensor(a);
        boolean on = PhoneSteps.enabled(a) && PhoneSteps.permitted(a);
        if (!stepSensor) ps.addView(ui.actionRow("Phone step counting", "This phone has no step counter", null));
        else ps.addView(ui.actionRow("Phone step counting: " + (on ? "on" : "off"),
                on ? "Counts steps while you carry your phone, even with Haven closed. Tap to turn off."
                   : "Uses the phone's built-in pedometer. Tap to turn on.",
                click(new Runnable() { public void run() {
                    if (PhoneSteps.enabled(a) && PhoneSteps.permitted(a)) { PhoneSteps.setEnabled(a, false); a.refresh(); }
                    else if (a.has(Manifest.permission.ACTIVITY_RECOGNITION)) {
                        PhoneSteps.setEnabled(a, true);
                        a.app.io().execute(new Runnable() { public void run() { PhoneSteps.sample(a); } });
                        a.refresh();
                    } else a.requestRuntime(Manifest.permission.ACTIVITY_RECOGNITION, MainActivity.REQ_ACTIVITY);
                } })));
        ps.addView(ui.actionRow("Heart-rate sensor", PulseMeter.hasHeartSensor(a) ? "Available. Measure from the Log tab." : "Not fitted on this phone", null));
        ps.addView(ui.actionRow("Camera pulse check", PulseMeter.hasCameraFlash(a) ? "Available. Measure from the Log tab." : "Needs a rear camera with flash", null));
        p.addView(ps);

        // Goals
        LinearLayout goals = ui.panel();
        goals.addView(ui.heading("Goals"));
        goals.addView(ui.actionRow("Daily steps", Fmt.count(a.app.goalSteps()), goalEditor("Daily steps", "goal_steps", 1000, 50000, 1)));
        goals.addView(ui.actionRow("Active energy", a.app.goalActiveKcal() + " kcal", goalEditor("Active energy (kcal)", "goal_kcal", 50, 3000, 1)));
        goals.addView(ui.actionRow("Sleep", Fmt.duration(a.app.goalSleepMin()), goalEditor("Sleep goal (hours)", "goal_sleep", 4, 12, 60)));
        goals.addView(ui.actionRow("Water", Fmt.count(a.app.goalWaterMl()) + " ml", goalEditor("Water (ml)", "goal_water", 500, 6000, 1)));
        p.addView(goals);

        // Privacy & security status
        LinearLayout sec = ui.panel();
        sec.addView(ui.heading("Privacy and security"));
        sec.addView(ui.space(4));
        sec.addView(check("Internet access", hasInternetPermission() ? "Present (unexpected)" : "None. Android blocks every connection from Haven."));
        sec.addView(check("Encryption", "Every record AES-256-GCM, key held in " + (a.app.vault().isStrongBox() ? "the StrongBox security chip" : "the phone's secure hardware (TEE)")));
        sec.addView(check("App lock", "Fingerprint, face or PIN. Locks 60 seconds after you leave."));
        final boolean block = a.app.blockScreenshots();
        sec.addView(ui.actionRow("Block screenshots: " + (block ? "on" : "off"),
                block ? "Screenshots, screen recording and the recent-apps preview of Haven are blocked. Tap to allow."
                      : "Screenshots of Haven are allowed. Tap to block them and hide Haven in recent apps.",
                click(new Runnable() { public void run() {
                    a.app.setBlockScreenshots(!block);
                    a.app.applyScreenshotPolicy(a.getWindow());
                    a.toast(!block ? "Screenshots blocked" : "Screenshots allowed");
                    a.refresh();
                } })));
        sec.addView(check("Cloud backup", "Off. Only you can make backups, encrypted with your passphrase."));
        sec.addView(check("Health Connect", "Read only. Haven never changes your Samsung Health data."));
        sec.addView(ui.space(4));
        sec.addView(ui.actionRow("Privacy policy", "What Haven reads and why", click(new Runnable() { public void run() { a.startActivity(new Intent(a, PrivacyActivity.class)); } })));
        p.addView(sec);

        // Your data
        LinearLayout data = ui.panel();
        data.addView(ui.heading("Your data"));
        data.addView(ui.caption(s().count() + " encrypted records on this phone"));
        data.addView(ui.space(4));
        data.addView(ui.actionRow("Create encrypted backup", "Protected with a passphrase you choose. Save it anywhere.", click(new Runnable() { public void run() { askBackupPassphrase(); } })));
        data.addView(ui.actionRow("Restore from backup", "Merges a Haven backup into this phone", click(new Runnable() { public void run() { a.pickOpenBackup(); } })));
        data.addView(ui.actionRow("Export daily summary as CSV", "Not encrypted. For spreadsheets or your doctor.", click(new Runnable() { public void run() { confirmCsv(); } })));
        TextView del = ui.text("Delete all Haven data", 15, ui.bad, Ui.SANS_MEDIUM);
        del.setPadding(ui.dp(2), ui.dp(14), ui.dp(2), ui.dp(14));
        del.setOnClickListener(click(new Runnable() { public void run() { confirmWipe(); } }));
        data.addView(del);
        p.addView(data);

        p.addView(ui.caption("Haven " + version() + ". Your data never leaves this phone unless you export it."));
        return p;
    }

    private View check(String label, String detail) {
        LinearLayout r = ui.vcol();
        r.setPadding(0, ui.dp(6), 0, ui.dp(6));
        r.addView(ui.text(label, 15, ui.ink, Ui.SANS_MEDIUM));
        r.addView(ui.caption(detail));
        return r;
    }

    private View.OnClickListener click(final Runnable r) {
        return new View.OnClickListener() { @Override public void onClick(View v) { r.run(); } };
    }

    private View.OnClickListener goalEditor(final String title, final String key, final int min, final int max, final int scale) {
        return click(new Runnable() { public void run() {
            final EditText in = ui.number(title, scale > 1);
            in.setText(String.valueOf(a.app.settings().getInt(key, 0) / (double) scale).replaceAll("\\.0$", ""));
            a.show(a.dialog().setTitle(title).setView(dialogBox(in))
                    .setPositiveButton("Save", new DialogInterface.OnClickListener() { @Override public void onClick(DialogInterface d, int w) {
                        double v = parse(in.getText().toString());
                        if (Double.isNaN(v) || v < min || v > max) { a.toast("Choose between " + min + " and " + max); return; }
                        a.app.settings().edit().putInt(key, (int) Math.round(v * scale)).apply();
                        a.refresh();
                    } })
                    .setNegativeButton("Cancel", null));
        } });
    }

    private boolean hasInternetPermission() {
        try {
            PackageInfo pi = a.getPackageManager().getPackageInfo(a.getPackageName(), PackageManager.GET_PERMISSIONS);
            if (pi.requestedPermissions == null) return false;
            for (String perm : pi.requestedPermissions) if (Manifest.permission.INTERNET.equals(perm)) return true;
        } catch (PackageManager.NameNotFoundException ignored) { /* self */ }
        return false;
    }

    private String version() {
        try { return a.getPackageManager().getPackageInfo(a.getPackageName(), 0).versionName; } catch (Exception e) { return ""; }
    }

    // ------------------------------------------------------------------ backup / restore / csv

    private void askBackupPassphrase() {
        final EditText p1 = ui.password("Passphrase (10+ characters)");
        final EditText p2 = ui.password("Repeat passphrase");
        final TextView meter = ui.caption("Use a few unrelated words. If you forget it, the backup can't be opened.");
        LinearLayout box = dialogBox(p1);
        box.addView(ui.space(8)); box.addView(p2, full()); box.addView(ui.space(8)); box.addView(meter);
        p1.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a1, int b, int c) {}
            public void onTextChanged(CharSequence s, int a1, int b, int c) {}
            public void afterTextChanged(Editable e) {
                int st = BackupCrypto.strength(e);
                meter.setText(st == 0 ? "Too short" : st == 1 ? "Fair. Longer is stronger." : "Strong");
                meter.setTextColor(st == 0 ? ui.bad : st == 1 ? ui.warn : ui.good);
            }
        });
        a.show(a.dialog().setTitle("Create encrypted backup").setView(box)
                .setPositiveButton("Choose where to save", new DialogInterface.OnClickListener() { @Override public void onClick(DialogInterface d, int w) {
                    char[] x = chars(p1.getText()), y = chars(p2.getText());
                    p1.setText(""); p2.setText("");
                    if (x.length < BackupCrypto.MIN_PASSPHRASE) { a.toast("Passphrase must be at least 10 characters"); Arrays.fill(x, '\0'); Arrays.fill(y, '\0'); return; }
                    if (!Arrays.equals(x, y)) { a.toast("The passphrases don't match"); Arrays.fill(x, '\0'); Arrays.fill(y, '\0'); return; }
                    Arrays.fill(y, '\0');
                    a.pickSaveBackup(x);
                } })
                .setNegativeButton("Cancel", null));
    }

    private static char[] chars(Editable e) {
        char[] c = new char[e.length()];
        e.getChars(0, e.length(), c, 0);
        return c;
    }

    void writeBackup(final Uri uri, final char[] pass) {
        if (pass == null) return;
        a.toast("Encrypting backup…");
        final byte[] json;
        try {
            json = s().exportAll().toString().getBytes(StandardCharsets.UTF_8);
        } catch (Exception e) {
            Arrays.fill(pass, '\0');
            a.toast("Backup failed: " + e.getMessage());
            return;
        }
        a.app.io().execute(new Runnable() { public void run() {
            String msg;
            try {
                byte[] blob = BackupCrypto.encrypt(json, pass);
                OutputStream o = a.openOut(uri);
                try { o.write(blob); } finally { o.close(); }
                msg = "Encrypted backup saved";
            } catch (Exception e) {
                msg = "Backup failed: " + e.getMessage();
            } finally {
                Arrays.fill(pass, '\0');
                Arrays.fill(json, (byte) 0);
            }
            final String m = msg;
            a.main.post(new Runnable() { public void run() { a.toast(m); } });
        } });
    }

    void askRestorePassphrase(final Uri uri) {
        final EditText p1 = ui.password("Backup passphrase");
        a.show(a.dialog().setTitle("Restore backup").setView(dialogBox(p1))
                .setPositiveButton("Restore", new DialogInterface.OnClickListener() { @Override public void onClick(DialogInterface d, int w) {
                    final char[] pass = chars(p1.getText());
                    p1.setText("");
                    a.toast("Decrypting backup…");
                    a.app.io().execute(new Runnable() { public void run() {
                        String msg;
                        try {
                            InputStream in = a.openIn(uri);
                            byte[] blob;
                            try { blob = readAll(in, 200 * 1024 * 1024); } finally { in.close(); }
                            byte[] json = BackupCrypto.decrypt(blob, pass);
                            int n = s().importAll(new JSONObject(new String(json, StandardCharsets.UTF_8)));
                            Arrays.fill(json, (byte) 0);
                            msg = "Restored " + n + " records";
                        } catch (BackupCrypto.BadPassphraseException e) {
                            msg = e.getMessage();
                        } catch (Exception e) {
                            msg = "Restore failed: " + e.getMessage();
                        } finally {
                            Arrays.fill(pass, '\0');
                        }
                        final String m = msg;
                        a.main.post(new Runnable() { public void run() { a.toast(m); a.refresh(); } });
                    } });
                } })
                .setNegativeButton("Cancel", null));
    }

    private static byte[] readAll(InputStream in, int limit) throws java.io.IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[65536];
        int r, total = 0;
        while ((r = in.read(buf)) != -1) {
            total += r;
            if (total > limit) throw new java.io.IOException("File is too large to be a Haven backup");
            out.write(buf, 0, r);
        }
        return out.toByteArray();
    }

    private void confirmCsv() {
        a.show(a.dialog().setTitle("Export unencrypted CSV?")
                .setMessage("The CSV file is plain text. Anyone or any app that can open it will see your daily health figures. Use an encrypted backup if you only want a safe copy.")
                .setPositiveButton("Export CSV", new DialogInterface.OnClickListener() { @Override public void onClick(DialogInterface d, int w) { a.pickSaveCsv(); } })
                .setNegativeButton("Cancel", null));
    }

    void writeCsv(final Uri uri) {
        final String csv = buildCsv();
        a.app.io().execute(new Runnable() { public void run() {
            String msg;
            try {
                OutputStream o = a.openOut(uri);
                try { o.write(csv.getBytes(StandardCharsets.UTF_8)); } finally { o.close(); }
                msg = "CSV exported";
            } catch (Exception e) {
                msg = "Export failed: " + e.getMessage();
            }
            final String m = msg;
            a.main.post(new Runnable() { public void run() { a.toast(m); } });
        } });
    }

    private String buildCsv() {
        String[] fields = {"steps", "dist_m", "active_kcal", "total_kcal", "floors", "exercise_min", "hr_avg", "hr_min", "hr_max",
                "rhr", "hrv", "spo2", "resp", "vo2", "weight_kg", "bodyfat", "sys", "dia", "glucose", "water_ml"};
        TreeSet<String> days = new TreeSet<>(s().all(Store.DAY).keySet());
        days.addAll(s().all(Store.PHONE).keySet());
        TreeMap<String, JSONObject> nights = Query.nights(s());
        days.addAll(nights.keySet());
        StringBuilder sb = new StringBuilder("date");
        for (String f : fields) sb.append(',').append(f);
        sb.append(",phone_steps,sleep_asleep_min,sleep_deep_min,sleep_rem_min,water_logged_ml\n");
        for (String d : days) {
            JSONObject o = s().get(Store.DAY, d);
            sb.append(Fmt.csv(d));
            for (String f : fields) {
                sb.append(',');
                if (o != null && o.has(f)) sb.append(Fmt.csv(o.optString(f)));
            }
            JSONObject ph = s().get(Store.PHONE, d);
            sb.append(',').append(ph == null ? "" : String.valueOf(ph.optLong("steps")));
            JSONObject n = nights.get(d);
            sb.append(',').append(n == null ? "" : n.optString("asleep"));
            sb.append(',').append(n == null || !n.has("deep") ? "" : n.optString("deep"));
            sb.append(',').append(n == null || !n.has("rem") ? "" : n.optString("rem"));
            double wl = Query.logSum(s(), "water", Fmt.parseKey(d));
            sb.append(',').append(Double.isNaN(wl) ? "" : String.valueOf(Math.round(wl)));
            sb.append('\n');
        }
        return sb.toString();
    }

    private void confirmWipe() {
        final EditText in = ui.field("Type DELETE to confirm");
        LinearLayout box = dialogBox(in);
        a.show(a.dialog().setTitle("Delete all Haven data?")
                .setMessage("This erases every record, your goals and the encryption key from this phone. It can't be undone. Your Samsung Health data is not affected.")
                .setView(box)
                .setPositiveButton("Delete everything", new DialogInterface.OnClickListener() { @Override public void onClick(DialogInterface d, int w) {
                    if ("DELETE".equals(in.getText().toString().trim())) a.wipeEverything();
                    else a.toast("Nothing was deleted");
                } })
                .setNegativeButton("Cancel", null));
    }

    // =================================================================== shared helpers

    private String[] dayLabels(LocalDate end, int n) {
        String[] l = new String[n];
        for (int i = 0; i < n; i++) l[i] = Fmt.shortDay(end.minusDays(n - 1 - i));
        return l;
    }

    private String[] sparseLabels(LocalDate end, int n) {
        String[] l = new String[n];
        int every = n <= 14 ? 3 : n <= 31 ? 7 : 30;
        DateTimeFormatter f = DateTimeFormatter.ofPattern("d MMM", Locale.getDefault());
        for (int i = n - 1; i >= 0; i -= every) l[i] = end.minusDays(n - 1 - i).format(f);
        return l;
    }

    private static int countAtLeast(double[] v, double goal) {
        int c = 0;
        for (double d : v) if (!Double.isNaN(d) && d >= goal) c++;
        return c;
    }
}
