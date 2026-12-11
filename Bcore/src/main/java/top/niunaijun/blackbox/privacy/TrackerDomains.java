package top.niunaijun.blackbox.privacy;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** Built-in tracker / telemetry domain blocklist used by the DNS interceptor. */
public final class TrackerDomains {

    public static final List<String> BLOCKLIST = Collections.unmodifiableList(Arrays.asList(
            // Google advertising / analytics
            "doubleclick.net",
            "googlesyndication.com",
            "googleadservices.com",
            "google-analytics.com",
            "googletagmanager.com",
            "analytics.google.com",
            "adservice.google.com",
            "app-measurement.com",
            "firebase-settings.crashlytics.com",
            "crashlytics.com",
            // Meta / Facebook
            "graph.facebook.com",
            "connect.facebook.net",
            "an.facebook.com",
            "fbcdn.net",
            // ByteDance / Chinese ad SDKs
            "pangolin-sdk-toutiao.com",
            "pglstatp-toutiao.com",
            "snssdk.com",
            "bytedance.com",
            "gdt.qq.com",
            "e.qq.com",
            "pgdt.gtimg.cn",
            "umeng.com",
            "umengcloud.com",
            "cnzz.com",
            "zjtcn.com",
            "talkingdata.com",
            "talkingdata.net",
            "growingio.com",
            "sensorsdata.cn",
            "getui.com",
            "getui.net",
            "igexin.com",
            "jpush.cn",
            "jiguang.cn",
            "miitmdid.com",
            "msa.zh.m.com",
            // AppsFlyer / Adjust / Branch
            "appsflyer.com",
            "app.appsflyer.com",
            "adjust.com",
            "app.adjust.com",
            "branch.io",
            "app.link",
            "kochava.com",
            "singular.net",
            // Ad exchanges
            "adnxs.com",
            "rubiconproject.com",
            "pubmatic.com",
            "openx.net",
            "criteo.com",
            "criteo.net",
            "taboola.com",
            "outbrain.com",
            "moatads.com",
            "scorecardresearch.com",
            "quantserve.com",
            "chartbeat.com",
            "hotjar.com",
            "mixpanel.com",
            "segment.io",
            "amplitude.com",
            "bugsnag.com",
            "newrelic.com",
            "instabug.com",
            "flurry.com",
            "yandex.ru",
            "vk.com",
            // Misc tracking endpoints
            "adsrvr.org",
            "demdex.net",
            "omtrdc.net",
            "2o7.net",
            "everesttech.net",
            "adobedtm.com",
            "krxd.net",
            "bluekai.com",
            "exelator.com",
            "rlcdn.com",
            "liadm.com",
            "agkn.com"
    ));

    private TrackerDomains() {
    }

    public static boolean isTracker(String host) {
        if (host == null) return false;
        String value = host.toLowerCase();
        for (String domain : BLOCKLIST) {
            if (value.equals(domain) || value.endsWith("." + domain)) {
                return true;
            }
        }
        return false;
    }
}
