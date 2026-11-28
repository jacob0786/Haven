package app.haven.health.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.View;

import app.haven.health.logic.Stats;

/** Hand-drawn chart views. NaN = no data and is never drawn as zero. */
public final class Charts {
    private Charts() {}

    // ------------------------------------------------------------------ progress ring

    public static final class Ring extends View {
        private final Ui ui;
        private float progress;
        private final int color;
        private final float strokeDp;
        private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG), arc = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();

        public Ring(Context c, Ui ui, float progress, int color, float strokeDp) {
            super(c);
            this.ui = ui; this.color = color; this.strokeDp = strokeDp;
            this.progress = Float.isNaN(progress) ? 0 : Math.max(0, progress);
            track.setStyle(Paint.Style.STROKE); arc.setStyle(Paint.Style.STROKE);
            arc.setStrokeCap(Paint.Cap.ROUND);
        }

        @Override protected void onDraw(Canvas cv) {
            float s = ui.dp(strokeDp);
            float size = Math.min(getWidth(), getHeight());
            float l = (getWidth() - size) / 2 + s / 2, t = (getHeight() - size) / 2 + s / 2;
            r.set(l, t, l + size - s, t + size - s);
            track.setStrokeWidth(s); arc.setStrokeWidth(s);
            track.setColor(Ui.alpha(color, ui.dark ? 0.18f : 0.13f));
            arc.setColor(color);
            cv.drawArc(r, 0, 360, false, track);
            float sweep = Math.min(progress, 1f) * 360f;
            if (sweep > 0) cv.drawArc(r, -90, sweep, false, arc);
            if (progress > 1f) { // goal exceeded: second lap in a lighter tone
                arc.setColor(Ui.alpha(color, 0.45f));
                cv.drawArc(r, -90, Math.min(progress - 1f, 1f) * 360f, false, arc);
            }
        }
    }

    // ------------------------------------------------------------------ bars

    public static final class Bars extends View {
        private final Ui ui;
        private final double[] v;
        private final String[] labels;
        private final double goal;
        private final int color;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG), tp = new Paint(Paint.ANTI_ALIAS_FLAG), gp = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();

        public Bars(Context c, Ui ui, double[] values, String[] labels, double goal, int color) {
            super(c);
            this.ui = ui; this.v = values; this.labels = labels; this.goal = goal; this.color = color;
            tp.setTextSize(ui.dp(10.5f)); tp.setColor(ui.muted); tp.setTextAlign(Paint.Align.CENTER); tp.setTypeface(Ui.SANS);
            gp.setStyle(Paint.Style.STROKE); gp.setStrokeWidth(ui.dp(1)); gp.setColor(ui.muted);
            gp.setPathEffect(new DashPathEffect(new float[]{ui.dp(4), ui.dp(4)}, 0));
            setContentDescription(describe(values, "bar chart"));
        }

        @Override protected void onDraw(Canvas cv) {
            int n = v.length;
            if (n == 0) return;
            float labelH = labels == null ? 0 : ui.dp(16);
            float h = getHeight() - labelH - ui.dp(4), w = getWidth();
            double max = Stats.max(v);
            if (!Double.isNaN(goal) && goal > 0) max = Double.isNaN(max) ? goal : Math.max(max, goal);
            if (Double.isNaN(max) || max <= 0) max = 1;
            max *= 1.08;
            float slot = w / n, bw = Math.max(ui.dp(2), slot * (n > 40 ? 0.7f : 0.58f));
            float rad = Math.min(bw / 2, ui.dp(5));
            for (int i = 0; i < n; i++) {
                float cx = slot * i + slot / 2;
                if (!Double.isNaN(v[i]) && v[i] > 0) {
                    float top = (float) (h - (v[i] / max) * h);
                    boolean met = !Double.isNaN(goal) && goal > 0 && v[i] >= goal;
                    p.setColor(met || Double.isNaN(goal) ? color : Ui.alpha(color, 0.5f));
                    rect.set(cx - bw / 2, top, cx + bw / 2, h);
                    cv.drawRoundRect(rect, rad, rad, p);
                    if (rect.height() > rad) cv.drawRect(cx - bw / 2, h - rad, cx + bw / 2, h, p);
                }
                if (labels != null && labels[i] != null) cv.drawText(labels[i], cx, getHeight() - ui.dp(3), tp);
            }
            if (!Double.isNaN(goal) && goal > 0) {
                float gy = (float) (h - goal / max * h);
                Path path = new Path();
                path.moveTo(0, gy); path.lineTo(w, gy);
                cv.drawPath(path, gp);
            }
        }
    }

    // ------------------------------------------------------------------ line

    public static final class Line extends View {
        private final Ui ui;
        private final double[] v;
        private final int color;
        private final String[] labels;
        private final boolean fill;
        private final Paint lp = new Paint(Paint.ANTI_ALIAS_FLAG), fp = new Paint(Paint.ANTI_ALIAS_FLAG),
                dp = new Paint(Paint.ANTI_ALIAS_FLAG), tp = new Paint(Paint.ANTI_ALIAS_FLAG);

        public Line(Context c, Ui ui, double[] values, String[] labels, int color, boolean fill) {
            super(c);
            this.ui = ui; this.v = values; this.labels = labels; this.color = color; this.fill = fill;
            lp.setStyle(Paint.Style.STROKE); lp.setStrokeWidth(ui.dp(2.25f)); lp.setColor(color);
            lp.setStrokeJoin(Paint.Join.ROUND); lp.setStrokeCap(Paint.Cap.ROUND);
            fp.setColor(Ui.alpha(color, ui.dark ? 0.18f : 0.12f));
            dp.setColor(color);
            tp.setTextSize(ui.dp(10.5f)); tp.setColor(ui.muted); tp.setTypeface(Ui.SANS);
            setContentDescription(describe(values, "line chart"));
        }

        @Override protected void onDraw(Canvas cv) {
            int n = v.length;
            if (Stats.count(v) == 0) {
                tp.setTextAlign(Paint.Align.CENTER);
                cv.drawText("No data yet", getWidth() / 2f, getHeight() / 2f, tp);
                return;
            }
            float labelH = labels == null ? 0 : ui.dp(16);
            float padT = ui.dp(14), h = getHeight() - labelH - padT - ui.dp(4), w = getWidth() - ui.dp(36);
            double lo = Stats.min(v), hi = Stats.max(v);
            double span = hi - lo;
            if (span < 1e-9) { lo -= 1; hi += 1; span = 2; }
            lo -= span * 0.1; hi += span * 0.1; span = hi - lo;
            float step = n > 1 ? w / (n - 1) : 0;
            Path line = new Path(), area = new Path();
            boolean started = false;
            float lastX = 0, firstX = 0;
            int pts = 0;
            for (int i = 0; i < n; i++) {
                if (Double.isNaN(v[i])) continue;
                float x = n > 1 ? i * step : w / 2, y = (float) (padT + h - (v[i] - lo) / span * h);
                if (!started) { line.moveTo(x, y); area.moveTo(x, padT + h); area.lineTo(x, y); firstX = x; started = true; }
                else { line.lineTo(x, y); area.lineTo(x, y); }
                lastX = x; pts++;
                if (n <= 31) cv.drawCircle(x, y, ui.dp(2.5f), dp);
            }
            if (fill && pts > 1) { area.lineTo(lastX, padT + h); area.lineTo(firstX, padT + h); area.close(); cv.drawPath(area, fp); }
            if (pts > 1) cv.drawPath(line, lp);
            else cv.drawCircle(lastX, padT + h / 2, ui.dp(4), dp);
            // Min/max labels on the right edge.
            tp.setTextAlign(Paint.Align.LEFT);
            cv.drawText(fmt(Stats.max(v)), w + ui.dp(6), padT + ui.dp(4), tp);
            cv.drawText(fmt(Stats.min(v)), w + ui.dp(6), padT + h, tp);
            if (labels != null) {
                tp.setTextAlign(Paint.Align.CENTER);
                for (int i = 0; i < n && i < labels.length; i++) {
                    if (labels[i] == null) continue;
                    cv.drawText(labels[i], n > 1 ? i * step : w / 2, getHeight() - ui.dp(3), tp);
                }
            }
        }

        private static String fmt(double d) {
            return Math.abs(d) >= 100 || d == Math.rint(d) ? String.valueOf(Math.round(d)) : String.format(java.util.Locale.getDefault(), "%.1f", d);
        }
    }

    // ------------------------------------------------------------------ hypnogram

    /** Sleep stages over time: awake on top, deep at the bottom. stages = [start, end, type]. */
    public static final class Hypnogram extends View {
        private final Ui ui;
        private final long start, end;
        private final long[][] stages;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG), tp = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();

        public Hypnogram(Context c, Ui ui, long start, long end, long[][] stages) {
            super(c);
            this.ui = ui; this.start = start; this.end = end; this.stages = stages;
            tp.setTextSize(ui.dp(10.5f)); tp.setColor(ui.muted); tp.setTypeface(Ui.SANS);
            setContentDescription("Sleep stages chart");
        }

        /** Row index (0 = top) for a Health Connect stage type. */
        static int row(int type) {
            switch (type) {
                case 1: case 3: case 7: return 0;  // awake, awake out of bed, awake in bed
                case 6: return 1;                  // REM
                case 4: case 2: return 2;          // light, sleeping (unstaged)
                case 5: return 3;                  // deep
                default: return 2;
            }
        }

        public int colorFor(int type) {
            switch (row(type)) {
                case 0: return ui.energy;
                case 1: return Ui.alpha(ui.sleep, 0.65f);
                case 2: return Ui.alpha(ui.sleep, 0.4f);
                default: return ui.sleep;
            }
        }

        @Override protected void onDraw(Canvas cv) {
            float labelW = ui.dp(44), w = getWidth() - labelW, h = getHeight() - ui.dp(18);
            float rowH = h / 4f;
            String[] names = {"Awake", "REM", "Light", "Deep"};
            tp.setTextAlign(Paint.Align.LEFT);
            for (int i = 0; i < 4; i++) cv.drawText(names[i], 0, rowH * i + rowH / 2 + ui.dp(4), tp);
            double span = Math.max(1, end - start);
            if (stages == null || stages.length == 0) {
                p.setColor(Ui.alpha(ui.sleep, 0.4f));
                rect.set(labelW, rowH * 2 + rowH * 0.2f, labelW + w, rowH * 3 - rowH * 0.2f);
                cv.drawRoundRect(rect, ui.dp(3), ui.dp(3), p);
            } else {
                for (long[] s : stages) {
                    int r = row((int) s[2]);
                    float x0 = labelW + (float) ((s[0] - start) / span * w);
                    float x1 = labelW + (float) ((s[1] - start) / span * w);
                    p.setColor(colorFor((int) s[2]));
                    rect.set(x0, rowH * r + rowH * 0.18f, Math.max(x0 + ui.dp(1.5f), x1), rowH * (r + 1) - rowH * 0.18f);
                    cv.drawRoundRect(rect, ui.dp(2), ui.dp(2), p);
                }
            }
            java.time.ZoneId z = java.time.ZoneId.systemDefault();
            String a = app.haven.health.logic.Fmt.hhmm(java.time.Instant.ofEpochMilli(start).atZone(z).toLocalTime());
            String b = app.haven.health.logic.Fmt.hhmm(java.time.Instant.ofEpochMilli(end).atZone(z).toLocalTime());
            cv.drawText(a, labelW, getHeight() - ui.dp(3), tp);
            tp.setTextAlign(Paint.Align.RIGHT);
            cv.drawText(b, getWidth(), getHeight() - ui.dp(3), tp);
        }
    }

    // ------------------------------------------------------------------ stacked composition bar

    public static final class Stack extends View {
        private final Ui ui;
        private final double[] parts;
        private final int[] colors;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();

        public Stack(Context c, Ui ui, double[] parts, int[] colors) {
            super(c);
            this.ui = ui; this.parts = parts; this.colors = colors;
        }

        @Override protected void onDraw(Canvas cv) {
            double total = 0;
            for (double d : parts) if (!Double.isNaN(d)) total += d;
            if (total <= 0) return;
            float x = 0, w = getWidth(), h = getHeight(), gap = ui.dp(2);
            for (int i = 0; i < parts.length; i++) {
                if (Double.isNaN(parts[i]) || parts[i] <= 0) continue;
                float pw = (float) (parts[i] / total * w);
                p.setColor(colors[i]);
                rect.set(x, 0, Math.max(x, x + pw - gap), h);
                cv.drawRoundRect(rect, h / 2, h / 2, p);
                x += pw;
            }
        }
    }

    static String describe(double[] v, String kind) {
        int n = Stats.count(v);
        if (n == 0) return kind + ", no data";
        return kind + ", " + n + " values, from " + Math.round(Stats.min(v)) + " to " + Math.round(Stats.max(v));
    }
}
