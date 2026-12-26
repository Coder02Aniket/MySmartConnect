package com.mysmartconnect.app.alerts.domain

import java.util.Locale

object AlertParser {

    val DIALER_PACKAGES: Set<String> = setOf(
        "com.google.android.dialer",
        "com.android.dialer",
        "com.android.incallui",
        "com.android.phone",
        "com.samsung.android.dialer",
        "com.samsung.android.incallui",
        "com.oneplus.dialer",
        "com.coloros.dialer",
        "com.oplus.dialer",
        "com.miui.phone",
        "com.xiaomi.phone",
    )

    val SMS_PACKAGES: Set<String> = setOf(
        "com.google.android.apps.messaging",
        "com.android.messaging",
        "com.android.mms",
        "com.samsung.android.messaging",
        "com.oneplus.mms",
        "com.coloros.mms",
        "com.oplus.mms",
        "com.miui.smsextra",
        "com.android.mms.service",
        "com.textra",
    )

    val WHATSAPP_PACKAGES: Set<String> = setOf(
        "com.whatsapp",
        "com.whatsapp.w4b",
    )

    private const val MAX_TITLE_CHARS = 60
    private const val MAX_BODY_CHARS = 200
    private const val LCD_MAX_CHARS = 17
    private val WHITESPACE = Regex("\\s+")
    private val VIP_SPLIT = Regex("[\\r\\n,;]+")
    private val PHONE_CANDIDATE = Regex("[+]?\\d[\\d\\s\\-().]*\\d")

    fun parse(input: AlertNotificationInput, settings: AlertSettings): AlertEvent? {
        val pkg = input.packageName.trim().lowercase(Locale.ROOT)
        if (pkg.isBlank()) return null

        val rawCategory = input.category?.trim()
        val isCallCategory = rawCategory != null && rawCategory.equals("call", ignoreCase = true)

        if (pkg in DIALER_PACKAGES || isCallCategory) {
            return parseCall(input, pkg, settings)
        }
        if (pkg in SMS_PACKAGES) {
            return parseMessage(input, pkg, settings, AlertKind.SMS)
        }
        if (pkg in WHATSAPP_PACKAGES) {
            return parseMessage(input, pkg, settings, AlertKind.WHATSAPP)
        }
        return null
    }

    private fun parseCall(input: AlertNotificationInput, pkg: String, settings: AlertSettings): AlertEvent? {
        if (!settings.callsEnabled) return null

        val titleRaw = cleanRaw(input.title, MAX_TITLE_CHARS)
        val body = cleanBody(bestBody(input))
        val caller = if (titleRaw.isNotBlank()) titleRaw else body
        if (caller.isBlank()) return null

        if (settings.vipOnly && !isVip(titleRaw, vipText(input), settings.vipContacts)) return null

        val callerText = truncateLcd(caller, LCD_MAX_CHARS)
        return AlertEvent(
            kind = AlertKind.CALL,
            key = input.key,
            title = caller,
            body = body,
            bannerText = truncateLcd("CALL $caller", LCD_MAX_CHARS),
            callerText = callerText,
            spokenText = "Incoming call from $caller",
            sourceLabel = AlertKind.CALL.label,
            dedupKey = dedupKey(AlertKind.CALL, pkg, input.key, caller, body),
            postedAtMs = input.postedAtMs,
        )
    }

    private fun parseMessage(
        input: AlertNotificationInput,
        pkg: String,
        settings: AlertSettings,
        kind: AlertKind,
    ): AlertEvent? {
        if (input.isGroupSummary) return null
        if (input.isOngoing) return null

        when (kind) {
            AlertKind.SMS -> if (!settings.smsEnabled) return null
            AlertKind.WHATSAPP -> if (!settings.whatsappEnabled) return null
            else -> return null
        }

        val titleRaw = cleanRaw(input.title, MAX_TITLE_CHARS)
        val body = cleanBody(bestBody(input))
        if (titleRaw.isBlank() && body.isBlank()) return null

        if (settings.vipOnly && !isVip(titleRaw, vipText(input), settings.vipContacts)) return null

        val sender = when {
            titleRaw.isNotBlank() -> titleRaw
            kind == AlertKind.SMS -> "SMS"
            else -> "WhatsApp"
        }

        val banner: String
        val spoken: String
        when (kind) {
            AlertKind.SMS -> {
                banner = formatBanner("SMS", sender, LCD_MAX_CHARS)
                spoken = if (body.isBlank()) "SMS from $sender" else "SMS from $sender: $body"
            }
            AlertKind.WHATSAPP -> {
                banner = formatBanner("WA", sender, LCD_MAX_CHARS)
                spoken = if (body.isBlank()) {
                    "WhatsApp message from $sender"
                } else {
                    "WhatsApp message from $sender: $body"
                }
            }
            else -> return null
        }

        return AlertEvent(
            kind = kind,
            key = input.key,
            title = sender,
            body = body,
            bannerText = banner,
            callerText = null,
            spokenText = spoken,
            sourceLabel = kind.label,
            dedupKey = dedupKey(kind, pkg, input.key, sender, body),
            postedAtMs = input.postedAtMs,
        )
    }

