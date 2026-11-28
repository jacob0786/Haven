package app.haven.health.sync;

import android.content.Context;
import android.content.SharedPreferences;
import android.health.connect.AggregateRecordsGroupedByPeriodResponse;
import android.health.connect.HealthPermissions;
import android.health.connect.datatypes.ActiveCaloriesBurnedRecord;
import android.health.connect.datatypes.AggregationType;
import android.health.connect.datatypes.BloodGlucoseRecord;
import android.health.connect.datatypes.BloodPressureRecord;
import android.health.connect.datatypes.BodyFatRecord;
import android.health.connect.datatypes.DistanceRecord;
import android.health.connect.datatypes.ExerciseSessionRecord;
import android.health.connect.datatypes.FloorsClimbedRecord;
import android.health.connect.datatypes.HeartRateRecord;
import android.health.connect.datatypes.HeartRateVariabilityRmssdRecord;
import android.health.connect.datatypes.HydrationRecord;
import android.health.connect.datatypes.InstantRecord;
import android.health.connect.datatypes.OxygenSaturationRecord;
import android.health.connect.datatypes.RespiratoryRateRecord;
import android.health.connect.datatypes.RestingHeartRateRecord;
import android.health.connect.datatypes.SleepSessionRecord;
import android.health.connect.datatypes.StepsRecord;
import android.health.connect.datatypes.TotalCaloriesBurnedRecord;
import android.health.connect.datatypes.Vo2MaxRecord;
import android.health.connect.datatypes.WeightRecord;
import android.health.connect.datatypes.units.Energy;
import android.health.connect.datatypes.units.Length;
import android.health.connect.datatypes.units.Volume;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import app.haven.health.data.Store;
import app.haven.health.logic.Fmt;

/**
 * Pulls Galaxy Watch data (written to Health Connect by Samsung Health) into Haven's encrypted
 * store. Read-only: Haven never writes to or deletes anything in Health Connect.
 * Run on a background thread.
 */
public final class HealthSync {

    /** Every Health Connect permission Haven asks for. */
    public static final String[] PERMISSIONS = {
            HealthPermissions.READ_STEPS, HealthPermissions.READ_DISTANCE,
            HealthPermissions.READ_ACTIVE_CALORIES_BURNED, HealthPermissions.READ_TOTAL_CALORIES_BURNED,
            HealthPermissions.READ_FLOORS_CLIMBED, HealthPermissions.READ_HEART_RATE,
            HealthPermissions.READ_RESTING_HEART_RATE, HealthPermissions.READ_HEART_RATE_VARIABILITY,
            HealthPermissions.READ_OXYGEN_SATURATION, HealthPermissions.READ_RESPIRATORY_RATE,
            HealthPermissions.READ_SLEEP, HealthPermissions.READ_EXERCISE, HealthPermissions.READ_VO2_MAX,
            HealthPermissions.READ_WEIGHT, HealthPermissions.READ_BODY_FAT,
            HealthPermissions.READ_BLOOD_PRESSURE, HealthPermissions.READ_BLOOD_GLUCOSE,
            HealthPermissions.READ_HYDRATION,
    };
    /** Optional (Android 15 Health Connect feature): read data older than 30 days. */
    public static final String HISTORY = "android.permission.health.READ_HEALTH_DATA_HISTORY";

    public static final String SAMSUNG_HEALTH = "com.sec.android.app.shealth";
    private static final String PREFS = "haven_sync";

    public static final class Result {
        public int days, nights, workouts, measurements;
        public final List<String> skipped = new ArrayList<>();
        public final List<String> errors = new ArrayList<>();
        public final TreeMap<String, Integer> sources = new TreeMap<>();
        public String summary() {
            StringBuilder sb = new StringBuilder();
            sb.append(days).append(days == 1 ? " day, " : " days, ")
              .append(nights).append(nights == 1 ? " night, " : " nights, ")
              .append(workouts).append(workouts == 1 ? " workout" : " workouts");
            return sb.toString();
        }
    }

    public interface Progress { void step(String what); }

    private final Context ctx;
    private final Store store;
    private final ZoneId zone = ZoneId.systemDefault();

    public HealthSync(Context ctx, Store store) {
        this.ctx = ctx.getApplicationContext();
        this.store = store;
    }

