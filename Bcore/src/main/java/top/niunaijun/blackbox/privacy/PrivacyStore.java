package top.niunaijun.blackbox.privacy;

import android.text.TextUtils;
import android.util.Log;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import top.niunaijun.blackbox.core.env.BEnvironment;
import top.niunaijun.blackbox.utils.FileUtils;

/**
 * Reads and writes {@link PrivacyConfig} JSON files.
 *
 * <p>The store is safe to use from the host process (settings UI) and from a virtual app process
 * (hooks). Writes are atomic (temp file + rename) so a virtual app can never observe a partial
 * policy.</p>
 */
public final class PrivacyStore {

    private static final String TAG = "PrivacyStore";
    private static final Map<String, PrivacyConfig> sCache = new LinkedHashMap<>();
    private static final Set<String> sDirty = new HashSet<>();

    private PrivacyStore() {
    }

    public static synchronized PrivacyConfig get(String packageName, int userId) {
        if (TextUtils.isEmpty(packageName)) {
            return new PrivacyConfig();
        }
        String key = key(packageName, userId);
        PrivacyConfig cached = sCache.get(key);
        if (cached != null) {
            return cached;
        }
        PrivacyConfig config = loadFile(packageName, userId);
        sCache.put(key, config);
        return config;
    }

    public static synchronized void save(String packageName, int userId, PrivacyConfig config) {
        if (TextUtils.isEmpty(packageName) || config == null) {
            return;
        }
        String key = key(packageName, userId);
        sCache.put(key, config);
        sDirty.add(key);
        writeFile(packageName, userId, config);
    }

    public static void saveAsync(final String packageName, final int userId,
                                 final PrivacyConfig config) {
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    save(packageName, userId, config);
                } catch (Throwable t) {
                    Log.w(TAG, "saveAsync failed: " + t.getMessage());
                }
            }
        }, "privacy-save").start();
    }

    public static synchronized void invalidate(String packageName, int userId) {
        sCache.remove(key(packageName, userId));
    }

    /** Deletes the profile of one app (used by "reset all settings"). */
    public static synchronized void delete(String packageName, int userId) {
        sCache.remove(key(packageName, userId));
        File file = BEnvironment.getPrivacyFile(packageName, userId);
        if (file.exists()) {
            //noinspection ResultOfMethodCallIgnored
            file.delete();
        }
        FileUtils.deleteDir(BEnvironment.getStorageScopeDir(packageName, userId));
        FileUtils.deleteDir(BEnvironment.getFingerprintDir(packageName, userId));
        File clipboard = BEnvironment.getVirtualClipboardFile(packageName, userId);
        if (clipboard.exists()) {
            //noinspection ResultOfMethodCallIgnored
            clipboard.delete();
        }
    }

    public static void ensureFingerprint(String packageName, int userId, PrivacyConfig config) {
        if (config == null) return;
        if (!TextUtils.isEmpty(config.androidId) && !TextUtils.isEmpty(config.buildModel)) {
            return;
        }
        FingerprintGenerator.generate(config, config.fingerprintSeed);
        save(packageName, userId, config);
    }

    public static void resetFingerprint(String packageName, int userId) {
        PrivacyConfig config = get(packageName, userId);
        config.fingerprintSpoof = true;
        FingerprintGenerator.generate(config, FingerprintGenerator.newSeed());
        save(packageName, userId, config);
        FileUtils.deleteDir(BEnvironment.getFingerprintDir(packageName, userId));
    }

    public static synchronized void clearMemoryCache() {
        sCache.clear();
        sDirty.clear();
    }

    public static String describeContacts(PrivacyConfig config) {
        if (config == null || !config.contactScope) return "";
        if (config.contactIds.isEmpty()) return "empty";
        return config.contactIds.size() + " contacts";
    }

    public static void addMapping(PrivacyConfig config, List<String> paths) {
        if (config == null || paths == null) return;
        for (String path : paths) {
            if (!TextUtils.isEmpty(path) && !config.storageMappings.contains(path)) {
                config.storageMappings.add(path);
            }
        }
    }

    public static void auditClipboard(String action, String extra) {
        try {
            File file = BEnvironment.getPrivacyAuditFile();
            File parent = file.getParentFile();
            if (parent != null && !parent.exists()) {
                //noinspection ResultOfMethodCallIgnored
                parent.mkdirs();
            }
            if (file.exists() && file.length() > 256 * 1024) {
                //noinspection ResultOfMethodCallIgnored
                file.delete();
            }
            String line = System.currentTimeMillis() + "|" + action + "|"
                    + (extra == null ? "" : extra.replace('\n', ' ')) + "\n";
            FileOutputStream out = new FileOutputStream(file, true);
            try {
                out.write(line.getBytes(StandardCharsets.UTF_8));
            } finally {
                out.close();
            }
        } catch (Throwable t) {
            Log.w(TAG, "auditClipboard failed: " + t.getMessage());
        }
    }

    public static String readClipboardAudit(int maxChars) {
        try {
            File file = BEnvironment.getPrivacyAuditFile();
            if (!file.exists()) return "";
            FileInputStream in = new FileInputStream(file);
            try {
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                byte[] buffer = new byte[8192];
                int read;
                while ((read = in.read(buffer)) != -1) {
                    out.write(buffer, 0, read);
                }
                String text = new String(out.toByteArray(), StandardCharsets.UTF_8);
                if (text.length() > maxChars) {
                    text = text.substring(text.length() - maxChars);
                }
                return text;
            } finally {
                in.close();
            }
        } catch (Throwable t) {
            return "";
        }
    }

    private static String key(String packageName, int userId) {
        return userId + ":" + packageName;
    }

    private static PrivacyConfig loadFile(String packageName, int userId) {
        File file = BEnvironment.getPrivacyFile(packageName, userId);
        if (!file.exists()) {
            PrivacyConfig config = new PrivacyConfig();
            FingerprintGenerator.generate(config, 0L);
            return config;
        }
        try {
            FileInputStream in = new FileInputStream(file);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            try {
                byte[] buffer = new byte[8192];
                int read;
                while ((read = in.read(buffer)) != -1) {
                    out.write(buffer, 0, read);
                }
            } finally {
                in.close();
            }
            JSONObject object = new JSONObject(new String(out.toByteArray(), StandardCharsets.UTF_8));
            return PrivacyConfig.fromJson(object);
        } catch (Throwable t) {
            Log.w(TAG, "Unable to read privacy profile, using defaults: " + t.getMessage());
            PrivacyConfig config = new PrivacyConfig();
            FingerprintGenerator.generate(config, 0L);
            return config;
        }
    }

    private static void writeFile(String packageName, int userId, PrivacyConfig config) {
        try {
            File file = BEnvironment.getPrivacyFile(packageName, userId);
            File parent = file.getParentFile();
            if (parent != null && !parent.exists()) {
                //noinspection ResultOfMethodCallIgnored
                parent.mkdirs();
            }
            File temp = new File(file.getAbsolutePath() + ".tmp");
            FileOutputStream out = new FileOutputStream(temp);
            try {
                out.write(config.toJson().toString(2).getBytes(StandardCharsets.UTF_8));
                out.flush();
                out.getFD().sync();
            } finally {
                out.close();
            }
            if (!temp.renameTo(file)) {
                //noinspection ResultOfMethodCallIgnored
                file.delete();
                //noinspection ResultOfMethodCallIgnored
                temp.renameTo(file);
            }
        } catch (Throwable t) {
            Log.e(TAG, "Unable to write privacy profile: " + t.getMessage());
        }
    }
}
