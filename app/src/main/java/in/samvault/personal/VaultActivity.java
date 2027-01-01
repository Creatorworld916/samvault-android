package in.samvault.personal;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.hardware.biometrics.BiometricManager;
import android.hardware.biometrics.BiometricPrompt;
import android.os.CancellationSignal;
import android.provider.Settings;
import android.text.TextUtils;
import android.content.pm.PackageManager;
import javax.crypto.Cipher;
import java.io.IOException;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextWatcher;
import android.text.method.PasswordTransformationMethod;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import android.window.OnBackInvokedDispatcher;

import java.io.InputStream;
import java.io.OutputStream;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.TreeSet;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import javax.crypto.AEADBadTagException;

public final class VaultActivity extends Activity {
    private static final int BATCH_SIZE = 50;
    private static final int BUTTON_INK = 0xff102020;
    private VaultTheme theme;
    private String folderFilter;
    private boolean favoritesOnly;
    private int visibleAccounts = BATCH_SIZE;
    private static final int EXPORT_REQUEST = 10;
    private static final int IMPORT_REQUEST = 11;
    private static final int LOGO_REQUEST = 12;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor();
    private final Runnable idleLock = this::lock;
    private VaultStore store;
    private VaultBiometrics biometrics;
    private PinAttempts pinAttempts;
    private VaultPreferences options;
    private CancellationSignal biometricPrompt;
    private Session session;
    private LinearLayout body;
    private ScrollView scroller;
    private AlertDialog dialog;
    private Runnable hideReveal;
    private Uri restoreUri;
    private String logoAccountId;
    private Uri logoUri;
    private byte[] exportSnapshot;
    private boolean foreground;
    private boolean topResumed;
    private boolean busy;
    private int generation;

