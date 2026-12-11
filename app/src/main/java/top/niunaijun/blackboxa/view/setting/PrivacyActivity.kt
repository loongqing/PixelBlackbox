package top.niunaijun.blackboxa.view.setting

import android.content.Context
import android.content.Intent
import android.os.Bundle
import com.google.android.material.appbar.MaterialToolbar
import top.niunaijun.blackboxa.R
import top.niunaijun.blackboxa.view.base.BaseActivity

/** Per app privacy center, opened from the app manager or the launcher long press menu. */
class PrivacyActivity : BaseActivity() {

    companion object {
        private const val EXTRA_PACKAGE = "package"
        private const val EXTRA_USER = "userId"
        private const val EXTRA_LABEL = "label"

        fun start(context: Context, packageName: String, userId: Int, label: String) {
            val intent = Intent(context, PrivacyActivity::class.java).apply {
                putExtra(EXTRA_PACKAGE, packageName)
                putExtra(EXTRA_USER, userId)
                putExtra(EXTRA_LABEL, label)
            }
            context.startActivity(intent)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_setting)
        val toolbar = findViewById<MaterialToolbar>(R.id.toolbar_layout)
                ?: findViewById<MaterialToolbar>(R.id.toolbar)
        if (toolbar != null) {
            initToolbar(toolbar, R.string.privacy_settings, true)
        } else {
            finish()
            return
        }

        val packageName = intent.getStringExtra(EXTRA_PACKAGE)
        if (packageName.isNullOrEmpty()) {
            finish()
            return
        }
        val userId = intent.getIntExtra(EXTRA_USER, 0)
        val label = intent.getStringExtra(EXTRA_LABEL) ?: packageName
        toolbar.title = getString(R.string.privacy_title_fmt, label)
        toolbar.subtitle = packageName

        supportFragmentManager.beginTransaction()
                .replace(R.id.fragment, PrivacyFragment.newInstance(packageName, userId, label))
                .commit()
    }
}