    private fun bestBody(input: AlertNotificationInput): String {
        val candidates = listOf(input.bigText, input.text, input.subText)
            .map { cleanBody(it) }
            .filter { it.isNotBlank() }
        if (candidates.isEmpty()) return ""
        return candidates.maxByOrNull { it.length } ?: ""
    }

    private fun vipText(input: AlertNotificationInput): String {
        return listOfNotNull(input.text, input.bigText, input.subText)
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .joinToString(" ")
    }

    private fun dedupKey(kind: AlertKind, pkg: String, key: String, title: String, body: String): String {
        return listOf(
            kind.name,
            pkg,
            key.trim(),
            normalizeForMatch(title),
            normalizeForMatch(body),
        ).joinToString(":")
    }

    fun isVip(title: String, text: String, vipContacts: String): Boolean {
        if (vipContacts.isBlank()) return false
        val tokens = vipContacts.split(VIP_SPLIT)
            .map { it.trim() }
            .filter { it.length >= 2 }
        if (tokens.isEmpty()) return false

        val normalizedTitle = normalizeForMatch(title)
        val normalizedText = normalizeForMatch(text)
        val haystack = normalizedTitle + normalizedText

        val phoneCandidates = extractPhoneDigits(title) + extractPhoneDigits(text)

        for (token in tokens) {
            val normalizedToken = normalizeForMatch(token)
            if (normalizedToken.isNotBlank() && haystack.contains(normalizedToken)) {
                return true
            }

            val tokenDigits = token.filter { it.isDigit() }
            if (tokenDigits.length >= 3) {
                for (candidate in phoneCandidates) {
                    if (candidate.length < 3) continue
                    if (tokenDigits.length >= 10 && candidate.length >= 10) {
                        if (candidate.takeLast(10) == tokenDigits.takeLast(10)) return true
                    } else if (candidate.endsWith(tokenDigits)) {
                        return true
                    }
                }
            }
        }
        return false
    }

    private fun extractPhoneDigits(value: String): List<String> {
        if (value.isBlank()) return emptyList()
        return PHONE_CANDIDATE.findAll(value)
            .map { match -> match.value.filter { it.isDigit() } }
            .filter { it.length >= 3 }
            .toList()
    }

    fun formatBanner(prefix: String, name: String, maxLen: Int = 17): String {
        if (maxLen <= 0) return ""
        val cleanPrefix = truncateLcd(prefix, maxLen)
        val cleanName = truncateLcd(name, maxLen)
        if (cleanName.isBlank()) return cleanPrefix.take(maxLen).trimEnd()
        val joined = if (cleanPrefix.isBlank()) cleanName else "$cleanPrefix $cleanName"
        return joined.take(maxLen).trimEnd()
    }

    fun truncateLcd(text: String, maxLen: Int = 17): String {
        if (maxLen <= 0 || text.isEmpty()) return ""
        val ascii = buildString(text.length) {
            for (ch in text) {
                append(if (ch in ' '..'~') ch else ' ')
            }
        }
        val upper = ascii.uppercase(Locale.US)
        val collapsed = upper.replace(WHITESPACE, " ").replace(Regex(" {2,}"), " ").trim()
        return collapsed.take(maxLen).trimEnd()
    }

    fun normalizeForMatch(value: String): String {
        if (value.isEmpty()) return ""
        val lower = value.lowercase(Locale.ROOT)
        return buildString(lower.length) {
            for (ch in lower) {
                if (ch.isLetterOrDigit()) append(ch)
            }
        }
    }

    private fun cleanRaw(value: String?, maxLen: Int): String {
        if (value.isNullOrEmpty()) return ""
        val collapsed = value.replace(WHITESPACE, " ").trim()
        return if (collapsed.length > maxLen) collapsed.take(maxLen).trimEnd() else collapsed
    }

    private fun cleanBody(value: String?): String = cleanRaw(value, MAX_BODY_CHARS)
}
