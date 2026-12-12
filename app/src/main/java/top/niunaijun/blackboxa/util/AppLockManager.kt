package top.niunaijun.blackboxa.util

import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Base64
import java.security.MessageDigest
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/**
 * App lock, duress password and launcher disguise.
 *
 * The password is never stored in clear text: only a PBKDF2-SHA1 hash with a fixed application
 * salt is persisted. The lock state is in memory, so a process restart always starts locked;
 * leaving the app for more than a moment locks it again.
 */
object AppLockManager {

    const val DISGUISE_NONE = 0
    const val DISGUISE_CALCULATOR = 1

    private const val PREFS = "pixelbox_lock"
    private const val KEY_ENABLED = "enabled"
    private const val KEY_PASSWORD = "password"
    private const val KEY_DURESS = "duress"
    private const val KEY_DISGUISE = "disguise"

    private const val ALIAS_DEFAULT = "io.lq.pixelbox.LauncherDefaultAlias"
    private const val ALIAS_CALCULATOR = "io.lq.pixelbox.LauncherCalculatorAlias"

    private val handler = Handler(Looper.getMainLooper())
    private var startedActivities = 0
    private var installed = false

    @Volatile
    private var unlocked = false

    private val lockRunnable = Runnable {
        if (startedActivities <= 0) {
            unlocked = false
        }
    }

    fun isUnlocked(): Boolean = unlocked

    fun markUnlocked() {
        unlocked = true
        handler.removeCallbacks(lockRunnable)
    }

    fun lock() {
        unlocked = false
    }

    fun isEnabled(context: Context): Boolean =
            prefs(context).getBoolean(KEY_ENABLED, false) && hasPassword(context)

    fun hasPassword(context: Context): Boolean =
            !prefs(context).getString(KEY_PASSWORD, null).isNullOrEmpty()

    fun hasDuress(context: Context): Boolean =
            !prefs(context).getString(KEY_DURESS, null).isNullOrEmpty()

    fun disguise(context: Context): Int {
        // Migrate the removed calendar disguise (old value 2) to "no disguise".
        val saved = prefs(context).getInt(KEY_DISGUISE, DISGUISE_NONE)
        return if (saved == DISGUISE_CALCULATOR) DISGUISE_CALCULATOR else DISGUISE_NONE
    }

    fun setEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_ENABLED, enabled).apply()
        if (!enabled) {
            unlocked = true
            // A disguise without a lock would only hide the icon, so restore the real one.
            setDisguise(context, DISGUISE_NONE)
        }
    }

    fun setPassword(context: Context, password: String) {
        prefs(context).edit().putString(KEY_PASSWORD, hash(password)).apply()
    }

    fun setDuress(context: Context, password: String?) {
        val editor = prefs(context).edit()
        if (password.isNullOrEmpty()) {
            editor.remove(KEY_DURESS)
        } else {
            editor.putString(KEY_DURESS, hash(password))
        }
        editor.apply()
    }

    fun verify(context: Context, password: String): Boolean {
        val stored = prefs(context).getString(KEY_PASSWORD, null).orEmpty()
        if (stored.isEmpty()) return false
        val candidate = hash(password)
        if (candidate.isEmpty()) return false
        return constantTimeEquals(stored, candidate)
    }

    fun isDuress(context: Context, password: String): Boolean {
        val stored = prefs(context).getString(KEY_DURESS, null) ?: return false
        return constantTimeEquals(stored, hash(password))
    }

    fun isNumericPassword(context: Context): Boolean {
        // We cannot reverse the hash; the caller enforces numeric input when a password is set
        // while the calculator disguise is selected.
        return prefs(context).getBoolean("numeric_password", false)
    }

    fun setNumericPassword(context: Context, numeric: Boolean) {
        prefs(context).edit().putBoolean("numeric_password", numeric).apply()
    }

    fun isNumericDuress(context: Context): Boolean =
            prefs(context).getBoolean("numeric_duress", false)

    fun setNumericDuress(context: Context, numeric: Boolean) {
        prefs(context).edit().putBoolean("numeric_duress", numeric).apply()
    }

    fun setDisguise(context: Context, mode: Int) {
        val normalized = if (mode == DISGUISE_CALCULATOR) DISGUISE_CALCULATOR else DISGUISE_NONE
        prefs(context).edit().putInt(KEY_DISGUISE, normalized).apply()
        applyAlias(context, normalized)
    }

    fun clearAll(context: Context) {
        prefs(context).edit().clear().apply()
        unlocked = true
        applyAlias(context, DISGUISE_NONE)
    }

    fun applyAlias(context: Context, mode: Int) {
        val pm = context.packageManager
        val default = ComponentName(context.packageName, ALIAS_DEFAULT)
        val calculator = ComponentName(context.packageName, ALIAS_CALCULATOR)
        setComponent(pm, default, mode != DISGUISE_CALCULATOR)
        setComponent(pm, calculator, mode == DISGUISE_CALCULATOR)
    }

    /** Restores the alias that matches the saved disguise at process start. */
    fun restoreAlias(context: Context) {
        applyAlias(context, disguise(context))
    }

    private fun setComponent(pm: PackageManager, component: ComponentName, enabled: Boolean) {
        try {
            pm.setComponentEnabledSetting(
                    component,
                    if (enabled) PackageManager.COMPONENT_ENABLED_STATE_ENABLED
                    else PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                    PackageManager.DONT_KILL_APP)
        } catch (t: Throwable) {
            // Alias may be missing in an older manifest; ignore.
        }
    }

    fun install(application: Application) {
        if (installed) return
        installed = true
        startedActivities = 0
        application.registerActivityLifecycleCallbacks(object :
                Application.ActivityLifecycleCallbacks {
            override fun onActivityStarted(activity: android.app.Activity) {
                startedActivities++
                handler.removeCallbacks(lockRunnable)
            }

            override fun onActivityStopped(activity: android.app.Activity) {
                startedActivities = (startedActivities - 1).coerceAtLeast(0)
                if (startedActivities == 0 && isEnabled(application)) {
                    handler.removeCallbacks(lockRunnable)
                    handler.postDelayed(lockRunnable, 1200L)
                }
            }

            override fun onActivityCreated(activity: android.app.Activity, state: Bundle?) {}
            override fun onActivityResumed(activity: android.app.Activity) {}
            override fun onActivityPaused(activity: android.app.Activity) {}
            override fun onActivitySaveInstanceState(activity: android.app.Activity, outState: Bundle) {}
            override fun onActivityDestroyed(activity: android.app.Activity) {}
        })
    }

    private fun prefs(context: Context) =
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun hash(password: String): String {
        return try {
            val spec = PBEKeySpec(password.toCharArray(), "PixelBox/app-lock/v1".toByteArray(),
                    20000, 256)
            val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA1")
            val bytes = factory.generateSecret(spec).encoded
            Base64.encodeToString(bytes, Base64.NO_WRAP)
        } catch (t: Throwable) {
            ""
        }
    }

    private fun constantTimeEquals(a: String, b: String): Boolean =
            MessageDigest.isEqual(a.toByteArray(), b.toByteArray())
}
