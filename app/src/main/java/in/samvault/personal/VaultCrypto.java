package in.samvault.personal;

import java.nio.ByteBuffer;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Arrays;
import javax.crypto.Cipher;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.PBEKeySpec;
import javax.crypto.spec.SecretKeySpec;

final class VaultCrypto {
    static final int MAX_ENVELOPE = 2 * 1024 * 1024;
    private static final int MAGIC = 0x53414D31; // SAM1
    private static final int SALT_LENGTH = 16;
    private static final int NONCE_LENGTH = 12;
    private static final int HEADER_LENGTH = 4 + SALT_LENGTH + NONCE_LENGTH;
    private static final SecureRandom RANDOM = new SecureRandom();

    static byte[] randomKey() {
        byte[] key = new byte[32];
        RANDOM.nextBytes(key);
        return key;
    }

    static boolean allowedPin(char[] pin) {
        if (pin.length != 6) {
            return false;
        }
        boolean same = true;
        boolean ascending = true;
        boolean descending = true;
        for (int i = 0; i < pin.length; i++) {
            if (pin[i] < '0' || pin[i] > '9') {
                return false;
            }
            same &= pin[i] == pin[0];
            if (i > 0) {
                ascending &= (pin[i] - pin[i - 1] + 10) % 10 == 1;
                descending &= (pin[i - 1] - pin[i] + 10) % 10 == 1;
            }
        }
        return !same && !ascending && !descending && !Arrays.equals(pin, new char[]{'1','1','2','2','3','3'});
    }

    static byte[] salt() {
        byte[] salt = new byte[SALT_LENGTH];
        RANDOM.nextBytes(salt);
        return salt;
    }

    static byte[] derive(char[] passphrase, byte[] salt) throws GeneralSecurityException {
        PBEKeySpec spec = new PBEKeySpec(passphrase, salt, 600_000, 256);
        try {
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
                    .generateSecret(spec).getEncoded();
        } finally {
            spec.clearPassword();
        }
    }

    static byte[] readSalt(byte[] envelope) throws GeneralSecurityException {
        if (envelope.length < HEADER_LENGTH + 16 || envelope.length > MAX_ENVELOPE
                || ByteBuffer.wrap(envelope).getInt() != MAGIC) {
            throw new GeneralSecurityException("Unsupported vault envelope");
        }
        return Arrays.copyOfRange(envelope, 4, 4 + SALT_LENGTH);
    }

    static byte[] seal(byte[] plaintext, byte[] key, byte[] salt) throws GeneralSecurityException {
        if (salt.length != SALT_LENGTH || plaintext.length > MAX_ENVELOPE - HEADER_LENGTH - 16) {
            throw new GeneralSecurityException("Vault size limit reached");
        }
        byte[] nonce = new byte[NONCE_LENGTH];
        RANDOM.nextBytes(nonce);
        byte[] header = ByteBuffer.allocate(HEADER_LENGTH).putInt(MAGIC).put(salt).put(nonce).array();
        Cipher cipher = cipher(Cipher.ENCRYPT_MODE, key, nonce, header);
        byte[] ciphertext = cipher.doFinal(plaintext);
        return ByteBuffer.allocate(header.length + ciphertext.length).put(header).put(ciphertext).array();
    }

    static byte[] open(byte[] envelope, byte[] key) throws GeneralSecurityException {
        readSalt(envelope);
        byte[] header = Arrays.copyOf(envelope, HEADER_LENGTH);
        byte[] nonce = Arrays.copyOfRange(header, HEADER_LENGTH - NONCE_LENGTH, HEADER_LENGTH);
        return cipher(Cipher.DECRYPT_MODE, key, nonce, header)
                .doFinal(envelope, HEADER_LENGTH, envelope.length - HEADER_LENGTH);
    }

    private static Cipher cipher(int mode, byte[] key, byte[] nonce, byte[] header)
            throws GeneralSecurityException {
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(mode, new SecretKeySpec(key, "AES"), new GCMParameterSpec(128, nonce));
        cipher.updateAAD(header);
        return cipher;
    }

    static String generatePassword() {
        return generatePassword(22, true);
    }

    static String generatePassword(int length, boolean includeSymbols) {
        if (length < 12 || length > 64) {
            throw new IllegalArgumentException("Password length must be between 12 and 64");
        }
        String upper = "ABCDEFGHJKLMNPQRSTUVWXYZ";
        String lower = "abcdefghijkmnopqrstuvwxyz";
        String digits = "23456789";
        String symbols = "!@#$%^&*_-+=";
        String alphabet = upper + lower + digits + (includeSymbols ? symbols : "");
        char[] result = new char[length];
        String[] groups = includeSymbols ? new String[]{upper, lower, digits, symbols}
                : new String[]{upper, lower, digits};
        for (int i = 0; i < result.length; i++) {
            String source = i < groups.length ? groups[i] : alphabet;
            result[i] = source.charAt(RANDOM.nextInt(source.length()));
        }
        for (int i = result.length - 1; i > 0; i--) {
            int j = RANDOM.nextInt(i + 1);
            char current = result[i];
            result[i] = result[j];
            result[j] = current;
        }
        String password = new String(result);
        Arrays.fill(result, '\0');
        return password;
    }

    private VaultCrypto() {}
}
