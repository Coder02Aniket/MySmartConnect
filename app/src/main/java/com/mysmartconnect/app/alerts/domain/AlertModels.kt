package com.mysmartconnect.app.alerts.domain

enum class AlertKind(val label: String) {
    CALL("Call"),
    SMS("SMS"),
    WHATSAPP("WhatsApp"),
}

data class AlertNotificationInput(
    val key: String,
    val packageName: String,
    val category: String? = null,
    val title: String? = null,
    val text: String? = null,
    val bigText: String? = null,
    val subText: String? = null,
    val isOngoing: Boolean = false,
    val isGroupSummary: Boolean = false,
    val isClearable: Boolean = true,
    val postedAtMs: Long = 0L,
)

data class AlertSettings(
    val callsEnabled: Boolean = false,
    val smsEnabled: Boolean = false,
    val whatsappEnabled: Boolean = false,
    val vipOnly: Boolean = false,
    val vipContacts: String = "",
)

data class AlertEvent(
    val kind: AlertKind,
    val key: String,
    val title: String,
    val body: String,
    val bannerText: String,
    val callerText: String?,
    val spokenText: String,
    val sourceLabel: String,
    val dedupKey: String,
    val postedAtMs: Long,
)
