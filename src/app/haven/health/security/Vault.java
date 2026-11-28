package app.haven.health.security;

import android.app.KeyguardManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyPermanentlyInvalidatedException;
import android.security.keystore.KeyProperties;
import android.security.keystore.StrongBoxUnavailableException;
import android.security.keystore.UserNotAuthenticatedException;
import android.util.Base64;

import java.security.GeneralSecurityException;
import java.security.KeyStore;
import java.security.SecureRandom;
import java.util.Arrays;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/**
 * Envelope encryption.
 *  - KEK: AES-256 key inside Android Keystore (StrongBox if present). Never leaves secure hardware.
 *    Usable only for {@link #AUTH_WINDOW_SECONDS}s after a fingerprint / face / device-PIN unlock,
 *    and only while the device is unlocked.
 *  - DEK: random AES-256 data key, stored on disk only in KEK-wrapped form. Unwrapped into memory
 *    after each app unlock and zeroed on lock.
 */
public final class Vault {
    public static final int AUTH_WINDOW_SECONDS = 30;
    private static final String ALIAS = "haven_kek_v1";
    private static final String PREFS = "haven_vault";
    private static final String P_WRAPPED = "wrapped_dek";
    private static final String P_IV = "wrapped_iv";

    public static final class InvalidatedException extends Exception {
        public InvalidatedException(Throwable c) { super(c); }
    }
    public static final class NeedsAuthException extends Exception {
        public NeedsAuthException(Throwable c) { super(c); }
    }

    private final Context ctx;

    public Vault(Context ctx) { this.ctx = ctx.getApplicationContext(); }

    public boolean isDeviceSecure() {
        KeyguardManager km = ctx.getSystemService(KeyguardManager.class);
        return km != null && km.isDeviceSecure();
    }

    public boolean isInitialised() {
        return prefs().contains(P_WRAPPED);
    }

    /** Call immediately after a successful BiometricPrompt. Creates the vault on first use. */
    public RecordCipher unlock() throws InvalidatedException, NeedsAuthException, GeneralSecurityException {
        try {
            KeyStore ks = KeyStore.getInstance("AndroidKeyStore");
            ks.load(null);
            SharedPreferences p = prefs();
            boolean wrappedExists = p.contains(P_WRAPPED);
            boolean keyExists = ks.containsAlias(ALIAS);
            if (wrappedExists && !keyExists) {
                // Wrapped data key exists but the hardware key is gone: the data can't be recovered.
                throw new InvalidatedException(new GeneralSecurityException("key missing"));
            }
            if (!wrappedExists) {
                // First run, or a first run that was interrupted. Reuse a key that already exists so a
                // retry after a fresh unlock succeeds instead of regenerating into the same timing race.
                SecretKey kek = keyExists ? (SecretKey) ks.getKey(ALIAS, null) : generateKek(true);
                return wrapNew(kek);
            }
            SecretKey kek = (SecretKey) ks.getKey(ALIAS, null);
            byte[] wrapped = Base64.decode(p.getString(P_WRAPPED, ""), Base64.NO_WRAP);
            byte[] iv = Base64.decode(p.getString(P_IV, ""), Base64.NO_WRAP);
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.DECRYPT_MODE, kek, new GCMParameterSpec(128, iv));
            byte[] dek = c.doFinal(wrapped);
            try {
                return new RecordCipher(dek);
            } finally {
                Arrays.fill(dek, (byte) 0);
            }
        } catch (KeyPermanentlyInvalidatedException e) {
            throw new InvalidatedException(e);
        } catch (UserNotAuthenticatedException e) {
            throw new NeedsAuthException(e);
        } catch (java.io.IOException e) {
            throw new GeneralSecurityException(e);
        }
    }

    private RecordCipher wrapNew(SecretKey kek) throws GeneralSecurityException {
        byte[] dek = new byte[32];
        new SecureRandom().nextBytes(dek);
        try {
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.ENCRYPT_MODE, kek); // Keystore picks a random IV
            byte[] wrapped = c.doFinal(dek);
            prefs().edit()
                    .putString(P_WRAPPED, Base64.encodeToString(wrapped, Base64.NO_WRAP))
                    .putString(P_IV, Base64.encodeToString(c.getIV(), Base64.NO_WRAP))
                    .commit();
            return new RecordCipher(dek);
        } finally {
            Arrays.fill(dek, (byte) 0);
        }
    }

    private SecretKey generateKek(boolean strongBox) throws GeneralSecurityException {
        KeyGenParameterSpec.Builder b = new KeyGenParameterSpec.Builder(ALIAS,
                KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .setRandomizedEncryptionRequired(true)
                .setUserAuthenticationRequired(true)
                .setUserAuthenticationParameters(AUTH_WINDOW_SECONDS,
                        KeyProperties.AUTH_BIOMETRIC_STRONG | KeyProperties.AUTH_DEVICE_CREDENTIAL)
                .setUnlockedDeviceRequired(true);
        if (strongBox) b.setIsStrongBoxBacked(true);
        KeyGenerator kg = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
        try {
            kg.init(b.build());
            return kg.generateKey();
        } catch (StrongBoxUnavailableException e) {
            if (strongBox) return generateKek(false);
            throw e;
        } catch (java.security.ProviderException e) {
            // Some devices report StrongBox failures as ProviderException at generation time.
            if (strongBox) return generateKek(false);
            throw e;
        }
    }

    /** Destroys the hardware key and the wrapped data key. Encrypted rows become unreadable forever. */
    public void destroy() {
        try {
            KeyStore ks = KeyStore.getInstance("AndroidKeyStore");
            ks.load(null);
            if (ks.containsAlias(ALIAS)) ks.deleteEntry(ALIAS);
        } catch (Exception ignored) {
            // Key may already be gone; continue wiping.
        }
        prefs().edit().clear().commit();
    }

    public boolean isStrongBox() {
        try {
            KeyStore ks = KeyStore.getInstance("AndroidKeyStore");
            ks.load(null);
            SecretKey k = (SecretKey) ks.getKey(ALIAS, null);
            if (k == null) return false;
            javax.crypto.SecretKeyFactory f = javax.crypto.SecretKeyFactory.getInstance(k.getAlgorithm(), "AndroidKeyStore");
            android.security.keystore.KeyInfo info = (android.security.keystore.KeyInfo) f.getKeySpec(k, android.security.keystore.KeyInfo.class);
            return info.getSecurityLevel() == KeyProperties.SECURITY_LEVEL_STRONGBOX;
        } catch (Exception e) {
            return false;
        }
    }

    private SharedPreferences prefs() {
        return ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }
}
