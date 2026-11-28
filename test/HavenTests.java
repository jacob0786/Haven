import app.haven.health.logic.*;
import app.haven.health.security.*;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.Arrays;

/** Dependency-free test runner for Haven's pure-JVM logic. Exit code = failures. */
public class HavenTests {
    static int pass = 0, fail = 0;

    static void check(String name, boolean ok) {
        if (ok) pass++; else { fail++; System.out.println("FAIL: " + name); }
    }
    static void near(String name, double a, double b, double tol) {
        check(name + " (got " + a + ", want " + b + ")", Math.abs(a - b) <= tol || (Double.isNaN(a) && Double.isNaN(b)));
    }
    static void throwsEx(String name, Runnable r, Class<?> ex) {
        try { r.run(); check(name + " (no exception)", false); }
        catch (Throwable t) { check(name + " (got " + t + ")", ex.isInstance(t) || (t.getCause() != null && ex.isInstance(t.getCause()))); }
    }

    public static void main(String[] a) throws Exception {
        stats(); scores(); fmt(); ppg(); ledger(); records(); backup();
        System.out.println("passed " + pass + ", failed " + fail);
        System.exit(fail);
    }

    static final double N = Double.NaN;

    static void stats() {
        double[] v = {2, 4, N, 4, 4, 5, 5, 7, 9};
        near("mean ignores NaN", Stats.mean(v), 5, 1e-9);
        near("sample sd", Stats.sd(v), 2.138089935, 1e-6);
        near("median even", Stats.median(v), 4.5, 1e-9);
        near("median odd", Stats.median(new double[]{3, 1, 2}), 2, 1e-9);
        check("count", Stats.count(v) == 8);
        near("empty mean NaN", Stats.mean(new double[]{N, N}), N, 0);
        near("sd single NaN", Stats.sd(new double[]{1}), N, 0);
        near("min", Stats.min(v), 2, 0); near("max", Stats.max(v), 9, 0);
        near("slope", Stats.slope(new double[]{1, 3, 5, 7}), 2, 1e-9);
        check("streak", Stats.streak(new double[]{9000, 100, 9000, 8500, 8000}, 8000) == 3);
        check("streak broken by NaN", Stats.streak(new double[]{9000, N}, 8000) == 0);
    }

    static void scores() {
        Scores.Result s = Scores.sleep(480, 500, 70, 100, 480);
        check("sleep good >= 85", s.score >= 85);
        check("sleep has 4 parts", s.parts.size() == 4);
        Scores.Result s2 = Scores.sleep(300, 420, N, N, 480);
        check("unstaged sleep has 2 parts", s2.parts.size() == 2);
        check("short sleep < 60", s2.score < 60);
        check("no sleep -> -1", Scores.sleep(0, 0, N, N, 480).score == -1);
        check("sleep score bounded", Scores.sleep(900, 900, 900, 900, 480).score <= 100);

        double[] hrvB = {50, 52, 48, 51, 49, 50, 50};
        double[] rhrB = {58, 57, 59, 58, 58, 57, 59};
        double[] loadB = {400, 450, 380, 420, 410};
        Scores.Result normal = Scores.readiness(50, hrvB, 58, rhrB, 80, 420, loadB);
        Scores.Result great = Scores.readiness(62, hrvB, 53, rhrB, 95, 300, loadB);
        Scores.Result poor = Scores.readiness(38, hrvB, 66, rhrB, 40, 1200, loadB);
        check("readiness normal 60-85 (" + normal.score + ")", normal.score >= 60 && normal.score <= 85);
        check("readiness great > normal", great.score > normal.score);
        check("readiness poor < 45 (" + poor.score + ")", poor.score < 45);
        check("readiness bounded", great.score <= 100 && poor.score >= 0);
        check("readiness needs baseline", Scores.readiness(50, new double[]{50}, 58, new double[]{N}, N, N, null).score == -1);
        Scores.Result partial = Scores.readiness(N, hrvB, 58, rhrB, 80, N, null);
        check("readiness reweights missing parts", partial.score > 0 && partial.parts.size() == 2);
        check("readiness flat baseline no NaN", Scores.readiness(50, new double[]{50, 50, 50}, 58, new double[]{58, 58, 58}, N, N, null).score == 70);
    }

