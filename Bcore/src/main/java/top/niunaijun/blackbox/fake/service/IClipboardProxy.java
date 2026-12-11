package top.niunaijun.blackbox.fake.service;

import android.content.ClipData;
import android.content.ClipDescription;
import android.content.Context;
import android.os.IBinder;

import java.lang.reflect.Method;

import black.android.content.BRIClipboardStub;
import black.android.content.BRClipboardManager;
import black.android.os.BRServiceManager;
import top.niunaijun.blackbox.fake.hook.BinderInvocationStub;
import top.niunaijun.blackbox.privacy.PrivacyConfig;
import top.niunaijun.blackbox.privacy.PrivacyRuntime;
import top.niunaijun.blackbox.privacy.PrivacyStore;
import top.niunaijun.blackbox.privacy.VirtualClipboard;
import top.niunaijun.blackbox.utils.Slog;

/**
 * Virtual clipboard.
 *
 * <p>Isolated mode keeps every virtual app's clipboard completely inside the engine: writes never
 * reach the system clipboard and reads never see the host clipboard. Empty mode always returns
 * {@code null} (useful against clipboard sniffing ads). Passthrough restores the original
 * behaviour. Reads and writes are recorded in the clipboard audit log when enabled.</p>
 */
public class IClipboardProxy extends BinderInvocationStub {

    public static final String TAG = "IClipboardProxy";

    public IClipboardProxy() {
        super(BRServiceManager.get().getService(Context.CLIPBOARD_SERVICE));
    }

    @Override
    protected Object getWho() {
        return BRIClipboardStub.get().asInterface(
                BRServiceManager.get().getService(Context.CLIPBOARD_SERVICE));
    }

    @Override
    protected void inject(Object baseInvocation, Object proxyInvocation) {
        replaceSystemService(Context.CLIPBOARD_SERVICE);
        try {
            BRClipboardManager.get()._set_sService((android.os.IInterface) proxyInvocation);
        } catch (Throwable ignored) {
        }
    }

    @Override
    public boolean isBadEnv() {
        return false;
    }

    private PrivacyConfig policy() {
        return PrivacyRuntime.policy();
    }

    private boolean passthrough() {
        return policy().clipboardMode == PrivacyConfig.CLIPBOARD_PASSTHROUGH;
    }

    @Override
    public Object invoke(Object proxy, Method method, Object[] args) throws Throwable {
        String name = method.getName();
        try {
            switch (name) {
                case "setPrimaryClip": {
                    ClipData clip = findClipData(args);
                    if (passthrough()) {
                        return method.invoke(getBase(), args);
                    }
                    String text = VirtualClipboard.textOf(clip);
                    VirtualClipboard.write(PrivacyRuntime.packageName(), PrivacyRuntime.userId(), text);
                    if (policy().clipboardAudit) {
                        PrivacyStore.auditClipboard("WRITE", PrivacyRuntime.packageName());
                    }
                    return null;
                }
                case "getPrimaryClip": {
                    if (passthrough()) {
                        return method.invoke(getBase(), args);
                    }
                    if (policy().clipboardAudit) {
                        PrivacyStore.auditClipboard("READ", PrivacyRuntime.packageName());
                    }
                    if (policy().clipboardMode == PrivacyConfig.CLIPBOARD_EMPTY) {
                        return null;
                    }
                    String text = VirtualClipboard.read(PrivacyRuntime.packageName(),
                            PrivacyRuntime.userId());
                    return VirtualClipboard.toClipData(text);
                }
                case "getPrimaryClipDescription": {
                    if (passthrough()) {
                        return method.invoke(getBase(), args);
                    }
                    if (policy().clipboardMode == PrivacyConfig.CLIPBOARD_EMPTY) {
                        return null;
                    }
                    String text = VirtualClipboard.read(PrivacyRuntime.packageName(),
                            PrivacyRuntime.userId());
                    if (text.isEmpty()) return null;
                    return VirtualClipboard.description(VirtualClipboard.toClipData(text));
                }
                case "hasPrimaryClip": {
                    if (passthrough()) {
                        return method.invoke(getBase(), args);
                    }
                    if (policy().clipboardMode == PrivacyConfig.CLIPBOARD_EMPTY) return false;
                    return !VirtualClipboard.read(PrivacyRuntime.packageName(),
                            PrivacyRuntime.userId()).isEmpty();
                }
                case "hasClipboardText": {
                    if (passthrough()) {
                        return method.invoke(getBase(), args);
                    }
                    return !VirtualClipboard.read(PrivacyRuntime.packageName(),
                            PrivacyRuntime.userId()).isEmpty();
                }
                case "clearPrimaryClip": {
                    if (passthrough()) {
                        return method.invoke(getBase(), args);
                    }
                    VirtualClipboard.clear(PrivacyRuntime.packageName(), PrivacyRuntime.userId());
                    return null;
                }
                case "addPrimaryClipChangedListener": {
                    if (passthrough()) {
                        return method.invoke(getBase(), args);
                    }
                    // Isolated clips never change behind the app's back, so a real listener would
                    // only leak the host clipboard change count.
                    return null;
                }
                case "removePrimaryClipChangedListener": {
                    if (passthrough()) {
                        return method.invoke(getBase(), args);
                    }
                    return null;
                }
                default:
                    return method.invoke(getBase(), args);
            }
        } catch (Throwable t) {
            Throwable cause = t.getCause() != null ? t.getCause() : t;
            Slog.w(TAG, "clipboard " + name + " failed: " + cause.getMessage());
            if (name.startsWith("get") || name.startsWith("has")) return null;
            return null;
        }
    }

    private ClipData findClipData(Object[] args) {
        if (args == null) return null;
        for (Object arg : args) {
            if (arg instanceof ClipData) return (ClipData) arg;
        }
        return null;
    }
}
