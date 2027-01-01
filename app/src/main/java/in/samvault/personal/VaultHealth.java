package in.samvault.personal;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

final class VaultHealth {
    static final int MIN_REVIEW_LENGTH = 15;
    private static final long REVIEW_AGE = 365L * 24 * 60 * 60 * 1000;

    final List<VaultStore.Entry> reused = new ArrayList<>();
    final List<VaultStore.Entry> shortPasswords = new ArrayList<>();
    final List<VaultStore.Entry> olderPasswords = new ArrayList<>();

    static VaultHealth inspect(List<VaultStore.Entry> accounts, long now) {
        VaultHealth result = new VaultHealth();
        Map<String, Integer> counts = new HashMap<>();
        for (VaultStore.Entry entry : accounts) {
            counts.merge(entry.password, 1, Integer::sum);
        }
        for (VaultStore.Entry entry : accounts) {
            if (counts.get(entry.password) > 1) {
                result.reused.add(entry);
            }
            if (entry.password.codePointCount(0, entry.password.length()) < MIN_REVIEW_LENGTH) {
                result.shortPasswords.add(entry);
            }
            if (entry.passwordUpdated > 0 && now - entry.passwordUpdated >= REVIEW_AGE) {
                result.olderPasswords.add(entry);
            }
        }
        return result;
    }
}
