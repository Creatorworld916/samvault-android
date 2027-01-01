package in.samvault.personal;

import java.nio.charset.StandardCharsets;
import java.util.List;

public final class VaultFeaturesCheck {
    public static void main(String[] args) throws Exception {
        byte[] key = VaultCrypto.randomKey();
        byte[] salt = VaultCrypto.salt();
        String oldJson = "[{\"id\":\"legacy\",\"name\":\"Legacy\",\"user\":\"sample\","
                + "\"password\":\"test-secret\",\"site\":\"example.org\",\"notes\":\"old\",\"logo\":\"\"}]";
        byte[] oldFile = VaultCrypto.seal(oldJson.getBytes(StandardCharsets.UTF_8), key, salt);
        VaultStore.Entry legacy = VaultStore.decode(oldFile, key).get(0);
        require(legacy.folder.isEmpty() && !legacy.favorite && legacy.passwordUpdated == 0, "Older backup defaults");

        long now = 2_000_000_000_000L;
        long yearAgo = now - 365L * 24 * 60 * 60 * 1000;
        VaultStore.Entry account = new VaultStore.Entry("new", "New", "", "test-secret", "", "", "",
                "Business", true, yearAgo);
        VaultStore.Entry duplicateName = new VaultStore.Entry("three", "New", "", "a-long-unique-password", "", "", "",
                "", false, now);
        List<VaultStore.Entry> restored = VaultStore.decode(
                VaultStore.encode(List.of(legacy, account, duplicateName), key, salt), key);
        VaultStore.Entry saved = restored.get(1);
        require(saved.folder.equals("Business") && saved.favorite && saved.passwordUpdated == yearAgo, "Metadata round trip");
        require(saved.withLogo("image").favorite && saved.withFavorite(false).folder.equals("Business"), "Entry updates preserve metadata");

        VaultHealth health = VaultHealth.inspect(restored, now);
        require(health.reused.size() == 2, "Only exact password matches count as reused");
        require(health.shortPasswords.size() == 2, "Only passwords below the cutoff are short");
        require(health.olderPasswords.size() == 1 && health.olderPasswords.get(0).id.equals("new"),
                "Known old dates alone count as older");

        for (int length : new int[]{12, 16, 22, 32, 64}) {
            String withSymbols = VaultCrypto.generatePassword(length, true);
            require(withSymbols.length() == length && !withSymbols.matches("[a-zA-Z0-9]+"), "Generator includes symbols");
            String plain = VaultCrypto.generatePassword(length, false);
            require(plain.length() == length && plain.matches("[a-zA-Z0-9]+"), "Alphanumeric generator");
        }
        require(VaultTheme.fromName("EMBER") == VaultTheme.EMBER && VaultTheme.fromName("invalid") == VaultTheme.AURORA,
                "Theme persistence and fallback");
        System.out.println("PASS: old backup, new metadata, password health, generator, and theme fallback");
    }

    private static void require(boolean result, String message) {
        if (!result) throw new AssertionError(message);
    }
}
