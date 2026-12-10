package top.niunaijun.blackboxa.view.launcher

import android.content.Context

/**
 * Persists the home screen layout.
 *
 * Until the user edits the home screen the launcher auto-fills it with the sandbox apps, so newly
 * installed apps show up immediately. As soon as an icon is added or removed the stored order is
 * used instead.
 */
class LauncherPrefs(context: Context) {

    private val prefs = context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun isCustomized(): Boolean = prefs.getBoolean(KEY_CUSTOMIZED, false)

    fun pinnedKeys(): List<String> {
        val raw = prefs.getString(KEY_PINNED, null) ?: return emptyList()
        return raw.split('\n').map { it.trim() }.filter { it.isNotEmpty() }
    }

    /** Saves the non-settings home entries and switches the launcher to the manual layout. */
    fun savePinned(keys: List<String>) {
        prefs.edit()
                .putString(KEY_PINNED, keys.joinToString("\n"))
                .putBoolean(KEY_CUSTOMIZED, true)
                .apply()
    }

    companion object {
        private const val PREFS_NAME = "blackbox_launcher_v2"
        private const val KEY_PINNED = "pinned_apps"
        private const val KEY_CUSTOMIZED = "home_customized"
    }
}
