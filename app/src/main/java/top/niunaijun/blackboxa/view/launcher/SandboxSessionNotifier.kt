package top.niunaijun.blackboxa.view.launcher

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import androidx.annotation.RequiresApi
import androidx.core.app.NotificationCompat
import top.niunaijun.blackboxa.R

/**
 * Keeps a low priority notification around while a sandbox app runs.
 *
 * Sandbox apps live in their own tasks, so the system recents already lets the user switch between
 * them. The notification adds a reliable one tap way back to the launcher, no matter how deep the
 * sandbox app's own back stack is.
 */
object SandboxSessionNotifier {

    private const val TAG = "SandboxSession"
    private const val CHANNEL_ID = "sandbox_session"
    private const val NOTIFICATION_ID = 0x5A4D

    fun show(context: Context, appLabel: String) {
        try {
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE)
                    as? NotificationManager ?: return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                ensureChannel(context, manager)
            }

            val contentIntent = Intent(context, LauncherActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            }
            val pendingFlags = PendingIntent.FLAG_UPDATE_CURRENT or
                    (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                        PendingIntent.FLAG_IMMUTABLE
                    } else {
                        0
                    })
            val pendingIntent = PendingIntent.getActivity(
                    context,
                    1,
                    contentIntent,
                    pendingFlags
            )

            val builder = NotificationCompat.Builder(context, CHANNEL_ID)
                    .setSmallIcon(R.drawable.ic_notification_sandbox)
                    .setContentTitle(context.getString(R.string.launcher_session_title))
                    .setContentText(context.getString(R.string.launcher_session_text, appLabel))
                    .setContentIntent(pendingIntent)
                    .setAutoCancel(true)
                    .setOnlyAlertOnce(true)
                    .setPriority(NotificationCompat.PRIORITY_LOW)
                    .addAction(
                            R.drawable.ic_notification_sandbox,
                            context.getString(R.string.launcher_back_to_home),
                            pendingIntent
                    )
            manager.notify(NOTIFICATION_ID, builder.build())
        } catch (t: Throwable) {
            Log.w(TAG, "Unable to show the session notification: ${t.message}")
        }
    }

    fun cancel(context: Context) {
        try {
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE)
                    as? NotificationManager
            manager?.cancel(NOTIFICATION_ID)
        } catch (t: Throwable) {
            Log.w(TAG, "Unable to cancel the session notification: ${t.message}")
        }
    }

    @RequiresApi(Build.VERSION_CODES.O)
    private fun ensureChannel(context: Context, manager: NotificationManager) {
        val channel = NotificationChannel(
                CHANNEL_ID,
                context.getString(R.string.launcher_session_channel),
                NotificationManager.IMPORTANCE_LOW
        )
        channel.setShowBadge(false)
        channel.lockscreenVisibility = Notification.VISIBILITY_PRIVATE
        manager.createNotificationChannel(channel)
    }
}