    public int grantedCount() {
        Hc hc = new Hc(ctx);
        int n = 0;
        for (String p : PERMISSIONS) if (hc.granted(p)) n++;
        hc.shutdown();
        return n;
    }

    public long lastSync() { return prefs().getLong("last", 0); }

    /** @param fullDays when > 0, re-imports this many days; otherwise syncs since the last run. */
    public Result run(int fullDays, Progress progress) {
        Result res = new Result();
        Hc hc = new Hc(ctx);
        try {
            if (!hc.available()) {
                res.errors.add("Health Connect isn't available on this phone");
                return res;
            }
            LocalDate today = LocalDate.now(zone);
            LocalDate from;
            long last = lastSync();
            if (fullDays > 0) from = today.minusDays(fullDays - 1);
            else if (last == 0) from = today.minusDays(29);
            else {
                LocalDate lastDay = Instant.ofEpochMilli(last).atZone(zone).toLocalDate();
                from = lastDay.minusDays(2);
                if (from.isBefore(today.minusDays(89))) from = today.minusDays(89);
            }
            LocalDate toEx = today.plusDays(1);
            Instant start = from.minusDays(1).atStartOfDay(zone).toInstant(); // catch overnight sleep
            Instant end = Instant.now();

            // Working copy of the day records in range, merged into existing values.
            Map<String, JSONObject> days = new TreeMap<>();
            for (LocalDate d = from; d.isBefore(toEx); d = d.plusDays(1)) {
                JSONObject cur = store.get(Store.DAY, Fmt.key(d));
                days.put(Fmt.key(d), cur == null ? new JSONObject() : copy(cur));
            }

            progress.step("Reading activity");
            daily(hc, res, days, from, toEx, HealthPermissions.READ_STEPS, StepsRecord.STEPS_COUNT_TOTAL, "steps", Conv.LONG);
            daily(hc, res, days, from, toEx, HealthPermissions.READ_DISTANCE, DistanceRecord.DISTANCE_TOTAL, "dist_m", Conv.METERS);
            daily(hc, res, days, from, toEx, HealthPermissions.READ_ACTIVE_CALORIES_BURNED, ActiveCaloriesBurnedRecord.ACTIVE_CALORIES_TOTAL, "active_kcal", Conv.KCAL);
            daily(hc, res, days, from, toEx, HealthPermissions.READ_TOTAL_CALORIES_BURNED, TotalCaloriesBurnedRecord.ENERGY_TOTAL, "total_kcal", Conv.KCAL);
            daily(hc, res, days, from, toEx, HealthPermissions.READ_FLOORS_CLIMBED, FloorsClimbedRecord.FLOORS_CLIMBED_TOTAL, "floors", Conv.DOUBLE);
            daily(hc, res, days, from, toEx, HealthPermissions.READ_EXERCISE, ExerciseSessionRecord.EXERCISE_DURATION_TOTAL, "exercise_min", Conv.MILLIS_TO_MIN);
            daily(hc, res, days, from, toEx, HealthPermissions.READ_HYDRATION, HydrationRecord.VOLUME_TOTAL, "water_ml", Conv.ML);

            progress.step("Reading heart rate");
            daily(hc, res, days, from, toEx, HealthPermissions.READ_HEART_RATE, HeartRateRecord.BPM_AVG, "hr_avg", Conv.LONG);
            daily(hc, res, days, from, toEx, HealthPermissions.READ_HEART_RATE, HeartRateRecord.BPM_MIN, "hr_min", Conv.LONG);
            daily(hc, res, days, from, toEx, HealthPermissions.READ_HEART_RATE, HeartRateRecord.BPM_MAX, "hr_max", Conv.LONG);
            daily(hc, res, days, from, toEx, HealthPermissions.READ_RESTING_HEART_RATE, RestingHeartRateRecord.BPM_AVG, "rhr", Conv.LONG);
            heartCurve(hc, res, days, today);

            progress.step("Reading vitals");
            instants(hc, res, days, start, end, HealthPermissions.READ_HEART_RATE_VARIABILITY, HeartRateVariabilityRmssdRecord.class, "hrv", Agg.MEAN);
            instants(hc, res, days, start, end, HealthPermissions.READ_OXYGEN_SATURATION, OxygenSaturationRecord.class, "spo2", Agg.MEAN);
            instants(hc, res, days, start, end, HealthPermissions.READ_RESPIRATORY_RATE, RespiratoryRateRecord.class, "resp", Agg.MEAN);
            instants(hc, res, days, start, end, HealthPermissions.READ_VO2_MAX, Vo2MaxRecord.class, "vo2", Agg.LAST);
            instants(hc, res, days, start, end, HealthPermissions.READ_WEIGHT, WeightRecord.class, "weight_kg", Agg.LAST);
            instants(hc, res, days, start, end, HealthPermissions.READ_BODY_FAT, BodyFatRecord.class, "bodyfat", Agg.LAST);
            instants(hc, res, days, start, end, HealthPermissions.READ_BLOOD_PRESSURE, BloodPressureRecord.class, "bp", Agg.LAST);
            instants(hc, res, days, start, end, HealthPermissions.READ_BLOOD_GLUCOSE, BloodGlucoseRecord.class, "glucose", Agg.MEAN);

            progress.step("Saving activity");
            Map<String, Long> ts = new HashMap<>();
            Map<String, JSONObject> nonEmpty = new HashMap<>();
            for (Map.Entry<String, JSONObject> e : days.entrySet()) {
                if (e.getValue().length() == 0) continue;
                nonEmpty.put(e.getKey(), e.getValue());
                ts.put(e.getKey(), Fmt.parseKey(e.getKey()).atStartOfDay(zone).toInstant().toEpochMilli());
            }
            store.putAll(Store.DAY, nonEmpty, ts);
            res.days = nonEmpty.size();

            progress.step("Reading sleep");
            sleep(hc, res, start, end);

            progress.step("Reading workouts");
            workouts(hc, res, start, end);

            prefs().edit().putLong("last", System.currentTimeMillis()).apply();
        } catch (Exception e) {
            res.errors.add(friendly(e));
        } finally {
            hc.shutdown();
        }
        return res;
    }

