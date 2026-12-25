package com.mysmartconnect.app.nav

import android.app.Notification
import android.os.Build
import android.os.Bundle
import android.service.notification.StatusBarNotification
import com.mysmartconnect.protocol.MapsNavInput
import java.util.Calendar
import java.util.Locale

/**
 * Reads a Google Maps turn-by-turn notification into a plain [MapsNavInput].
 *
 * Observed Maps layouts (Android 16, 2026):
 *  - ProgressStyle / Live Updates: channel `1_foreground_1`, category `navigation`,
 *    `android.title` = instruction, `android.subText` = "Arrive 5:40 PM", `android.text` = null,
 *    distance lives in `android.progressSegments[0].length - android.progress`.
 *  - Classic / swapped: `android.title` = "450 m", `android.text` = instruction,
 *    `android.subText` = "12 min - 0.8 mi - 7:25 PM ETA".
 */
object MapsNavNotificationReader {

    val MAPS_PACKAGES = setOf(
        "com.google.android.apps.maps",
        "app.revanced.android.apps.maps",
    )

    private const val NAV_CHANNEL_ID = "1_foreground_1"
    private const val EXTRA_PROGRESS_SEGMENTS = "android.progressSegments"
    private const val KEY_SEGMENT_LENGTH = "length"
    private const val KEY_SEGMENT_NAME = "android.progressSegment.name"

    private val SKIPPED_DUMP_KEYS = setOf(
        "android.reduced.images",
        "android.largeIcon",
        "android.largeIcon.big",
        "android.picture",
        "android.pictureIcon",
        "android.icon",
        "android.people",
        "android.messages",
        "android.messagingStyleMessages",
        "android.actions",
        "android.template",
    )

    fun isNavigationNotification(sbn: StatusBarNotification?): Boolean {
        if (sbn == null) return false
        if (sbn.packageName !in MAPS_PACKAGES) return false
        val notification = sbn.notification ?: return false
        if (notification.channelId == NAV_CHANNEL_ID) return true
        if (notification.category == Notification.CATEGORY_NAVIGATION) return true
        val channel = notification.channelId?.lowercase(Locale.ROOT).orEmpty()
        val extras = notification.extras
        val hasProgressSegments = extras?.containsKey(EXTRA_PROGRESS_SEGMENTS) == true
        return sbn.isOngoing && (channel.contains("nav") || hasProgressSegments)
    }

    fun read(
        sbn: StatusBarNotification,
        nowMinutesOfDay: Int = currentMinutesOfDay(),
    ): MapsNavInput {
        val notification = sbn.notification ?: return MapsNavInput(nowMinutesOfDay = nowMinutesOfDay)
        val extras = notification.extras ?: Bundle()
        val firstSegment = progressSegments(extras)?.firstOrNull()
        return MapsNavInput(
            title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString(),
            text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString(),
            bigText = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString(),
            subText = extras.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString(),
            infoText = extras.getCharSequence(Notification.EXTRA_INFO_TEXT)?.toString(),
            summaryText = extras.getCharSequence(Notification.EXTRA_SUMMARY_TEXT)?.toString(),
            progress = if (extras.containsKey(Notification.EXTRA_PROGRESS)) {
                extras.getInt(Notification.EXTRA_PROGRESS, 0)
            } else {
                null
            },
            progressMax = if (extras.containsKey(Notification.EXTRA_PROGRESS_MAX)) {
                extras.getInt(Notification.EXTRA_PROGRESS_MAX, 0)
            } else {
                null
            },
            firstSegmentLengthMeters = firstSegment?.getInt(KEY_SEGMENT_LENGTH, -1)?.takeIf { it > 0 },
            firstSegmentName = firstSegment?.getString(KEY_SEGMENT_NAME),
            nowMinutesOfDay = nowMinutesOfDay,
        )
    }

    /** Compact, human-readable extras dump shown in the Maps Nav tab for field diagnosis. */
    fun dumpExtras(sbn: StatusBarNotification): String {
        val notification = sbn.notification ?: return ""
        val extras = notification.extras ?: Bundle()
        val sb = StringBuilder()
        sb.append("pkg=").append(sbn.packageName)
            .append(" id=").append(sbn.id)
            .append(" channel=").append(notification.channelId)
            .append(" category=").append(notification.category)
            .append(" ongoing=").append(sbn.isOngoing)
            .append(" flags=0x").append(Integer.toHexString(notification.flags))
            .append('\n')
        for (key in extras.keySet().sorted()) {
            if (key in SKIPPED_DUMP_KEYS) continue
            sb.append(key).append(" = ").append(formatValue(extras.get(key))).append('\n')
        }
        return sb.toString().trim()
    }

    private fun formatValue(value: Any?): String {
        val text = when (value) {
            null -> "null"
            is Bundle -> value.keySet().joinToString(prefix = "{", postfix = "}") { key ->
                "${key.replace("android.progressSegment.", "")}=${value.get(key)}"
            }
            is List<*> -> "[" + value.size + " items] " + value.take(4).joinToString(" | ") { formatValue(it) }
            is Array<*> -> "[${value.size} items]"
            is ByteArray -> "[${value.size} bytes]"
            else -> value.toString()
        }
        return if (text.length > 400) text.take(400) + "..." else text
    }

    private fun progressSegments(extras: Bundle): List<Bundle>? {
        val raw: List<*>? = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                extras.getParcelableArrayList(EXTRA_PROGRESS_SEGMENTS, Bundle::class.java)
            } else {
                @Suppress("DEPRECATION")
                extras.getParcelableArrayList<Bundle>(EXTRA_PROGRESS_SEGMENTS)
            }
        } catch (_: Throwable) {
            null
        }
        return raw?.filterIsInstance<Bundle>()
    }

    private fun currentMinutesOfDay(): Int {
        val cal = Calendar.getInstance()
        return cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
    }
}
