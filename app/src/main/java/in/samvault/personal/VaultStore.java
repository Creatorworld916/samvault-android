package in.samvault.personal;

import android.content.Context;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.AtomicFile;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import org.json.JSONArray;
import org.json.JSONObject;

final class VaultStore {
    static final int MAX_ENTRIES = 1000;
    static final int MAX_LOGO_TEXT = 12_288;
    private static final String KEY_ALIAS = "samvault.local.v1";
    private static final int LOCAL_NONCE_LENGTH = 12;
    private final AtomicFile file;
    private final AtomicFile pin;

    VaultStore(Context context) {
        file = new AtomicFile(new File(context.getNoBackupFilesDir(), "accounts.sv"));
        pin = new AtomicFile(new File(context.getNoBackupFilesDir(), "pin.sv"));
    }

    boolean exists() {
        return exists(file);
    }

    private static boolean exists(AtomicFile atomicFile) {
        File base = atomicFile.getBaseFile();
        return base.exists() || new File(base.getPath() + ".bak").exists();
    }

    boolean hasPin() {
        return exists() && exists(pin);
    }

    void writePin(char[] code, byte[] vaultKey) throws Exception {
        byte[] salt = VaultCrypto.salt();
        byte[] wrappingKey = VaultCrypto.derive(code, salt);
        try {
            writeDevice(pin, VaultCrypto.seal(vaultKey, wrappingKey, salt));
        } finally {
            Arrays.fill(wrappingKey, (byte) 0);
        }
    }

    byte[] openPin(char[] code) throws Exception {
        byte[] envelope = readDevice(pin, 256);
        byte[] wrappingKey = VaultCrypto.derive(code, VaultCrypto.readSalt(envelope));
        try {
            return VaultCrypto.open(envelope, wrappingKey);
        } finally {
            Arrays.fill(wrappingKey, (byte) 0);
        }
    }

    byte[] readPortable() throws Exception {
        return readDevice(file, VaultCrypto.MAX_ENVELOPE + LOCAL_NONCE_LENGTH + 16);
    }