    // ------------------------------------------------------------------ daily aggregates

    private enum Conv { LONG, DOUBLE, KCAL, METERS, ML, MILLIS_TO_MIN }

    private <T> void daily(Hc hc, Result res, Map<String, JSONObject> days, LocalDate from, LocalDate toEx,
                           String perm, AggregationType<T> type, String field, Conv conv) {
        if (!hc.granted(perm)) { skip(res, perm); return; }
        try {
            List<AggregateRecordsGroupedByPeriodResponse<T>> rows = hc.daily(type, from, toEx);
            // Clear the field across the window first so deleted data disappears too.
            for (JSONObject d : days.values()) d.remove(field);
            for (AggregateRecordsGroupedByPeriodResponse<T> r : rows) {
                T v = r.get(type);
                if (v == null) continue;
                String key = Fmt.key(r.getStartTime().toLocalDate());
                JSONObject d = days.get(key);
                if (d == null) continue;
                double x = convert(v, conv);
                if (Double.isNaN(x) || (x == 0 && conv != Conv.LONG)) continue;
                if (conv == Conv.LONG && x == 0 && !"steps".equals(field)) continue;
                d.put(field, round(x, conv == Conv.DOUBLE || conv == Conv.METERS ? 1 : 0));
            }
        } catch (Exception e) {
            res.errors.add(field + ": " + friendly(e));
        }
    }

    private static double convert(Object v, Conv c) {
        switch (c) {
            case LONG: return ((Number) v).doubleValue();
            case DOUBLE: return ((Number) v).doubleValue();
            // Platform Energy is in small calories: 1 kcal = 1000 cal.
            case KCAL: return ((Energy) v).getInCalories() / 1000.0;
            case METERS: return ((Length) v).getInMeters();
            case ML: return ((Volume) v).getInLiters() * 1000.0;
            case MILLIS_TO_MIN: return ((Number) v).doubleValue() / 60000.0;
            default: return Double.NaN;
        }
    }

    // ------------------------------------------------------------------ heart curve for today

