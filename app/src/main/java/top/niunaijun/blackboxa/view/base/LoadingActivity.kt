package top.niunaijun.blackboxa.view.base

abstract class LoadingActivity : BaseActivity() {

    private lateinit var loadingView: MaterialLoadingDialog


    fun showLoading() {
        if (!this::loadingView.isInitialized) {
            loadingView = MaterialLoadingDialog()
        }

        if (!loadingView.isAdded) {
            loadingView.show(supportFragmentManager, "material-loading")
            supportFragmentManager.executePendingTransactions()
        }
    }


    fun hideLoading() {
        if (this::loadingView.isInitialized) {
            loadingView.dismissAllowingStateLoss()
        }
    }
}
