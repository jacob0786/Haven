package app.haven.health.logic;

import java.util.ArrayList;
import java.util.List;

/**
 * Transparent scoring. Every number shown in the app can be traced to these formulas,
 * and each component explains itself in plain words.
 */
public final class Scores {
    private Scores() {}

    public static final class Part {
        public final String name;
        public final int score;      // 0..100
        public final String detail;
        public final double weight;
        Part(String name, int score, String detail, double weight) {
            this.name = name; this.score = score; this.detail = detail; this.weight = weight;
        }
    }

    public static final class Result {
        /** 0..100, or -1 when there is not enough data yet. */
        public final int score;
        public final List<Part> parts;
        public final String summary;
        Result(int score, List<Part> parts, String summary) {
            this.score = score; this.parts = parts; this.summary = summary;
        }
    }

    // ---------------------------------------------------------------- Sleep score

    /**
     * @param asleepMin  minutes actually asleep (light + deep + REM, or "sleeping" when unstaged)
     * @param inBedMin   session length in minutes
     * @param deepMin    deep sleep minutes (NaN if the source has no stages)
     * @param remMin     REM minutes (NaN if unstaged)
     * @param goalMin    the user's sleep goal
     */
    public static Result sleep(double asleepMin, double inBedMin, double deepMin, double remMin, double goalMin) {
        List<Part> parts = new ArrayList<>();
        if (Double.isNaN(asleepMin) || asleepMin <= 0) return new Result(-1, parts, "No sleep recorded");
        double dur = Stats.clamp(asleepMin / goalMin, 0, 1) * 100;
        parts.add(new Part("Duration", (int) Math.round(dur), Fmt.duration(asleepMin) + " of " + Fmt.duration(goalMin) + " goal", 0.5));
        if (!Double.isNaN(inBedMin) && inBedMin > 0) {
            double eff = asleepMin / inBedMin;
            // 90% efficiency or better scores full marks; 70% or less scores zero.
            double es = Stats.clamp((eff - 0.70) / 0.20, 0, 1) * 100;
            parts.add(new Part("Efficiency", (int) Math.round(es), Math.round(eff * 100) + "% of time in bed asleep", 0.2));
        }
        if (!Double.isNaN(deepMin) && !Double.isNaN(remMin)) {
            double dp = deepMin / asleepMin, rp = remMin / asleepMin;
            double ds = Stats.clamp(dp / 0.13, 0, 1) * 100; // ~13%+ deep is typical for adults
            double rs = Stats.clamp(rp / 0.20, 0, 1) * 100; // ~20%+ REM is typical
            parts.add(new Part("Deep sleep", (int) Math.round(ds), Math.round(dp * 100) + "% deep (target 13%+)", 0.15));
            parts.add(new Part("REM sleep", (int) Math.round(rs), Math.round(rp * 100) + "% REM (target 20%+)", 0.15));
        }
        int s = weighted(parts);
        return new Result(s, parts, s >= 80 ? "Restful night" : s >= 60 ? "Fair night" : "Short or broken night");
    }

    // ---------------------------------------------------------------- Readiness

    public static final int MIN_BASELINE_DAYS = 3;

    /**
     * Readiness compares today with your own recent baseline (previous days, today excluded).
     * Missing components are skipped and the rest are re-weighted.
     */
    public static Result readiness(double hrvToday, double[] hrvBase,
                                   double rhrToday, double[] rhrBase,
                                   double sleepScore,
                                   double loadYesterday, double[] loadBase) {
        List<Part> parts = new ArrayList<>();

        if (!Double.isNaN(hrvToday) && Stats.count(hrvBase) >= MIN_BASELINE_DAYS) {
            double m = Stats.mean(hrvBase);
            double sd = Math.max(Stats.sd(hrvBase), m * 0.05);
            double z = (hrvToday - m) / (Double.isNaN(sd) || sd == 0 ? 1 : sd);
            int sc = (int) Math.round(Stats.clamp(70 + 15 * z, 0, 100));
            parts.add(new Part("HRV", sc, Math.round(hrvToday) + " ms vs your usual " + Math.round(m) + " ms", 0.35));
        }
        if (!Double.isNaN(rhrToday) && Stats.count(rhrBase) >= MIN_BASELINE_DAYS) {
            double m = Stats.mean(rhrBase);
            double sd = Math.max(Stats.sd(rhrBase), 1.5);
            double z = (rhrToday - m) / (Double.isNaN(sd) ? 1.5 : sd);
            int sc = (int) Math.round(Stats.clamp(70 - 15 * z, 0, 100));
            parts.add(new Part("Resting heart rate", sc, Math.round(rhrToday) + " bpm vs your usual " + Math.round(m) + " bpm", 0.25));
        }
        if (!Double.isNaN(sleepScore) && sleepScore >= 0) {
            parts.add(new Part("Sleep", (int) Math.round(sleepScore), "Last night's sleep score", 0.30));
        }
        if (!Double.isNaN(loadYesterday) && Stats.count(loadBase) >= MIN_BASELINE_DAYS) {
            double m = Stats.mean(loadBase);
            double ratio = m <= 0 ? 1 : loadYesterday / m;
            // Up to 1.3x your usual load is fine; more than that needs recovery.
            int sc = (int) Math.round(Stats.clamp(100 - Math.max(0, ratio - 1.3) * 100, 0, 100));
            parts.add(new Part("Training load", sc,
                    Math.round(loadYesterday) + " kcal active yesterday vs usual " + Math.round(m), 0.10));
        }
        if (parts.size() < 2) {
            return new Result(-1, parts, "Wear your watch for a few days and nights to build your baseline");
        }
        int s = weighted(parts);
        String summary = s >= 80 ? "Ready for a hard day" : s >= 60 ? "Good for steady effort" : s >= 40 ? "Take it easier today" : "Prioritise rest";
        return new Result(s, parts, summary);
    }

    static int weighted(List<Part> parts) {
        double w = 0, s = 0;
        for (Part p : parts) { w += p.weight; s += p.weight * p.score; }
        return w == 0 ? -1 : (int) Math.round(s / w);
    }
}
