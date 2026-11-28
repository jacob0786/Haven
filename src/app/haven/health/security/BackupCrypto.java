package app.haven.health.security;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Arrays;

import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.PBEKeySpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * Passphrase-encrypted backup format. Pure JVM code (no Android APIs) so it is unit tested.
 *
 * Layout: MAGIC(6) | version(1) | iterations(4) | salt(16) | iv(12) | AES-256-GCM ciphertext+tag
 * The whole header is bound into the GCM tag as associated data, so any tampering
 * with the header or body makes decryption fail.
 */
public final class BackupCrypto {
    private static final byte[] MAGIC = "HAVENB".getBytes(StandardCharsets.US_ASCII);
    private static final byte VERSION = 1;
    public static final int DEFAULT_ITERATIONS = 600_000;
    private static final int MIN_ITERATIONS = 100_000;
    private static final int MAX_ITERATIONS = 10_000_000;
    private static final int SALT_LEN = 16;
    private static final int IV_LEN = 12;
    private static final int HEADER_LEN = 6 + 1 + 4 + SALT_LEN + IV_LEN;
    public static final int MIN_PASSPHRASE = 10;

    private BackupCrypto() {}

    public static final class BadPassphraseException extends Exception {
        public BadPassphraseException(String m) { super(m); }
    }

    public static byte[] encrypt(byte[] plain, char[] passphrase) throws GeneralSecurityException {
        return encrypt(plain, passphrase, DEFAULT_ITERATIONS);
    }

    public static byte[] encrypt(byte[] plain, char[] passphrase, int iterations) throws GeneralSecurityException {
        if (passphrase == null || passphrase.length < MIN_PASSPHRASE) {
            throw new IllegalArgumentException("Passphrase must be at least " + MIN_PASSPHRASE + " characters");
        }
        if (iterations < MIN_ITERATIONS || iterations > MAX_ITERATIONS) {
            throw new IllegalArgumentException("Bad iteration count");
        }
        SecureRandom rng = new SecureRandom();
        byte[] salt = new byte[SALT_LEN];
        byte[] iv = new byte[IV_LEN];
        rng.nextBytes(salt);
        rng.nextBytes(iv);
        ByteBuffer header = ByteBuffer.allocate(HEADER_LEN);
        header.put(MAGIC).put(VERSION).putInt(iterations).put(salt).put(iv);
        byte[] headerBytes = header.array();

        SecretKey key = derive(passphrase, salt, iterations);
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(128, iv));
        c.updateAAD(headerBytes);
        byte[] body = c.doFinal(plain);

        ByteArrayOutputStream out = new ByteArrayOutputStream(HEADER_LEN + body.length);
        out.write(headerBytes, 0, headerBytes.length);
        out.write(body, 0, body.length);
        return out.toByteArray();
    }

    public static byte[] decrypt(byte[] blob, char[] passphrase) throws BadPassphraseException, GeneralSecurityException {
        if (blob == null || blob.length < HEADER_LEN + 16) throw new BadPassphraseException("Not a Haven backup file");
        if (!Arrays.equals(Arrays.copyOfRange(blob, 0, 6), MAGIC)) throw new BadPassphraseException("Not a Haven backup file");
        ByteBuffer bb = ByteBuffer.wrap(blob);
        bb.position(6);
        byte version = bb.get();
        if (version != VERSION) throw new BadPassphraseException("Backup made by a newer version of Haven");
        int iterations = bb.getInt();
        if (iterations < MIN_ITERATIONS || iterations > MAX_ITERATIONS) throw new BadPassphraseException("Backup header is damaged");
        byte[] salt = new byte[SALT_LEN];
        byte[] iv = new byte[IV_LEN];
        bb.get(salt);
        bb.get(iv);
        SecretKey key = derive(passphrase, salt, iterations);
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(128, iv));
        c.updateAAD(blob, 0, HEADER_LEN);
        try {
            return c.doFinal(blob, HEADER_LEN, blob.length - HEADER_LEN);
        } catch (javax.crypto.AEADBadTagException e) {
            throw new BadPassphraseException("Wrong passphrase, or the file was changed");
        }
    }

    private static SecretKey derive(char[] pass, byte[] salt, int iterations) throws GeneralSecurityException {
        PBEKeySpec spec = new PBEKeySpec(pass, salt, iterations, 256);
        try {
            byte[] k = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();
            SecretKeySpec ks = new SecretKeySpec(k, "AES");
            Arrays.fill(k, (byte) 0);
            return ks;
        } finally {
            spec.clearPassword();
        }
    }

    /** Rough passphrase strength: 0 weak, 1 fair, 2 strong. */
    public static int strength(CharSequence p) {
        if (p == null || p.length() < MIN_PASSPHRASE) return 0;
        int classes = 0;
        boolean lo = false, up = false, dig = false, sym = false;
        for (int i = 0; i < p.length(); i++) {
            char ch = p.charAt(i);
            if (Character.isLowerCase(ch)) lo = true;
            else if (Character.isUpperCase(ch)) up = true;
            else if (Character.isDigit(ch)) dig = true;
            else sym = true;
        }
        classes = (lo ? 1 : 0) + (up ? 1 : 0) + (dig ? 1 : 0) + (sym ? 1 : 0);
        if (p.length() >= 16 || (p.length() >= 12 && classes >= 3)) return 2;
        return 1;
    }
}
