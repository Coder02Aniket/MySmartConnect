package com.mysmartconnect.app.alerts

import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.view.KeyEvent
import com.mysmartconnect.app.alerts.domain.HandlebarAction
import com.mysmartconnect.app.alerts.domain.HandlebarMapper
import com.mysmartconnect.app.ble.BleManager
import com.mysmartconnect.app.ble.ConnectionState
import com.mysmartconnect.app.nav.LiveNavBridge
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

data class HandlebarUiState(
    val lastPressCode: Int? = null,
    val lastAction: HandlebarAction? = null,
    val lastMessage: String = "No button presses seen yet",
)

/**
 * Watches the cluster's inbound switch byte (`5A 10` byte 11) for edge-triggered button presses
 * and executes the rider's mapped action. Mapping and the master toggle are opt-in and off by
 * default; the switch byte semantics are reverse-engineered, so failures are handled quietly.
 */
class HandlebarBridge(
    context: Context,
    private val ble: BleManager,
    private val scope: CoroutineScope,
) {
    private val appContext = context.applicationContext
    private val prefs = AlertPrefs.get(appContext)

    private val _state = MutableStateFlow(HandlebarUiState())
    val state: StateFlow<HandlebarUiState> = _state.asStateFlow()

    private var started = false

    fun start() {
        if (started) return
        started = true
        scope.launch {
            var previousByte: Int? = null
            ble.state
                .map { s ->
                    if (s.connectionState == ConnectionState.Connected && s.notificationsEnabled) {
                        s.telemetry.switchByte
                    } else {
                        null
                    }
                }
                .distinctUntilChanged()
                .collect { newByte ->
                    val press = HandlebarMapper.detectPress(previousByte, newByte)
                    previousByte = newByte
                    if (press != null) handlePress(press)
                }
        }
    }

    private fun handlePress(code: Int) {
        val mapping = prefs.handlebarMapping.value
        val action = mapping[code]
        if (!prefs.handlebarEnabled.value) {
            _state.value = HandlebarUiState(
                lastPressCode = code,
                lastAction = null,
                lastMessage = "Button ${HandlebarMapper.codeLabel(code)} pressed · mapping is off",
            )
            return
        }
        if (action == null) {
            _state.value = HandlebarUiState(
                lastPressCode = code,
                lastAction = null,
                lastMessage = "Button ${HandlebarMapper.codeLabel(code)} pressed · not mapped",
            )
            return
        }
        _state.value = HandlebarUiState(
            lastPressCode = code,
            lastAction = action,
            lastMessage = "Button ${HandlebarMapper.codeLabel(code)} → ${action.label}",
        )
        HandlebarExecutor.execute(appContext, ble, action) { ok, detail ->
            _state.value = HandlebarUiState(
                lastPressCode = code,
                lastAction = action,
                lastMessage = if (ok) {
                    "${action.label}: $detail"
                } else {
                    "${action.label} unavailable — $detail"
                },
            )
        }
    }
}

/** Executes a mapped handlebar action with graceful fallbacks; never throws to the caller. */
object HandlebarExecutor {

    fun execute(
        context: Context,
        ble: BleManager,
        action: HandlebarAction,
        onResult: (Boolean, String) -> Unit = { _, _ -> },
    ) {
        try {
            when (action) {
                HandlebarAction.ASSISTANT -> launchAssistant(context, onResult)
                HandlebarAction.MEDIA_PLAY_PAUSE -> dispatchMedia(context, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, onResult)
                HandlebarAction.MEDIA_NEXT -> dispatchMedia(context, KeyEvent.KEYCODE_MEDIA_NEXT, onResult)
                HandlebarAction.MEDIA_PREVIOUS -> dispatchMedia(context, KeyEvent.KEYCODE_MEDIA_PREVIOUS, onResult)
                HandlebarAction.READ_NAV -> readNav(context, ble, onResult)
                HandlebarAction.READ_LATEST_ALERT -> readLatestAlert(context, ble, onResult)
            }
        } catch (_: Throwable) {
            onResult(false, "action failed")
        }
    }

    private fun launchAssistant(context: Context, onResult: (Boolean, String) -> Unit) {
        val attempts = listOf(
            Intent(Intent.ACTION_ASSIST),
            Intent("android.intent.action.VOICE_COMMAND"),
        )
        for (intent in attempts) {
            try {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(intent)
                onResult(true, "assistant opened")
                return
            } catch (_: Throwable) {
            }
        }
        onResult(false, "no voice assistant found")
    }

