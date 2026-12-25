package com.mysmartconnect.app.nav

import android.content.Context
import com.mysmartconnect.app.ble.BleManager
import com.mysmartconnect.app.ble.ConnectionState
import com.mysmartconnect.protocol.MapsNavGuidance
import com.mysmartconnect.protocol.MapsNavInput
import com.mysmartconnect.protocol.MapsNavParser
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.Locale

data class LiveNavUiState(
    val listenerConnected: Boolean = false,
    val mirrorEnabled: Boolean = true,
    /** True while a Google Maps route is active and producing guidance. */
    val active: Boolean = false,
    val guidance: MapsNavGuidance? = null,
    val rawExtras: String = "",
    val lastUpdateAtMs: Long? = null,
    val lastSentAtMs: Long? = null,
    val lastSentSummary: String? = null,
    val packetsSent: Int = 0,
    val statusMessage: String = "Grant Notification access to start mirroring Google Maps",
    val lastEvent: String = "idle",
)

/**
 * Process-wide bridge between [MapsNavListenerService] (Google Maps notifications) and
 * [BleManager] (Ronin `5A 4E` + `5B 4F` frames). Kept as a singleton so the listener service
 * can drive the cluster while the activity is in the background during navigation.
 */
object LiveNavBridge {

    private const val PREFS_NAME = "my_smart_connect_prefs"
    private const val KEY_MIRROR = "nav_mirror_enabled"

    /** Minimum spacing between two navigation frame pairs sent to the cluster. */
    private const val MIN_SEND_INTERVAL_MS = 1200L
    /** Keep-alive resend while the guidance itself did not change. */
    private const val REFRESH_INTERVAL_MS = 4000L

    private val _state = MutableStateFlow(LiveNavUiState())
    val state: StateFlow<LiveNavUiState> = _state.asStateFlow()

    @Volatile
    private var mirrorEnabledCache: Boolean? = null

    // All tracking fields are guarded by `this`.
    private var lastGoodMeters = -1
    private var lastInstruction = ""
    private var lastSentAtMs = 0L
    private var lastSentSummary: String? = null
    private var lastSentBucket: Int? = null
    private var lastSentEta: Int? = null

    private fun isMirrorEnabled(context: Context): Boolean {
        mirrorEnabledCache?.let { return it }
        synchronized(this) {
            mirrorEnabledCache?.let { return it }
            val value = prefs(context).getBoolean(KEY_MIRROR, true)
            mirrorEnabledCache = value
            _state.update { it.copy(mirrorEnabled = value) }
            return value
        }
    }

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun setMirrorEnabled(context: Context, enabled: Boolean) {
        mirrorEnabledCache = enabled
        prefs(context).edit().putBoolean(KEY_MIRROR, enabled).apply()
        synchronized(this) {
            resetTracking()
        }
        _state.update {
            it.copy(
                mirrorEnabled = enabled,
                statusMessage = if (enabled) {
                    "Mirroring enabled — waiting for Google Maps updates"
                } else {
                    "Mirroring paused — Google Maps is not sent to the bike"
                },
                lastEvent = if (enabled) "mirroring enabled" else "mirroring paused",
            )
        }
        if (enabled) resendCurrent(context)
    }

    fun setListenerConnected(context: Context, connected: Boolean) {
        val enabled = isMirrorEnabled(context)
        _state.update { s ->
            s.copy(
                listenerConnected = connected,
                mirrorEnabled = enabled,
                statusMessage = when {
                    !connected && !s.active -> "Notification access unavailable — grant it in Android settings"
                    !connected -> s.statusMessage
                    !enabled -> "Mirroring paused — Google Maps is not sent to the bike"
                    s.active -> s.statusMessage
                    else -> "Listening to Google Maps — start navigation in Maps"
                },
                lastEvent = if (connected) "listener connected" else "listener disconnected",
            )
        }
    }

