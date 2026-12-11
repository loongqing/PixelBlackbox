package top.niunaijun.blackbox.privacy;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * Per application privacy profile.
 *
 * <p>The profile is stored as JSON inside the engine directory (not inside the app's own data
 * directory) so a virtual app cannot read or tamper with the policy that is applied to it.</p>
 */
public class PrivacyConfig {

    // Clipboard modes.
    public static final int CLIPBOARD_ISOLATED = 0;
    public static final int CLIPBOARD_EMPTY = 1;
    public static final int CLIPBOARD_PASSTHROUGH = 2;

    // Proxy modes.
    public static final int PROXY_NONE = 0;
    public static final int PROXY_SOCKS5 = 1;
    public static final int PROXY_HTTP = 2;

    // ---- Storage scopes ----
    public boolean storageScope = false;
    /** Relative paths (inside the virtual /sdcard) that the user mapped into this scope. */
    public final List<String> storageMappings = new ArrayList<>();

    // ---- Contact scopes ----
    public boolean contactScope = false;
    public final List<Long> contactIds = new ArrayList<>();
    public final List<String> contactNames = new ArrayList<>();

    // ---- Clipboard ----
    public int clipboardMode = CLIPBOARD_ISOLATED;
    public boolean clipboardAudit = true;

    // ---- AppOps / blank data ----
    public boolean silentGrant = true;
    public boolean blankCallLog = false;
    public boolean blankSms = false;
    public boolean blankCalendar = false;
    public int locationMode = 0; // 0 = real, 1 = empty, 2 = fake
    public double fakeLatitude = 0d;
    public double fakeLongitude = 0d;

    // ---- Sensors ----
    public boolean sensorsDisabled = false;

    // ---- Fingerprint ----
    public boolean fingerprintSpoof = false;
    public long fingerprintSeed = 0L;
    public String androidId = "";
    public String oaid = "";
    public String aaid = "";
    public String imei = "";
    public String meid = "";
    public String imsi = "";
    public String wifiMac = "";
    public String wifiSsid = "";
    public String wifiBssid = "";
    public String btMac = "";
    public String serial = "";
    public String buildBrand = "";
    public String buildModel = "";
    public String buildManufacturer = "";
    public String buildDevice = "";
    public String buildProduct = "";
    public String buildFingerprint = "";
    public String buildHardware = "";
    public String cpuInfo = "";

    // ---- Network ----
    public boolean networkBlocked = false;
    public boolean lanBlocked = false;
    public boolean trackersBlocked = false;
    public int proxyType = PROXY_NONE;
    public String proxyHost = "";
    public int proxyPort = 0;
    public String proxyUser = "";
    public String proxyPass = "";

    // ---- Sandbox isolation ----
    public boolean appListHidden = false;
    public final List<String> visiblePackages = new ArrayList<>();
    public boolean intentIsolation = false;

    // ---- Screens & lifecycle ----
    public boolean forceFlagSecure = false;
    public boolean ephemeral = false;
    public boolean micMuted = false;

    public boolean isFakeLocation() {
        return locationMode == 2;
    }

    public boolean isEmptyLocation() {
        return locationMode == 1;
    }

    public JSONObject toJson() {
        JSONObject o = new JSONObject();
        try {
            o.put("storageScope", storageScope);
            o.put("storageMappings", toArray(storageMappings));

            o.put("contactScope", contactScope);
            JSONArray ids = new JSONArray();
            for (Long id : contactIds) ids.put(id == null ? 0L : id);
            o.put("contactIds", ids);
            o.put("contactNames", toArray(contactNames));

            o.put("clipboardMode", clipboardMode);
            o.put("clipboardAudit", clipboardAudit);

            o.put("silentGrant", silentGrant);
            o.put("blankCallLog", blankCallLog);
            o.put("blankSms", blankSms);
            o.put("blankCalendar", blankCalendar);
            o.put("locationMode", locationMode);
            o.put("fakeLatitude", fakeLatitude);
            o.put("fakeLongitude", fakeLongitude);

            o.put("sensorsDisabled", sensorsDisabled);

            o.put("fingerprintSpoof", fingerprintSpoof);
            o.put("fingerprintSeed", fingerprintSeed);
            o.put("androidId", androidId);
            o.put("oaid", oaid);
            o.put("aaid", aaid);
            o.put("imei", imei);
            o.put("meid", meid);
            o.put("imsi", imsi);
            o.put("wifiMac", wifiMac);
            o.put("wifiSsid", wifiSsid);
            o.put("wifiBssid", wifiBssid);
            o.put("btMac", btMac);
            o.put("serial", serial);
            o.put("buildBrand", buildBrand);
            o.put("buildModel", buildModel);
            o.put("buildManufacturer", buildManufacturer);
            o.put("buildDevice", buildDevice);
            o.put("buildProduct", buildProduct);
            o.put("buildFingerprint", buildFingerprint);
            o.put("buildHardware", buildHardware);
            o.put("cpuInfo", cpuInfo);

            o.put("networkBlocked", networkBlocked);
            o.put("lanBlocked", lanBlocked);
            o.put("trackersBlocked", trackersBlocked);
            o.put("proxyType", proxyType);
            o.put("proxyHost", proxyHost);
            o.put("proxyPort", proxyPort);
            o.put("proxyUser", proxyUser);
            o.put("proxyPass", proxyPass);

            o.put("appListHidden", appListHidden);
            o.put("visiblePackages", toArray(visiblePackages));
            o.put("intentIsolation", intentIsolation);

            o.put("forceFlagSecure", forceFlagSecure);
            o.put("ephemeral", ephemeral);
            o.put("micMuted", micMuted);
        } catch (JSONException e) {
            // JSONObject.put only throws for non-finite doubles; never expected here.
        }
        return o;
    }

