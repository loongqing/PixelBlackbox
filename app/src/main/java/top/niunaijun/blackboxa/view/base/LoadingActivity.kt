package top.niunaijun.blackboxa.view.base

import android.view.KeyEvent
import androidx.core.content.ContextCompat
import com.google.android.material.color.MaterialColors
import com.roger.catloadinglibrary.CatLoadingView
import top.niunaijun.blackboxa.R


abstract class LoadingActivity : BaseActivity() {

    private lateinit var loadingView: CatLoadingView


    fun showLoading() {
        if (!this::loadingView.isInitialized) {
            loadingView = CatLoadingView()
        }

        if (!loadingView.isAdded) {
            val fallback = ContextCompat.getColor(this, R.color.primary)
            val background = try {
                MaterialColors.getColor(
                        this,
                        com.google.android.material.R.attr.colorPrimary,
                        fallback
                )
            } catch (t: Throwable) {
                fallback
            }
            loadingView.setBackgroundColor(background)
            loadingView.show(supportFragmentManager, "")
            supportFragmentManager.executePendingTransactions()
            loadingView.setClickCancelAble(false)
            loadingView.dialog?.setOnKeyListener { _, keyCode, _ ->
                if (keyCode == KeyEvent.KEYCODE_BACK || keyCode == KeyEvent.KEYCODE_ESCAPE) {
                    return@setOnKeyListener true
                }
                false
            }
        }
    }


    fun hideLoading() {
        if (this::loadingView.isInitialized) {
            loadingView.dismiss()
        }
    }
}