    /** Today's heart rate in 15-minute averages (96 slots, -1 = no data). */
    private void heartCurve(Hc hc, Result res, Map<String, JSONObject> days, LocalDate today) {
        if (!hc.granted(HealthPermissions.READ_HEART_RATE)) return;
        try {
            for (int back = 0; back < 2; back++) {
                LocalDate d = today.minusDays(back);
                JSONObject day = days.get(Fmt.key(d));
                if (day == null) continue;
                Instant s = d.atStartOfDay(zone).toInstant();
                Instant e = d.plusDays(1).atStartOfDay(zone).toInstant();
                List<HeartRateRecord> recs = hc.read(HeartRateRecord.class, s, e);
                double[] sum = new double[96];
                int[] n = new int[96];
                for (HeartRateRecord r : recs) {
                    source(res, r);
                    for (HeartRateRecord.HeartRateSample smp : r.getSamples()) {
                        long sec = Duration.between(s, smp.getTime()).getSeconds();
                        int slot = (int) (sec / 900);
                        if (slot < 0 || slot >= 96) continue;
                        sum[slot] += smp.getBeatsPerMinute();
                        n[slot]++;
                    }
                }
                JSONArray curve = new JSONArray();
                boolean any = false;
                for (int i = 0; i < 96; i++) {
                    if (n[i] > 0) { curve.put(Math.round(sum[i] / n[i])); any = true; }
                    else curve.put(-1);
                }
                if (any) day.put("hr_curve", curve); else day.remove("hr_curve");
            }
        } catch (Exception e) {
            res.errors.add("heart curve: " + friendly(e));
        }
    }

    // ------------------------------------------------------------------ instant records

    private enum Agg { MEAN, LAST }

    private <T extends InstantRecord> void instants(Hc hc, Result res, Map<String, JSONObject> days, Instant start, Instant end,
                                                    String perm, Class<T> type, String field, Agg agg) {
        if (!hc.granted(perm)) { skip(res, perm); return; }
        try {
            List<T> recs = hc.read(type, start, end);
            Map<String, List<double[]>> byDay = new HashMap<>(); // value(s) + epoch
            for (T r : recs) {
                source(res, r);
                ZoneOffset off = r.getZoneOffset();
                LocalDate d = off != null ? r.getTime().atOffset(off).toLocalDate() : r.getTime().atZone(zone).toLocalDate();
                String key = Fmt.key(d);
                if (!days.containsKey(key)) continue;
                double[] val = values(r);
                if (val == null) continue;
                double[] withTime = new double[val.length + 1];
                System.arraycopy(val, 0, withTime, 0, val.length);
                withTime[val.length] = r.getTime().toEpochMilli();
                List<double[]> l = byDay.get(key);
                if (l == null) { l = new ArrayList<>(); byDay.put(key, l); }
                l.add(withTime);
                res.measurements++;
            }
            for (Map.Entry<String, JSONObject> e : days.entrySet()) {
                List<double[]> l = byDay.get(e.getKey());
                JSONObject d = e.getValue();
                if (l == null || l.isEmpty()) {
                    d.remove(field); if ("bp".equals(field)) { d.remove("sys"); d.remove("dia"); }
                    continue;
                }
                int dims = l.get(0).length - 1;
                double[] out = new double[dims];
                if (agg == Agg.LAST) {
                    double[] best = l.get(0);
                    for (double[] x : l) if (x[dims] > best[dims]) best = x;
                    System.arraycopy(best, 0, out, 0, dims);
                } else {
                    for (double[] x : l) for (int i = 0; i < dims; i++) out[i] += x[i];
                    for (int i = 0; i < dims; i++) out[i] /= l.size();
                }
                if ("bp".equals(field)) {
                    d.put("sys", Math.round(out[0]));
                    d.put("dia", Math.round(out[1]));
                } else {
                    d.put(field, round(out[0], 1));
                }
            }
        } catch (Exception e) {
            res.errors.add(field + ": " + friendly(e));
        }
    }

    private static double[] values(InstantRecord r) {
        if (r instanceof HeartRateVariabilityRmssdRecord) return new double[]{((HeartRateVariabilityRmssdRecord) r).getHeartRateVariabilityMillis()};
        if (r instanceof OxygenSaturationRecord) return new double[]{((OxygenSaturationRecord) r).getPercentage().getValue()};
        if (r instanceof RespiratoryRateRecord) return new double[]{((RespiratoryRateRecord) r).getRate()};
        if (r instanceof Vo2MaxRecord) return new double[]{((Vo2MaxRecord) r).getVo2MillilitersPerMinuteKilogram()};
        if (r instanceof WeightRecord) return new double[]{((WeightRecord) r).getWeight().getInGrams() / 1000.0};
        if (r instanceof BodyFatRecord) return new double[]{((BodyFatRecord) r).getPercentage().getValue()};
        if (r instanceof BloodPressureRecord) {
            BloodPressureRecord b = (BloodPressureRecord) r;
            return new double[]{b.getSystolic().getInMillimetersOfMercury(), b.getDiastolic().getInMillimetersOfMercury()};
        }
        if (r instanceof BloodGlucoseRecord) return new double[]{((BloodGlucoseRecord) r).getLevel().getInMillimolesPerLiter()};
        return null;
    }

