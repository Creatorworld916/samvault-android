package in.samvault.personal;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.Arrays;

public final class VaultCryptoCheck {
    public static void main(String[] args) throws Exception {
        byte[] text = "[{\"name\":\"Demo\",\"password\":\"Example!123 #€\"}]".getBytes(StandardCharsets.UTF_8);
        byte[] salt = VaultCrypto.salt();
        char[] phrase = "violet-trolley-bridge-§".toCharArray();
        byte[] key = VaultCrypto.derive(phrase, salt);
        byte[] snapshot = VaultCrypto.seal(text, key, salt);
        byte[] sameContent = VaultCrypto.seal(text, key, salt);
        require(!Arrays.equals(snapshot, sameContent), "Encryption should use fresh nonces");
        require(Arrays.equals(text, VaultCrypto.open(snapshot, key)), "Portable round trip failed");
        require(Arrays.equals(text, VaultCrypto.open(snapshot,
                VaultCrypto.derive(phrase, VaultCrypto.readSalt(snapshot)))), "Restore failed");
        byte[] wrongKey = VaultCrypto.derive("wrong master passphrase".toCharArray(), salt);
        reject(() -> VaultCrypto.open(snapshot, wrongKey), "Wrong passphrase");
        for (int position : new int[]{0, 5, 25, 35, snapshot.length - 1}) {
            byte[] edited = snapshot.clone();
            edited[position] ^= 1;
            reject(() -> VaultCrypto.open(edited, key), "Edited bytes at offset " + position);
        }
        reject(() -> VaultCrypto.open(Arrays.copyOf(snapshot, snapshot.length - 1), key), "Truncated backup");
        reject(() -> VaultCrypto.seal(new byte[VaultCrypto.MAX_ENVELOPE], key, salt), "Oversized vault");
        for (int i = 0; i < 300; i++) {
            String generated = VaultCrypto.generatePassword();
            require(generated.length() == 22 && generated.matches(".*[A-Z].*")
                    && generated.matches(".*[a-z].*") && generated.matches(".*[2-9].*")
                    && generated.matches(".*[!@#$%^&*_+=-].*"), "Malformed generated password");
        }
        System.out.println("PASS: round trip, fresh nonces, restore, wrong passphrase, tamper, truncation, size limit, generation");
    }

    private static void reject(Checked action, String name) throws Exception {
        try {
            action.run();
        } catch (GeneralSecurityException expected) {
            return;
        }
        throw new AssertionError(name + " should have been rejected");
    }

    private static void require(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }

    private interface Checked {
        void run() throws Exception;
    }
}
