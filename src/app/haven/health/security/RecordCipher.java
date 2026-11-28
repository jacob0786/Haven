package app.haven.health.security;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Arrays;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * Encrypts individual database rows with an in-memory AES-256 data key.
 * Each row is bound to its (kind, key) identity via GCM associated data, so an encrypted
 * value cannot be swapped into a different row without detection. Pure JVM, unit tested.
 *
 * Output: version(1) | iv(12) | ciphertext+tag
 */
public final class RecordCipher {
    private static final byte VERSION = 1;
    private static final int IV_LEN = 12;
    private final SecureRandom rng = new SecureRandom();
    private byte[] keyBytes;

    public RecordCipher(byte[] dataKey) {
        if (dataKey == null || dataKey.length != 32) throw new IllegalArgumentException("need 256-bit key");
        this.keyBytes = dataKey.clone();
    }

    public synchronized byte[] seal(String kind, String key, byte[] plain) throws GeneralSecurityException {
        ensureOpen();
        byte[] iv = new byte[IV_LEN];
        rng.nextBytes(iv);
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(keyBytes, "AES"), new GCMParameterSpec(128, iv));
        c.updateAAD(aad(kind, key));
        byte[] ct = c.doFinal(plain);
        byte[] out = new byte[1 + IV_LEN + ct.length];
        out[0] = VERSION;
        System.arraycopy(iv, 0, out, 1, IV_LEN);
        System.arraycopy(ct, 0, out, 1 + IV_LEN, ct.length);
        return out;
    }

    public synchronized byte[] open(String kind, String key, byte[] sealed) throws GeneralSecurityException {
        ensureOpen();
        if (sealed == null || sealed.length < 1 + IV_LEN + 16 || sealed[0] != VERSION) {
            throw new GeneralSecurityException("corrupt record");
        }
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.DECRYPT_MODE, new SecretKeySpec(keyBytes, "AES"),
                new GCMParameterSpec(128, sealed, 1, IV_LEN));
        c.updateAAD(aad(kind, key));
        return c.doFinal(sealed, 1 + IV_LEN, sealed.length - 1 - IV_LEN);
    }

    /** Overwrites the key in memory. The cipher is unusable afterwards. */
    public synchronized void destroy() {
        if (keyBytes != null) {
            Arrays.fill(keyBytes, (byte) 0);
            keyBytes = null;
        }
    }

    public synchronized boolean isOpen() { return keyBytes != null; }

    private void ensureOpen() throws GeneralSecurityException {
        if (keyBytes == null) throw new GeneralSecurityException("vault locked");
    }

    private static byte[] aad(String kind, String key) {
        return (kind + "\u0000" + key).getBytes(StandardCharsets.UTF_8);
    }
}
