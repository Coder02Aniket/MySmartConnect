package com.mysmartconnect.app.nav

import android.content.Context
import android.os.Handler
import android.os.Looper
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
 *
 * Verified against the original TVS Connect HCI capture: while navigating, TVS Connect sends
 * a `5A 4E` + `5B 4F` pair roughly every 500 ms (34 identical pairs in 16.5 s). The Ronin LCD
 * only keeps the turn-by-turn screen up while those frames keep arriving, so this bridge runs
 * a 500 ms keep-alive ticker that re-sends the latest guidance even when Google Maps is quiet.
 */
object LiveNavBridge {

    private const val PREFS_NAME = "my_smart_connect_prefs"
    private const val KEY_MIRROR = "nav_mirror_enabled"

    /**
     * TVS Connect measured cadence: 34 `5A 4E` frames over 16,511 ms = 500.3 ms average.
     * The Ronin LCD clears navigation when the gap exceeds ~0.7-1 s.
     */
    const val KEEP_ALIVE_INTERVAL_MS = 500L

    private val _state = MutableStateFlow(LiveNavUiState())
    val state: StateFlow<LiveNavUiState> = _state.asStateFlow()

    private val handler = Handler(Looper.getMainLooper())

    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var mirrorEnabledCache: Boolean? = null

    // Main-thread confined keep-alive loop state.
    private var keepAliveRunning = false

    private val keepAliveRunnable = object : Runnable {
        override fun run() {
            if (tickKeepAlive()) {
                handler.postDelayed(this, KEEP_ALIVE_INTERVAL_MS)
            } else {
                keepAliveRunning = false
            }
        }
    }

    // Tracking fields are guarded by `this`.
    private var lastGoodMeters = -1
    private var lastInstruction = ""

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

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

    fun setMirrorEnabled(context: Context, enabled: Boolean) {
        appContext = context.applicationContext
        mirrorEnabledCache = enabled
        prefs(context).edit().putBoolean(KEY_MIRROR, enabled).apply()
        synchronized(this) { resetTracking() }
        if (!enabled) stopKeepAlive()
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
        appContext = context.applicationContext
        val enabled = isMirrorEnabled(context)
        if (!connected) {
            // No listener means no more Maps updates: stop re-sending so the cluster can
            // time out naturally instead of freezing a stale turn on screen.
            stopKeepAlive()
            synchronized(this) { resetTracking() }
            _state.update {
                it.copy(
                    listenerConnected = false,
                    mirrorEnabled = enabled,
                    active = false,
                    guidance = null,
                    lastSentSummary = null,
                    lastSentAtMs = null,
                    statusMessage = "Notification access unavailable — grant it in Android settings",
                    lastEvent = "listener disconnected",
                )
            }
            return
        }
        _state.update { s ->
            s.copy(
                listenerConnected = true,
                mirrorEnabled = enabled,
                statusMessage = when {
                    !enabled -> "Mirroring paused — Google Maps is not sent to the bike"
                    s.active -> s.statusMessage
                    else -> "Listening to Google Maps — start navigation in Maps"
                },
                lastEvent = "listener connected",
            )
        }
    }

    fun onMapsNotification(context: Context, input: MapsNavInput, rawDump: String) {
        appContext = context.applicationContext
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

        val accepted = synchronized(this) {
            val changedInstruction = guidance.instruction != lastInstruction
            val dist = guidance.distanceToTurnMeters

            // Maps occasionally alternates the real leg with a degenerate one
            // (e.g. 43 km -> 15 m within milliseconds). While the instruction stays the same,
            // distance to the turn can only fall smoothly; reject wild jumps.
            if (!changedInstruction && lastGoodMeters > 0 && dist != null &&
                (dist < lastGoodMeters / 4 || dist > lastGoodMeters + 150)
            ) {
                false
            } else {
                if (changedInstruction || lastGoodMeters <= 0 || (dist != null && dist <= lastGoodMeters)) {
                    if (dist != null && dist > 10) lastGoodMeters = dist
                }
                lastInstruction = guidance.instruction
                true
            }
        }

        if (!accepted) {
            _state.update {
                it.copy(
                    rawExtras = rawDump,
                    lastUpdateAtMs = now,
                    lastEvent = "ignored Maps distance glitch",
                )
            }
            return
        }

        val ble = BleManager.getInstance(context)
        val bleState = ble.state.value
        val bleReady = bleState.connectionState == ConnectionState.Connected && bleState.notificationsEnabled
        val wasActive = _state.value.active
        val summary = buildSummary(guidance)

        _state.update {
            it.copy(
                listenerConnected = true,
                mirrorEnabled = enabled,
                active = true,
                guidance = guidance,
                rawExtras = rawDump,
                lastUpdateAtMs = now,
                statusMessage = when {
                    !enabled -> "Mirroring paused — Google Maps is not sent to the bike"
                    !bleReady -> "Google Maps route detected — connect to your Ronin to mirror it"
                    else -> "Mirroring to Ronin LCD every 0.5 s: $summary"
                },
                lastEvent = if (wasActive) "update received" else "navigation started",
            )
        }

        // Start the persistent 2 Hz relay as soon as we have guidance and a live bike link.
        // If it is already running, the next tick (<= 500 ms) picks up the new guidance.
        if (enabled && bleReady) startKeepAlive(context)
    }

