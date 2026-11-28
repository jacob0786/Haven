package app.haven.health.data;

import org.json.JSONArray;
import org.json.JSONObject;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import app.haven.health.logic.Fmt;
import app.haven.health.logic.Scores;

/** Read helpers that turn stored records into chart-ready series. */
public final class Query {
    private Query() {}

    /** Values of {@code field} in {@code kind} for each day in [end-days+1, end]; NaN if missing. */
    public static double[] series(Store s, String kind, String field, LocalDate end, int days) {
        double[] out = new double[days];
        for (int i = 0; i < days; i++) {
            JSONObject o = s.get(kind, Fmt.key(end.minusDays(days - 1 - i)));
            out[i] = (o != null && o.has(field)) ? o.optDouble(field, Double.NaN) : Double.NaN;
        }
        return out;
    }

    public static double value(Store s, String kind, String field, LocalDate d) {
        JSONObject o = s.get(kind, Fmt.key(d));
        return (o != null && o.has(field)) ? o.optDouble(field, Double.NaN) : Double.NaN;
    }

    /** Sum of manual log values of a type on a day (e.g. water). */
    public static double logSum(Store s, String type, LocalDate d) {
        double sum = 0; boolean any = false;
        String k = Fmt.key(d);
        for (JSONObject o : s.list(Store.LOG)) {
            if (type.equals(o.optString("type")) && k.equals(o.optString("day"))) { sum += o.optDouble("value", 0); any = true; }
        }
        return any ? sum : Double.NaN;
    }

    /** Latest manual log value of a type on or before a day. */
    public static JSONObject latestLog(Store s, String type) {
        JSONObject best = null;
        for (JSONObject o : s.list(Store.LOG)) {
            if (!type.equals(o.optString("type"))) continue;
            if (best == null || o.optLong("ts") > best.optLong("ts")) best = o;
        }
        return best;
    }

    public static List<JSONObject> logs(Store s, int limit) {
        List<JSONObject> l = s.list(Store.LOG);
        Collections.sort(l, new Comparator<JSONObject>() {
            @Override public int compare(JSONObject a, JSONObject b) { return Long.compare(b.optLong("ts"), a.optLong("ts")); }
        });
        return l.size() > limit ? l.subList(0, limit) : l;
    }

    /** Main (longest) sleep session per night key. */
    public static TreeMap<String, JSONObject> nights(Store s) {
        TreeMap<String, JSONObject> out = new TreeMap<>();
        for (JSONObject o : s.list(Store.SLEEP)) {
            String n = o.optString("night");
            if (n.isEmpty()) continue;
            JSONObject cur = out.get(n);
            if (cur == null || o.optDouble("asleep", 0) > cur.optDouble("asleep", 0)) out.put(n, o);
        }
        return out;
    }

    public static double[] sleepSeries(Store s, String field, LocalDate end, int days) {
        TreeMap<String, JSONObject> n = nights(s);
        double[] out = new double[days];
        for (int i = 0; i < days; i++) {
            JSONObject o = n.get(Fmt.key(end.minusDays(days - 1 - i)));
            out[i] = (o != null && o.has(field)) ? o.optDouble(field, Double.NaN) : Double.NaN;
        }
        return out;
    }

    public static Scores.Result sleepScore(JSONObject night, double goalMin) {
        if (night == null) return Scores.sleep(Double.NaN, Double.NaN, Double.NaN, Double.NaN, goalMin);
        double deep = night.has("deep") ? night.optDouble("deep") : Double.NaN;
        double rem = night.has("rem") ? night.optDouble("rem") : Double.NaN;
        return Scores.sleep(night.optDouble("asleep", Double.NaN), night.optDouble("in_bed", Double.NaN), deep, rem, goalMin);
    }

    public static long[][] stages(JSONObject night) {
        JSONArray a = night.optJSONArray("stages");
        if (a == null) return new long[0][];
        List<long[]> l = new ArrayList<>();
        for (int i = 0; i < a.length(); i++) {
            JSONArray s = a.optJSONArray(i);
            if (s == null || s.length() < 3) continue;
            l.add(new long[]{s.optLong(0), s.optLong(1), s.optLong(2)});
        }
        return l.toArray(new long[0][]);
    }

    public static List<JSONObject> workouts(Store s) {
        List<JSONObject> l = new ArrayList<>();
        for (Map.Entry<String, JSONObject> e : s.all(Store.WORKOUT).descendingMap().entrySet()) l.add(e.getValue());
        return l;
    }

    /** Readiness for today, using the 14 previous days as the baseline. */
    public static Scores.Result readiness(Store s, LocalDate today, double sleepGoal) {
        double[] hrv = series(s, Store.DAY, "hrv", today.minusDays(1), 14);
        double[] rhr = series(s, Store.DAY, "rhr", today.minusDays(1), 14);
        double[] load = series(s, Store.DAY, "active_kcal", today.minusDays(2), 14);
        double hrvT = value(s, Store.DAY, "hrv", today);
        double rhrT = value(s, Store.DAY, "rhr", today);
        if (Double.isNaN(rhrT)) rhrT = value(s, Store.DAY, "rhr", today.minusDays(1)); // RHR is often written late
        JSONObject night = nights(s).get(Fmt.key(today));
        Scores.Result sl = sleepScore(night, sleepGoal);
        double loadY = value(s, Store.DAY, "active_kcal", today.minusDays(1));
        return Scores.readiness(hrvT, hrv, rhrT, rhr, sl.score >= 0 ? sl.score : Double.NaN, loadY, load);
    }
}
