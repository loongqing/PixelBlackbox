package top.niunaijun.blackbox.privacy;

import android.os.Process;
import android.util.Log;

import java.io.File;
import java.io.FileInputStream;

import top.niunaijun.blackbox.BlackBoxCore;
import top.niunaijun.blackbox.core.env.BEnvironment;
import top.niunaijun.blackbox.utils.FileUtils;
import android.text.TextUtils;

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

    /** Kills every virtual app process (host_pkg:pN) before the virtual root is destroyed. */
    public static void killSandboxProcesses() {
        try {
            String host = BlackBoxCore.getHostPkg();
            File[] processes = new File("/proc").listFiles();
            if (processes == null) return;
            for (File process : processes) {
                if (process == null || !process.isDirectory()) continue;
                String name = process.getName();
                if (!TextUtils.isDigitsOnly(name)) continue;
                int pid;
                try {
                    pid = Integer.parseInt(name);
                } catch (Throwable t) {
                    continue;
                }
                if (pid == Process.myPid()) continue;
                String cmdline = readCmdline(process);
                if (cmdline != null && (cmdline.startsWith(host + ":p")
                        || cmdline.equals(host + ":black"))) {
                    Process.killProcess(pid);
                }
            }
        } catch (Throwable t) {
            Log.w(TAG, "killSandboxProcesses failed: " + t.getMessage());
        }
    }

    private static String readCmdline(File processDir) {
        FileInputStream in = null;
        try {
            in = new FileInputStream(new File(processDir, "cmdline"));
            byte[] buffer = new byte[256];
            int read = in.read(buffer);
            if (read <= 0) return null;
            int end = 0;
            while (end < read && buffer[end] != 0) end++;
            return new String(buffer, 0, end, "UTF-8");
        } catch (Throwable t) {
            return null;
        } finally {
            if (in != null) {
                try {
                    in.close();
                } catch (Throwable ignored) {
                }
            }
        }
    }

    /** Duress / factory reset: destroys every virtual app, space and stored key material. */
    public static void wipeEverything() {
        killSandboxProcesses();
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
        killSandboxProcesses();
    }
}
