package top.niunaijun.blackboxa.view.launcher

import android.content.pm.ApplicationInfo

/**
 * One entry on the launcher: either an application installed in the BlackBox sandbox or the
 * built-in settings entry.
 *
 * Sandbox entries remember the space (user id) they belong to so the launcher can start them with
 * the matching BlackBox user. The settings entry is a pseudo app: it has no [ApplicationInfo] and
 * starts the BlackBox settings screen.
 */
data class LauncherApp(
        val key: String,
        val packageName: String,
        val label: String,
        val userId: Int = 0,
        val isSettings: Boolean = false,
        val applicationInfo: ApplicationInfo? = null
) {

    companion object {
        /** Marker used in preferences; cannot collide with a real package/space key. */
        const val SETTINGS_KEY = "@blackbox.settings"

        fun keyOf(packageName: String, userId: Int): String = "$packageName@$userId"
    }
}