    private byte[] readDevice(AtomicFile source, int limit) throws Exception {
        byte[] local;
        try (InputStream input = source.openRead()) {
            local = readBounded(input, limit);
        }
        if (local.length <= LOCAL_NONCE_LENGTH + 16) {
            throw new IOException("Invalid device vault");
        }
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE, deviceKey(false),
                new GCMParameterSpec(128, local, 0, LOCAL_NONCE_LENGTH));
        return cipher.doFinal(local, LOCAL_NONCE_LENGTH, local.length - LOCAL_NONCE_LENGTH);
    }

    void writePortable(byte[] envelope) throws Exception {
        VaultCrypto.readSalt(envelope);
        writeDevice(file, envelope);
    }

    private void writeDevice(AtomicFile destination, byte[] envelope) throws Exception {
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, deviceKey(!exists()));
        byte[] nonce = cipher.getIV();
        if (nonce.length != LOCAL_NONCE_LENGTH) {
            throw new IOException("Unexpected device nonce size");
        }
        byte[] ciphertext = cipher.doFinal(envelope);
        FileOutputStream output = destination.startWrite();
        try {
            output.write(nonce);
            output.write(ciphertext);
            output.getFD().sync();
            destination.finishWrite(output);
        } catch (IOException | RuntimeException exception) {
            destination.failWrite(output);
            throw exception;
        }
        byte[] committed = readDevice(destination, envelope.length + LOCAL_NONCE_LENGTH + 16);
        if (!Arrays.equals(envelope, committed)) {
            throw new IOException("Vault write could not be verified");
        }
    }

    private SecretKey deviceKey(boolean allowCreate) throws Exception {
        KeyStore store = KeyStore.getInstance("AndroidKeyStore");
        store.load(null);
        SecretKey key = (SecretKey) store.getKey(KEY_ALIAS, null);
        if (key != null) {
            return key;
        }
        if (!allowCreate) {
            throw new FileNotFoundException("Device vault key unavailable");
        }
        KeyGenerator generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
        generator.init(new KeyGenParameterSpec.Builder(KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build());
        return generator.generateKey();
    }

    static byte[] readBounded(InputStream input, int limit) throws IOException {
        if (input == null) {
            throw new IOException("File unavailable");
        }
        ByteArrayOutputStream result = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        int size;
        while ((size = input.read(buffer)) != -1) {
            if (size > limit - result.size()) {
                throw new IOException("Vault exceeds size limit");
            }
            result.write(buffer, 0, size);
        }
        return result.toByteArray();
    }

    static byte[] encode(List<Entry> entries, byte[] key, byte[] salt) throws Exception {
        if (entries.size() > MAX_ENTRIES) {
            throw new IOException("Entry limit reached");
        }
        JSONArray rows = new JSONArray();
        for (Entry entry : entries) {
            rows.put(new JSONObject().put("id", entry.id).put("name", entry.name)
                    .put("user", entry.user).put("password", entry.password)
                    .put("site", entry.site).put("notes", entry.notes).put("logo", entry.logo)
                    .put("folder", entry.folder).put("favorite", entry.favorite)
                    .put("passwordUpdated", entry.passwordUpdated));
        }
        byte[] bytes = rows.toString().getBytes(StandardCharsets.UTF_8);
        try {
            return VaultCrypto.seal(bytes, key, salt);
        } finally {
            Arrays.fill(bytes, (byte) 0);
        }
    }

    static List<Entry> decode(byte[] envelope, byte[] key) throws Exception {
        byte[] decrypted = VaultCrypto.open(envelope, key);
        try {
            JSONArray rows = new JSONArray(new String(decrypted, StandardCharsets.UTF_8));
            if (rows.length() > MAX_ENTRIES) {
                throw new IOException("Entry limit reached");
            }
            List<Entry> entries = new ArrayList<>();
            Set<String> ids = new HashSet<>();
            for (int i = 0; i < rows.length(); i++) {
                JSONObject row = rows.getJSONObject(i);
                Entry entry = new Entry(row.getString("id"), row.getString("name"),
                        row.getString("user"), row.getString("password"),
                        row.getString("site"), row.getString("notes"), row.optString("logo", ""),
                        row.optString("folder", ""), row.optBoolean("favorite", false),
                        row.optLong("passwordUpdated", 0));
                if (!entry.valid() || !ids.add(entry.id)) {
                    throw new IOException("Invalid account entry");
                }
                entries.add(entry);
            }
            return entries;
        } finally {
            Arrays.fill(decrypted, (byte) 0);
        }
    }

    static final class Entry {
        final String id;
        final String name;
        final String user;
        final String password;
        final String site;
        final String notes;
        final String logo;
        final String folder;
        final boolean favorite;
        final long passwordUpdated;

        Entry(String id, String name, String user, String password, String site, String notes,
                String logo, String folder, boolean favorite, long passwordUpdated) {
            this.id = id;
            this.name = name;
            this.user = user;
            this.password = password;
            this.site = site;
            this.notes = notes;
            this.logo = logo;
            this.folder = folder;
            this.favorite = favorite;
            this.passwordUpdated = passwordUpdated;
        }

        Entry withLogo(String value) {
            return new Entry(id, name, user, password, site, notes, value, folder, favorite, passwordUpdated);
        }

        Entry withFavorite(boolean value) {
            return new Entry(id, name, user, password, site, notes, logo, folder, value, passwordUpdated);
        }

        boolean valid() {
            return !id.isEmpty() && id.length() <= 64 && !name.trim().isEmpty()
                    && name.length() <= 120 && user.length() <= 320
                    && !password.isEmpty() && password.length() <= 1024
                    && site.length() <= 512 && notes.length() <= 1600 && logo.length() <= MAX_LOGO_TEXT
                    && folder.length() <= 40 && passwordUpdated >= 0;
        }
    }
}
