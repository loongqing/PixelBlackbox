package top.niunaijun.blackboxa.view.setting

import android.os.Bundle
import com.google.android.material.appbar.MaterialToolbar
import top.niunaijun.blackboxa.R
import top.niunaijun.blackboxa.view.base.BaseActivity

class PrivacyAppsActivity : BaseActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_setting)
        val toolbar = findViewById<MaterialToolbar>(R.id.toolbar_layout)
                ?: findViewById<MaterialToolbar>(R.id.toolbar)
        if (toolbar != null) {
            initToolbar(toolbar, R.string.privacy_sandbox, true)
        } else {
            finish()
            return
        }
        supportFragmentManager.beginTransaction()
                .replace(R.id.fragment, PrivacyAppsFragment())
                .commit()
    }
}