    static void fmt() {
        check("duration h", Fmt.duration(452).equals("7h 32m"));
        check("duration m", Fmt.duration(45).equals("45m"));
        check("duration pad", Fmt.duration(65).equals("1h 05m"));
        check("duration NaN", Fmt.duration(N).equals("–"));
        check("csv plain", Fmt.csv("abc").equals("abc"));
        check("csv comma", Fmt.csv("a,b").equals("\"a,b\""));
        check("csv quote", Fmt.csv("say \"hi\"").equals("\"say \"\"hi\"\"\""));
        check("csv formula injection", Fmt.csv("=HYPERLINK(1)").startsWith("\"'="));
        check("csv negative number untouched", Fmt.csv("-5").equals("-5"));
        check("csv null", Fmt.csv(null).equals(""));
        LocalDate d = LocalDate.of(2026, 3, 9);
        check("key roundtrip", Fmt.parseKey(Fmt.key(d)).equals(d));
        check("key format", Fmt.key(d).equals("2026-03-09"));
        check("today label", Fmt.dayLabel(d, d).equals("Today"));
        check("yesterday label", Fmt.dayLabel(d.minusDays(1), d).equals("Yesterday"));
        check("exercise name", Fmt.exerciseName(33).equals("Running") && Fmt.exerciseName(999).equals("Workout"));
    }

    static double[][] synth(double bpm, double fs, double secs, double noise, long seed) {
        java.util.Random r = new java.util.Random(seed);
        int n = (int) (fs * secs);
        double[] t = new double[n], v = new double[n];
        for (int i = 0; i < n; i++) {
            t[i] = i / fs;
            double phase = (t[i] * bpm / 60.0) % 1.0;
            double pulse = Math.exp(-Math.pow((phase - 0.2) / 0.08, 2)); // sharp systolic dip
            v[i] = 180 - 3 * pulse + 4 * Math.sin(t[i] * 0.3) + noise * r.nextGaussian();
        }
        return new double[][]{t, v};
    }

    static void ppg() {
        for (double bpm : new double[]{52, 72, 95, 130}) {
            double[][] s = synth(bpm, 30, 20, 0.3, 7);
            Ppg.Reading r = Ppg.analyse(s[0], s[1]);
            check("ppg " + bpm + " bpm -> " + r.bpm + " (" + r.message + ")", Math.abs(r.bpm - bpm) <= 3);
        }
        double[][] s = synth(72, 15, 20, 0.3, 3);
        check("ppg at 15 fps", Math.abs(Ppg.analyse(s[0], s[1]).bpm - 72) <= 3);
        double[][] noise = synth(72, 30, 20, 0, 1);
        java.util.Random r = new java.util.Random(5);
        for (int i = 0; i < noise[1].length; i++) noise[1][i] = 180 + 5 * r.nextGaussian();
        check("ppg rejects pure noise", Ppg.analyse(noise[0], noise[1]).bpm == -1);
        double[] flatT = new double[300], flat = new double[300];
        for (int i = 0; i < 300; i++) { flatT[i] = i / 30.0; flat[i] = 100; }
        check("ppg rejects flat", Ppg.analyse(flatT, flat).bpm == -1);
        check("ppg rejects short", Ppg.analyse(new double[10], new double[10]).bpm == -1);
    }

    static void ledger() {
        StepLedger l = new StepLedger();
        l.record(10000, 5, "2026-01-01");
        check("first sample is baseline only", l.days().isEmpty());
        l.record(10500, 5, "2026-01-01");
        l.record(11000, 5, "2026-01-02");
        check("delta day1", l.days().get("2026-01-01") == 500);
        check("delta day2", l.days().get("2026-01-02") == 500);
        l.record(300, 6, "2026-01-02");
        check("reboot counts from zero", l.days().get("2026-01-02") == 800);
        l.record(250, 6, "2026-01-02");
        check("counter decrease treated as reset", l.days().get("2026-01-02") == 1050);
        l.record(90000, 6, "2026-01-02");
        check("glitch ignored", l.days().get("2026-01-02") == 1050);
        StepLedger p = StepLedger.parse(l.serialise());
        check("serialise roundtrip", p.serialise().equals(l.serialise()));
        check("parse garbage safe", StepLedger.parse("nonsense").days().isEmpty());
        check("parse bad number safe", StepLedger.parse("v1|x|1|").days().isEmpty());
        check("drain empties", p.drain().size() == 2 && p.days().isEmpty());
        p.record(90100, 6, "2026-01-03");
        check("after drain baseline kept", p.days().get("2026-01-03") == 100);
    }