    fun onMapsNotification(context: Context, input: MapsNavInput, rawDump: String) {
        val guidance = MapsNavParser.parse(input)
        val now = System.currentTimeMillis()
        val enabled = isMirrorEnabled(context)

        if (!guidance.hasUsableGuidance) {
            // "Starting navigation…", premature "Arriving" at route start, or empty placeholder.
            _state.update {
                it.copy(
                    listenerConnected = true,
                    mirrorEnabled = enabled,
                    rawExtras = rawDump,
                    lastUpdateAtMs = now,
                )
            }
            return
        }

        synchronized(this) {
            val changedInstruction = guidance.instruction != lastInstruction
            val dist = guidance.distanceToTurnMeters

            // Maps occasionally alternates the real leg with a degenerate one
            // (e.g. 43 km -> 15 m within milliseconds). While the instruction stays the same,
            // distance to the turn can only fall smoothly; reject wild jumps.
            if (!changedInstruction && lastGoodMeters > 0 && dist != null &&
                (dist < lastGoodMeters / 4 || dist > lastGoodMeters + 150)
            ) {
                _state.update { it.copy(rawExtras = rawDump, lastUpdateAtMs = now, lastEvent = "ignored Maps distance glitch (${dist} m)") }
                return
            }
            if (changedInstruction || lastGoodMeters <= 0 || (dist != null && dist <= lastGoodMeters)) {
                if (dist != null && dist > 10) lastGoodMeters = dist
            }
            lastInstruction = guidance.instruction

            val ble = BleManager.getInstance(context)
            val bleState = ble.state.value
            val bleReady = bleState.connectionState == ConnectionState.Connected && bleState.notificationsEnabled

            val bucket = dist?.let { MapsNavParser.clusterDistanceMeters(it) }
            val sinceLast = now - lastSentAtMs
            val summary = buildSummary(guidance)
            val changed = summary != lastSentSummary ||
                bucket != lastSentBucket ||
                guidance.etaMinutes != lastSentEta
            val sendNow = enabled && bleReady && when {
                lastSentAtMs == 0L -> true
                sinceLast < MIN_SEND_INTERVAL_MS -> false
                else -> changed || sinceLast >= REFRESH_INTERVAL_MS
            }

            if (sendNow) {
                ble.sendLiveNavigation(guidance)
                lastSentAtMs = now
                lastSentSummary = summary
                lastSentBucket = bucket
                lastSentEta = guidance.etaMinutes
            }

            val status = when {
                !enabled -> "Mirroring paused — Google Maps is not sent to the bike"
                !bleReady -> "Google Maps route detected — connect to your Ronin to mirror it"
                else -> "Mirroring to Ronin LCD: $summary"
            }
            _state.update {
                it.copy(
                    listenerConnected = true,
                    mirrorEnabled = enabled,
                    active = true,
                    guidance = guidance,
                    rawExtras = rawDump,
                    lastUpdateAtMs = now,
                    lastSentAtMs = if (sendNow) now else it.lastSentAtMs,
                    lastSentSummary = if (sendNow) summary else it.lastSentSummary,
                    packetsSent = if (sendNow) it.packetsSent + 1 else it.packetsSent,
                    statusMessage = status,
                    lastEvent = if (sendNow) "sent: $summary" else "received update (throttled)",
                )
            }
        }
    }

    fun onMapsNotificationRemoved(context: Context) {
        synchronized(this) {
            val wasActive = _state.value.active || _state.value.guidance != null
            resetTracking()
            val enabled = isMirrorEnabled(context)
            val ble = BleManager.getInstance(context)
            val bleState = ble.state.value
            val bleReady = bleState.connectionState == ConnectionState.Connected && bleState.notificationsEnabled
            if (wasActive && enabled && bleReady) {
                ble.sendLiveNavigationStopped()
            }
            _state.update { s ->
                s.copy(
                    active = false,
                    guidance = null,
                    lastSentSummary = null,
                    statusMessage = if (!s.listenerConnected) {
                        s.statusMessage
                    } else if (!enabled) {
                        "Mirroring paused — Google Maps is not sent to the bike"
                    } else {
                        "Listening to Google Maps — navigation ended"
                    },
                    lastEvent = if (wasActive) "navigation ended" else s.lastEvent,
                )
            }
        }
    }

    /** Called by [BleManager] once a fresh Ronin session (handshake + heartbeat) is live. */
    fun onBikeSessionStarted(context: Context) {
        resendCurrent(context)
    }

    /** Manually send the best-effort "navigation off" control frame (`5A 4E`, active = 0). */
    fun sendStopFrame(context: Context) {
        synchronized(this) { resetTracking() }
        BleManager.getInstance(context).sendLiveNavigationStopped()
        _state.update {
            it.copy(
                active = false,
                guidance = null,
                lastSentSummary = null,
                packetsSent = it.packetsSent + 1,
                statusMessage = "Stop frame sent — the next Google Maps update will resume mirroring",
                lastEvent = "stop frame sent",
            )
        }
    }

    private fun resendCurrent(context: Context) {
        synchronized(this) {
            val snapshot = _state.value
            val guidance = snapshot.guidance
            if (!isMirrorEnabled(context) || !snapshot.active || guidance == null) return
            val ble = BleManager.getInstance(context)
            val bleState = ble.state.value
            if (bleState.connectionState != ConnectionState.Connected || !bleState.notificationsEnabled) return

            resetTracking()
            ble.sendLiveNavigation(guidance)
            val now = System.currentTimeMillis()
            val summary = buildSummary(guidance)
            lastSentAtMs = now
            lastSentSummary = summary
            lastSentBucket = guidance.distanceToTurnMeters?.let { MapsNavParser.clusterDistanceMeters(it) }
            lastSentEta = guidance.etaMinutes
            lastInstruction = guidance.instruction
            lastGoodMeters = guidance.distanceToTurnMeters?.takeIf { it > 10 } ?: -1
            _state.update {
                it.copy(
                    lastSentAtMs = now,
                    lastSentSummary = summary,
                    packetsSent = it.packetsSent + 1,
                    lastEvent = "resent: $summary",
                )
            }
        }
    }

    private fun resetTracking() {
        lastGoodMeters = -1
        lastInstruction = ""
        lastSentAtMs = 0L
        lastSentSummary = null
        lastSentBucket = null
        lastSentEta = null
    }

    fun buildSummary(guidance: MapsNavGuidance): String {
        val parts = mutableListOf<String>()
        parts += guidance.maneuver.defaultText
        guidance.distanceToTurnMeters?.let { parts += formatDistance(it) }
        guidance.etaMinutes?.let { parts += "$it min" }
        if (guidance.lcdText.isNotBlank()) parts += "LCD \"${guidance.lcdText}\""
        return parts.joinToString(" · ")
    }

    fun formatDistance(meters: Int): String = when {
        meters < 1000 -> "$meters m"
        meters < 10_000 -> String.format(Locale.US, "%.1f km", meters / 1000.0)
        else -> "${meters / 1000} km"
    }
}
