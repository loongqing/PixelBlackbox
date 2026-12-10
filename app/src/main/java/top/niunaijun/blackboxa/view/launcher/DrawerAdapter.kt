package top.niunaijun.blackboxa.view.launcher

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import top.niunaijun.blackboxa.R

/**
 * Flat, alphabetically ordered app grid used by the app drawer.
 *
 * The adapter keeps the complete app list and a filtered view so the search field never destroys
 * the data set.
 */
class DrawerAdapter(
        private val onClick: (LauncherApp) -> Unit,
        private val onLongClick: (LauncherApp) -> Unit
) : RecyclerView.Adapter<DrawerAdapter.AppHolder>() {

    private val allApps = ArrayList<LauncherApp>()
    private val visibleApps = ArrayList<LauncherApp>()

    var iconSizePx: Int = 0

    var showUserBadges: Boolean = false

    var visibleCount: Int = 0
        private set

    fun submit(apps: List<LauncherApp>, query: String) {
        allApps.clear()
        allApps.addAll(apps)
        applyQuery(query)
    }

    fun applyQuery(query: String) {
        val trimmed = query.trim()
        visibleApps.clear()
        if (trimmed.isEmpty()) {
            visibleApps.addAll(allApps)
        } else {
            visibleApps.addAll(
                    allApps.filter {
                        it.label.contains(trimmed, ignoreCase = true) ||
                                it.packageName.contains(trimmed, ignoreCase = true)
                    }
            )
        }
        visibleCount = visibleApps.size
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): AppHolder {
        val view = LayoutInflater.from(parent.context)
                .inflate(R.layout.item_drawer_app, parent, false)
        return AppHolder(view)
    }

    override fun getItemCount(): Int = visibleApps.size

    override fun onBindViewHolder(holder: AppHolder, position: Int) {
        holder.bind(visibleApps[position])
    }

    inner class AppHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {

        private val icon: ImageView = itemView.findViewById(R.id.appIcon)
        private val label: TextView = itemView.findViewById(R.id.appName)
        private val badge: TextView = itemView.findViewById(R.id.userBadge)

        fun bind(app: LauncherApp) {
            label.text = app.label
            LauncherUserBadge.bind(badge, app.userId, showUserBadges)
            val size = if (iconSizePx > 0) iconSizePx else icon.layoutParams.width
            AppIconLoader.loadAsync(itemView.context, app, size, icon)
            itemView.setOnClickListener { onClick(app) }
            itemView.setOnLongClickListener {
                onLongClick(app)
                true
            }
        }
    }
}
