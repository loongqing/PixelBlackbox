package top.niunaijun.blackbox.privacy;

import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Build;
import android.text.TextUtils;
import android.util.Log;

import java.io.File;
import java.io.FileOutputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;

import top.niunaijun.blackbox.BlackBoxCore;
import top.niunaijun.blackbox.app.BActivityThread;
import top.niunaijun.blackbox.core.NativeCore;
import top.niunaijun.blackbox.core.env.BEnvironment;
import top.niunaijun.blackbox.utils.FileUtils;

/**
 * Per process privacy runtime.
 *
 * <p>Called from {@code BActivityThread.handleBindApplication} before the virtual application is
 * created. Everything here is process local, which is exactly what the virtual engine needs: the
 * sandbox runs every virtual app as its own process, so settings such as the network block,
 * sensors or the device fingerprint can be applied to one app without touching the others.</p>
 */
public final class PrivacyRuntime {

    private static final String TAG = "PrivacyRuntime";

    private static volatile String sPackageName;
    private static volatile int sUserId = -1;
    private static volatile PrivacyConfig sConfig;
    private static volatile boolean sApplied;
    private static volatile Context sAppContext;

    private PrivacyRuntime() {
    }

    public static void init(String packageName, int userId) {
        try {
            if (TextUtils.isEmpty(packageName)) return;
            sPackageName = packageName;
            sUserId = userId;
            sConfig = PrivacyStore.get(packageName, userId);
            PrivacyStore.ensureFingerprint(packageName, userId, sConfig);
            applyFingerprint(sConfig);
            applyCpuInfo(sConfig);
            applyNetwork(sConfig);
            applyMic(sConfig);
            applyLocation(sConfig);
        } catch (Throwable t) {
            Log.e(TAG, "PrivacyRuntime.init failed: " + t.getMessage(), t);
        }
    }

    public static void onApplicationCreated(Context context) {
        sAppContext = context;
        try {
            if (isActive() && policy().sensorsDisabled) {
                SensorScope.applyToContext(context);
            }
        } catch (Throwable t) {
            Log.w(TAG, "sensor scope failed: " + t.getMessage());
        }
    }

    public static void onActivityCreated(android.app.Activity activity) {
        try {
            if (isActive() && policy().sensorsDisabled && activity != null) {
                SensorScope.applyToContext(activity);
            }
        } catch (Throwable t) {
            Log.w(TAG, "activity sensor scope failed: " + t.getMessage());
        }
    }

    /** Re-applies runtime flags after the settings UI changed them. */
    public static void reload() {
        if (TextUtils.isEmpty(sPackageName)) return;
        sConfig = PrivacyStore.get(sPackageName, sUserId);
        try {
            applyNetwork(sConfig);
            applyMic(sConfig);
            applyLocation(sConfig);
            if (sAppContext != null && sConfig.sensorsDisabled) {
                SensorScope.applyToContext(sAppContext);
            }
        } catch (Throwable t) {
            Log.w(TAG, "PrivacyRuntime.reload failed: " + t.getMessage());
        }
    }

    public static boolean isActive() {
        return sConfig != null && !TextUtils.isEmpty(sPackageName);
    }

    public static String packageName() {
        if (!TextUtils.isEmpty(sPackageName)) return sPackageName;
        try {
            if (BActivityThread.isThreadInit()) {
                return BActivityThread.getAppPackageName();
            }
        } catch (Throwable ignored) {
        }
        return "";
    }

    public static int userId() {
        if (sUserId >= 0) return sUserId;
        try {
            return BActivityThread.getUserId();
        } catch (Throwable ignored) {
        }
        return 0;
    }

    public static PrivacyConfig policy() {
        PrivacyConfig config = sConfig;
        if (config != null) return config;
        String pkg = packageName();
        if (!TextUtils.isEmpty(pkg)) {
            sConfig = PrivacyStore.get(pkg, userId());
            sPackageName = pkg;
            return sConfig;
        }
        return new PrivacyConfig();
    }

    public static PrivacyConfig policyOrNull() {
        if (!isActive() && TextUtils.isEmpty(packageName())) return null;
        return policy();
    }

