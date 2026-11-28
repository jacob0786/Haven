package app.haven.health.legacy;

import java.util.Map;
import java.util.TreeMap;

/**
 * Turns the phone's cumulative "steps since boot" counter into per-day step totals.
 * Handles reboots (counter resets) and the first-ever sample (no baseline yet). Pure JVM.
 *
 * Serialised form: "v1|lastCounter|lastBoot|day=steps,day=steps"
 */
public final class StepLedger {
    long lastCounter = -1;
    int lastBoot = -1;
    final TreeMap<String, Long> days = new TreeMap<>();

    /** Records one counter reading taken on {@code dayKey} (yyyy-MM-dd). */
    public void record(long counter, int bootCount, String dayKey) {
        if (counter < 0) return;
        long delta;
        if (lastCounter < 0) {
            delta = 0; // first reading only sets the baseline
        } else if (bootCount != lastBoot || counter < lastCounter) {
            delta = counter; // phone rebooted: the counter restarted from zero
        } else {
            delta = counter - lastCounter;
        }
        // Guard against sensor glitches: no human walks 60k steps in 15 minutes.
        if (delta > 60000) delta = 0;
        if (delta > 0) {
            Long cur = days.get(dayKey);
            days.put(dayKey, (cur == null ? 0 : cur) + delta);
        }
        lastCounter = counter;
        lastBoot = bootCount;
    }

    public Map<String, Long> days() { return days; }

    /** Removes and returns all buckets (used when moving them into the encrypted vault). */
    public TreeMap<String, Long> drain() {
        TreeMap<String, Long> out = new TreeMap<>(days);
        days.clear();
        return out;
    }

    public String serialise() {
        StringBuilder sb = new StringBuilder("v1|").append(lastCounter).append('|').append(lastBoot).append('|');
        boolean first = true;
        for (Map.Entry<String, Long> e : days.entrySet()) {
            if (!first) sb.append(',');
            sb.append(e.getKey()).append('=').append(e.getValue());
            first = false;
        }
        return sb.toString();
    }

    public static StepLedger parse(String s) {
        StepLedger l = new StepLedger();
        if (s == null || !s.startsWith("v1|")) return l;
        String[] p = s.split("\\|", -1);
        if (p.length < 4) return l;
        try {
            l.lastCounter = Long.parseLong(p[1]);
            l.lastBoot = Integer.parseInt(p[2]);
            if (!p[3].isEmpty()) {
                for (String kv : p[3].split(",")) {
                    int eq = kv.indexOf('=');
                    if (eq > 0) l.days.put(kv.substring(0, eq), Long.parseLong(kv.substring(eq + 1)));
                }
            }
        } catch (NumberFormatException e) {
            return new StepLedger();
        }
        return l;
    }
}