    @Override
    public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        if (Build.VERSION.SDK_INT >= 31) {
            getWindow().setHideOverlayWindows(true);
        }
        if (Build.VERSION.SDK_INT >= 33) {
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                    OnBackInvokedDispatcher.PRIORITY_DEFAULT, () -> {
                        if (!handleBack()) {
                            finish();
                        }
                    });
        }
        store = new VaultStore(this);
        biometrics = new VaultBiometrics(this);
        pinAttempts = new PinAttempts(this);
        options = new VaultPreferences(this);
        applyTheme(options.theme());
        showGate("");
    }

    @Override
    protected void onResume() {
        super.onResume();
        foreground = true;
    }

    @Override
    protected void onPause() {
        foreground = false;
        super.onPause();
        lock();
    }

    @Override
    public void onTopResumedActivityChanged(boolean top) {
        super.onTopResumedActivityChanged(top);
        topResumed = top;
        if (!top && (session != null || busy)) {
            lock();
        }
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacks(idleLock);
        cancelReveal();
        super.onDestroy();
    }

    @Override
    public void onUserInteraction() {
        super.onUserInteraction();
        refreshIdleTimeout();
    }

    @Override
    @SuppressLint("GestureBackNavigation") // The platform callback handles API 33 and later.
    public void onBackPressed() {
        if (!handleBack()) {
            super.onBackPressed();
        }
    }

    private boolean handleBack() {
        if (session != null) {
            lock();
            return true;
        }
        if (restoreUri != null) {
            restoreUri = null;
            showGate("");
            return true;
        }
        return false;
    }

    private void lock() {
        generation++;
        folderFilter = null;
        favoritesOnly = false;
        visibleAccounts = BATCH_SIZE;
        if (biometricPrompt != null) {
            biometricPrompt.cancel();
            biometricPrompt = null;
        }
        handler.removeCallbacks(idleLock);
        cancelReveal();
        if (dialog != null) {
            dialog.dismiss();
            dialog = null;
        }
        if (session != null) {
            Arrays.fill(session.key, (byte) 0);
            session.entries.clear();
            session = null;
        }
        restoreUri = null;
        hideKeyboard();
        showGate("");
    }

    private void refreshIdleTimeout() {
        handler.removeCallbacks(idleLock);
        if (session != null) {
            handler.postDelayed(idleLock, options.millis(VaultPreferences.Timer.AUTO_LOCK));
        }
    }

    private void cancelReveal() {
        if (hideReveal != null) {
            handler.removeCallbacks(hideReveal);
            hideReveal = null;
        }
    }

    private enum Gate { CREATE, PIN, LEGACY, RESTORE }

    private void showGate(String message) {
        page();
        Gate gate = restoreUri != null ? Gate.RESTORE : !store.exists() ? Gate.CREATE
                : store.hasPin() ? Gate.PIN : Gate.LEGACY;
        addBrand();
        if (gate == Gate.PIN || gate == Gate.CREATE) addArtwork(false);
        boolean choose = gate == Gate.CREATE || gate == Gate.RESTORE;
        headline(gate == Gate.CREATE ? "Create your PIN" : gate == Gate.RESTORE ? "Restore backup"
                : gate == Gate.LEGACY ? "Upgrade your vault" : "Unlock your vault");
        paragraph(gate == Gate.CREATE ? "Choose six digits for this device."
                : gate == Gate.RESTORE ? "Use the backup’s passphrase and choose a new device PIN."
                : gate == Gate.LEGACY ? "Enter your old master passphrase once. Then choose a PIN."
                : "Enter your six-digit PIN.");
        TextView status = label(message, 14, theme.error, false);
        EditText phrase = gate == Gate.LEGACY || gate == Gate.RESTORE
                ? input(gate == Gate.LEGACY ? "Previous master passphrase" : "Backup passphrase", "", 256, true, false)
                : null;
        EditText pin = gate != Gate.LEGACY ? pinInput(choose ? "New PIN" : "Vault PIN") : null;
        EditText repeat = choose ? pinInput("Confirm PIN") : null;
        space(6);
        body.addView(status);
        Button submit = button(gate == Gate.CREATE ? "Create vault" : gate == Gate.RESTORE ? "Restore vault"
                : gate == Gate.LEGACY ? "Continue to PIN setup" : "Unlock with PIN", true, () -> {
            char[] code = pin == null ? new char[0] : chars(pin);
            char[] password = phrase == null ? new char[0] : chars(phrase);
            if (choose && !confirmedPin(code, repeat)) {
                status.setText(R.string.pin_confirmation_error);
                erase(code, password);
                return;
            }
            if (gate == Gate.PIN && code.length != 6) {
                status.setText(R.string.pin_required);
                erase(code, password);
                return;
            }
            if (phrase != null && password.length == 0) {
                status.setText(R.string.passphrase_required);
                erase(code, password);
                return;
            }
            if (gate == Gate.PIN && pinAttempts.secondsLeft() > 0) {
                status.setText(pinWaitMessage());
                erase(code, password);
                return;
            }
            if (pin != null) pin.setText("");
            if (repeat != null) repeat.setText("");
            if (phrase != null) phrase.setText("");
            hideKeyboard();
            authenticate(gate, code, password, restoreUri);
        });
        submit.setEnabled(!busy && biometricPrompt == null);
        if (busy && message.isEmpty()) {
            status.setText(R.string.working);
        }
        if (gate == Gate.PIN && biometrics.enabled()) {
            if (biometrics.available()) {
                button("Unlock with fingerprint", false, () -> fingerprint(false)).setEnabled(!busy && biometricPrompt == null);
            } else {
                space(8);
                paragraph("Fingerprint is unavailable. Unlock with your PIN.");
            }
        }
        if (gate == Gate.CREATE) {
            button("Restore from encrypted backup", false, this::pickBackup).setEnabled(!busy);
        }
        if (gate == Gate.RESTORE) {
            button("Cancel restore", false, () -> {
                restoreUri = null;
                showGate("");
            }).setEnabled(!busy);
        }
        space(12);
        button("About, privacy & data use", false, this::showAbout);
    }

    private String pinWaitMessage() {
        int seconds = (int) Math.max(1, pinAttempts.secondsLeft());
        return getResources().getQuantityString(R.plurals.pin_wait, seconds, seconds);
    }

    private EditText pinInput(String title) {
        EditText edit = input(title, "", 6, true, false);
        edit.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        edit.setTransformationMethod(PasswordTransformationMethod.getInstance());
        edit.setLetterSpacing(0.22f);
        edit.setTextSize(22);
        return edit;
    }

    private boolean confirmedPin(char[] code, EditText field) {
        char[] repeated = chars(field);
        try {
            return VaultCrypto.allowedPin(code) && Arrays.equals(code, repeated);
        } finally {
            erase(repeated);
        }
    }

    private static void erase(char[]... secrets) {
        for (char[] secret : secrets) {
            Arrays.fill(secret, (char) 0);
        }
    }

    private void authenticate(Gate gate, char[] pin, char[] passphrase, Uri restore) {
        busy = true;
        int attempt = ++generation;
        showGate("");
        WORKER.execute(() -> {
            Session opened = null;
            byte[] key = null;
            byte[] imported = null;
            String failure = "";
            try {
                if (gate == Gate.PIN) {
                    if (pinAttempts.secondsLeft() > 0) {
                        throw new IOException("PIN is temporarily limited");
                    }
                    pinAttempts.countAttempt();
                    key = store.openPin(pin);
                    opened = readSession(key);
                    pinAttempts.reset();
                } else if (gate == Gate.LEGACY) {
                    byte[] envelope = store.readPortable();
                    byte[] salt = VaultCrypto.readSalt(envelope);
                    key = VaultCrypto.derive(passphrase, salt);
                    opened = new Session(key, salt, VaultStore.decode(envelope, key));
                } else {
                    if (store.exists()) {
                        throw new IOException("A vault already exists");
                    }
                    List<VaultStore.Entry> entries = new ArrayList<>();
                    if (gate == Gate.RESTORE) {
                        byte[] envelope = readBackup(restore);
                        imported = VaultCrypto.derive(passphrase, VaultCrypto.readSalt(envelope));
                        entries = VaultStore.decode(envelope, imported);
                    }
                    byte[] salt = VaultCrypto.salt();
                    key = VaultCrypto.randomKey();
                    store.writePin(pin, key);
                    store.writePortable(VaultStore.encode(entries, key, salt));
                    opened = new Session(key, salt, entries);
                    pinAttempts.reset();
                }
                key = null;
            } catch (AEADBadTagException exception) {
                failure = gate == Gate.PIN ? "Incorrect PIN or damaged vault data." : "Wrong passphrase or damaged vault data.";
                if (gate == Gate.PIN && pinAttempts.secondsLeft() > 0) {
                    failure = pinWaitMessage();
                }
            } catch (Exception exception) {
                failure = gate == Gate.RESTORE ? "Couldn’t restore this backup."
                        : gate == Gate.CREATE ? "Couldn’t create the vault. Check available storage."
                        : "Couldn’t unlock. Your vault file was kept.";
            } finally {
                erase(pin, passphrase);
                if (key != null && opened == null) Arrays.fill(key, (byte) 0);
                if (imported != null) Arrays.fill(imported, (byte) 0);
            }
            Session completed = opened;
            String message = failure;
            handler.post(() -> finishAuthentication(attempt, completed, message, gate == Gate.LEGACY));
        });
    }

    private Session readSession(byte[] key) throws Exception {
        byte[] envelope = store.readPortable();
        return new Session(key, VaultCrypto.readSalt(envelope), VaultStore.decode(envelope, key));
    }

    private void finishAuthentication(int attempt, Session opened, String message, boolean migrate) {
        busy = false;
        if (isDestroyed() || !foreground || !topResumed || attempt != generation) {
            discard(opened);
            if (!isDestroyed() && session == null) showGate("");
            return;
        }
        if (opened == null) {
            showGate(message);
            return;
        }
        session = opened;
        restoreUri = null;
        refreshIdleTimeout();
        if (migrate) showMigration("");
        else if (logoUri != null) prepareLogo();
        else showAccounts("");
    }

    private void showMigration(String message) {
        page();
        addBrand();
        headline("Set your six-digit PIN");
        paragraph("Your saved accounts will stay in this vault.");
        EditText pin = pinInput("New PIN");
        EditText repeat = pinInput("Confirm PIN");
        TextView status = label(message, 14, theme.error, false);
        body.addView(status);
        button("Save PIN", true, () -> {
            if (busy) return;
            char[] code = chars(pin);
            if (!confirmedPin(code, repeat)) {
                status.setText(R.string.pin_confirmation_error);
                erase(code);
                return;
            }
            pin.setText("");
            repeat.setText("");
            hideKeyboard();
            Session current = session;
            byte[] key = current.key.clone();
            busy = true;
            status.setText(R.string.working);
            WORKER.execute(() -> {
                boolean saved = false;
                try {
                    store.writePin(code, key);
                    pinAttempts.reset();
                    saved = true;
                } catch (Exception ignored) {
                    // The existing vault remains readable with its original key.
                } finally {
                    erase(code);
                    Arrays.fill(key, (byte) 0);
                }
                boolean complete = saved;
                handler.post(() -> {
                    busy = false;
                    if (isDestroyed()) return;
                    if (session == current && foreground && topResumed) {
                        if (complete) showAccounts("");
                        else showMigration("Couldn’t save your PIN. Try again.");
                    } else if (session == null) showGate("");
                });
            });
        });
    }

    private void fingerprint(boolean enrolling) {
        if (busy || biometricPrompt != null || !biometrics.available()
                || (enrolling && session == null)) return;
        try {
            VaultBiometrics.Unlock unlock = enrolling ? null : biometrics.beginUnlock();
            Cipher cipher = enrolling ? biometrics.beginEnrollment() : unlock.cipher;
            CancellationSignal cancellation = new CancellationSignal();
            biometricPrompt = cancellation;
            int attempt = generation;
            BiometricPrompt prompt = new BiometricPrompt.Builder(this)
                    .setTitle(enrolling ? "Enable fingerprint unlock" : "Unlock SamVault")
                    .setSubtitle("Verify using a strong biometric on this device")
                    .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG)
                    .setNegativeButton("Cancel", getMainExecutor(), (window, which) -> {
                        if (biometricPrompt == cancellation) biometricPrompt = null;
                    })
                    .build();
            prompt.authenticate(new BiometricPrompt.CryptoObject(cipher), cancellation, getMainExecutor(),
                    new BiometricPrompt.AuthenticationCallback() {
                        @Override public void onAuthenticationError(int error, CharSequence text) {
                            if (biometricPrompt != cancellation) return;
                            biometricPrompt = null;
                            if (foreground && topResumed && !isDestroyed()) {
                                if (enrolling && session != null) showSettings();
                                else showGate("");
                                if (error != BiometricPrompt.BIOMETRIC_ERROR_USER_CANCELED
                                        && error != BiometricPrompt.BIOMETRIC_ERROR_CANCELED) {
                                    toast("Fingerprint unavailable. Use your PIN.");
                                }
                            }
                        }

                        @Override public void onAuthenticationSucceeded(BiometricPrompt.AuthenticationResult result) {
                            if (biometricPrompt != cancellation || attempt != generation) return;
                            biometricPrompt = null;
                            if (!foreground || !topResumed || isDestroyed()) return;
                            try {
                                Cipher authorized = result.getCryptoObject().getCipher();
                                if (enrolling && session != null) {
                                    biometrics.completeEnrollment(authorized, session.key);
                                    showSettings();
                                    toast("Fingerprint unlock enabled.");
                                } else if (!enrolling) {
                                    byte[] key = VaultBiometrics.completeUnlock(authorized, unlock.ciphertext);
                                    openWithBiometricKey(key, attempt);
                                }
                            } catch (Exception exception) {
                                toast("Fingerprint unavailable. Use your PIN.");
                                if (!enrolling) showGate("");
                            }
                        }
                    });
        } catch (Exception exception) {
            biometricPrompt = null;
            toast(enrolling ? "Couldn’t enable fingerprint unlock." : "Use your PIN, then re-enable fingerprint in Settings.");
        }
    }

    private void openWithBiometricKey(byte[] key, int attempt) {
        busy = true;
        showGate("");
        WORKER.execute(() -> {
            Session opened = null;
            try {
                opened = readSession(key);
                pinAttempts.reset();
            } catch (Exception exception) {
                Arrays.fill(key, (byte) 0);
            }
            Session completed = opened;
            handler.post(() -> finishAuthentication(attempt, completed,
                    "Fingerprint couldn’t open the vault. Try your PIN.", false));
        });
    }

    private void discard(Session opened) {
        if (opened != null) {
            Arrays.fill(opened.key, (byte) 0);
            opened.entries.clear();
        }
    }

    private void showAccounts(String query) {
        if (session == null) return;
        cancelReveal();
        page();
        LinearLayout actions = row();
        addWordmark(actions);
        spaceOnRow(actions, 6);
        addButton(actions, "Settings", false, this::showSettings);
        spaceOnRow(actions, 6);
        addButton(actions, "Lock", false, this::lock);
        body.addView(actions);
        space(14);
        addArtwork(true);
        addDashboardCounts();

        EditText search = input("Search vault", query, 320, false, false);
        search.setHint(R.string.search_hint);
        button("+ Add account", true, () -> editAccount(null));
        space(8);
        LinearLayout filters = row();
        Button favorites = addEqualButton(filters, favoritesOnly ? "★ Favorites" : "All accounts",
                favoritesOnly, () -> {
                    favoritesOnly = !favoritesOnly;
                    visibleAccounts = BATCH_SIZE;
                    showAccounts(search.getText().toString());
                });
        favorites.setContentDescription(favoritesOnly ? "Showing favorites. Switch to all accounts."
                : "Showing all accounts. Switch to favorites.");
        spaceOnRow(filters, 8);
        Button folder = addEqualButton(filters, folderFilter == null ? "Folders"
                : folderFilter.isEmpty() ? "Unfiled" : folderFilter, folderFilter != null,
                () -> chooseFolder(search.getText().toString()));
        folder.setSingleLine(true);
        folder.setEllipsize(TextUtils.TruncateAt.END);
        body.addView(filters);

        LinearLayout results = column();
        body.addView(results);
        renderResults(results, query);
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence value, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence value, int start, int before, int count) {
                refreshIdleTimeout();
                visibleAccounts = BATCH_SIZE;
                if (session != null) renderResults(results, value.toString());
            }
            @Override public void afterTextChanged(Editable value) {}
        });
    }

    private void addDashboardCounts() {
        int favorites = 0;
        for (VaultStore.Entry entry : session.entries) {
            if (entry.favorite) favorites++;
        }
        LinearLayout stats = row();
        stats.setBaselineAligned(false);
        stats.addView(statCard("Accounts", session.entries.size(), theme.accent),
                new LinearLayout.LayoutParams(0, -2, 1));
        spaceOnRow(stats, 8);
        stats.addView(statCard("Favorites", favorites, 0xffffc985),
                new LinearLayout.LayoutParams(0, -2, 1));
        body.addView(stats);
        button("Password health", false, this::showHealth);
    }

    private LinearLayout statCard(String title, int count, int color) {
        LinearLayout card = column();
        card.setPadding(dp(15), dp(10), dp(14), dp(12));
        card.setBackground(outlinedSurface(18));
        card.addView(label(String.valueOf(count), 25, color, true));
        card.addView(label(title, 13, theme.muted, false));
        return card;
    }

    private void chooseFolder(String query) {
        if (session == null) return;
        TreeSet<String> folders = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        for (VaultStore.Entry entry : session.entries) {
            if (!entry.folder.isEmpty()) folders.add(entry.folder);
        }
        List<String> choices = new ArrayList<>(folders);
        List<String> labels = new ArrayList<>();
        labels.add("All folders");
        labels.add("Unfiled");
        labels.addAll(choices);
        display(new AlertDialog.Builder(this).setTitle("Filter by folder")
                .setItems(labels.toArray(new String[0]), (prompt, index) -> {
                    if (session == null) return;
                    folderFilter = index == 0 ? null : index == 1 ? "" : choices.get(index - 2);
                    visibleAccounts = BATCH_SIZE;
                    showAccounts(query);
                }).setNegativeButton("Cancel", null));
    }

    private void renderResults(LinearLayout results, String query) {
        results.removeAllViews();
        String filter = query.trim().toLowerCase(Locale.ROOT);
        List<VaultStore.Entry> matches = new ArrayList<>();
        for (VaultStore.Entry entry : session.entries) {
            if (favoritesOnly && !entry.favorite) continue;
            if (folderFilter != null && !entry.folder.equalsIgnoreCase(folderFilter)) continue;
            if (entry.name.toLowerCase(Locale.ROOT).contains(filter)
                    || entry.user.toLowerCase(Locale.ROOT).contains(filter)
                    || entry.site.toLowerCase(Locale.ROOT).contains(filter)
                    || entry.folder.toLowerCase(Locale.ROOT).contains(filter)) {
                matches.add(entry);
            }
        }
        matches.sort(Comparator.comparing((VaultStore.Entry entry) -> !entry.favorite)
                .thenComparing(entry -> entry.name, String.CASE_INSENSITIVE_ORDER));
        if (matches.isEmpty()) {
            TextView empty = label(session.entries.isEmpty() ? "Add your first account to get started."
                    : "No accounts match these filters.", 15, theme.muted, false);
            empty.setPadding(dp(12), dp(16), dp(12), dp(16));
            results.addView(empty);
        }
        for (VaultStore.Entry entry : matches.subList(0, Math.min(matches.size(), visibleAccounts))) {
            String meta = entry.user.isEmpty() ? entry.site : entry.user;
            if (!entry.folder.isEmpty()) meta = meta.isEmpty() ? entry.folder : entry.folder + " · " + meta;
            addAccountRow(results, entry, meta);
        }
        if (visibleAccounts < matches.size()) {
            addButton(results, "Show more accounts", false, () -> {
                visibleAccounts += BATCH_SIZE;
                renderResults(results, query);
            });
        }
    }

    private void addAccountRow(LinearLayout parent, VaultStore.Entry entry, String meta) {
        LinearLayout tile = row();
        tile.setPadding(dp(11), dp(10), dp(11), dp(10));
        tile.setBackground(new RippleDrawable(ColorStateList.valueOf(0x33ffffff), outlinedSurface(17), null));
        tile.addView(AccountIcons.create(this, entry), new LinearLayout.LayoutParams(dp(44), dp(44)));
        spaceOnRow(tile, 12);
        LinearLayout names = column();
        TextView name = label(entry.name, 16, theme.text, true);
        name.setMaxLines(2);
        name.setEllipsize(TextUtils.TruncateAt.END);
        names.addView(name);
        if (!meta.isEmpty()) {
            TextView secondary = label(meta, 13, theme.muted, false);
            secondary.setMaxLines(1);
            secondary.setEllipsize(TextUtils.TruncateAt.END);
            names.addView(secondary);
        }
        tile.addView(names, new LinearLayout.LayoutParams(0, -2, 1));
        if (entry.favorite) {
            TextView star = label("★", 16, 0xffffc985, false);
            star.setContentDescription("Favorite");
            tile.addView(star);
            spaceOnRow(tile, 7);
        }
        tile.addView(label("›", 24, theme.accent, false));
        tile.setFocusable(true);
        tile.setFilterTouchesWhenObscured(true);
        tile.setOnClickListener(view -> {
            hideKeyboard();
            showAccount(entry);
        });
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.topMargin = dp(7);
        parent.addView(tile, params);
    }

    private void showHealth() {
        if (session == null) return;
        page();
        button("‹ Vault", false, () -> showAccounts(""));
        space(12);
        headline("Password health");
        paragraph("Check for repeats and short passwords in this vault. The review runs offline.");
        VaultHealth report = VaultHealth.inspect(session.entries, System.currentTimeMillis());
        button("Reused passwords · " + report.reused.size(), true, () ->
                showReview("Reused passwords", "These accounts share a password with another saved account.",
                        report.reused));
        button("Short passwords · " + report.shortPasswords.size(), false, () ->
                showReview("Short passwords", "These passwords have fewer than 15 characters.",
                        report.shortPasswords));
        button("Saved over a year ago · " + report.olderPasswords.size(), false, () ->
                showReview("Saved over a year ago", "Based on when the password was recorded in SamVault. Imported accounts may have no date.",
                        report.olderPasswords));
    }

    private void showReview(String title, String detail, List<VaultStore.Entry> entries) {
        if (session == null) return;
        page();
        button("‹ Password health", false, this::showHealth);
        space(12);
        headline(title);
        paragraph(detail);
        if (entries.isEmpty()) {
            space(12);
            paragraph("No accounts match this check.");
            return;
        }
        LinearLayout review = column();
        body.addView(review);
        showReviewRows(review, entries, BATCH_SIZE);
    }

    private void showReviewRows(LinearLayout parent, List<VaultStore.Entry> entries, int limit) {
        parent.removeAllViews();
        for (VaultStore.Entry entry : entries.subList(0, Math.min(limit, entries.size()))) {
            addAccountRow(parent, entry, entry.folder);
        }
        if (limit < entries.size()) {
            addButton(parent, "Show more accounts", false, () -> showReviewRows(parent, entries, limit + BATCH_SIZE));
        }
    }

    private void showAccount(VaultStore.Entry entry) {
        cancelReveal();
        page();
        button("‹ All accounts", false, () -> showAccounts(""));
        space(12);
        LinearLayout heading = row();
        heading.addView(AccountIcons.create(this, entry), new LinearLayout.LayoutParams(dp(54), dp(54)));
        spaceOnRow(heading, 12);
        TextView title = label(entry.name, 28, theme.text, true);
        title.setAccessibilityHeading(true);
        heading.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        body.addView(heading);
        if (!entry.folder.isEmpty()) readOnly("Folder", entry.folder);
        if (!entry.user.isEmpty()) {
            readOnly("Username or email", entry.user);
        }
        if (!entry.site.isEmpty()) {
            readOnly("Website", entry.site);
        }
        TextView password = readOnly("Password", "••••••••••••");
        password.setTypeface(Typeface.MONOSPACE);
        Button reveal = button(getString(R.string.password_show), true, () -> {});
        Runnable conceal = () -> {
            password.setText("••••••••••••");
            reveal.setText(R.string.password_show);
            hideReveal = null;
        };
        reveal.setOnClickListener(view -> {
            if (hideReveal != null) {
                cancelReveal();
                conceal.run();
            } else {
                password.setText(entry.password);
                reveal.setText(R.string.password_hide);
                hideReveal = conceal;
                handler.postDelayed(hideReveal, options.millis(VaultPreferences.Timer.REVEAL));
            }
        });
        if (!entry.notes.isEmpty()) {
            readOnly("Notes", entry.notes);
        }
        button("Edit account", false, () -> {
            cancelReveal();
            editAccount(entry);
        });
        button(entry.favorite ? "Remove from favorites" : "Add to favorites", false,
                () -> replaceEntry(entry, entry.withFavorite(!entry.favorite)));
        button("Choose account logo", false, () -> pickLogo(entry));
        if (!entry.logo.isEmpty()) {
            button("Use automatic logo", false, () -> saveLogo(entry, ""));
        }
        button("Delete account", false, () -> confirmDelete(entry));
    }

    private void editAccount(VaultStore.Entry entry) {
        page();
        headline(entry == null ? "Add account" : "Edit account");
        EditText name = input("Account name", entry == null ? "" : entry.name, 120, false, false);
        EditText user = input("Username or email", entry == null ? "" : entry.user, 320, false, false);
        EditText password = input("Password", entry == null ? "" : entry.password, 1024, true, false);
        button("Password generator", false, () -> showGenerator(password));
        EditText folder = input("Folder (optional)", entry == null ? "" : entry.folder, 40, false, false);
        EditText site = input("Website (optional)", entry == null ? "" : entry.site, 512, false, false);
        EditText notes = input("Notes (optional)", entry == null ? "" : entry.notes, 1600, false, true);
        button("Save account", true, () -> {
            String secret = password.getText().toString();
            long updatedAt = entry != null && entry.password.equals(secret)
                    ? entry.passwordUpdated : System.currentTimeMillis();
            VaultStore.Entry updated = new VaultStore.Entry(entry == null ? UUID.randomUUID().toString() : entry.id,
                    name.getText().toString().trim(), user.getText().toString().trim(),
                    secret, site.getText().toString().trim(), notes.getText().toString(),
                    entry == null ? "" : entry.logo, folder.getText().toString().trim(),
                    entry != null && entry.favorite, updatedAt);
            if (!updated.valid()) {
                toast("Enter an account name and password.");
                return;
            }
            List<VaultStore.Entry> revised = new ArrayList<>(session.entries);
            if (entry != null) {
                revised.remove(entry);
            }
            revised.add(updated);
            if (revised.size() > VaultStore.MAX_ENTRIES) {
                toast("Your vault has reached 1,000 accounts.");
                return;
            }
            if (persist(revised)) {
                hideKeyboard();
                showAccount(updated);
            }
        });
        button("Cancel", false, () -> {
            hideKeyboard();
            if (entry == null) {
                showAccounts("");
            } else {
                showAccount(entry);
            }
        });
    }

    private void showGenerator(EditText destination) {
        LinearLayout form = column();
        form.setPadding(dp(22), dp(6), dp(22), dp(12));
        form.addView(label("Length", 14, theme.text, true));
        RadioGroup choices = new RadioGroup(this);
        int[] lengths = {12, 16, 22, 32, 64};
        for (int length : lengths) {
            RadioButton option = new RadioButton(this);
            option.setId(View.generateViewId());
            option.setText(String.valueOf(length));
            option.setTag(length);
            choices.addView(option);
            if (length == 22) choices.check(option.getId());
        }
        form.addView(choices);
        CheckBox symbols = new CheckBox(this);
        symbols.setText(R.string.generator_symbols);
        symbols.setChecked(true);
        form.addView(symbols);
        display(new AlertDialog.Builder(this).setTitle("Generate password").setView(form)
                .setNegativeButton("Cancel", null).setPositiveButton("Use password", (prompt, which) -> {
                    if (session == null || !destination.isAttachedToWindow()) return;
                    View selected = choices.findViewById(choices.getCheckedRadioButtonId());
                    int length = (Integer) selected.getTag();
                    destination.setText(VaultCrypto.generatePassword(length, symbols.isChecked()));
                }));
    }

    private void pickLogo(VaultStore.Entry entry) {
        if (busy) return;
        try {
            startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT)
                    .addCategory(Intent.CATEGORY_OPENABLE).setType("image/*"), LOGO_REQUEST);
            logoAccountId = entry.id;
        } catch (android.content.ActivityNotFoundException exception) {
            toast("No photo picker is available.");
        }
    }

    private void prepareLogo() {
        Uri chosen = logoUri;
        String id = logoAccountId;
        logoUri = null;
        logoAccountId = null;
        VaultStore.Entry target = session.entries.stream().filter(entry -> entry.id.equals(id)).findFirst().orElse(null);
        showAccounts("");
        if (target == null) return;
        int attempt = generation;
        WORKER.execute(() -> {
            String image;
            try (InputStream input = getContentResolver().openInputStream(chosen)) {
                image = AccountIcons.prepareCustom(VaultStore.readBounded(input, 8 * 1024 * 1024));
            } catch (Exception exception) {
                image = null;
            }
            String logo = image;
            handler.post(() -> {
                if (attempt != generation || session == null || isDestroyed()) return;
                if (logo == null) {
                    toast("Couldn’t read the logo. Try a smaller image.");
                } else if (session.entries.contains(target)) {
                    display(new AlertDialog.Builder(this).setTitle("Save custom logo?")
                            .setMessage(target.name)
                            .setNegativeButton("Cancel", null)
                            .setPositiveButton("Save logo", (prompt, option) -> saveLogo(target, logo)));
                }
            });
        });
    }

    private void saveLogo(VaultStore.Entry entry, String logo) {
        replaceEntry(entry, entry.withLogo(logo));
    }

    private void replaceEntry(VaultStore.Entry entry, VaultStore.Entry updated) {
        if (session == null) return;
        List<VaultStore.Entry> revised = new ArrayList<>(session.entries);
        int index = revised.indexOf(entry);
        if (index < 0) return;
        revised.set(index, updated);
        if (persist(revised)) showAccount(updated);
    }

    private void confirmDelete(VaultStore.Entry entry) {
        if (hideReveal != null) {
            Runnable conceal = hideReveal;
            cancelReveal();
            conceal.run();
        }
        display(new AlertDialog.Builder(this).setTitle("Delete account?")
                .setMessage("This removes the account from this device’s current vault. Existing backup files keep their saved copies.")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Delete", (prompt, choice) -> {
                    if (session == null) {
                        return;
                    }
                    List<VaultStore.Entry> revised = new ArrayList<>(session.entries);
                    revised.remove(entry);
                    if (persist(revised)) {
                        showAccounts("");
                    }
                }));
    }

    private boolean persist(List<VaultStore.Entry> entries) {
        try {
            store.writePortable(VaultStore.encode(entries, session.key, session.salt));
            session.entries = entries;
            refreshIdleTimeout();
            return true;
        } catch (Exception exception) {
            lock();
            toast("Couldn’t verify the save. Unlock to check your vault.");
            return false;
        }
    }

    private void exportBackup() {
        if (exportSnapshot != null || busy || session == null) return;
        page();
        button("‹ Settings", false, this::showSettings);
        space(12);
        headline("Export encrypted backup");
        paragraph("Choose a separate backup passphrase of at least 14 characters. You’ll need it to restore this file on another phone.");
        EditText phrase = input("Backup passphrase", "", 256, true, false);
        EditText confirm = input("Confirm passphrase", "", 256, true, false);
        TextView status = label("", 14, theme.error, false);
        body.addView(status);
        Button submit = button("Choose where to save", true, () -> prepareExport(phrase, confirm, status));
        submit.setEnabled(!busy);
    }

    private void prepareExport(EditText phrase, EditText confirm, TextView status) {
        if (busy || session == null) return;
        char[] passphrase = chars(phrase);
        char[] repeated = chars(confirm);
        boolean valid = Character.codePointCount(passphrase, 0, passphrase.length) >= 14
                && Arrays.equals(passphrase, repeated);
        erase(repeated);
        if (!valid) {
            erase(passphrase);
            status.setText(R.string.backup_confirmation_error);
            return;
        }
        phrase.setText("");
        confirm.setText("");
        hideKeyboard();
        busy = true;
        int attempt = generation;
        status.setText(R.string.working);
        List<VaultStore.Entry> entries = new ArrayList<>(session.entries);
        WORKER.execute(() -> {
            byte[] payload = null;
            byte[] key = null;
            try {
                byte[] salt = VaultCrypto.salt();
                key = VaultCrypto.derive(passphrase, salt);
                payload = VaultStore.encode(entries, key, salt);
            } catch (Exception ignored) {
                // Existing vault is unaffected by an export error.
            } finally {
                erase(passphrase);
                entries.clear();
                if (key != null) Arrays.fill(key, (byte) 0);
            }
            byte[] snapshot = payload;
            handler.post(() -> finishExport(attempt, snapshot, status));
        });
    }

    private void finishExport(int attempt, byte[] snapshot, TextView status) {
        busy = false;
        if (attempt != generation || !foreground || !topResumed || session == null
                || !status.isAttachedToWindow()) {
            if (session == null && foreground && !isDestroyed()) showGate("");
            return;
        }
        if (snapshot == null) {
            status.setText(R.string.backup_export_error);
            return;
        }
        try {
            exportSnapshot = snapshot;
            Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT)
                    .addCategory(Intent.CATEGORY_OPENABLE).setType("application/octet-stream")
                    .putExtra(Intent.EXTRA_TITLE, "SamVault-backup-" + java.time.LocalDate.now() + ".svault");
            startActivityForResult(intent, EXPORT_REQUEST);
        } catch (android.content.ActivityNotFoundException exception) {
            exportSnapshot = null;
            status.setText(R.string.backup_destination_error);
        }
    }

    private void pickBackup() {
        try {
            startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT)
                    .addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), IMPORT_REQUEST);
        } catch (android.content.ActivityNotFoundException exception) {
            toast("No document picker is available.");
        }
    }

    private byte[] readBackup(Uri uri) throws Exception {
        try (InputStream input = getContentResolver().openInputStream(uri)) {
            return VaultStore.readBounded(input, VaultCrypto.MAX_ENVELOPE);
        }
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        Uri uri = result == RESULT_OK && data != null ? data.getData() : null;
        if (request == IMPORT_REQUEST && uri != null && !store.exists()) {
            restoreUri = uri;
            showGate("");
        }
        if (request == LOGO_REQUEST) {
            if (uri != null && logoAccountId != null) {
                logoUri = uri;
                if (session != null && foreground && topResumed) prepareLogo();
                else showGate("Unlock to apply your selected logo.");
            } else {
                logoAccountId = null;
            }
        }
        if (request == EXPORT_REQUEST) {
            byte[] bytes = exportSnapshot;
            exportSnapshot = null;
            if (uri != null && bytes == null) {
                toast("Backup expired. Unlock SamVault and export again.");
            }
            if (uri != null && bytes != null) {
                WORKER.execute(() -> sendBackup(uri, bytes));
            }
        }
    }

    private void sendBackup(Uri destination, byte[] payload) {
        String result;
        try (OutputStream output = getContentResolver().openOutputStream(destination, "wt")) {
            if (output == null) {
                throw new java.io.IOException("Backup destination unavailable");
            }
            output.write(payload);
            result = "Encrypted backup saved.";
        } catch (Exception exception) {
            result = "Backup failed. Choose a new destination and export again.";
        }
        String status = result;
        handler.post(() -> {
            if (!isDestroyed()) {
                toast(status);
            }
        });
    }

    private void showSettings() {
        page();
        button("‹ My vault", false, () -> showAccounts(""));
        space(12);
        headline("Settings");

        sectionTitle("Appearance");
        button("Theme · " + theme.title, false, this::chooseTheme);
        sectionTitle("Unlock");
        addFingerprintSettings();
        button("Change six-digit PIN", false, () -> showChangePin(""));

        sectionTitle("Privacy controls");
        VaultPreferences.Timer idle = VaultPreferences.Timer.AUTO_LOCK;
        VaultPreferences.Timer reveal = VaultPreferences.Timer.REVEAL;
        button(getString(R.string.auto_lock_setting, duration(options.seconds(idle))), false,
                () -> chooseTimer(idle, R.string.auto_lock_title));
        button(getString(R.string.reveal_setting, duration(options.seconds(reveal))), false,
                () -> chooseTimer(reveal, R.string.reveal_title));
        space(6);
        paragraph("The vault also locks when you leave the app.");

        sectionTitle("Backup & app information");
        button("Export encrypted backup", false, this::exportBackup);
        button("About, privacy & data use", false, this::showAbout);
        space(14);
        paragraph("SamVault " + appVersion() + "  •  Built by SANDEEP KUMAR");
    }

    private void chooseTheme() {
        VaultTheme[] themes = VaultTheme.values();
        String[] labels = new String[themes.length];
        for (int index = 0; index < themes.length; index++) labels[index] = themes[index].title;
        display(new AlertDialog.Builder(this).setTitle("Appearance")
                .setSingleChoiceItems(labels, theme.ordinal(), (prompt, selection) -> {
                    if (session == null) return;
                    options.setTheme(themes[selection]);
                    applyTheme(themes[selection]);
                    prompt.dismiss();
                    showSettings();
                }).setNegativeButton("Cancel", null));
    }

    private void applyTheme(VaultTheme selected) {
        theme = selected;
        getWindow().setStatusBarColor(theme.background);
        getWindow().setNavigationBarColor(theme.background);
    }

    private void sectionTitle(String text) {
        space(14);
        TextView title = label(text, 18, theme.text, true);
        title.setAccessibilityHeading(true);
        body.addView(title);
    }

    private void addFingerprintSettings() {
        int status = biometrics.status();
        boolean enabled = biometrics.enabled();
        if (enabled) {
            readOnly("Fingerprint unlock", status == BiometricManager.BIOMETRIC_SUCCESS
                    ? "Enabled" : "Set up, currently unavailable");
            button("Turn off fingerprint unlock", false, () -> {
                try {
                    biometrics.disable();
                    showSettings();
                } catch (Exception exception) {
                    toast("Couldn’t turn off fingerprint unlock.");
                }
            });
        } else {
            readOnly("Fingerprint unlock", "Off");
            if (status == BiometricManager.BIOMETRIC_SUCCESS) {
                button("Set up fingerprint unlock", true, () -> fingerprint(true));
            }
        }
        if (status == BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED) {
            button("Enroll fingerprint in Android", false, this::enrollInAndroid);
        } else if (status != BiometricManager.BIOMETRIC_SUCCESS) {
            space(6);
            paragraph(status == BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE
                    ? "This device doesn’t offer a strong biometric. Unlock with your PIN."
                    : "Android couldn’t start biometric authentication. Use your PIN and check Android’s security settings.");
        }
    }

    private void enrollInAndroid() {
        try {
            startActivity(new Intent(Settings.ACTION_BIOMETRIC_ENROLL)
                    .putExtra(Settings.EXTRA_BIOMETRIC_AUTHENTICATORS_ALLOWED,
                            BiometricManager.Authenticators.BIOMETRIC_STRONG));
        } catch (android.content.ActivityNotFoundException unavailable) {
            try {
                startActivity(new Intent(Settings.ACTION_SECURITY_SETTINGS));
            } catch (android.content.ActivityNotFoundException ignored) {
                toast("Open Android Settings and search for Fingerprint.");
            }
        }
    }

    private void chooseTimer(VaultPreferences.Timer timer, int titleRes) {
        if (session == null || busy) return;
        int active = options.seconds(timer);
        int selected = 0;
        String[] labels = new String[timer.choices.length];
        for (int index = 0; index < labels.length; index++) {
            int seconds = timer.choices[index];
            labels[index] = duration(seconds);
            if (active == seconds) selected = index;
        }
        display(new AlertDialog.Builder(this).setTitle(titleRes)
                .setSingleChoiceItems(labels, selected, (prompt, index) -> {
                    if (session == null) return;
                    options.set(timer, timer.choices[index]);
                    prompt.dismiss();
                    refreshIdleTimeout();
                    showSettings();
                }).setNegativeButton("Cancel", null));
    }

    private String duration(int seconds) {
        if (seconds % 60 == 0) {
            int minutes = seconds / 60;
            return getResources().getQuantityString(R.plurals.duration_minutes, minutes, minutes);
        }
        return getResources().getQuantityString(R.plurals.duration_seconds, seconds, seconds);
    }

    private void showChangePin(String message) {
        if (session == null) return;
        page();
        button("‹ Settings", false, this::showSettings);
        space(12);
        headline("Change six-digit PIN");
        paragraph("Enter your current PIN, then choose a new one.");
        EditText current = pinInput("Current PIN");
        EditText next = pinInput("New PIN");
        EditText confirmation = pinInput("Confirm new PIN");
        TextView status = label(message, 14, theme.error, false);
        body.addView(status);
        button("Save new PIN", true, () -> {
            if (busy || session == null) return;
            char[] previous = chars(current);
            char[] replacement = chars(next);
            if (previous.length != 6 || !confirmedPin(replacement, confirmation)) {
                status.setText(R.string.change_pin_requirements);
                erase(previous, replacement);
                return;
            }
            if (Arrays.equals(previous, replacement)) {
                status.setText(R.string.change_pin_different);
                erase(previous, replacement);
                return;
            }
            if (pinAttempts.secondsLeft() > 0) {
                status.setText(pinWaitMessage());
                erase(previous, replacement);
                return;
            }
            current.setText("");
            next.setText("");
            confirmation.setText("");
            hideKeyboard();
            status.setText(R.string.working);
            changePin(previous, replacement);
        }).setEnabled(!busy);
    }

    private void changePin(char[] previous, char[] replacement) {
        Session active = session;
        byte[] verifiedSessionKey = active.key.clone();
        busy = true;
        WORKER.execute(() -> {
            byte[] key = null;
            String failure = null;
            try {
                if (pinAttempts.secondsLeft() > 0) {
                    failure = pinWaitMessage();
                } else {
                    pinAttempts.countAttempt();
                    key = store.openPin(previous);
                    if (!MessageDigest.isEqual(verifiedSessionKey, key)) {
                        throw new IOException("PIN does not match this vault");
                    }
                    store.writePin(replacement, key);
                    pinAttempts.reset();
                }
            } catch (AEADBadTagException exception) {
                failure = pinAttempts.secondsLeft() > 0 ? pinWaitMessage() : "Current PIN is incorrect.";
            } catch (Exception exception) {
                failure = "Couldn’t change the PIN. Try again.";
            } finally {
                erase(previous, replacement);
                Arrays.fill(verifiedSessionKey, (byte) 0);
                if (key != null) Arrays.fill(key, (byte) 0);
            }
            String result = failure;
            handler.post(() -> {
                busy = false;
                if (isDestroyed()) return;
                if (session != active || !foreground || !topResumed) {
                    if (session == null) showGate("");
                    return;
                }
                if (result == null) {
                    lock();
                    toast("PIN changed. Use your new PIN to unlock.");
                } else {
                    showChangePin(result);
                }
            });
        });
    }

    private String appVersion() {
        try {
            return getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (PackageManager.NameNotFoundException exception) {
            return "3.0.0";
        }
    }

    private void showAbout() {
        boolean unlocked = session != null;
        page();
        button("‹ Back", false, () -> {
            if (unlocked && session != null) showSettings();
            else showGate("");
        });
        space(8);
        addBrand();
        headline("About SamVault");
        paragraph("Version " + appVersion() + "  •  Built by SANDEEP KUMAR");
        readOnly("Privacy policy", "Account details, folders, favorites, password update dates and custom logos are encrypted and stored on this device. SamVault has no account registration, ads, analytics or internet permission.");
        readOnly("Data use", "Your entries are used to organize and review saved accounts. The password health review runs on this device. PIN verification and failed attempt delays run on the device. Android checks your fingerprint or other eligible strong biometric. SamVault never receives or stores its template.");
        readOnly("Backups & sharing", "An encrypted backup is created only when you export it. It uses a separate passphrase. The storage provider you choose may sync that file. Built-in logos are matched offline. A custom logo uses a resized copy of an image you select.");
        readOnly("Retention & deletion", "You can delete individual accounts from the vault. Clearing app data or uninstalling removes the device copy. Delete exported backup files through their storage provider. If you forget your PIN and can’t unlock with biometrics, you’ll need your encrypted backup and its passphrase to recover your entries.");
    }

    private void display(AlertDialog.Builder builder) {
        dialog = builder.create();
        if (dialog.getWindow() != null) {
            dialog.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
            if (Build.VERSION.SDK_INT >= 31) {
                dialog.getWindow().setHideOverlayWindows(true);
            }
        }
        AlertDialog opened = dialog;
        dialog.setOnDismissListener(closed -> {
            if (dialog == opened) dialog = null;
        });
        dialog.show();
    }

    private void page() {
        scroller = new ScrollView(this);
        scroller.setFillViewport(true);
        scroller.setBackgroundColor(theme.background);
        scroller.setClipToPadding(false);
        scroller.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
        scroller.setImportantForContentCapture(View.IMPORTANT_FOR_CONTENT_CAPTURE_NO_EXCLUDE_DESCENDANTS);
        scroller.setOnApplyWindowInsetsListener((view, insets) -> {
            android.graphics.Insets edges = insets.getInsets(WindowInsets.Type.systemBars()
                    | WindowInsets.Type.displayCutout() | WindowInsets.Type.ime());
            if (Build.VERSION.SDK_INT >= 35) {
                view.setPadding(edges.left, edges.top, edges.right, edges.bottom);
            }
            return insets;
        });
        body = column();
        body.setPadding(dp(22), dp(26), dp(22), dp(28));
        body.setFocusableInTouchMode(true);
        body.setSaveFromParentEnabled(false);
        scroller.addView(body, new ScrollView.LayoutParams(-1, -2));
        setContentView(scroller);
        body.requestFocus();
        scroller.requestApplyInsets();
    }

    private void addBrand() {
        LinearLayout brand = row();
        addWordmark(brand);
        body.addView(brand);
        space(16);
    }

    private void addWordmark(LinearLayout brand) {
        ImageView icon = new ImageView(this);
        icon.setImageResource(R.drawable.mark);
        icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        brand.addView(icon, new LinearLayout.LayoutParams(dp(34), dp(34)));
        spaceOnRow(brand, 9);
        TextView title = label("SamVault", 22, theme.text, true);
        title.setMaxLines(1);
        title.setEllipsize(TextUtils.TruncateAt.END);
        brand.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
    }

    private void addArtwork(boolean dashboard) {
        android.widget.FrameLayout hero = new android.widget.FrameLayout(this);
        hero.setBackground(gradient(theme.heroStart, theme.heroEnd, 23));
        hero.setClipToOutline(true);
        hero.addView(new VaultArtwork(this, dashboard, theme), new android.widget.FrameLayout.LayoutParams(-1, -1));
        if (dashboard) {
            LinearLayout labels = column();
            TextView title = label("My vault", 30, theme.text, true);
            title.setAccessibilityHeading(true);
            title.setMaxLines(1);
            title.setEllipsize(TextUtils.TruncateAt.END);
            labels.addView(title);
            TextView subtitle = label("Offline password manager", 13, theme.muted, false);
            labels.addView(subtitle);
            android.widget.FrameLayout.LayoutParams placement = new android.widget.FrameLayout.LayoutParams(
                    -2, -2, Gravity.CENTER_VERTICAL | Gravity.START);
            placement.setMarginStart(dp(19));
            hero.addView(labels, placement);
        }
        body.addView(hero, new LinearLayout.LayoutParams(-1, dp(dashboard ? 122 : 140)));
        space(18);
    }

    private void headline(String title) {
        TextView view = label(title, 32, theme.text, true);
        view.setAccessibilityHeading(true);
        body.addView(view);
        space(8);
    }

    private void paragraph(String text) {
        body.addView(label(text, 16, theme.muted, false));
    }

    private TextView readOnly(String title, String value) {
        space(8);
        LinearLayout card = column();
        card.setBackground(outlinedSurface(16));
        card.setPadding(dp(16), dp(12), dp(16), dp(14));
        card.addView(label(title, 13, theme.muted, true));
        TextView text = label(value, 18, theme.text, false);
        text.setPadding(0, dp(4), 0, 0);
        card.addView(text);
        body.addView(card);
        return text;
    }

    private EditText input(String title, String value, int limit, boolean password, boolean multiline) {
        space(10);
        TextView label = label(title, 14, theme.muted, true);
        EditText edit = new EditText(this);
        edit.setId(View.generateViewId());
        label.setLabelFor(edit.getId());
        body.addView(label);
        edit.setSaveEnabled(false);
        edit.setTextColor(theme.text);
        edit.setTextSize(16);
        edit.setHintTextColor(theme.muted);
        edit.setBackground(outlinedSurface(13));
        edit.setPadding(dp(14), dp(10), dp(14), dp(10));
        edit.setMinHeight(dp(49));
        edit.setInputType(InputType.TYPE_CLASS_TEXT | (password ? InputType.TYPE_TEXT_VARIATION_PASSWORD
                : InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS) | (multiline ? InputType.TYPE_TEXT_FLAG_MULTI_LINE : 0));
        edit.setImeOptions(android.view.inputmethod.EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
        edit.setSingleLine(!multiline);
        if (password) {
            edit.setTransformationMethod(PasswordTransformationMethod.getInstance());
            edit.setLongClickable(false);
        }
        edit.setFilters(new InputFilter[]{new InputFilter.LengthFilter(limit)});
        edit.setText(value);
        edit.setFilterTouchesWhenObscured(true);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.topMargin = dp(4);
        body.addView(edit, params);
        return edit;
    }

    private Button button(String title, boolean primary, Runnable action) {
        return addButton(body, title, primary, action);
    }

    private Button addButton(LinearLayout parent, String title, boolean primary, Runnable action) {
        Button button = new Button(this);
        button.setText(title);
        button.setAllCaps(false);
        button.setTextSize(15);
        button.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        button.setTextColor(primary ? BUTTON_INK : theme.text);
        button.setMinHeight(dp(48));
        button.setPadding(dp(14), dp(8), dp(14), dp(8));
        button.setBackground(new RippleDrawable(ColorStateList.valueOf(0x35ffffff),
                primary ? gradient(theme.accent, theme.accentEnd, 14) : outlinedSurface(15), null));
        button.setFilterTouchesWhenObscured(true);
        button.setOnClickListener(view -> action.run());
        boolean horizontal = parent.getOrientation() == LinearLayout.HORIZONTAL;
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(horizontal ? -2 : -1, -2);
        if (!horizontal) {
            params.topMargin = dp(8);
        }
        parent.addView(button, params);
        return button;
    }

    private Button addEqualButton(LinearLayout parent, String title, boolean primary, Runnable action) {
        Button button = addButton(parent, title, primary, action);
        button.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1));
        return button;
    }

    private LinearLayout column() {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        return layout;
    }

    private LinearLayout row() {
        LinearLayout layout = new LinearLayout(this);
        layout.setGravity(Gravity.CENTER_VERTICAL);
        return layout;
    }

    private TextView label(String text, int size, int color, boolean bold) {
        TextView label = new TextView(this);
        label.setText(text);
        label.setTextSize(size);
        label.setTextColor(color);
        label.setTypeface(Typeface.DEFAULT, bold ? Typeface.BOLD : Typeface.NORMAL);
        return label;
    }

    private GradientDrawable outlinedSurface(int radius) {
        GradientDrawable background = new GradientDrawable();
        background.setColor(theme.surface);
        background.setCornerRadius(dp(radius));
        background.setStroke(dp(1), theme.outline);
        return background;
    }

    private GradientDrawable gradient(int start, int end, int radius) {
        GradientDrawable background = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{start, end});
        background.setCornerRadius(dp(radius));
        return background;
    }

    private void spaceOnRow(LinearLayout parent, int width) {
        parent.addView(new View(this), new LinearLayout.LayoutParams(dp(width), 1));
    }

    private void space(int height) {
        body.addView(new View(this), new LinearLayout.LayoutParams(1, dp(height)));
    }

    private int dp(int size) {
        return Math.round(size * getResources().getDisplayMetrics().density);
    }

    private void toast(String message) {
        Toast.makeText(this, message, Toast.LENGTH_LONG).show();
    }

    private void hideKeyboard() {
        View focus = getCurrentFocus();
        if (focus != null) {
            getSystemService(InputMethodManager.class).hideSoftInputFromWindow(focus.getWindowToken(), 0);
        }
    }

    private char[] chars(EditText field) {
        Editable text = field.getText();
        char[] value = new char[text.length()];
        text.getChars(0, text.length(), value, 0);
        return value;
    }

    private static final class Session {
        final byte[] key;
        final byte[] salt;
        List<VaultStore.Entry> entries;

        Session(byte[] key, byte[] salt, List<VaultStore.Entry> entries) {
            this.key = key;
            this.salt = salt;
            this.entries = entries;
        }
    }
}