    public static PrivacyConfig fromJson(JSONObject o) {
        PrivacyConfig c = new PrivacyConfig();
        if (o == null) return c;
        c.storageScope = o.optBoolean("storageScope", c.storageScope);
        readStrings(o.optJSONArray("storageMappings"), c.storageMappings);

        c.contactScope = o.optBoolean("contactScope", c.contactScope);
        JSONArray ids = o.optJSONArray("contactIds");
        if (ids != null) {
            for (int i = 0; i < ids.length(); i++) {
                c.contactIds.add(ids.optLong(i));
            }
        }
        readStrings(o.optJSONArray("contactNames"), c.contactNames);

        c.clipboardMode = o.optInt("clipboardMode", c.clipboardMode);
        c.clipboardAudit = o.optBoolean("clipboardAudit", c.clipboardAudit);

        c.silentGrant = o.optBoolean("silentGrant", c.silentGrant);
        c.blankCallLog = o.optBoolean("blankCallLog", c.blankCallLog);
        c.blankSms = o.optBoolean("blankSms", c.blankSms);
        c.blankCalendar = o.optBoolean("blankCalendar", c.blankCalendar);
        c.locationMode = o.optInt("locationMode", c.locationMode);
        c.fakeLatitude = o.optDouble("fakeLatitude", c.fakeLatitude);
        c.fakeLongitude = o.optDouble("fakeLongitude", c.fakeLongitude);

        c.sensorsDisabled = o.optBoolean("sensorsDisabled", c.sensorsDisabled);

        c.fingerprintSpoof = o.optBoolean("fingerprintSpoof", c.fingerprintSpoof);
        c.fingerprintSeed = o.optLong("fingerprintSeed", c.fingerprintSeed);
        c.androidId = o.optString("androidId", c.androidId);
        c.oaid = o.optString("oaid", c.oaid);
        c.aaid = o.optString("aaid", c.aaid);
        c.imei = o.optString("imei", c.imei);
        c.meid = o.optString("meid", c.meid);
        c.imsi = o.optString("imsi", c.imsi);
        c.wifiMac = o.optString("wifiMac", c.wifiMac);
        c.wifiSsid = o.optString("wifiSsid", c.wifiSsid);
        c.wifiBssid = o.optString("wifiBssid", c.wifiBssid);
        c.btMac = o.optString("btMac", c.btMac);
        c.serial = o.optString("serial", c.serial);
        c.buildBrand = o.optString("buildBrand", c.buildBrand);
        c.buildModel = o.optString("buildModel", c.buildModel);
        c.buildManufacturer = o.optString("buildManufacturer", c.buildManufacturer);
        c.buildDevice = o.optString("buildDevice", c.buildDevice);
        c.buildProduct = o.optString("buildProduct", c.buildProduct);
        c.buildFingerprint = o.optString("buildFingerprint", c.buildFingerprint);
        c.buildHardware = o.optString("buildHardware", c.buildHardware);
        c.cpuInfo = o.optString("cpuInfo", c.cpuInfo);

        c.networkBlocked = o.optBoolean("networkBlocked", c.networkBlocked);
        c.lanBlocked = o.optBoolean("lanBlocked", c.lanBlocked);
        c.trackersBlocked = o.optBoolean("trackersBlocked", c.trackersBlocked);
        c.proxyType = o.optInt("proxyType", c.proxyType);
        c.proxyHost = o.optString("proxyHost", c.proxyHost);
        c.proxyPort = o.optInt("proxyPort", c.proxyPort);
        c.proxyUser = o.optString("proxyUser", c.proxyUser);
        c.proxyPass = o.optString("proxyPass", c.proxyPass);

        c.appListHidden = o.optBoolean("appListHidden", c.appListHidden);
        readStrings(o.optJSONArray("visiblePackages"), c.visiblePackages);
        c.intentIsolation = o.optBoolean("intentIsolation", c.intentIsolation);

        c.forceFlagSecure = o.optBoolean("forceFlagSecure", c.forceFlagSecure);
        c.ephemeral = o.optBoolean("ephemeral", c.ephemeral);
        c.micMuted = o.optBoolean("micMuted", c.micMuted);
        return c;
    }

    private static JSONArray toArray(List<String> values) {
        JSONArray array = new JSONArray();
        if (values != null) {
            for (String value : values) {
                array.put(value == null ? "" : value);
            }
        }
        return array;
    }

    private static void readStrings(JSONArray array, List<String> out) {
        out.clear();
        if (array == null) return;
        for (int i = 0; i < array.length(); i++) {
            String value = array.optString(i, "");
            if (value != null && !value.isEmpty()) {
                out.add(value);
            }
        }
    }
}