    public static boolean shouldHidePackage(String packageName) {
        if (TextUtils.isEmpty(packageName)) return false;
        PrivacyConfig config = policyOrNull();
        if (config == null || !config.appListHidden) return false;
        String self = packageName();
        if (packageName.equals(self)) return false;
        if (config.visiblePackages.contains(packageName)) return false;
        // Basic framework components stay visible so the app can still run.
        if (packageName.startsWith("com.android.") || packageName.startsWith("android")
                || packageName.startsWith("com.google.android.webview")) {
            return false;
        }
        try {
            if (packageName.equals(BlackBoxCore.getHostPkg())) return false;
        } catch (Throwable ignored) {
        }
        return true;
    }

    public static boolean isPackageVisible(String packageName) {
        if (TextUtils.isEmpty(packageName)) return true;
        PrivacyConfig config = policyOrNull();
        if (config == null) return true;
        if (!config.intentIsolation && !config.appListHidden) return true;
        return !shouldHidePackage(packageName);
    }

    public static File storageScopeDir() {
        return BEnvironment.getStorageScopeDir(packageName(), userId());
    }

    // ------------------------------------------------------------------
    // Fingerprint
    // ------------------------------------------------------------------

    private static void applyFingerprint(PrivacyConfig config) {
        if (config == null || !config.fingerprintSpoof) return;
        String pkg = packageName();
        int userId = userId();
        PrivacyStore.ensureFingerprint(pkg, userId, config);

        setBuildField("BRAND", config.buildBrand);
        setBuildField("MANUFACTURER", config.buildManufacturer);
        setBuildField("MODEL", config.buildModel);
        setBuildField("DEVICE", config.buildDevice);
        setBuildField("PRODUCT", config.buildProduct);
        setBuildField("FINGERPRINT", config.buildFingerprint);
        setBuildField("HARDWARE", config.buildHardware);
        setBuildField("SERIAL", config.serial);
        setBuildField("BOARD", config.buildHardware);

        try {
            Class<?> bluetoothAdapter = Class.forName("android.bluetooth.BluetoothAdapter");
            setStaticStringField(bluetoothAdapter, "sAddress", config.btMac);
            setStaticStringField(bluetoothAdapter, "sName", config.buildModel);
        } catch (Throwable ignored) {
        }

        String[] keys = new String[]{
                "ro.product.model", "ro.product.brand", "ro.product.manufacturer",
                "ro.product.device", "ro.product.name", "ro.build.fingerprint",
                "ro.serialno", "ro.hardware", "ro.product.board", "ro.boot.serialno"
        };
        String[] values = new String[]{
                config.buildModel, config.buildBrand, config.buildManufacturer,
                config.buildDevice, config.buildProduct, config.buildFingerprint,
                config.serial, config.buildHardware, config.buildHardware, config.serial
        };
        try {
            NativeCore.setSpoofedProperties(keys, values);
        } catch (Throwable t) {
            Log.w(TAG, "native property spoof unavailable: " + t.getMessage());
        }
    }

    private static void setBuildField(String name, String value) {
        if (TextUtils.isEmpty(value)) return;
        try {
            Field field = Build.class.getDeclaredField(name);
            field.setAccessible(true);
            try {
                Field modifiers = Field.class.getDeclaredField("modifiers");
                modifiers.setAccessible(true);
                modifiers.setInt(field, field.getModifiers() & ~Modifier.FINAL);
            } catch (Throwable ignored) {
            }
            field.set(null, value);
        } catch (Throwable t) {
            Log.d(TAG, "Unable to spoof Build." + name + ": " + t.getMessage());
        }
    }

    private static void setStaticStringField(Class<?> clazz, String name, String value) {
        if (TextUtils.isEmpty(value)) return;
        try {
            Field field = clazz.getDeclaredField(name);
            field.setAccessible(true);
            try {
                Field modifiers = Field.class.getDeclaredField("modifiers");
                modifiers.setAccessible(true);
                modifiers.setInt(field, field.getModifiers() & ~Modifier.FINAL);
            } catch (Throwable ignored) {
            }
            field.set(null, value);
        } catch (Throwable ignored) {
        }
    }

