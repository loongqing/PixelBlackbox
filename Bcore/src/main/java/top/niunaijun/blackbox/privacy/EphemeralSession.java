package top.niunaijun.blackbox.privacy;

import android.os.Handler;
import android.os.Looper;
import android.util.Log;

/**
 * Ephemeral sandbox guard.
 *
 * <p>When an app is marked ephemeral, the first time it leaves the foreground a short grace timer
 * starts (covers permission dialogs and split screen switches). If it is still in the background
 * when the timer fires, its data, caches and identity are destroyed and the process exits. The next
 * launch therefore starts as a brand new "phone".</p>
 */
public final class EphemeralSession {

    private static final String TAG = "EphemeralSession";
    private static final long GRACE_MS = 8000L;

    private static final Handler sHandler = new Handler(Looper.getMainLooper());
    private static int sResumed;
    private static boolean sArmed;
    private static boolean sExecuted;

    private static final Runnable sWipe = new Runnable() {
        @Override
        public void run() {
            if (!sArmed || sExecuted || sResumed > 0) return;
            PrivacyConfig config = PrivacyRuntime.policy();
            if (!config.ephemeral) return;
            sExecuted = true;
            Log.i(TAG, "Ephemeral app left foreground, wiping " + PrivacyRuntime.packageName());
            new Thread(new Runnable() {
                @Override
                public void run() {
                    PrivacyWiper.wipeEphemeralAndKill(PrivacyRuntime.packageName(),
                            PrivacyRuntime.userId());
                }
            }, "ephemeral-wipe").start();
        }
    };

    private EphemeralSession() {
    }

    public static void onActivityResumed() {
        if (!PrivacyRuntime.isActive() || !PrivacyRuntime.policy().ephemeral) return;
        sResumed++;
        if (sResumed > 0) {
            sArmed = true;
            sHandler.removeCallbacks(sWipe);
        }
    }

    public static void onActivityPaused() {
        if (!PrivacyRuntime.isActive() || !PrivacyRuntime.policy().ephemeral) return;
        if (sResumed > 0) sResumed--;
        if (sResumed == 0 && sArmed && !sExecuted) {
            sHandler.removeCallbacks(sWipe);
            sHandler.postDelayed(sWipe, GRACE_MS);
        }
    }
}
