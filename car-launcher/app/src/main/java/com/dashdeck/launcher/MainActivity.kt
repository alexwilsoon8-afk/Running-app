package com.dashdeck.launcher

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.LayoutInflater
import android.view.View
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : Activity() {

    private lateinit var prefs: Prefs
    private val main = Handler(Looper.getMainLooper())
    private val slots by lazy { listOf<FrameLayout>(findViewById(R.id.slot0), findViewById(R.id.slot1), findViewById(R.id.slot2)) }

    private var builtVersion = Int.MIN_VALUE
    private var mediaPanel: MediaPanel? = null
    private val clockViews = mutableListOf<Pair<TextView, TextView>>()
    private var carView: View? = null
    private var navView: View? = null
    private var askedBt = false

    private val timeFormat = SimpleDateFormat("h:mm", Locale.getDefault())
    private val dateFormat = SimpleDateFormat("EEE d MMM", Locale.getDefault())

    private val tick = object : Runnable {
        override fun run() {
            updateClock()
            main.postDelayed(this, 1_000L - System.currentTimeMillis() % 1_000L)
        }
    }

    private val carObserver: (CarData) -> Unit = { renderCar(it) }
    private val navObserver: (NavInfo?) -> Unit = { renderNav(it) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        prefs = Prefs(this)
        findViewById<ImageButton>(R.id.settingsButton).setOnClickListener {
            startActivity(Intent(this, SettingsActivity::class.java))
        }
    }

    override fun onResume() {
        super.onResume()
        if (prefs.version != builtVersion) build()
        mediaPanel?.start()
        Bus.car.observe(carObserver)
        Bus.nav.observe(navObserver)
        main.post(tick)
        startObdIfWanted()
    }

    override fun onPause() {
        super.onPause()
        mediaPanel?.stop()
        Bus.car.remove(carObserver)
        Bus.nav.remove(navObserver)
        main.removeCallbacks(tick)
    }

    /** Home screen: the back button has nowhere to go. */
    @Deprecated("Launcher swallows back")
    override fun onBackPressed() { }

    // ---------- Building the screen from the user's choices ----------

    private fun build() {
        builtVersion = prefs.version
        val accent = prefs.accent
        applyWallpaper()

        mediaPanel?.stop()
        mediaPanel = null
        clockViews.clear()
        carView = null
        navView = null

        val inflater = LayoutInflater.from(this)
        slots.forEachIndexed { index, slot ->
            slot.removeAllViews()
            val panel = prefs.slot(index)
            slot.visibility = if (panel == Panel.NONE) View.GONE else View.VISIBLE
            val view = when (panel) {
                Panel.MEDIA -> inflater.inflate(R.layout.card_media, slot, false).also {
                    if (mediaPanel == null) mediaPanel = MediaPanel(it, accent)
                }
                Panel.NAV -> inflater.inflate(R.layout.card_nav, slot, false).also { bindNav(it, accent) }
                Panel.CAR -> inflater.inflate(R.layout.card_car, slot, false).also { bindCar(it, accent) }
                Panel.CLOCK -> inflater.inflate(R.layout.card_clock, slot, false).also {
                    val date = it.findViewById<TextView>(R.id.clockDate)
                    date.setTextColor(accent)
                    clockViews += it.findViewById<TextView>(R.id.clockTime) to date
                }
                Panel.NONE -> null
            }
            if (view != null) slot.addView(view)
        }
        buildDock()
        updateClock()
    }

    private fun applyWallpaper() {
        val image = findViewById<ImageView>(R.id.wallpaper)
        val scrim = findViewById<View>(R.id.scrim)
        val bitmap = prefs.wallpaperUri?.let { loadScaled(Uri.parse(it)) }
        image.setImageBitmap(bitmap)
        image.visibility = if (bitmap != null) View.VISIBLE else View.GONE
        scrim.visibility = image.visibility
    }

    /** Decodes the picture at roughly screen size so it doesn't eat memory. */
    private fun loadScaled(uri: Uri): Bitmap? = try {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        val target = maxOf(resources.displayMetrics.widthPixels, 1)
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= target) sample *= 2
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
    } catch (_: Exception) {
        null
    }

    private fun buildDock() {
        val dock = findViewById<LinearLayout>(R.id.dock)
        dock.removeAllViews()
        val inflater = LayoutInflater.from(this)
        val pm = packageManager
        for (i in 0 until Prefs.DOCK_SIZE) {
            val item = inflater.inflate(R.layout.item_app, dock, false)
            val icon = item.findViewById<ImageView>(R.id.appIcon)
            val label = item.findViewById<TextView>(R.id.appLabel)
            val pkg = prefs.dockApp(i)
            val info = pkg?.let { try { pm.getApplicationInfo(it, 0) } catch (_: Exception) { null } }
            if (pkg != null && info != null && Launch.isInstalled(this, pkg)) {
                icon.setImageDrawable(pm.getApplicationIcon(info))
                label.text = pm.getApplicationLabel(info)
                item.setOnClickListener { Launch.app(this, pkg) }
            } else {
                icon.setImageResource(R.drawable.ic_add)
                icon.imageTintList = ColorStateList.valueOf(0x66FFFFFF)
                label.text = if (pkg != null) "Install" else ""
                item.setOnClickListener {
                    if (pkg != null) Launch.store(this, pkg) else pickDockApp(i)
                }
            }
            item.setOnLongClickListener { pickDockApp(i); true }
            dock.addView(item, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f))
        }
        val all = inflater.inflate(R.layout.item_app, dock, false)
        all.findViewById<ImageView>(R.id.appIcon).apply {
            setImageResource(R.drawable.ic_apps)
            imageTintList = ColorStateList.valueOf(prefs.accent)
        }
        all.findViewById<TextView>(R.id.appLabel).text = getString(R.string.all_apps)
        all.setOnClickListener { startActivity(Intent(this, AppsActivity::class.java)) }
        dock.addView(all, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f))
    }

    private fun pickDockApp(slot: Int) {
        startActivity(Intent(this, AppsActivity::class.java).putExtra(AppsActivity.EXTRA_DOCK_SLOT, slot))
    }

    // ---------- Navigation panel ----------

    private fun bindNav(view: View, accent: Int) {
        navView = view
        view.findViewById<TextView>(R.id.navLabel).setTextColor(accent)
        view.findViewById<ImageView>(R.id.navArrow).imageTintList = ColorStateList.valueOf(accent)
        view.findViewById<Button>(R.id.navHome).setOnClickListener { Launch.waze(this, "home") }
        view.findViewById<Button>(R.id.navWork).setOnClickListener { Launch.waze(this, "work") }
        view.findViewById<Button>(R.id.navOpen).setOnClickListener { Launch.waze(this) }
        view.findViewById<View>(R.id.navTurnBox).setOnClickListener {
            Launch.app(this, Bus.nav.value?.app ?: Prefs.WAZE)
        }
    }

    private fun renderNav(info: NavInfo?) {
        val view = navView ?: return
        val title = view.findViewById<TextView>(R.id.navTitle)
        val text = view.findViewById<TextView>(R.id.navText)
        if (info == null) {
            title.text = "No trip running"
            text.text = if (MediaListenerService.isAllowed(this)) "Pick a place below to start Waze"
            else "Allow song and Waze info in Settings to see turns here"
        } else {
            title.text = info.title.ifEmpty { info.text }
            text.text = if (info.title.isEmpty()) "" else info.text
        }
    }

    // ---------- Car data panel ----------

    private fun bindCar(view: View, accent: Int) {
        carView = view
        view.findViewById<TextView>(R.id.carLabel).setTextColor(accent)
        stat(view, R.id.carRpm, "RPM")
        stat(view, R.id.carCoolant, "Coolant °C")
        stat(view, R.id.carVolts, "Battery V")
        stat(view, R.id.carThrottle, "Throttle %")
        view.setOnClickListener { startActivity(Intent(this, SettingsActivity::class.java)) }
    }

    private fun stat(card: View, id: Int, label: String) {
        card.findViewById<View>(id).findViewById<TextView>(R.id.statLabel).text = label
    }

    private fun setStat(card: View, id: Int, value: String) {
        card.findViewById<View>(id).findViewById<TextView>(R.id.statValue).text = value
    }

    private fun renderCar(data: CarData) {
        findViewById<TextView>(R.id.topCar).text =
            if (data.connected) data.volts?.let { "%.1f V".format(it) } ?: "OBD connected" else ""
        val view = carView ?: return
        view.findViewById<TextView>(R.id.carStatus).text =
            if (!prefs.obdEnabled) "Tap to set up an OBD adapter" else data.status
        view.findViewById<TextView>(R.id.carSpeed).text = data.speed?.toString() ?: "--"
        setStat(view, R.id.carRpm, data.rpm?.toString() ?: "--")
        setStat(view, R.id.carCoolant, data.coolant?.toString() ?: "--")
        setStat(view, R.id.carVolts, data.volts?.let { "%.1f".format(it) } ?: "--")
        setStat(view, R.id.carThrottle, data.throttle?.toString() ?: "--")
        // Warn if the engine is running hot (normal is roughly 85-100 °C).
        val hot = (data.coolant ?: 0) >= 105
        view.findViewById<View>(R.id.carCoolant).findViewById<TextView>(R.id.statValue)
            .setTextColor(if (hot) 0xFFFF5252.toInt() else 0xFFFFFFFF.toInt())
    }

    private fun startObdIfWanted() {
        val address = prefs.obdAddress
        if (!prefs.obdEnabled || address == null) {
            ObdClient.stop()
            return
        }
        if (Build.VERSION.SDK_INT >= 31 &&
            checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED
        ) {
            if (!askedBt) {
                askedBt = true
                requestPermissions(arrayOf(Manifest.permission.BLUETOOTH_CONNECT), REQ_BT)
            }
            return
        }
        ObdClient.start(this, address)
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQ_BT && grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) {
            startObdIfWanted()
        }
    }

    // ---------- Clock ----------

    private fun updateClock() {
        val now = Date()
        val time = timeFormat.format(now)
        val date = dateFormat.format(now)
        findViewById<TextView>(R.id.topClock).text = time
        findViewById<TextView>(R.id.topDate).text = date
        clockViews.forEach { (t, d) -> t.text = time; d.text = date }
    }

    companion object {
        private const val REQ_BT = 1
    }
}
