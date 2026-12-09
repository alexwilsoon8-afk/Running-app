package com.dashdeck.launcher

import android.content.Context
import android.graphics.Color

/** The home screen panels a slot can show. */
enum class Panel(val id: String, val label: String) {
    MEDIA("media", "Music"),
    NAV("nav", "Navigation"),
    CAR("car", "Car data"),
    CLOCK("clock", "Clock"),
    NONE("none", "Nothing");

    companion object {
        fun fromId(id: String?): Panel = entries.firstOrNull { it.id == id } ?: NONE
    }
}

/** Everything the user can customise, saved on the head unit. */
class Prefs(context: Context) {
    private val sp = context.getSharedPreferences("dashdeck", Context.MODE_PRIVATE)

    var accent: Int
        get() = sp.getInt("accent", ACCENTS[0])
        set(value) = sp.edit().putInt("accent", value).apply()

    fun slot(index: Int): Panel = Panel.fromId(sp.getString("slot$index", DEFAULT_SLOTS[index].id))
    fun setSlot(index: Int, panel: Panel) = sp.edit().putString("slot$index", panel.id).apply()

    /** Package name in a dock spot, or null when the spot is empty. */
    fun dockApp(index: Int): String? =
        sp.getString("dock$index", DEFAULT_DOCK.getOrNull(index))?.takeIf { it.isNotEmpty() }

    fun setDockApp(index: Int, pkg: String?) = sp.edit().putString("dock$index", pkg ?: "").apply()

    var wallpaperUri: String?
        get() = sp.getString("wallpaper", null)
        set(value) = sp.edit().putString("wallpaper", value).apply()

    var obdEnabled: Boolean
        get() = sp.getBoolean("obdEnabled", false)
        set(value) = sp.edit().putBoolean("obdEnabled", value).apply()

    var obdAddress: String?
        get() = sp.getString("obdAddress", null)
        set(value) = sp.edit().putString("obdAddress", value).apply()

    var obdName: String?
        get() = sp.getString("obdName", null)
        set(value) = sp.edit().putString("obdName", value).apply()

    /** Bumped on every change so the home screen knows to rebuild. */
    val version: Int get() = sp.all.hashCode()

    companion object {
        const val DOCK_SIZE = 6
        const val WAZE = "com.waze"
        const val SPOTIFY = "com.spotify.music"

        val ACCENTS = intArrayOf(
            Color.parseColor("#2EC4FF"), // sky blue
            Color.parseColor("#3DDC84"), // green
            Color.parseColor("#FFB020"), // amber
            Color.parseColor("#FF5252"), // red
            Color.parseColor("#B388FF"), // purple
            Color.parseColor("#FFFFFF"), // white
        )
        val DEFAULT_SLOTS = arrayOf(Panel.NAV, Panel.MEDIA, Panel.CAR)
        val DEFAULT_DOCK = listOf(WAZE, SPOTIFY)
    }
}
