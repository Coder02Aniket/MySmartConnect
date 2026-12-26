package com.mysmartconnect.app.alerts.domain

import java.util.Locale

enum class HandlebarAction(val storageKey: String, val label: String) {
    ASSISTANT("ASSISTANT", "Voice assistant"),
    MEDIA_PLAY_PAUSE("MEDIA_PLAY_PAUSE", "Play / pause"),
    MEDIA_NEXT("MEDIA_NEXT", "Next track"),
    MEDIA_PREVIOUS("MEDIA_PREVIOUS", "Previous track"),
    READ_NAV("READ_NAV", "Read next turn"),
    READ_LATEST_ALERT("READ_LATEST_ALERT", "Read latest alert");

    companion object {
        fun fromStorageKey(key: String): HandlebarAction? {
            val trimmed = key.trim()
            if (trimmed.isEmpty()) return null
            return HandlebarAction.entries.firstOrNull {
                it.storageKey.equals(trimmed, ignoreCase = true)
            }
        }
    }
}

data class HandlebarMapping(val code: Int, val action: HandlebarAction)

data class HandlebarPress(val code: Int, val action: HandlebarAction)

object HandlebarMapper {

    /**
     * Returns a detected press code when switch byte transitions (0->nonzero or nonzero->different nonzero).
     * Repeated same nonzero values must not retrigger.
     */
    fun detectPress(previousByte: Int?, newByte: Int?): Int? {
        val prev = (previousByte ?: 0) and 0xFF
        val next = (newByte ?: 0) and 0xFF
        if (next == 0) return null
        if (prev == 0) return next
        if (next != prev) return next
        return null
    }

    /** Maps detected press code using enabled + mapping; returns null when disabled/unmapped. */
    fun resolve(enabled: Boolean, mapping: Map<Int, HandlebarAction>, pressCode: Int?): HandlebarPress? {
        if (!enabled || pressCode == null) return null
        val action = mapping[pressCode] ?: return null
        return HandlebarPress(pressCode, action)
    }

    fun encodeMap(mapping: Map<Int, HandlebarAction>): String {
        return mapping.entries
            .filter { it.key in 1..255 }
            .sortedBy { it.key }
            .joinToString(",") { "${it.key}:${it.value.storageKey}" }
    }

    fun decodeMap(encoded: String?): Map<Int, HandlebarAction> {
        if (encoded.isNullOrBlank()) return emptyMap()
        val result = LinkedHashMap<Int, HandlebarAction>()
        for (rawToken in encoded.split(",")) {
            val token = rawToken.trim()
            if (token.isEmpty()) continue
            val separator = token.indexOf(':')
            if (separator <= 0 || separator >= token.length - 1) continue
            val codePart = token.substring(0, separator).trim()
            val actionPart = token.substring(separator + 1).trim()
            val code = codePart.toIntOrNull() ?: continue
            if (code !in 1..255) continue
            val action = HandlebarAction.fromStorageKey(actionPart) ?: continue
            result[code] = action
        }
        return result
    }

    /**
     * Removes any existing assignment for the same action, then sets code -> action.
     * Also guarantees the code no longer points to its previous action.
     */
    fun assign(mapping: Map<Int, HandlebarAction>, action: HandlebarAction, code: Int): Map<Int, HandlebarAction> {
        if (code !in 1..255) return mapping
        val result = LinkedHashMap<Int, HandlebarAction>()
        for ((existingCode, existingAction) in mapping) {
            if (existingCode == code) continue
            if (existingAction == action) continue
            result[existingCode] = existingAction
        }
        result[code] = action
        return result
    }

    fun removeAction(mapping: Map<Int, HandlebarAction>, action: HandlebarAction): Map<Int, HandlebarAction> {
        return mapping.filterValues { it != action }
    }

    fun codeLabel(code: Int): String {
        return String.format(Locale.ROOT, "0x%02X", code and 0xFF)
    }
}