    static void records() throws Exception {
        byte[] key = new byte[32];
        new java.security.SecureRandom().nextBytes(key);
        RecordCipher c = new RecordCipher(key);
        byte[] plain = "{\"steps\":1234}".getBytes(StandardCharsets.UTF_8);
        byte[] sealed = c.seal("day", "2026-01-01", plain);
        check("record roundtrip", Arrays.equals(c.open("day", "2026-01-01", sealed), plain));
        check("record ciphertext differs", !new String(sealed, StandardCharsets.ISO_8859_1).contains("steps"));
        check("record IV random", !Arrays.equals(sealed, c.seal("day", "2026-01-01", plain)));
        boolean swapped;
        try { c.open("day", "2026-01-02", sealed); swapped = false; } catch (java.security.GeneralSecurityException e) { swapped = true; }
        check("record bound to its row (swap detected)", swapped);
        byte[] t = sealed.clone(); t[t.length - 1] ^= 1;
        boolean tamper;
        try { c.open("day", "2026-01-01", t); tamper = false; } catch (java.security.GeneralSecurityException e) { tamper = true; }
        check("record tamper detected", tamper);
        c.destroy();
        boolean locked;
        try { c.seal("day", "x", plain); locked = false; } catch (java.security.GeneralSecurityException e) { locked = true; }
        check("destroyed cipher refuses", locked && !c.isOpen());
        throwsEx("bad key length", new Runnable() { public void run() { new RecordCipher(new byte[16]); } }, IllegalArgumentException.class);
    }

    static void backup() throws Exception {
        byte[] data = "hello health data é❤".getBytes(StandardCharsets.UTF_8);
        char[] pw = "correct horse battery".toCharArray();
        byte[] blob = BackupCrypto.encrypt(data, pw, 100_000);
        check("backup roundtrip", Arrays.equals(BackupCrypto.decrypt(blob, pw), data));
        boolean wrong;
        try { BackupCrypto.decrypt(blob, "wrong horse battery".toCharArray()); wrong = false; }
        catch (BackupCrypto.BadPassphraseException e) { wrong = true; }
        check("backup wrong passphrase rejected", wrong);
        byte[] t = blob.clone(); t[t.length / 2] ^= 0x40;
        boolean tamper;
        try { BackupCrypto.decrypt(t, pw); tamper = false; } catch (BackupCrypto.BadPassphraseException e) { tamper = true; }
        check("backup body tamper rejected", tamper);
        byte[] h = blob.clone(); h[20] ^= 1; // inside the salt: header is authenticated
        boolean htamper;
        try { BackupCrypto.decrypt(h, pw); htamper = false; } catch (BackupCrypto.BadPassphraseException e) { htamper = true; }
        check("backup header tamper rejected", htamper);
        byte[] it = blob.clone(); it[7] = 0x7f; // absurd iteration count
        boolean iter;
        try { BackupCrypto.decrypt(it, pw); iter = false; } catch (BackupCrypto.BadPassphraseException e) { iter = true; }
        check("backup absurd iterations rejected", iter);
        boolean notBackup;
        try { BackupCrypto.decrypt("not a backup file at all, sorry".getBytes(), pw); notBackup = false; }
        catch (BackupCrypto.BadPassphraseException e) { notBackup = true; }
        check("non-backup rejected", notBackup);
        throwsEx("short passphrase refused", new Runnable() { public void run() {
            try { BackupCrypto.encrypt(new byte[1], "short".toCharArray()); } catch (java.security.GeneralSecurityException e) { throw new RuntimeException(e); }
        } }, IllegalArgumentException.class);
        check("plaintext absent from backup", !new String(blob, StandardCharsets.ISO_8859_1).contains("health"));
        check("strength weak", BackupCrypto.strength("abc") == 0);
        check("strength fair", BackupCrypto.strength("abcdefghij") == 1);
        check("strength strong", BackupCrypto.strength("Abcdefgh12!x") == 2);
        long t0 = System.currentTimeMillis();
        BackupCrypto.encrypt(data, pw);
        System.out.println("info: 600k-iteration backup encrypt took " + (System.currentTimeMillis() - t0) + " ms on this machine");
    }
}
