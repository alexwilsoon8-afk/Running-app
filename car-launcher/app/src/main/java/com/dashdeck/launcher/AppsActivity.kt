package com.dashdeck.launcher

import android.app.Activity
import android.content.Intent
import android.content.pm.ResolveInfo
import android.graphics.drawable.Drawable
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.Button
import android.widget.GridView
import android.widget.ImageView
import android.widget.TextView

/**
 * Every installed app. Opened normally it's the app drawer; opened with
 * [EXTRA_DOCK_SLOT] it's the picker for a dock spot.
 */
class AppsActivity : Activity() {

    private data class AppEntry(val pkg: String, val label: String, val info: ResolveInfo) {
        var icon: Drawable? = null
    }

    private var dockSlot = -1

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_apps)
        dockSlot = intent.getIntExtra(EXTRA_DOCK_SLOT, -1)
        val prefs = Prefs(this)

        if (dockSlot >= 0) {
            findViewById<TextView>(R.id.appsTitle).text = getString(R.string.pick_app)
            findViewById<Button>(R.id.appsClear).apply {
                visibility = View.VISIBLE
                setOnClickListener { prefs.setDockApp(dockSlot, null); finish() }
            }
        }

        val grid = findViewById<GridView>(R.id.appsGrid)
        Thread {
            val pm = packageManager
            val query = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            val apps = pm.queryIntentActivities(query, 0)
                .filter { it.activityInfo.packageName != packageName }
                .map { AppEntry(it.activityInfo.packageName, it.loadLabel(pm).toString(), it) }
                .distinctBy { it.pkg }
                .sortedBy { it.label.lowercase() }
            runOnUiThread {
                if (isFinishing) return@runOnUiThread
                grid.adapter = Adapter(apps)
                grid.setOnItemClickListener { _, _, position, _ ->
                    val app = apps[position]
                    if (dockSlot >= 0) {
                        prefs.setDockApp(dockSlot, app.pkg)
                    } else {
                        Launch.app(this, app.pkg)
                    }
                    finish()
                }
            }
        }.start()
    }

    private inner class Adapter(private val apps: List<AppEntry>) : BaseAdapter() {
        override fun getCount() = apps.size
        override fun getItem(position: Int) = apps[position]
        override fun getItemId(position: Int) = position.toLong()

        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
            val view = convertView ?: LayoutInflater.from(parent.context).inflate(R.layout.item_app, parent, false)
            val app = apps[position]
            if (app.icon == null) app.icon = app.info.loadIcon(packageManager)
            view.findViewById<ImageView>(R.id.appIcon).setImageDrawable(app.icon)
            view.findViewById<TextView>(R.id.appLabel).text = app.label
            return view
        }
    }

    companion object {
        const val EXTRA_DOCK_SLOT = "dock_slot"
    }
}
