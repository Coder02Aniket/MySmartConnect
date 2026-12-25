package com.mysmartconnect.app.nav

import android.content.ComponentName
import android.content.Context
import android.service.notification.NotificationListenerService
import androidx.core.app.NotificationManagerCompat

/**
 * Helpers around the NotificationListenerService grant required for the Google Maps bridge.
 */
object NotificationAccess {

    fun isGranted(context: Context): Boolean =
        NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName)

    /** Asks the system to rebind the listener service (useful after returning from Settings). */
    fun requestRebind(context: Context) {
        try {
            NotificationListenerService.requestRebind(
                ComponentName(context.applicationContext, MapsNavListenerService::class.java),
            )
        } catch (_: Throwable) {
        }
    }
}
