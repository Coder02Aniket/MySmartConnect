package com.mysmartconnect.app.alerts

import android.content.Context
import android.content.SharedPreferences
import com.mysmartconnect.app.alerts.domain.AlertSettings
import com.mysmartconnect.app.alerts.domain.HandlebarAction
import com.mysmartconnect.app.alerts.domain.HandlebarMapper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Persistent settings for call/SMS/WhatsApp alerts and optional handlebar button mapping.
 * Stored in the existing `my_smart_connect_prefs` file. Everything is off by default.
 */
class AlertPrefs private constructor(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _settings = MutableStateFlow(readSettings())
    val settings: StateFlow<AlertSettings> = _settings.asStateFlow()

    private val _handlebarEnabled = MutableStateFlow(prefs.getBoolean(KEY_HANDLEBAR_ENABLED, false))
    val handlebarEnabled: StateFlow<Boolean> = _handlebarEnabled.asStateFlow()

    private val _handlebarMapping =
        MutableStateFlow(HandlebarMapper.decodeMap(prefs.getString(KEY_HANDLEBAR_MAP, null)))
    val handlebarMapping: StateFlow<Map<Int, HandlebarAction>> = _handlebarMapping.asStateFlow()

    private fun readSettings(): AlertSettings = AlertSettings(
        callsEnabled = prefs.getBoolean(KEY_CALLS, false),
        smsEnabled = prefs.getBoolean(KEY_SMS, false),
        whatsappEnabled = prefs.getBoolean(KEY_WHATSAPP, false),
        vipOnly = prefs.getBoolean(KEY_VIP_ONLY, false),
        vipContacts = prefs.getString(KEY_VIP_CONTACTS, "") ?: "",
    )

    fun setCallsEnabled(enabled: Boolean) = update { it.copy(callsEnabled = enabled) }

    fun setSmsEnabled(enabled: Boolean) = update { it.copy(smsEnabled = enabled) }

    fun setWhatsappEnabled(enabled: Boolean) = update { it.copy(whatsappEnabled = enabled) }

    fun setVipOnly(enabled: Boolean) = update { it.copy(vipOnly = enabled) }

    fun setVipContacts(text: String) {
        val clean = text.replace("\r", "\n").trim().take(MAX_VIP_CHARS)
        update { it.copy(vipContacts = clean) }
    }

    private fun update(transform: (AlertSettings) -> AlertSettings) {
        val next = transform(_settings.value)
        prefs.edit()
            .putBoolean(KEY_CALLS, next.callsEnabled)
            .putBoolean(KEY_SMS, next.smsEnabled)
            .putBoolean(KEY_WHATSAPP, next.whatsappEnabled)
            .putBoolean(KEY_VIP_ONLY, next.vipOnly)
            .putString(KEY_VIP_CONTACTS, next.vipContacts)
            .apply()
        _settings.value = next
    }

    fun setHandlebarEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_HANDLEBAR_ENABLED, enabled).apply()
        _handlebarEnabled.value = enabled
    }

    @Synchronized
    fun assignHandlebar(action: HandlebarAction, code: Int) {
        val next = HandlebarMapper.assign(_handlebarMapping.value, action, code)
        persistMapping(next)
    }

    @Synchronized
    fun removeHandlebar(action: HandlebarAction) {
        val next = HandlebarMapper.removeAction(_handlebarMapping.value, action)
        persistMapping(next)
    }

    @Synchronized
    fun clearHandlebar() {
        persistMapping(emptyMap())
    }

    private fun persistMapping(mapping: Map<Int, HandlebarAction>) {
        prefs.edit().putString(KEY_HANDLEBAR_MAP, HandlebarMapper.encodeMap(mapping)).apply()
        _handlebarMapping.value = mapping
    }

    companion object {
        private const val PREFS_NAME = "my_smart_connect_prefs"
        private const val KEY_CALLS = "alert_calls_enabled"
        private const val KEY_SMS = "alert_sms_enabled"
        private const val KEY_WHATSAPP = "alert_whatsapp_enabled"
        private const val KEY_VIP_ONLY = "alert_vip_only"
        private const val KEY_VIP_CONTACTS = "alert_vip_contacts"
        private const val KEY_HANDLEBAR_ENABLED = "handlebar_enabled"
        private const val KEY_HANDLEBAR_MAP = "handlebar_map"
        private const val MAX_VIP_CHARS = 2000

        @Volatile
        private var instance: AlertPrefs? = null

        fun get(context: Context): AlertPrefs {
            val existing = instance
            if (existing != null) return existing
            return synchronized(this) {
                instance ?: AlertPrefs(context.applicationContext).also { instance = it }
            }
        }
    }
}
