package top.niunaijun.blackboxa.view.launcher

import android.content.res.ColorStateList
import android.view.View
import android.widget.TextView

/**
 * Small colored badge with the sandbox space number, drawn on the bottom end corner of an app
 * icon. It only appears when the device has apps in more than one space, so single-space setups
 * stay clean.
 */
object LauncherUserBadge {

    private val COLORS = intArrayOf(
            0xFF3D5AFE.toInt(),
            0xFF00A86B.toInt(),
            0xFFFF6D00.toInt(),
            0xFFAA00FF.toInt(),
            0xFF00B8D4.toInt(),
            0xFFFF1744.toInt()
    )

    fun colorFor(userId: Int): Int = COLORS[((userId % COLORS.size) + COLORS.size) % COLORS.size]

    fun bind(badge: TextView, userId: Int, show: Boolean) {
        if (!show) {
            badge.visibility = View.GONE
            return
        }
        badge.visibility = View.VISIBLE
        badge.text = userId.toString()
        badge.backgroundTintList = ColorStateList.valueOf(colorFor(userId))
    }
}
