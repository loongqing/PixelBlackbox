package top.niunaijun.blackbox.privacy;

import java.util.Locale;
import java.util.Random;
import java.util.UUID;

/**
 * Deterministic pseudo random hardware identity generator.
 *
 * <p>Every virtual app owns one generated profile. The profile is stored in its
 * {@link PrivacyConfig}, so it stays stable across launches until the user resets it, and two
 * virtual apps never share the same identifiers.</p>
 */
public final class FingerprintGenerator {

    private static final String[][] DEVICE_PROFILES = new String[][]{
            // brand, manufacturer, model, device, product, hardware, build fingerprint
            {"google", "Google", "Pixel 6", "oriole", "oriole",
                    "oriole", "google/oriole/oriole:13/TQ3A.230805.001/10316531:user/release-keys"},
            {"google", "Google", "Pixel 7", "panther", "panther",
                    "panther", "google/panther/panther:14/UQ1A.240205.004/11206848:user/release-keys"},
            {"samsung", "samsung", "SM-S9180", "dm3q", "dm3qxxx",
                    "qcom", "samsung/dm3qxxx/dm3q:13/TP1A.220624.014/S9180ZHS3BWL1:user/release-keys"},
            {"Xiaomi", "Xiaomi", "2211133C", "nuwa", "nuwa",
                    "qcom", "Xiaomi/nuwa/nuwa:13/TKQ1.221114.001/V14.0.24.0.TMBCNXM:user/release-keys"},
            {"OnePlus", "OnePlus", "PHB110", "salty", "PHB110",
                    "qcom", "OnePlus/PHB110/PHB110:13/TP1A.220905.001/1681971359518:user/release-keys"},
    };

    private FingerprintGenerator() {
    }

    /** Fills every generated field of {@code config} using {@code config.fingerprintSeed}. */
    public static void generate(PrivacyConfig config, long seed) {
        config.fingerprintSeed = seed == 0L ? newSeed() : seed;
        Random random = new Random(config.fingerprintSeed);

        String[] device = DEVICE_PROFILES[random.nextInt(DEVICE_PROFILES.length)];
        config.buildBrand = device[0];
        config.buildManufacturer = device[1];
        config.buildModel = device[2];
        config.buildDevice = device[3];
        config.buildProduct = device[4];
        config.buildHardware = device[5];
        config.buildFingerprint = device[6];

        config.androidId = hex(random, 16);
        config.oaid = uuid(random);
        config.aaid = uuid(random);
        config.imei = imei(random);
        config.meid = hex(random, 14).toUpperCase(Locale.US);
        config.imsi = "4600" + digits(random, 11);
        config.wifiMac = mac(random);
        config.wifiBssid = mac(random);
        config.wifiSsid = "PixelBox_" + hex(random, 4).toUpperCase(Locale.US);
        config.btMac = mac(random);
        config.serial = alnum(random, 12).toUpperCase(Locale.US);
        config.cpuInfo = buildCpuInfo(device[2], config.buildHardware, random);
    }

    public static long newSeed() {
        long seed = System.nanoTime() ^ ((long) UUID.randomUUID().hashCode() << 32)
                ^ (System.currentTimeMillis() * 0x5DEECE66DL);
        return seed == 0L ? 1L : seed;
    }

    public static String deviceLabel(PrivacyConfig config) {
        if (config == null) return "";
        return config.buildManufacturer + " " + config.buildModel;
    }

    private static String hex(Random random, int length) {
        StringBuilder sb = new StringBuilder(length);
        for (int i = 0; i < length; i++) {
            sb.append(Character.forDigit(random.nextInt(16), 16));
        }
        return sb.toString();
    }

    private static String digits(Random random, int length) {
        StringBuilder sb = new StringBuilder(length);
        for (int i = 0; i < length; i++) {
            sb.append((char) ('0' + random.nextInt(10)));
        }
        return sb.toString();
    }

    private static String alnum(Random random, int length) {
        final String alphabet = "ABCDEFGHJKLMNPQRSTUVWXYZ0123456789";
        StringBuilder sb = new StringBuilder(length);
        for (int i = 0; i < length; i++) {
            sb.append(alphabet.charAt(random.nextInt(alphabet.length())));
        }
        return sb.toString();
    }

    private static String uuid(Random random) {
        byte[] bytes = new byte[16];
        random.nextBytes(bytes);
        bytes[6] = (byte) ((bytes[6] & 0x0f) | 0x40);
        bytes[8] = (byte) ((bytes[8] & 0x3f) | 0x80);
        return formatUuid(bytes);
    }

    private static String formatUuid(byte[] data) {
        StringBuilder sb = new StringBuilder(36);
        for (int i = 0; i < data.length; i++) {
            if (i == 4 || i == 6 || i == 8 || i == 10) sb.append('-');
            sb.append(String.format(Locale.US, "%02x", data[i] & 0xff));
        }
        return sb.toString();
    }

    private static String mac(Random random) {
        // Locally administered unicast address: keeps the value plausible without colliding with
        // a real vendor OUI.
        int[] bytes = new int[6];
        bytes[0] = 0x02 | (random.nextInt(0x40) << 2);
        for (int i = 1; i < 6; i++) bytes[i] = random.nextInt(256);
        StringBuilder sb = new StringBuilder(17);
        for (int i = 0; i < 6; i++) {
            if (i > 0) sb.append(':');
            sb.append(String.format(Locale.US, "%02x", bytes[i]));
        }
        return sb.toString();
    }

    /** Generates an IMEI with a valid Luhn check digit so SDK validation does not reject it. */
    private static String imei(Random random) {
        StringBuilder sb = new StringBuilder("35");
        for (int i = 0; i < 12; i++) {
            sb.append((char) ('0' + random.nextInt(10)));
        }
        int sum = 0;
        for (int i = 0; i < sb.length(); i++) {
            int digit = sb.charAt(i) - '0';
            if ((i & 1) == 1) {
                digit *= 2;
                if (digit > 9) digit -= 9;
            }
            sum += digit;
        }
        int check = (10 - (sum % 10)) % 10;
        sb.append((char) ('0' + check));
        return sb.toString();
    }

    private static String buildCpuInfo(String model, String hardware, Random random) {
        StringBuilder sb = new StringBuilder();
        sb.append("processor\t: AArch64 Processor rev 14 (aarch64)\n");
        sb.append("processor\t: AArch64 Processor rev 14 (aarch64)\n");
        sb.append("Features\t: fp asimd evtstrm aes pmull sha1 sha2 crc32 atomics fphp asimdhp "
                + "cpuid asimdrdm lrcpc dcpop asimddp\n");
        sb.append("CPU implementer\t: 0x51\n");
        sb.append("CPU architecture: 8\n");
        sb.append("CPU variant\t: 0x").append(Integer.toHexString(0xd + random.nextInt(4))).append('\n');
        sb.append("CPU part\t: 0x").append(Integer.toHexString(0x800 + random.nextInt(0x100)))
                .append('\n');
        sb.append("CPU revision\t: ").append(2 + random.nextInt(6)).append('\n');
        sb.append('\n');
        sb.append("Hardware\t: ").append(hardware == null ? "qualcomm" : hardware).append('\n');
        sb.append("Model\t: ").append(model == null ? "Pixel" : model).append('\n');
        return sb.toString();
    }
}
