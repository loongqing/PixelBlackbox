package top.niunaijun.blackboxa.view.launcher

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.view.View
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.niunaijun.blackbox.BlackBoxCore
import top.niunaijun.blackbox.privacy.PrivacyStore
import top.niunaijun.blackbox.privacy.PrivacyWiper
import top.niunaijun.blackboxa.R

/**
 * Full screen loading page shown while the sandbox starts an app.
 *
 * It is deliberately a separate activity: it covers the launcher until the sandbox app is in
 * front, so no empty home screen is visible. Bcore's own launch screen is disabled, so this is the
 * only loading page. It closes itself when it loses focus, i.e. as soon as another activity is on
 * top, and also gives up after a timeout so a failed launch cannot block the launcher.
 */
class LaunchLoadingActivity : AppCompatActivity() {

    companion object {
        private const val TAG = "LaunchLoading"

        private const val EXTRA_PACKAGE = "extra_package"
        private const val EXTRA_USER = "extra_user"
        private const val EXTRA_LABEL = "extra_label"
        private const val EXTRA_ICON = "extra_icon"

        private const val LAUNCH_DELAY_MS = 120L
        private const val FINISH_DELAY_MS = 300L
        private const val TIMEOUT_MS = 20_000L

        fun start(context: Context, app: LauncherApp, icon: Bitmap?) {
            start(context, app.packageName, app.userId, app.label, icon)
        }

        /** Used by the app manager, which has a package/label/icon but no [LauncherApp]. */
        fun start(
                context: Context,
                packageName: String,
                userId: Int,
                label: String,
                icon: Bitmap?
        ) {
            val intent = Intent(context, LaunchLoadingActivity::class.java).apply {
                putExtra(EXTRA_PACKAGE, packageName)
                putExtra(EXTRA_USER, userId)
                putExtra(EXTRA_LABEL, label)
                if (icon != null) putExtra(EXTRA_ICON, icon)
            }
            context.startActivity(intent)
        }
    }

    private var launchStarted = false
    private var cancelled = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_launch_loading)

        val labelView = findViewById<TextView>(R.id.loadingLabel)
        val label = intent.getStringExtra(EXTRA_LABEL).orEmpty()
        labelView.text = getString(R.string.launcher_loading, label)

        val icon = readIcon()
        val iconView = findViewById<ImageView>(R.id.loadingIcon)
        if (icon != null) {
            iconView.setImageBitmap(icon)
        } else {
            iconView.visibility = View.GONE
            (iconView.parent as? View)?.visibility = View.GONE
        }

        val cancelButton = findViewById<TextView>(R.id.cancelButton)
        cancelButton.setOnClickListener {
            cancelled = true
            finish()
        }

        animateContent(
                findViewById<View>(R.id.loadingRoot),
                iconView.parent as? View,
                labelView,
                findViewById<View>(R.id.loadingSpinner),
                cancelButton
        )
    }

    private fun animateContent(
            root: View,
            iconCard: View?,
            label: View,
            spinner: View,
            cancel: View
    ) {
        iconCard?.apply {
            alpha = 0f
            scaleX = 0.8f
            scaleY = 0.8f
        }
        label.apply {
            alpha = 0f
            translationY = dp(12)
        }
        spinner.alpha = 0f
        cancel.alpha = 0f

        root.post {
            iconCard?.animate()
                    ?.alpha(1f)
                    ?.scaleX(1f)
                    ?.scaleY(1f)
                    ?.setDuration(320L)
                    ?.setInterpolator(android.view.animation.OvershootInterpolator(0.7f))
                    ?.start()
            label.animate()
                    .alpha(1f)
                    .translationY(0f)
                    .setStartDelay(40L)
                    .setDuration(260L)
                    .setInterpolator(android.view.animation.DecelerateInterpolator())
                    .start()
            spinner.animate()
                    .alpha(1f)
                    .setStartDelay(140L)
                    .setDuration(220L)
                    .start()
            cancel.animate()
                    .alpha(1f)
                    .setStartDelay(200L)
                    .setDuration(220L)
                    .start()
        }
    }

    private fun dp(value: Int): Float = value * resources.displayMetrics.density

    @Suppress("DEPRECATION")
    private fun readIcon(): Bitmap? {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                intent.getParcelableExtra(EXTRA_ICON, Bitmap::class.java)
            } else {
                intent.getParcelableExtra(EXTRA_ICON)
            }
        } catch (t: Throwable) {
            null
        }
    }

    override fun onResume() {
        super.onResume()
        if (!launchStarted) {
            launchStarted = true
            window.decorView.postDelayed({ startSandboxApp() }, LAUNCH_DELAY_MS)
        }
    }

    override fun onPause() {
        super.onPause()
        // Another activity is now on top: this page has done its job.
        if (launchStarted) {
            window.decorView.postDelayed({
                if (!isFinishing && !isDestroyed) {
                    finish()
                }
            }, FINISH_DELAY_MS)
        }
    }

    private fun startSandboxApp() {
        if (cancelled) return
        val packageName = intent.getStringExtra(EXTRA_PACKAGE)
        if (packageName.isNullOrEmpty()) {
            finish()
            return
        }
        val userId = intent.getIntExtra(EXTRA_USER, 0)
        val label = intent.getStringExtra(EXTRA_LABEL) ?: packageName

        lifecycleScope.launch {
            if (cancelled) return@launch
            val launched = withContext(Dispatchers.IO) {
                try {
                    // Ephemeral apps always start from a clean slate, even if the previous process
                    // was killed by the system before its own wipe timer fired.
                    val config = PrivacyStore.get(packageName, userId)
                    if (config.ephemeral) {
                        try {
                            BlackBoxCore.get().stopPackage(packageName, userId)
                        } catch (t: Throwable) {
                            Log.w(TAG, "ephemeral stop failed: ${t.message}")
                        }
                        PrivacyWiper.wipeApp(packageName, userId)
                        PrivacyStore.resetFingerprint(packageName, userId)
                    }
                    BlackBoxCore.get().launchApk(packageName, userId)
                } catch (t: Throwable) {
                    Log.w(TAG, "Unable to start $packageName: ${t.message}")
                    false
                }
            }
            if (!launched) {
                Toast.makeText(
                        this@LaunchLoadingActivity,
                        getString(R.string.launcher_start_failed, label),
                        Toast.LENGTH_SHORT
                ).show()
                finish()
                return@launch
            }

            SandboxSessionNotifier.show(this@LaunchLoadingActivity, label)

            // If nothing covered this page within the timeout, do not keep it forever.
            window.decorView.postDelayed({
                if (!isFinishing && !isDestroyed && hasWindowFocus()) {
                    finish()
                }
            }, TIMEOUT_MS)
        }
    }
}
