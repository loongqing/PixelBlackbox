package top.niunaijun.blackboxa.view.main

import android.content.Intent
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import top.niunaijun.blackbox.BlackBoxCore
import top.niunaijun.blackboxa.util.AppLockManager
import top.niunaijun.blackboxa.view.lock.LockActivity


class ShortcutActivity:AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val pkg = intent.getStringExtra("pkg")
        val userID = intent.getIntExtra("userId",0)

        if (AppLockManager.isEnabled(this) && !AppLockManager.isUnlocked()) {
            startActivity(Intent(this, LockActivity::class.java).apply {
                putExtra(LockActivity.EXTRA_NEXT_PACKAGE, pkg)
                putExtra(LockActivity.EXTRA_NEXT_USER, userID)
                putExtra(LockActivity.EXTRA_NEXT_LABEL, pkg)
            })
            finish()
            return
        }

        lifecycleScope.launch {
            BlackBoxCore.get().launchApk(pkg,userID)
            finish()
        }
    }
}