package in.samvault.personal;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.SystemClock;
import android.provider.Settings;
import java.io.IOException;

final class PinAttempts {
    private final SharedPreferences preferences;
    private final int boot;

    PinAttempts(Context context) {
        preferences = context.getSharedPreferences("unlock_attempts", Context.MODE_PRIVATE);
        int bootCount;
        try {
            bootCount = Settings.Global.getInt(context.getContentResolver(), Settings.Global.BOOT_COUNT, -1);
        } catch (SecurityException unavailable) {
            bootCount = -1;
        }
        boot = bootCount;
    }

    long secondsLeft() {
        long deadline = preferences.getLong("elapsed", 0);
        if (deadline == 0) {
            return 0;
        }
        long remaining = boot >= 0 && boot == preferences.getInt("boot", -1)
                ? deadline - SystemClock.elapsedRealtime()
                : preferences.getLong("wall", 0) - System.currentTimeMillis();
        return Math.min(300, Math.max(0, (remaining + 999) / 1000));
    }

    void countAttempt() throws IOException {
        int tries = Math.min(10, preferences.getInt("attempts", 0) + 1);
        long delay = tries < 5 ? 0 : Math.min(300_000L, 15_000L << (tries - 5));
        if (!preferences.edit().putInt("attempts", tries).putInt("boot", boot)
                .putLong("elapsed", delay == 0 ? 0 : SystemClock.elapsedRealtime() + delay)
                .putLong("wall", delay == 0 ? 0 : System.currentTimeMillis() + delay).commit()) {
            throw new IOException("PIN attempt could not be recorded");
        }
    }

    void reset() {
        preferences.edit().clear().apply();
    }
}
