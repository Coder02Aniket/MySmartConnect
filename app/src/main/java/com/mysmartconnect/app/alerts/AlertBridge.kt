package com.mysmartconnect.app.alerts

import android.app.Notification
import android.content.Context
import android.os.Build
import android.service.notification.StatusBarNotification
import com.mysmartconnect.app.ble.BleManager
import com.mysmartconnect.app.ble.ConnectionState
import com.mysmartconnect.app.alerts.domain.AlertEvent
import com.mysmartconnect.app.alerts.domain.AlertKind
import com.mysmartconnect.app.alerts.domain.AlertNotificationInput
import com.mysmartconnect.app.alerts.domain.AlertParser
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class AlertUiState(
    val listenerConnected: Boolean = false,
    val lastEvent: AlertEvent? = null,
    val lastEventAtMs: Long? = null,
    val lastSentSummary: String? = null,
    val sentCount: Int = 0,
    val suppressedCount: Int = 0,
    val statusMessage: String = "Grant Notification Access to receive call and message alerts",
)

/**
 * Process-wide bridge from phone notifications (calls, SMS, WhatsApp) to the bike cluster.
 * Reuses the same NotificationListenerService as Google Maps mirroring but never alters the
 * Maps bridge: alerts are parsed by the pure [AlertParser] and only forwarded when the
 * corresponding toggle is on and the bike session is ready.
 *
 * Everything stays on the phone; notification text is never stored.
 */
object AlertBridge {

    private const val SAME_EVENT_WINDOW_MS = 45_000L
    private const val SAME_KEY_MIN_INTERVAL_MS = 8_000L
    private const val GLOBAL_COOLDOWN_MS = 4_000L

    private val _state = MutableStateFlow(AlertUiState())
    val state: StateFlow<AlertUiState> = _state.asStateFlow()

    @Volatile
    private var lastDedupKey: String? = null
    @Volatile
    private var lastDedupAtMs: Long = 0L
    @Volatile
    private var lastKey: String? = null
    @Volatile
    private var lastKeyAtMs: Long = 0L
    @Volatile
    private var lastSentAtMs: Long = 0L

    @Synchronized
    fun onListenerConnected(context: Context, connected: Boolean) {
        val appContext = context.applicationContext
        _state.update { s ->
            s.copy(
                listenerConnected = connected,
                statusMessage = statusFor(appContext, connected, s.lastSentSummary),
            )
        }
    }

    /** Re-evaluates the status line after alert toggles change. */
    fun refreshStatus(context: Context) {
        val appContext = context.applicationContext
        _state.update { s ->
            s.copy(statusMessage = statusFor(appContext, s.listenerConnected, s.lastSentSummary))
        }
    }

    fun onStatusBarNotification(context: Context, sbn: StatusBarNotification?) {
        if (sbn == null) return
        val appContext = context.applicationContext
        val prefs = AlertPrefs.get(appContext)
        val settings = prefs.settings.value
        if (!settings.callsEnabled && !settings.smsEnabled && !settings.whatsappEnabled) return

        val input = readInput(sbn) ?: return
        val event = AlertParser.parse(input, settings) ?: return
        deliver(appContext, event)
    }

    @Synchronized
    private fun deliver(context: Context, event: AlertEvent) {
        val now = System.currentTimeMillis()
        val dedupKey = lastDedupKey
        if (dedupKey == event.dedupKey && now - lastDedupAtMs < SAME_EVENT_WINDOW_MS) {
            _state.update { it.copy(suppressedCount = it.suppressedCount + 1) }
            return
        }
        if (lastKey == event.key && now - lastKeyAtMs < SAME_KEY_MIN_INTERVAL_MS) {
            _state.update { it.copy(suppressedCount = it.suppressedCount + 1) }
            return
        }
        if (now - lastSentAtMs < GLOBAL_COOLDOWN_MS) {
            _state.update { it.copy(suppressedCount = it.suppressedCount + 1) }
            return
        }

        val ble = BleManager.getInstance(context)
        val bleState = ble.state.value
        val ready = bleState.connectionState == ConnectionState.Connected && bleState.notificationsEnabled
        if (!ready) {
            lastDedupKey = event.dedupKey
            lastDedupAtMs = now
            lastKey = event.key
            lastKeyAtMs = now
            _state.update {
                it.copy(
                    lastEvent = event,
                    lastEventAtMs = now,
                    statusMessage = "Bike not connected — ${event.sourceLabel} alert skipped",
                )
            }
            return
        }

        val sent = try {
            when (event.kind) {
                AlertKind.CALL -> {
                    ble.sendTestCallerAlert(event.callerText ?: AlertParser.truncateLcd(event.title))
                }
                AlertKind.SMS, AlertKind.WHATSAPP -> {
                    ble.sendCustomBanner(event.bannerText)
                }
            }
            true
        } catch (_: Throwable) {
            false
        }

        lastDedupKey = event.dedupKey
        lastDedupAtMs = now
        lastKey = event.key
        lastKeyAtMs = now
        if (sent) lastSentAtMs = now

        val summary = when (event.kind) {
            AlertKind.CALL -> "Call ${event.callerText ?: event.title}"
            AlertKind.SMS, AlertKind.WHATSAPP -> event.bannerText
        }
        _state.update {
            if (sent) {
                it.copy(
                    lastEvent = event,
                    lastEventAtMs = now,
                    lastSentSummary = summary,
                    sentCount = it.sentCount + 1,
                    statusMessage = "Sent ${event.sourceLabel} alert: $summary",
                )
            } else {
                it.copy(
                    lastEvent = event,
                    lastEventAtMs = now,
                    statusMessage = "Could not send ${event.sourceLabel} alert",
                )
            }
        }
    }

    private fun statusFor(context: Context, connected: Boolean, lastSent: String?): String {
        val settings = AlertPrefs.get(context).settings.value
        val anyEnabled = settings.callsEnabled || settings.smsEnabled || settings.whatsappEnabled
        return when {
            !connected -> "Grant Notification Access to receive call and message alerts"
            !anyEnabled -> "Alerts off — enable calls, SMS or WhatsApp below"
            lastSent != null -> "Last alert sent: $lastSent"
            else -> "Listening for calls and messages"
        }
    }

    private fun readInput(sbn: StatusBarNotification): AlertNotificationInput? {
        val notification = sbn.notification ?: return null
        val extras = notification.extras ?: return null
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()
        val bigText = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.JELLY_BEAN) {
            extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()
        } else {
            null
        }
        val subText = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.KITKAT) {
            extras.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString()
        } else {
            null
        }
        val flags = notification.flags
        val isOngoing = (flags and Notification.FLAG_ONGOING_EVENT) != 0
        val isGroupSummary = (flags and Notification.FLAG_GROUP_SUMMARY) != 0
        return AlertNotificationInput(
            key = "${sbn.packageName}|${sbn.id}|${sbn.tag ?: ""}",
            packageName = sbn.packageName ?: return null,
            category = notification.category,
            title = title,
            text = text,
            bigText = bigText,
            subText = subText,
            isOngoing = isOngoing,
            isGroupSummary = isGroupSummary,
            isClearable = sbn.isClearable,
            postedAtMs = sbn.postTime,
        )
    }
}
