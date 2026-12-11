package top.niunaijun.blackbox.privacy;

import android.os.Process;
import android.util.Log;

import java.io.File;

import top.niunaijun.blackbox.core.env.BEnvironment;
import top.niunaijun.blackbox.utils.FileUtils;

/** Data destruction helpers used by ephemeral apps and the duress password. */
public final class PrivacyWiper {

    private static final String TAG = "PrivacyWiper";

    private PrivacyWiper() {
    }

    /** Removes all data of one virtual app but keeps it installed. */
    public static void wipeApp(String packageName, int userId) {
        if (packageName == null) return;
        try {
            FileUtils.deleteDir(BEnvironment.getDataDir(packageName, userId));
            FileUtils.deleteDir(BEnvironment.getDeDataDir(packageName, userId));
            FileUtils.deleteDir(BEnvironment.getExternalDataDir(packageName, userId));
            FileUtils.deleteDir(BEnvironment.getExternalObbDir(packageName, userId));
            FileUtils.deleteDir(BEnvironment.getStorageScopeDir(packageName, userId));
            FileUtils.deleteDir(BEnvironment.getFingerprintDir(packageName, userId));
            File clipboard = BEnvironment.getVirtualClipboardFile(packageName, userId);
            if (clipboard.exists()) {
                //noinspection ResultOfMethodCallIgnored
                clipboard.delete();
            }
        } catch (Throwable t) {
            Log.w(TAG, "wipeApp failed: " + t.getMessage());
        }
    }

    /** Ephemeral mode: wipe the app, generate a new identity, then terminate its process. */
    public static void wipeEphemeralAndKill(String packageName, int userId) {
        wipeApp(packageName, userId);
        try {
            PrivacyStore.resetFingerprint(packageName, userId);
        } catch (Throwable t) {
            Log.w(TAG, "resetFingerprint failed: " + t.getMessage());
        }
        try {
            Process.killProcess(Process.myPid());
        } catch (Throwable ignored) {
        }
    }

    /** Duress / factory reset: destroys every virtual app, space and stored key material. */
    public static void wipeEverything() {
        try {
            FileUtils.deleteDir(BEnvironment.getVirtualRoot());
            FileUtils.deleteDir(BEnvironment.getExternalVirtualRoot());
        } catch (Throwable t) {
            Log.w(TAG, "wipeEverything failed: " + t.getMessage());
        }
        try {
            BEnvironment.load();
        } catch (Throwable ignored) {
        }
    }
}