    private fun dispatchMedia(context: Context, keyCode: Int, onResult: (Boolean, String) -> Unit) {
        val audio = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        if (audio == null) {
            onResult(false, "audio service unavailable")
            return
        }
        try {
            audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
            audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, keyCode))
            onResult(true, "sent to media player")
        } catch (_: Throwable) {
            onResult(false, "media key failed")
        }
    }

    private fun readNav(context: Context, ble: BleManager, onResult: (Boolean, String) -> Unit) {
        val nav = LiveNavBridge.state.value
        val guidance = nav.guidance
        if (!nav.active || guidance == null) {
            onResult(false, "no active navigation")
            return
        }
        val spoken = buildString {
            val distance = guidance.distanceToTurnMeters
            if (distance != null && distance > 0) {
                val text = if (distance >= 1000) {
                    val km = distance / 1000.0
                    String.format(java.util.Locale.US, "%.1f kilometres", km)
                } else {
                    "${distance} metres"
                }
                append("In $text, ")
            }
            append(guidance.instruction)
        }
        val lcd = guidance.lcdText.ifBlank { guidance.instruction }.take(17)
        val bannerFrame = runCatching { ble.sendCustomBanner(lcd) }.isSuccess
        ReadbackSpeaker.speak(context, spoken) { spokenOk ->
            if (spokenOk) onResult(true, "reading next turn")
            else if (bannerFrame) onResult(true, "shown on LCD (voice unavailable)")
            else onResult(false, "bike not connected")
        }
    }

    private fun readLatestAlert(context: Context, ble: BleManager, onResult: (Boolean, String) -> Unit) {
        val event = AlertBridge.state.value.lastEvent
        if (event == null) {
            onResult(false, "no alert yet")
            return
        }
        val banner = event.bannerText.ifBlank { event.title }.take(17)
        val bannerFrame = runCatching { ble.sendCustomBanner(banner) }.isSuccess
        ReadbackSpeaker.speak(context, event.spokenText) { spokenOk ->
            if (spokenOk) onResult(true, "reading latest alert")
            else if (bannerFrame) onResult(true, "shown on LCD (voice unavailable)")
            else onResult(false, "bike not connected")
        }
    }
}

/**
 * Minimal offline text-to-speech helper. Uses whatever TTS engine the phone already has
 * (no downloads, no network calls from this app). Serializes requests on the main thread and
 * reports failure if no engine is available so callers can fall back to the LCD banner.
 */
private object ReadbackSpeaker {
    private val main = Handler(Looper.getMainLooper())
    private var tts: TextToSpeech? = null
    private var initializing = false
    private var pendingText: String? = null
    private var pendingCallback: ((Boolean) -> Unit)? = null

    fun speak(context: Context, text: String, onResult: (Boolean) -> Unit) {
        val clean = text.trim()
        if (clean.isEmpty()) {
            onResult(false)
            return
        }
        val appContext = context.applicationContext
        main.post {
            pendingText = clean
            pendingCallback = onResult
            val existing = tts
            if (existing != null) {
                speakWith(existing)
                return@post
            }
            if (initializing) return@post
            initializing = true
            try {
                var engineRef: TextToSpeech? = null
                val created = TextToSpeech(appContext) { status ->
                    main.post {
                        initializing = false
                        val engine = engineRef
                        if (status == TextToSpeech.SUCCESS && engine != null) {
                            tts = engine
                            if (pendingText != null) speakWith(engine)
                        } else {
                            finish(false)
                        }
                    }
                }
                engineRef = created
            } catch (_: Throwable) {
                initializing = false
                finish(false)
            }
        }
    }

    private fun speakWith(engine: TextToSpeech) {
        val text = pendingText
        if (text == null) {
            finish(false)
            return
        }
        val ok = runCatching {
            engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, "msc_readback") == TextToSpeech.SUCCESS
        }.getOrDefault(false)
        finish(ok)
    }

    private fun finish(ok: Boolean) {
        pendingText = null
        val callback = pendingCallback
        pendingCallback = null
        callback?.invoke(ok)
    }
}