    private static void applyCpuInfo(PrivacyConfig config) {
        if (config == null || !config.fingerprintSpoof) return;
        try {
            File dir = BEnvironment.getFingerprintDir(packageName(), userId());
            FileUtils.mkdirs(dir.getAbsolutePath());
            File cpuInfo = new File(dir, "cpuinfo");
            String text = TextUtils.isEmpty(config.cpuInfo) ? defaultCpuInfo(config) : config.cpuInfo;
            FileOutputStream out = new FileOutputStream(cpuInfo, false);
            try {
                out.write(text.getBytes(StandardCharsets.UTF_8));
            } finally {
                out.close();
            }
        } catch (Throwable t) {
            Log.w(TAG, "Unable to write cpuinfo: " + t.getMessage());
        }
    }

    private static String defaultCpuInfo(PrivacyConfig config) {
        return "processor\t: AArch64 Processor rev 14 (aarch64)\n"
                + "Hardware\t: " + config.buildHardware + "\n"
                + "Model\t: " + config.buildModel + "\n";
    }

    // ------------------------------------------------------------------
    // Network
    // ------------------------------------------------------------------

    private static void applyNetwork(PrivacyConfig config) {
        if (config == null) return;
        String[] domains = config.trackersBlocked
                ? TrackerDomains.BLOCKLIST.toArray(new String[0]) : new String[0];
        try {
            NativeCore.setNetworkPolicy(config.networkBlocked, config.lanBlocked, domains,
                    config.proxyType, config.proxyHost, config.proxyPort,
                    config.proxyUser, config.proxyPass);
        } catch (Throwable t) {
            Log.w(TAG, "native network policy unavailable: " + t.getMessage());
        }
        // Java side proxy hints cover HttpURLConnection/OkHttp style clients that honour the
        // process wide properties. Native sockets are handled by the libc hook above.
        try {
            if (config.proxyType == PrivacyConfig.PROXY_HTTP && !TextUtils.isEmpty(config.proxyHost)) {
                System.setProperty("http.proxyHost", config.proxyHost);
                System.setProperty("http.proxyPort", String.valueOf(config.proxyPort));
                System.setProperty("https.proxyHost", config.proxyHost);
                System.setProperty("https.proxyPort", String.valueOf(config.proxyPort));
            } else if (config.proxyType == PrivacyConfig.PROXY_SOCKS5
                    && !TextUtils.isEmpty(config.proxyHost)) {
                System.setProperty("socksProxyHost", config.proxyHost);
                System.setProperty("socksProxyPort", String.valueOf(config.proxyPort));
            }
        } catch (Throwable ignored) {
        }
    }

    private static void applyLocation(PrivacyConfig config) {
        if (config == null) return;
        try {
            if (config.locationMode == 2) {
                top.niunaijun.blackbox.fake.frameworks.BLocationManager.get()
                        .setPattern(userId(), packageName(),
                                top.niunaijun.blackbox.fake.frameworks.BLocationManager.OWN_MODE);
                top.niunaijun.blackbox.fake.frameworks.BLocationManager.get()
                        .setLocation(userId(), packageName(),
                                new top.niunaijun.blackbox.entity.location.BLocation(
                                        config.fakeLatitude, config.fakeLongitude));
            } else if (config.locationMode == 1) {
                top.niunaijun.blackbox.fake.frameworks.BLocationManager.get()
                        .setPattern(userId(), packageName(),
                                top.niunaijun.blackbox.fake.frameworks.BLocationManager.CLOSE_MODE);
            }
        } catch (Throwable t) {
            Log.w(TAG, "location policy unavailable: " + t.getMessage());
        }
    }

    private static void applyMic(PrivacyConfig config) {
        if (config == null) return;
        try {
            NativeCore.setMicMuted(config.micMuted);
        } catch (Throwable t) {
            Log.w(TAG, "native mic mute unavailable: " + t.getMessage());
        }
    }

    public static boolean hasPermissionsForContacts(Context context) {
        try {
            return context.checkCallingOrSelfPermission(android.Manifest.permission.READ_CONTACTS)
                    == PackageManager.PERMISSION_GRANTED;
        } catch (Throwable t) {
            return false;
        }
    }
}
