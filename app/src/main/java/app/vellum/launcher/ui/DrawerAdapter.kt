package app.vellum.launcher.ui

import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import app.vellum.launcher.R
import app.vellum.launcher.data.AppEntry
import app.vellum.launcher.data.AppRepository

class DrawerAdapter(
    private val repository: AppRepository,
    private val onClick: (AppEntry) -> Unit,
    private val onLongClick: (AppEntry) -> Unit
) : RecyclerView.Adapter<DrawerAdapter.Holder>() {

    private var items: List<AppEntry> = emptyList()
    private var pinnedSet: Set<String> = emptySet()
    private var monochrome: Boolean = true

    private val monoFilter = ColorMatrixColorFilter(
        ColorMatrix().apply { setSaturation(0.18f) }
    )

    fun submit(newItems: List<AppEntry>, pinned: Set<String>, mono: Boolean) {
        items = newItems
        pinnedSet = pinned
        monochrome = mono
        notifyDataSetChanged()
    }

    fun getItems(): List<AppEntry> = items

    fun findFirstPositionForLetter(letter: Char): Int {
        return items.indexOfFirst { it.initial == letter }
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_drawer_app, parent, false)
        return Holder(view)
    }

    override fun getItemCount(): Int = items.size

    override fun onBindViewHolder(holder: Holder, position: Int) {
        val app = items[position]
        holder.label.text = app.label
        val isPinned = app.packageName in pinnedSet
        val isVellumSuite = app.packageName.startsWith("app.vellum.")
        when {
            isPinned -> {
                holder.badge.visibility = View.VISIBLE
                holder.badge.text = "PIN"
            }
            isVellumSuite -> {
                holder.badge.visibility = View.VISIBLE
                holder.badge.text = "VELLUM"
            }
            else -> {
                holder.badge.visibility = View.GONE
                holder.badge.text = ""
            }
        }

        holder.icon.setImageDrawable(repository.getIcon(app))
        holder.icon.colorFilter = if (monochrome) monoFilter else null
        holder.icon.alpha = if (monochrome) 0.88f else 1.0f

        holder.itemView.setOnClickListener { onClick(app) }
        holder.itemView.setOnLongClickListener {
            onLongClick(app)
            true
        }
    }

    class Holder(view: View) : RecyclerView.ViewHolder(view) {
        val icon: ImageView = view.findViewById(R.id.drawerAppIcon)
        val label: TextView = view.findViewById(R.id.drawerAppLabel)
        val badge: TextView = view.findViewById(R.id.drawerAppBadge)
    }
}
