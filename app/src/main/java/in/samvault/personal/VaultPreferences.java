package in.samvault.personal;

import android.content.Context;
import android.content.SharedPreferences;

final class VaultPreferences {
    static final int DEFAULT_AUTO_LOCK_SECONDS = 90;
    static final int DEFAULT_REVEAL_SECONDS = 20;

    enum Timer {
        AUTO_LOCK("auto_lock", DEFAULT_AUTO_LOCK_SECONDS, new int[]{30, 60, 90, 180, 300}),
        REVEAL("password_reveal", DEFAULT_REVEAL_SECONDS, new int[]{10, 20, 30});

        final String key;
        final int fallback;
        final int[] choices;

        Timer(String key, int fallback, int[] choices) {
            this.key = key;
            this.fallback = fallback;
            this.choices = choices;
        }

        boolean supports(int seconds) {
            for (int choice : choices) {
                if (seconds == choice) return true;
            }
            return false;
        }
    }

    private final SharedPreferences preferences;

    VaultPreferences(Context context) {
        preferences = context.getSharedPreferences("vault_options", Context.MODE_PRIVATE);
    }

    VaultTheme theme() {
        return VaultTheme.fromName(preferences.getString("theme", ""));
    }

    void setTheme(VaultTheme theme) {
        preferences.edit().putString("theme", theme.name()).apply();
    }

    int seconds(Timer timer) {
        int value = preferences.getInt(timer.key, timer.fallback);
        return timer.supports(value) ? value : timer.fallback;
    }

    long millis(Timer timer) {
        return seconds(timer) * 1000L;
    }

    void set(Timer timer, int seconds) {
        if (!timer.supports(seconds)) {
            throw new IllegalArgumentException("Unsupported vault timer");
        }
        preferences.edit().putInt(timer.key, seconds).apply();
    }

}
