package in.samvault.personal;

import android.content.Context;
import android.hardware.biometrics.BiometricManager;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.AtomicFile;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

final class VaultBiometrics {
    private static final String ALIAS = "samvault.biometric.v2";
    private static final byte[] CONTEXT = "SamVault biometric key v2".getBytes(StandardCharsets.UTF_8);
    private static final int NONCE_BYTES = 12;
    private static final int WRAPPED_BYTES = 32 + 16;
    private final Context context;
    private final AtomicFile file;

    VaultBiometrics(Context context) {
        this.context = context;
        file = new AtomicFile(new File(context.getNoBackupFilesDir(), "biometric.sv"));
    }

    int status() {
        BiometricManager manager = context.getSystemService(BiometricManager.class);
        return manager == null ? BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE
                : manager.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG);
    }

    boolean available() {
        return status() == BiometricManager.BIOMETRIC_SUCCESS;
    }

    boolean enabled() {
        return file.getBaseFile().exists();
    }

    Cipher beginEnrollment() throws Exception {
        disable();
        KeyGenerator generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
        generator.init(new KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setKeySize(256)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setUserAuthenticationRequired(true)
                .setUserAuthenticationParameters(0, KeyProperties.AUTH_BIOMETRIC_STRONG)
                .setInvalidatedByBiometricEnrollment(true)
                .build());
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, generator.generateKey());
        return cipher;
    }

    void completeEnrollment(Cipher cipher, byte[] key) throws Exception {
        byte[] nonce = cipher.getIV();
        cipher.updateAAD(CONTEXT);
        byte[] ciphertext = cipher.doFinal(key);
        if (nonce.length != NONCE_BYTES || ciphertext.length != WRAPPED_BYTES) {
            throw new java.security.GeneralSecurityException("Unexpected biometric envelope");
        }
        FileOutputStream output = file.startWrite();
        try {
            output.write(nonce);
            output.write(ciphertext);
            output.getFD().sync();
            file.finishWrite(output);
        } catch (Exception exception) {
            file.failWrite(output);
            throw exception;
        }
        if (!enabled()) {
            throw new java.io.IOException("Biometric enrollment could not be saved");
        }
    }

    Unlock beginUnlock() throws Exception {
        byte[] bytes;
        try (InputStream input = file.openRead()) {
            bytes = VaultStore.readBounded(input, NONCE_BYTES + WRAPPED_BYTES);
        }
        if (bytes.length != NONCE_BYTES + WRAPPED_BYTES) {
            throw new java.io.IOException("Invalid biometric envelope");
        }
        SecretKey key = (SecretKey) keys().getKey(ALIAS, null);
        if (key == null) {
            throw new java.security.GeneralSecurityException("Biometric key unavailable");
        }
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(128, bytes, 0, NONCE_BYTES));
        return new Unlock(cipher, java.util.Arrays.copyOfRange(bytes, NONCE_BYTES, bytes.length));
    }

    static byte[] completeUnlock(Cipher cipher, byte[] ciphertext) throws Exception {
        cipher.updateAAD(CONTEXT);
        return cipher.doFinal(ciphertext);
    }

    void disable() throws Exception {
        keys().deleteEntry(ALIAS);
        file.delete();
        if (enabled()) {
            throw new java.io.IOException("Biometric enrollment record could not be removed");
        }
    }

    private static KeyStore keys() throws Exception {
        KeyStore keys = KeyStore.getInstance("AndroidKeyStore");
        keys.load(null);
        return keys;
    }

    static final class Unlock {
        final Cipher cipher;
        final byte[] ciphertext;

        Unlock(Cipher cipher, byte[] ciphertext) {
            this.cipher = cipher;
            this.ciphertext = ciphertext;
        }
    }
}
