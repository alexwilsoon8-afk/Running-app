package com.dashdeck.launcher

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlertDialog
import android.bluetooth.BluetoothManager
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.LinearLayout
import android.widget.Spinner
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast

class SettingsActivity : Activity() {

    private lateinit var prefs: Prefs

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_settings)
        prefs = Prefs(this)

        findViewById<Button>(R.id.setHome).setOnClickListener {
            Launch.settings(this, Settings.ACTION_HOME_SETTINGS)
        }
        findViewById<Button>(R.id.allowNotifications).setOnClickListener {
            Launch.settings(this, Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
        }

        buildSwatches()
        findViewById<Button>(R.id.pickWallpaper).setOnClickListener {
            val pick = Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/*")
            try {
                startActivityForResult(pick, REQ_WALLPAPER)
            } catch (_: Exception) {
                Toast.makeText(this, "No file picker on this head unit", Toast.LENGTH_LONG).show()
            }
        }
        findViewById<Button>(R.id.clearWallpaper).setOnClickListener {
            prefs.wallpaperUri = null
            Toast.makeText(this, "Background set to black", Toast.LENGTH_SHORT).show()
        }

        buildSlotSpinners()

        val obdSwitch = findViewById<Switch>(R.id.obdEnabled)
        obdSwitch.isChecked = prefs.obdEnabled
        obdSwitch.setOnCheckedChangeListener { _, on ->
            prefs.obdEnabled = on
            if (on && prefs.obdAddress == null) pickObd()
        }
        findViewById<Button>(R.id.pickObd).setOnClickListener { pickObd() }
    }

    override fun onResume() {
        super.onResume()
        val status = findViewById<TextView>(R.id.notificationStatus)
        if (MediaListenerService.isAllowed(this)) {
            status.text = "Allowed. Song and Waze info will show on the home screen."
            status.setTextColor(0xFF3DDC84.toInt())
        } else {
            status.text = "Not allowed yet. Find DashDeck in the list and switch it on."
            status.setTextColor(0xFFFFB020.toInt())
        }
        findViewById<Button>(R.id.pickObd).text =
            prefs.obdName?.let { "OBD adapter: $it (tap to change)" } ?: "Choose OBD adapter"
    }

    private fun buildSwatches() {
        val row = findViewById<LinearLayout>(R.id.swatches)
        row.removeAllViews()
        val size = (48 * resources.displayMetrics.density).toInt()
        val gap = (14 * resources.displayMetrics.density).toInt()
        Prefs.ACCENTS.forEach { colour ->
            val swatch = View(this).apply {
                setBackgroundResource(R.drawable.swatch)
                backgroundTintList = ColorStateList.valueOf(colour)
                alpha = if (colour == prefs.accent) 1f else 0.45f
                scaleX = if (colour == prefs.accent) 1.15f else 1f
                scaleY = scaleX
                contentDescription = "Accent colour"
                setOnClickListener {
                    prefs.accent = colour
                    buildSwatches()
                }
            }
            row.addView(swatch, LinearLayout.LayoutParams(size, size).apply { marginEnd = gap })
        }
    }

    private fun buildSlotSpinners() {
        val panels = Panel.entries
        val ids = intArrayOf(R.id.slotSpinner0, R.id.slotSpinner1, R.id.slotSpinner2)
        ids.forEachIndexed { index, id ->
            val spinner = findViewById<Spinner>(id)
            spinner.adapter = ArrayAdapter(
                this, android.R.layout.simple_spinner_dropdown_item, panels.map { it.label }
            )
            spinner.setSelection(panels.indexOf(prefs.slot(index)))
            spinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, rowId: Long) {
                    prefs.setSlot(index, panels[position])
                }
                override fun onNothingSelected(parent: AdapterView<*>?) {}
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun pickObd() {
        if (Build.VERSION.SDK_INT >= 31 &&
            checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.BLUETOOTH_CONNECT), REQ_BT)
            return
        }
        val adapter = getSystemService(BluetoothManager::class.java)?.adapter
        if (adapter == null || !adapter.isEnabled) {
            Toast.makeText(this, "Turn Bluetooth on first", Toast.LENGTH_LONG).show()
            Launch.settings(this, Settings.ACTION_BLUETOOTH_SETTINGS)
            return
        }
        val devices = adapter.bondedDevices.orEmpty().toList()
        if (devices.isEmpty()) {
            Toast.makeText(this, "Pair the OBD adapter in Bluetooth settings first (PIN 1234 or 0000)", Toast.LENGTH_LONG).show()
            Launch.settings(this, Settings.ACTION_BLUETOOTH_SETTINGS)
            return
        }
        // Put the likely OBD adapters at the top of the list.
        val sorted = devices.sortedByDescending { d ->
            val n = (d.name ?: "").uppercase()
            listOf("OBD", "ELM", "VLINK", "V-LINK", "VGATE", "KONNWEI").any { it in n }
        }
        val names = sorted.map { "${it.name ?: "Unknown"}  (${it.address})" }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("Which one is the OBD adapter?")
            .setItems(names) { _, which ->
                val d = sorted[which]
                prefs.obdAddress = d.address
                prefs.obdName = d.name ?: d.address
                prefs.obdEnabled = true
                findViewById<Switch>(R.id.obdEnabled).isChecked = true
                onResume()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQ_BT && grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) pickObd()
    }

    @Deprecated("Uses the platform picker result")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        val uri = data?.data
        if (requestCode == REQ_WALLPAPER && resultCode == RESULT_OK && uri != null) {
            try {
                contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            } catch (_: SecurityException) { }
            prefs.wallpaperUri = uri.toString()
            Toast.makeText(this, "Background saved", Toast.LENGTH_SHORT).show()
        }
    }

    companion object {
        private const val REQ_WALLPAPER = 10
        private const val REQ_BT = 11
    }
}
