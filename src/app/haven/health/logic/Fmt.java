package app.haven.health.logic;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.TextStyle;
import java.util.Locale;

/** Display formatting and date keys. Pure JVM. */
public final class Fmt {
    private Fmt() {}

    public static final DateTimeFormatter KEY = DateTimeFormatter.ISO_LOCAL_DATE;

    public static String key(LocalDate d) { return d.format(KEY); }

    public static LocalDate parseKey(String k) { return LocalDate.parse(k, KEY); }

    /** 452 → "7h 32m", 45 → "45m". */
    public static String duration(double minutes) {
        if (Double.isNaN(minutes)) return "–";
        long m = Math.round(minutes);
        if (m < 60) return m + "m";
        return (m / 60) + "h " + String.format(Locale.US, "%02d", m % 60) + "m";
    }

    /** Thousands separators, no decimals: 12345 → "12,345". */
    public static String count(double v) {
        if (Double.isNaN(v)) return "–";
        return String.format(Locale.getDefault(), "%,d", Math.round(v));
    }

    public static String num(double v, int decimals) {
        if (Double.isNaN(v)) return "–";
        return String.format(Locale.getDefault(), "%." + decimals + "f", v);
    }

    public static String km(double meters) {
        if (Double.isNaN(meters)) return "–";
        return num(meters / 1000.0, meters < 10000 ? 2 : 1) + " km";
    }

    public static String shortDay(LocalDate d) {
        return d.getDayOfWeek().getDisplayName(TextStyle.SHORT, Locale.getDefault());
    }

    public static String dayLabel(LocalDate d, LocalDate today) {
        if (d.equals(today)) return "Today";
        if (d.equals(today.minusDays(1))) return "Yesterday";
        return d.format(DateTimeFormatter.ofPattern("EEE d MMM", Locale.getDefault()));
    }

    public static String hhmm(java.time.LocalTime t) {
        return t.format(DateTimeFormatter.ofPattern("HH:mm", Locale.getDefault()));
    }

    /** RFC 4180 CSV field quoting. */
    public static String csv(String s) {
        if (s == null) return "";
        boolean needs = s.indexOf(',') >= 0 || s.indexOf('"') >= 0 || s.indexOf('\n') >= 0 || s.indexOf('\r') >= 0;
        // Guard against spreadsheet formula injection from free-text notes.
        if (!s.isEmpty() && "=+-@\t".indexOf(s.charAt(0)) >= 0 && !looksNumeric(s)) {
            s = "'" + s;
            needs = true;
        }
        return needs ? "\"" + s.replace("\"", "\"\"") + "\"" : s;
    }

    private static boolean looksNumeric(String s) {
        try { Double.parseDouble(s); return true; } catch (NumberFormatException e) { return false; }
    }

    public static String exerciseName(int type) {
        switch (type) {
            case 1: return "Badminton"; case 2: return "Baseball"; case 3: return "Basketball";
            case 4: return "Cycling"; case 5: return "Indoor cycling"; case 6: return "Boot camp";
            case 7: return "Boxing"; case 8: return "Calisthenics"; case 9: return "Cricket";
            case 10: return "Dancing"; case 11: return "Exercise class"; case 12: return "Fencing";
            case 13: return "American football"; case 14: return "Australian football"; case 15: return "Frisbee";
            case 16: return "Golf"; case 17: return "Guided breathing"; case 18: return "Gymnastics";
            case 19: return "Handball"; case 20: return "HIIT"; case 21: return "Hiking";
            case 22: return "Ice hockey"; case 23: return "Ice skating"; case 24: return "Martial arts";
            case 25: return "Paddling"; case 26: return "Paragliding"; case 27: return "Pilates";
            case 28: return "Racquetball"; case 29: return "Rock climbing"; case 30: return "Roller hockey";
            case 31: return "Rowing"; case 32: return "Rugby"; case 33: return "Running";
            case 34: return "Treadmill"; case 35: return "Sailing"; case 36: return "Scuba diving";
            case 37: return "Skating"; case 38: return "Skiing"; case 39: return "Snowboarding";
            case 40: return "Snowshoeing"; case 41: return "Football"; case 42: return "Softball";
            case 43: return "Squash"; case 44: return "Stair climbing"; case 45: return "Strength training";
            case 46: return "Stretching"; case 47: return "Surfing"; case 48: return "Open-water swim";
            case 49: return "Pool swim"; case 50: return "Table tennis"; case 51: return "Tennis";
            case 52: return "Volleyball"; case 53: return "Walking"; case 54: return "Water polo";
            case 55: return "Weightlifting"; case 56: return "Wheelchair"; case 57: return "Yoga";
            case 58: return "Workout"; case 59: return "Stair machine"; case 60: return "Elliptical";
            case 61: return "Rowing machine";
            default: return "Workout";
        }
    }
}
