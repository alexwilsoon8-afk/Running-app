package com.dashdeck.launcher

import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

/**
 * Once the user allows it, Android lets this service:
 *  - see which app is playing music (so MediaPanel can show and control it)
 *  - read the next-turn notification that Waze / Google Maps post during a trip
 */
class MediaListenerService : NotificationListenerService() {

    override fun onListenerConnected() {
        try {
            activeNotifications?.forEach { handle(it) }
        } catch (_: SecurityException) { }
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) = handle(sbn)

    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        if (sbn.packageName in NAV_APPS && Bus.nav.value?.app == sbn.packageName) Bus.nav.post(null)
    }

    private fun handle(sbn: StatusBarNotification) {
        if (sbn.packageName !in NAV_APPS) return
        val extras = sbn.notification?.extras ?: return
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty().trim()
        val text = (extras.getCharSequence(Notification.EXTRA_BIG_TEXT)
            ?: extras.getCharSequence(Notification.EXTRA_TEXT))?.toString().orEmpty().trim()
        if (title.isEmpty() && text.isEmpty()) return
        Bus.nav.post(NavInfo(sbn.packageName, title, text))
    }

    companion object {
        val NAV_APPS = setOf(Prefs.WAZE, "com.google.android.apps.maps")

        fun component(context: Context) = ComponentName(context, MediaListenerService::class.java)

        fun isAllowed(context: Context): Boolean {
            val enabled = Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners")
                ?: return false
            return enabled.contains(component(context).flattenToString())
        }
    }
}
