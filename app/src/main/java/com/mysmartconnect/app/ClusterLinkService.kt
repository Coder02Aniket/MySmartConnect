package com.mysmartconnect.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.mysmartconnect.app.ble.BleManager
import com.mysmartconnect.app.ble.ConnectionState
import com.mysmartconnect.app.data.AppPrefs
import com.mysmartconnect.app.parking.ParkingPermissions

/**
 * Low-importance foreground service started while the Ronin BLE session is active.
 * It keeps the process alive while Google Maps is in the foreground so telemetry, the
 * 2-second clock heartbeat and the turn-by-turn bridge keep running in a rider's pocket.
 *
 * When the rider enables "Save parked location" and grants fine location permission, the
 * service also declares the `location` foreground type so Android keeps location requests
 * allowed while the bike is being parked. If that type cannot be used the service falls back
 * to `connectedDevice` only.
 */
class ClusterLinkService : Service() {

    override fun onCreate() {
        super.onCreate()
        ensureChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val isRefresh = intent?.action == ACTION_REFRESH
        val bleState = BleManager.getInstance(this).state.value
        val ready = bleState.connectionState == ConnectionState.Connected
        if (!ready && (isRefresh || intent == null)) {
            stopSelf()
            return START_NOT_STICKY
        }

        val notification = buildNotification()
        val started = try {
            startAsForeground(notification, foregroundTypes())
            true
        } catch (_: Throwable) {
            // e.g. location FGS prerequisite missing: fall back to connectedDevice only.
            try {
                startAsForeground(notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE)
                true
            } catch (_: Throwable) {
                false
            }
        }
        if (!started) {
            stopSelf()
            return START_NOT_STICKY
        }
        return START_STICKY
    }

    private fun startAsForeground(notification: Notification, types: Int) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIFICATION_ID, notification, types)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun foregroundTypes(): Int {
        var types = ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val prefs = AppPrefs(this)
            if ((prefs.isParkingEnabled || prefs.isRouteRecordingEnabled) && ParkingPermissions.hasFineLocation(this)) {
                types = types or ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
            }
        }
        return types
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun ensureChannel() {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Bike link",
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = "Keeps telemetry and Google Maps turn-by-turn alive while riding"
            setShowBadge(false)
        }
        manager.createNotificationChannel(channel)
    }

    private fun buildNotification(): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pending = PendingIntent.getActivity(
            this,
            0,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_nav)
            .setContentTitle("MySmartConnect")
            .setContentText("Bike connected — telemetry & Maps turn-by-turn active")
            .setContentIntent(pending)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .build()
    }

    companion object {
        private const val CHANNEL_ID = "cluster_link"
        private const val NOTIFICATION_ID = 42
        private const val ACTION_REFRESH = "com.mysmartconnect.app.action.REFRESH_LINK"
        private const val STOP_GRACE_MS = 2_000L

        private val handler = Handler(Looper.getMainLooper())

        @Volatile
        private var appContext: Context? = null

        private val deferredStop = Runnable {
            appContext?.let { ctx ->
                try {
                    ctx.stopService(Intent(ctx, ClusterLinkService::class.java))
                } catch (_: Throwable) {
                }
            }
        }

        /** Starts or refreshes the service when a Ronin session is live. */
        fun start(context: Context) {
            requestStart(context)
        }

        /** Re-evaluates foreground service types (e.g. after toggling parking/location). */
        fun refresh(context: Context) {
            requestStart(context)
        }

        private fun requestStart(context: Context) {
            val app = context.applicationContext
            appContext = app
            handler.removeCallbacks(deferredStop)
            val ready = BleManager.getInstance(app).state.value.connectionState == ConnectionState.Connected
            if (!ready) return
            try {
                ContextCompat.startForegroundService(
                    app,
                    Intent(app, ClusterLinkService::class.java).setAction(ACTION_REFRESH),
                )
            } catch (_: Throwable) {
                // HyperOS may block foreground-service starts from the background;
                // the BLE session keeps working without the service.
            }
        }

        /** Deferred stop (~2 s grace) so a quick reconnect/new session cancels it. */
        fun stop(context: Context) {
            val app = context.applicationContext
            appContext = app
            handler.removeCallbacks(deferredStop)
            handler.postDelayed(deferredStop, STOP_GRACE_MS)
        }

        /** Immediate stop, used when the user explicitly closes the app link. */
        fun stopNow(context: Context) {
            val app = context.applicationContext
            appContext = app
            handler.removeCallbacks(deferredStop)
            try {
                app.stopService(Intent(app, ClusterLinkService::class.java))
            } catch (_: Throwable) {
            }
        }
    }
}