    fun onMapsNotificationRemoved(context: Context) {
        appContext = context.applicationContext
        stopKeepAlive()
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
                    statusMessage = when {
                        !s.listenerConnected -> s.statusMessage
                        !enabled -> "Mirroring paused — Google Maps is not sent to the bike"
                        else -> "Listening to Google Maps — navigation ended"
                    },
                    lastEvent = if (wasActive) "navigation ended" else s.lastEvent,
                )
            }
        }
    }

    /** Called by [BleManager] once a fresh Ronin session (handshake + heartbeat) is live. */
    fun onBikeSessionStarted(context: Context) {
        appContext = context.applicationContext
        resendCurrent(context)
    }

    /** Manually send the best-effort "navigation off" control frame (`5A 4E`, active = 0). */
    fun sendStopFrame(context: Context) {
        appContext = context.applicationContext
        stopKeepAlive()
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

    // ---- 500 ms keep-alive relay ------------------------------------------------

    /** Sends the current guidance pair now if a bike link is up; restarts the ticker. */
    private fun startKeepAlive(context: Context) {
        appContext = context.applicationContext
        if (keepAliveRunning) return
        keepAliveRunning = true
        handler.removeCallbacks(keepAliveRunnable)
        handler.post(keepAliveRunnable)
    }

    private fun stopKeepAlive() {
        handler.removeCallbacks(keepAliveRunnable)
        keepAliveRunning = false
    }

    /** @return true to keep ticking, false when the relay should stop until restarted. */
    private fun tickKeepAlive(): Boolean {
        val context = appContext ?: return false
        val snapshot = _state.value
        val guidance = snapshot.guidance
        if (!isMirrorEnabled(context) || !snapshot.active || guidance == null) return false

        val ble = BleManager.getInstance(context)
        val bleState = ble.state.value
        val bleReady = bleState.connectionState == ConnectionState.Connected && bleState.notificationsEnabled
        if (!bleReady) {
            _state.update {
                it.copy(
                    statusMessage = "Google Maps route detected — connect to your Ronin to mirror it",
                    lastEvent = "waiting for Ronin link",
                )
            }
            return false
        }

        ble.sendLiveNavigation(guidance)
        val now = System.currentTimeMillis()
        val summary = buildSummary(guidance)
        _state.update {
            if (!it.active || it.guidance == null) {
                it
            } else {
                it.copy(
                    lastSentAtMs = now,
                    lastSentSummary = summary,
                    packetsSent = it.packetsSent + 1,
                    statusMessage = "Mirroring to Ronin LCD every 0.5 s: $summary",
                    lastEvent = "sent: $summary",
                )
            }
        }
        return true
    }

    /** Re-arms the relay after the bike reconnects or mirroring is switched back on. */
    private fun resendCurrent(context: Context) {
        appContext = context.applicationContext
        val snapshot = _state.value
        val guidance = snapshot.guidance
        if (!isMirrorEnabled(context) || !snapshot.active || guidance == null) return
        val bleState = BleManager.getInstance(context).state.value
        if (bleState.connectionState != ConnectionState.Connected || !bleState.notificationsEnabled) return
        synchronized(this) {
            lastGoodMeters = -1
            lastInstruction = ""
        }
        startKeepAlive(context)
    }

    private fun resetTracking() {
        lastGoodMeters = -1
        lastInstruction = ""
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