    // ------------------------------------------------------------------ sleep

    private void sleep(Hc hc, Result res, Instant start, Instant end) {
        if (!hc.granted(HealthPermissions.READ_SLEEP)) { skip(res, HealthPermissions.READ_SLEEP); return; }
        try {
            List<SleepSessionRecord> recs = hc.read(SleepSessionRecord.class, start, end);
            Map<String, JSONObject> out = new HashMap<>();
            Map<String, Long> ts = new HashMap<>();
            for (SleepSessionRecord r : recs) {
                source(res, r);
                long s = r.getStartTime().toEpochMilli(), e = r.getEndTime().toEpochMilli();
                if (e <= s) continue;
                double deep = 0, light = 0, rem = 0, awake = 0, unstaged = 0;
                JSONArray stages = new JSONArray();
                for (SleepSessionRecord.Stage st : r.getStages()) {
                    long a = st.getStartTime().toEpochMilli(), b = st.getEndTime().toEpochMilli();
                    if (b <= a) continue;
                    double min = (b - a) / 60000.0;
                    int t = st.getType();
                    switch (t) {
                        case SleepSessionRecord.StageType.STAGE_TYPE_SLEEPING_DEEP: deep += min; break;
                        case SleepSessionRecord.StageType.STAGE_TYPE_SLEEPING_LIGHT: light += min; break;
                        case SleepSessionRecord.StageType.STAGE_TYPE_SLEEPING_REM: rem += min; break;
                        case SleepSessionRecord.StageType.STAGE_TYPE_SLEEPING: unstaged += min; break;
                        case SleepSessionRecord.StageType.STAGE_TYPE_AWAKE:
                        case SleepSessionRecord.StageType.STAGE_TYPE_AWAKE_IN_BED:
                        case SleepSessionRecord.StageType.STAGE_TYPE_AWAKE_OUT_OF_BED: awake += min; break;
                        default: break;
                    }
                    JSONArray seg = new JSONArray();
                    seg.put(a); seg.put(b); seg.put(t);
                    stages.put(seg);
                }
                double inBed = (e - s) / 60000.0;
                boolean staged = deep + light + rem > 0;
                double asleep = deep + light + rem + unstaged;
                if (asleep <= 0) asleep = Math.max(0, inBed - awake);
                ZoneOffset off = r.getEndZoneOffset();
                LocalDate night = off != null ? r.getEndTime().atOffset(off).toLocalDate() : r.getEndTime().atZone(zone).toLocalDate();
                JSONObject j = new JSONObject();
                j.put("start", s); j.put("end", e); j.put("night", Fmt.key(night));
                j.put("in_bed", round(inBed, 0)); j.put("asleep", round(asleep, 0)); j.put("awake", round(awake, 0));
                if (staged) { j.put("deep", round(deep, 0)); j.put("light", round(light, 0)); j.put("rem", round(rem, 0)); }
                j.put("stages", stages);
                j.put("src", r.getMetadata().getDataOrigin().getPackageName());
                String key = s + "_" + safeId(r.getMetadata().getId());
                out.put(key, j);
                ts.put(key, s);
            }
            store.putAll(Store.SLEEP, out, ts);
            res.nights = out.size();
        } catch (Exception e) {
            res.errors.add("sleep: " + friendly(e));
        }
    }

    // ------------------------------------------------------------------ workouts

