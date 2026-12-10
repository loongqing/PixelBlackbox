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
import top.niunaijun.blackboxa.R

/**
 * Full screen loading page shown while the sandbox starts an app.
 *
 * It is deliberately a separate activity: the launcher window is covered until the sandbox app
 * (or the BlackBox launch screen) takes over, so there is no moment where an empty home screen is
 * visible. The page closes itself when it loses focus, i.e. as soon as another activity is on top,
 * and also gives up after a timeout so a failed launch cannot block the launcher.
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
            val intent = Intent(context, LaunchLoadingActivity::class.java).apply {
                putExtra(EXTRA_PACKAGE, app.packageName)
                putExtra(EXTRA_USER, app.userId)
                putExtra(EXTRA_LABEL, app.label)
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

        val label = intent.getStringExtra(EXTRA_LABEL).orEmpty()
        findViewById<TextView>(R.id.loadingLabel).text =
                getString(R.string.launcher_loading, label)

        val icon = readIcon()
        val iconView = findViewById<ImageView>(R.id.loadingIcon)
        if (icon != null) {
            iconView.setImageBitmap(icon)
        } else {
            iconView.visibility = View.GONE
        }

        findViewById<TextView>(R.id.cancelButton).setOnClickListener {
            cancelled = true
            finish()
        }
    }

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
