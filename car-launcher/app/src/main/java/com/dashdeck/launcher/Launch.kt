package com.dashdeck.launcher

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast

/** Small helpers for opening other apps safely. */
object Launch {

    fun app(context: Context, pkg: String): Boolean {
        val intent = context.packageManager.getLaunchIntentForPackage(pkg)
        if (intent == null) {
            Toast.makeText(context, "That app isn't installed", Toast.LENGTH_SHORT).show()
            return false
        }
        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        return true
    }

    fun isInstalled(context: Context, pkg: String) =
        context.packageManager.getLaunchIntentForPackage(pkg) != null

    /** favorite = "home" or "work", as saved in Waze. Null just opens Waze. */
    fun waze(context: Context, favorite: String? = null) {
        if (!isInstalled(context, Prefs.WAZE)) {
            Toast.makeText(context, "Install Waze from the Play Store first", Toast.LENGTH_LONG).show()
            store(context, Prefs.WAZE)
            return
        }
        if (favorite == null) {
            app(context, Prefs.WAZE)
            return
        }
        val uri = Uri.parse("waze://?favorite=$favorite&navigate=yes")
        try {
            context.startActivity(
                Intent(Intent.ACTION_VIEW, uri).setPackage(Prefs.WAZE).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        } catch (e: ActivityNotFoundException) {
            app(context, Prefs.WAZE)
        }
    }

    fun store(context: Context, pkg: String) {
        try {
            context.startActivity(
                Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$pkg")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        } catch (_: ActivityNotFoundException) { }
    }

    fun settings(context: Context, action: String) {
        try {
            context.startActivity(Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(context, "This head unit hides that setting", Toast.LENGTH_LONG).show()
        }
    }
}