    private void workouts(Hc hc, Result res, Instant start, Instant end) {
        if (!hc.granted(HealthPermissions.READ_EXERCISE)) { skip(res, HealthPermissions.READ_EXERCISE); return; }
        try {
            List<ExerciseSessionRecord> recs = hc.read(ExerciseSessionRecord.class, start, end);
            Map<String, JSONObject> out = new HashMap<>();
            Map<String, Long> ts = new HashMap<>();
            boolean hr = hc.granted(HealthPermissions.READ_HEART_RATE);
            boolean cal = hc.granted(HealthPermissions.READ_ACTIVE_CALORIES_BURNED);
            boolean dist = hc.granted(HealthPermissions.READ_DISTANCE);
            for (ExerciseSessionRecord r : recs) {
                source(res, r);
                Instant s = r.getStartTime(), e = r.getEndTime();
                if (!e.isAfter(s)) continue;
                JSONObject j = new JSONObject();
                j.put("start", s.toEpochMilli()); j.put("end", e.toEpochMilli());
                j.put("type", r.getExerciseType());
                CharSequence title = r.getTitle();
                if (title != null && title.length() > 0) j.put("title", title.toString());
                j.put("src", r.getMetadata().getDataOrigin().getPackageName());
                try {
                    if (hr) {
                        Long avg = hc.aggregate(HeartRateRecord.BPM_AVG, s, e);
                        Long mx = hc.aggregate(HeartRateRecord.BPM_MAX, s, e);
                        if (avg != null && avg > 0) j.put("hr_avg", avg);
                        if (mx != null && mx > 0) j.put("hr_max", mx);
                    }
                    if (cal) {
                        Energy en = hc.aggregate(ActiveCaloriesBurnedRecord.ACTIVE_CALORIES_TOTAL, s, e);
                        if (en != null && en.getInCalories() > 0) j.put("kcal", Math.round(en.getInCalories() / 1000.0));
                    }
                    if (dist) {
                        Length l = hc.aggregate(DistanceRecord.DISTANCE_TOTAL, s, e);
                        if (l != null && l.getInMeters() > 0) j.put("dist_m", Math.round(l.getInMeters()));
                    }
                } catch (Exception ignored) {
                    // Per-workout extras are best effort; the session itself is still saved.
                }
                String key = s.toEpochMilli() + "_" + safeId(r.getMetadata().getId());
                out.put(key, j);
                ts.put(key, s.toEpochMilli());
            }
            store.putAll(Store.WORKOUT, out, ts);
            res.workouts = out.size();
        } catch (Exception e) {
            res.errors.add("workouts: " + friendly(e));
        }
    }

    // ------------------------------------------------------------------ helpers

    private static void source(Result res, android.health.connect.datatypes.Record r) {
        try {
            String p = r.getMetadata().getDataOrigin().getPackageName();
            if (p == null) return;
            Integer c = res.sources.get(p);
            res.sources.put(p, c == null ? 1 : c + 1);
        } catch (Exception ignored) { /* metadata is optional */ }
    }

    private static void skip(Result res, String perm) {
        String name = perm.substring(perm.lastIndexOf('.') + 1).replace("READ_", "").replace('_', ' ').toLowerCase();
        if (!res.skipped.contains(name)) res.skipped.add(name);
    }

    private static String safeId(String id) {
        if (id == null) return "x";
        return id.replaceAll("[^A-Za-z0-9-]", "");
    }

    private static double round(double v, int dp) {
        double f = Math.pow(10, dp);
        return Math.round(v * f) / f;
    }

    private static JSONObject copy(JSONObject o) {
        try { return new JSONObject(o.toString()); } catch (JSONException e) { return new JSONObject(); }
    }

    static String friendly(Exception e) {
        if (e instanceof SecurityException) return "permission not granted";
        if (e instanceof android.health.connect.HealthConnectException) {
            int c = ((android.health.connect.HealthConnectException) e).getErrorCode();
            if (c == android.health.connect.HealthConnectException.ERROR_RATE_LIMIT_EXCEEDED) return "Health Connect is busy, try again in a minute";
            if (c == android.health.connect.HealthConnectException.ERROR_SECURITY) return "permission not granted";
            if (c == android.health.connect.HealthConnectException.ERROR_DATA_SYNC_IN_PROGRESS) return "Health Connect is updating, try again shortly";
        }
        String m = e.getMessage();
        return m == null ? e.getClass().getSimpleName() : m;
    }

    private SharedPreferences prefs() { return ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE); }

    public void forget() { prefs().edit().clear().commit(); }

    /** Today in the device's zone (exposed for UI consistency). */
    public static LocalDate today() { return ZonedDateTime.now().toLocalDate(); }
}
