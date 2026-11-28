package app.haven.health.sensors;

import java.util.Arrays;

/** Small NaN-aware statistics helpers. NaN means "no data". */
public final class Stats {
    private Stats() {}

    public static int count(double[] v) {
        int n = 0;
        if (v != null) for (double d : v) if (!Double.isNaN(d)) n++;
        return n;
    }

    public static double mean(double[] v) {
        double s = 0; int n = 0;
        if (v != null) for (double d : v) if (!Double.isNaN(d)) { s += d; n++; }
        return n == 0 ? Double.NaN : s / n;
    }

    /** Sample standard deviation; NaN when fewer than 2 values. */
    public static double sd(double[] v) {
        double m = mean(v);
        if (Double.isNaN(m)) return Double.NaN;
        double s = 0; int n = 0;
        for (double d : v) if (!Double.isNaN(d)) { s += (d - m) * (d - m); n++; }
        return n < 2 ? Double.NaN : Math.sqrt(s / (n - 1));
    }

    public static double median(double[] v) {
        int n = count(v);
        if (n == 0) return Double.NaN;
        double[] c = new double[n];
        int i = 0;
        for (double d : v) if (!Double.isNaN(d)) c[i++] = d;
        Arrays.sort(c);
        return n % 2 == 1 ? c[n / 2] : (c[n / 2 - 1] + c[n / 2]) / 2.0;
    }

    public static double min(double[] v) {
        double m = Double.NaN;
        if (v != null) for (double d : v) if (!Double.isNaN(d) && (Double.isNaN(m) || d < m)) m = d;
        return m;
    }

    public static double max(double[] v) {
        double m = Double.NaN;
        if (v != null) for (double d : v) if (!Double.isNaN(d) && (Double.isNaN(m) || d > m)) m = d;
        return m;
    }

    public static double clamp(double x, double lo, double hi) {
        return x < lo ? lo : (x > hi ? hi : x);
    }

    /** Least-squares slope per index step; NaN when fewer than 2 points. */
    public static double slope(double[] v) {
        double sx = 0, sy = 0, sxx = 0, sxy = 0; int n = 0;
        for (int i = 0; i < v.length; i++) {
            if (Double.isNaN(v[i])) continue;
            sx += i; sy += v[i]; sxx += (double) i * i; sxy += i * v[i]; n++;
        }
        if (n < 2) return Double.NaN;
        double den = n * sxx - sx * sx;
        return den == 0 ? Double.NaN : (n * sxy - sx * sy) / den;
    }

    /** Count of consecutive values from the end that meet or exceed the goal. */
    public static int streak(double[] v, double goal) {
        int s = 0;
        for (int i = v.length - 1; i >= 0; i--) {
            if (!Double.isNaN(v[i]) && v[i] >= goal) s++;
            else break;
        }
        return s;
    }
}
