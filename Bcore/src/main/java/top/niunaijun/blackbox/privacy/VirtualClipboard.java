package top.niunaijun.blackbox.privacy;

import android.content.ClipData;
import android.content.ClipDescription;
import android.text.TextUtils;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;

import top.niunaijun.blackbox.core.env.BEnvironment;

/**
 * Per virtual app clipboard storage. Isolated clips never reach the real system clipboard, so two
 * sandboxed apps (and the host) cannot read each other's passwords, codes or shopping links.
 */
public final class VirtualClipboard {

    private VirtualClipboard() {
    }

    public static String read(String packageName, int userId) {
        try {
            File file = BEnvironment.getVirtualClipboardFile(packageName, userId);
            if (!file.exists()) return "";
            FileInputStream in = new FileInputStream(file);
            try {
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                byte[] buffer = new byte[4096];
                int read;
                while ((read = in.read(buffer)) != -1) {
                    out.write(buffer, 0, read);
                }
                return new String(out.toByteArray(), StandardCharsets.UTF_8);
            } finally {
                in.close();
            }
        } catch (Throwable t) {
            return "";
        }
    }

    public static void write(String packageName, int userId, String text) {
        try {
            File file = BEnvironment.getVirtualClipboardFile(packageName, userId);
            File parent = file.getParentFile();
            if (parent != null && !parent.exists()) {
                //noinspection ResultOfMethodCallIgnored
                parent.mkdirs();
            }
            if (TextUtils.isEmpty(text)) {
                //noinspection ResultOfMethodCallIgnored
                file.delete();
                return;
            }
            FileOutputStream out = new FileOutputStream(file, false);
            try {
                out.write(text.getBytes(StandardCharsets.UTF_8));
            } finally {
                out.close();
            }
        } catch (Throwable ignored) {
        }
    }

    public static void clear(String packageName, int userId) {
        write(packageName, userId, "");
    }

    public static ClipData toClipData(String text) {
        if (TextUtils.isEmpty(text)) return null;
        return ClipData.newPlainText("BlackBox clipboard", text);
    }

    public static ClipDescription description(ClipData clipData) {
        if (clipData == null) {
            return new ClipDescription("BlackBox clipboard", new String[]{"text/plain"});
        }
        return clipData.getDescription();
    }

    /** Extracts the first textual item from a ClipData. */
    public static String textOf(ClipData clipData) {
        if (clipData == null || clipData.getItemCount() == 0) return "";
        try {
            ClipData.Item item = clipData.getItemAt(0);
            CharSequence text = item.getText();
            if (text != null) return text.toString();
            if (item.getUri() != null) return item.getUri().toString();
            if (item.getIntent() != null && item.getIntent().getDataString() != null) {
                return item.getIntent().getDataString();
            }
            if (item.getHtmlText() != null) return item.getHtmlText();
        } catch (Throwable ignored) {
        }
        return "";
    }
}
