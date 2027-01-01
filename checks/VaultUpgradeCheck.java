package in.samvault.personal;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.Arrays;
import java.util.List;

public final class VaultUpgradeCheck {
    public static void main(String[] args) throws Exception {
        require(VaultCrypto.allowedPin("572840".toCharArray()), "Valid PIN");
        require(VaultCrypto.allowedPin("087467".toCharArray()), "Leading zero");
        for (String pin : new String[]{"123456", "654321", "000000", "456789", "112233", "98x098", "12345"}) {
            require(!VaultCrypto.allowedPin(pin.toCharArray()), "Unexpected PIN: " + pin);
        }

        byte[] legacySalt = VaultCrypto.salt();
        byte[] legacyKey = VaultCrypto.derive("legacy test passphrase".toCharArray(), legacySalt);
        String v1Json = "[{\"id\":\"fixture\",\"name\":\"Example\",\"user\":\"demo\","
                + "\"password\":\"dummy password\",\"site\":\"example.com\",\"notes\":\"v1 fixture\"}]";
        byte[] oldVault = VaultCrypto.seal(v1Json.getBytes(StandardCharsets.UTF_8), legacyKey, legacySalt);
        List<VaultStore.Entry> oldEntries = VaultStore.decode(oldVault, legacyKey);
        require(oldEntries.size() == 1 && oldEntries.get(0).logo.isEmpty(), "Old account without logo");
        require(oldEntries.get(0).password.equals("dummy password"), "Password preserved");

        byte[] pinSalt = VaultCrypto.salt();
        byte[] pinKey = VaultCrypto.derive("572840".toCharArray(), pinSalt);
        byte[] migration = VaultCrypto.seal(legacyKey, pinKey, pinSalt);
        byte[] unlocked = VaultCrypto.open(migration, pinKey);
        require(Arrays.equals(unlocked, legacyKey), "Migration unwraps legacy device key");
        require(VaultStore.decode(oldVault, unlocked).get(0).user.equals("demo"), "Original records readable through PIN key");
        byte[] wrong = VaultCrypto.derive("672840".toCharArray(), pinSalt);
        try {
            VaultCrypto.open(migration, wrong);
            throw new AssertionError("Wrong PIN unwrapped key");
        } catch (GeneralSecurityException expected) {
            // An authenticated encryption tag rejects the wrong key.
        }

        byte[] newPinSalt = VaultCrypto.salt();
        byte[] newPinKey = VaultCrypto.derive("840572".toCharArray(), newPinSalt);
        byte[] changedPin = VaultCrypto.seal(unlocked, newPinKey, newPinSalt);
        try {
            VaultCrypto.open(changedPin, VaultCrypto.derive("572840".toCharArray(), newPinSalt));
            throw new AssertionError("Previous PIN unlocked the replacement envelope");
        } catch (GeneralSecurityException expected) {
            // The old PIN cannot open the key wrapped by the replacement PIN.
        }
        require(Arrays.equals(VaultCrypto.open(changedPin, newPinKey), legacyKey), "PIN change preserves the data key");

        byte[] deviceKey = VaultCrypto.randomKey();
        byte[] backupSalt = VaultCrypto.salt();
        byte[] backupKey = VaultCrypto.derive("separate backup passphrase".toCharArray(), backupSalt);
        VaultStore.Entry customized = oldEntries.get(0).withLogo("image-fixture");
        byte[] backup = VaultStore.encode(List.of(customized), backupKey, backupSalt);
        byte[] restored = VaultStore.encode(VaultStore.decode(backup, backupKey), deviceKey, VaultCrypto.salt());
        VaultStore.Entry migratedEntry = VaultStore.decode(restored, deviceKey).get(0);
        require(migratedEntry.logo.equals("image-fixture") && migratedEntry.password.equals("dummy password"),
                "Backup restore preserves the logo and password");
        System.out.println("PASS: PIN validation, v1 data, PIN migration, PIN change and v2 backup round trip");
    }

    private static void require(boolean result, String message) {
        if (!result) throw new AssertionError(message);
    }
}
