package com.mysmartconnect.app.nav

import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

/**
 * Watches the notification stream for Google Maps' navigation notification and forwards
 * each update to [LiveNavBridge], which mirrors it onto the Ronin LCD.
 */
class MapsNavListenerService : NotificationListenerService() {

    override fun onListenerConnected() {
        super.onListenerConnected()
        LiveNavBridge.setListenerConnected(applicationContext, true)
        // Pick up navigation that is already running (e.g. app restarted mid-ride).
        val active = try {
            activeNotifications
        } catch (_: Throwable) {
            null
        }
        active?.forEach { sbn ->
            if (MapsNavNotificationReader.isNavigationNotification(sbn)) {
                LiveNavBridge.onMapsNotification(
                    applicationContext,
                    MapsNavNotificationReader.read(sbn),
                    MapsNavNotificationReader.dumpExtras(sbn),
                )
            }
        }
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        LiveNavBridge.setListenerConnected(applicationContext, false)
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (sbn == null || !MapsNavNotificationReader.isNavigationNotification(sbn)) return
        LiveNavBridge.onMapsNotification(
            applicationContext,
            MapsNavNotificationReader.read(sbn),
            MapsNavNotificationReader.dumpExtras(sbn),
        )
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        if (sbn == null || !MapsNavNotificationReader.isNavigationNotification(sbn)) return
        LiveNavBridge.onMapsNotificationRemoved(applicationContext)
    }
}
