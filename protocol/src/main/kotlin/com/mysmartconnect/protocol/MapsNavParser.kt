package com.mysmartconnect.protocol

import java.text.Normalizer
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Raw text / ProgressStyle fields extracted from a Google Maps navigation notification.
 *
 * Google Maps has shipped two notification layouts on recent Android versions:
 *  - Classic extras: `android.title` = instruction, `android.text` = distance, `android.subText` = trip line.
 *  - Android 16 ProgressStyle ("Live Updates"): `android.title` = instruction, `android.text` = null,
 *    `android.subText` = "Arrive 5:40 PM", distance lives in `android.progressSegments[0].length - android.progress`.
 *  - Some builds swap title/text (title = distance, text = instruction, subText = "17 min - 0.8 mi - 7:25 PM ETA").
 *
 * The parser classifies fields by content instead of trusting fixed positions, so all three layouts work.
 */
data class MapsNavInput(
    val title: String? = null,
    val text: String? = null,
    val bigText: String? = null,
    val subText: String? = null,
    val infoText: String? = null,
    val summaryText: String? = null,
    /** `Notification.EXTRA_PROGRESS` (progress within the current leg, per observed Maps behaviour). */
    val progress: Int? = null,
    /** `Notification.EXTRA_PROGRESS_MAX` (total route distance in metres on Android 16 Maps). */
    val progressMax: Int? = null,
    /** `android.progressSegments[0].length` (metres remaining on the current leg at the last turn). */
    val firstSegmentLengthMeters: Int? = null,
    /** `android.progressSegments[0]["android.progressSegment.name"]` (road name of the current leg). */
    val firstSegmentName: String? = null,
    /** Phone local time as minutes since midnight, used to turn an arrival clock into ETA minutes. */
    val nowMinutesOfDay: Int? = null,
)

/**
 * Parsed guidance ready to mirror onto the 2026 TVS Ronin LCD via `5A 4E` + `5B 4F`.
 */
data class MapsNavGuidance(
    val maneuver: RoninManeuver,
    val distanceToTurnMeters: Int?,
    val etaMinutes: Int?,
    val remainingDistanceMeters: Int?,
    /** Full Google Maps instruction, e.g. "Turn right onto MG Road". */
    val instruction: String,
    /** Road / exit name extracted from the instruction, e.g. "MG Road". */
    val roadName: String?,
    /** Short ASCII text (max 16 chars) to send in `5B 4F`. */
    val lcdText: String,
    /** Arrival clock extracted from the trip line, e.g. "5:40 PM". */
    val arrivalClock: String? = null,
) {
    /** True when Maps is still starting up or posted nothing useful yet. */
    val isPlaceholder: Boolean
        get() = instruction.startsWith("Starting navigation", ignoreCase = true) ||
            (instruction.isBlank() && distanceToTurnMeters == null)

    /**
     * Maps briefly reports "Arriving" when a route begins. Only believe it when the destination
     * is genuinely close (same guard used by proven Maps-to-wearable bridges).
     */
    val isPrematureArrival: Boolean
        get() = maneuver == RoninManeuver.DESTINATION &&
            (remainingDistanceMeters == null || remainingDistanceMeters > 80)

    val hasUsableGuidance: Boolean
        get() = !isPlaceholder && !isPrematureArrival &&
            (instruction.isNotBlank() || distanceToTurnMeters != null)
}

/**
 * Pure-Kotlin parser for Google Maps turn-by-turn notifications.
 * No Android dependencies so it can be unit-tested byte-for-byte on the JVM.
 */
object MapsNavParser {

    const val MAX_LCD_CHARS = 16

    private val IGNORED_LINES = setOf("google maps", "maps", "navigation", "exit navigation", "•", "·")

    private val SEPARATOR = Regex("""\s*[•·‧・]\s*|\s+[|–—-]\s+""")

    private val DISTANCE_ONLY = Regex("""^\d[\d.,]*\s*(?:km|mi|ft|yd|m)$""", RegexOption.IGNORE_CASE)
    private val DISTANCE_UNIT = Regex("""(\d[\d.,]*)\s*(km|mi|ft|yd|m)(?![\p{L}])""", RegexOption.IGNORE_CASE)
    private val INLINE_DISTANCE = Regex("""^(\d[\d.,]*\s*(?:km|mi|ft|yd|m))\s*(?:[•·‧・|–—-]\s*)?(.*)$""", RegexOption.IGNORE_CASE)

    private val DURATION_HOURS = Regex("""(\d+)\s*(?:hours?|hrs?|h)\b""", RegexOption.IGNORE_CASE)
    private val DURATION_MINUTES = Regex("""(\d+)\s*(?:minutes?|mins?|min)\b""", RegexOption.IGNORE_CASE)
    private val DURATION_ONLY = Regex(
        """^\s*(?:\d+\s*(?:hours?|hrs?|h))?\s*(?:\d+\s*(?:minutes?|mins?|min))?\s*$""",
        RegexOption.IGNORE_CASE,
    )

    private val CLOCK_12H = Regex("""\b(\d{1,2})[:.](\d{2})\s*([ap])\.?\s*m\.?\b""", RegexOption.IGNORE_CASE)
    private val CLOCK_24H = Regex("""\b(\d{1,2}):(\d{2})\b""")
    private val ETA_WORDS = Regex("""\b(?:arrive|arriving|arrival|eta|by|at)\b""", RegexOption.IGNORE_CASE)

    private val ROAD_MARKERS = listOf(" onto ", " towards ", " toward ", " to stay on ", " on ")

    fun parse(input: MapsNavInput): MapsNavGuidance {
        val lines = listOf(
            input.title,
            input.text,
            input.bigText,
            input.subText,
            input.infoText,
            input.summaryText,
        )
            .mapNotNull { it?.replace('\n', ' ')?.trim() }
            .filter { it.isNotEmpty() && it.lowercase(Locale.ROOT) !in IGNORED_LINES }
            .distinct()

        var distanceMeters: Int? = null
        var remainingMeters: Int? = null
        var etaMinutes: Int? = null
        var arrivalClock: String? = null
        var instruction = ""

        for (line in lines) {
            val parts = splitParts(line)

            val clockPart = parts.firstOrNull { !isDistanceOnly(it) && findClock(it) != null }
            val durationPart = parts.firstOrNull { !isDistanceOnly(it) && durationMinutes(it) != null }
            val distanceParts = parts.filter { isDistanceOnly(it) }

            // Trip summary line: "17 min · 0.8 mi · 7:25 PM ETA" or "12 min · 0.8 mi" or "0.8 mi · 7:25 PM".
            if (parts.size >= 2 && (clockPart != null || (durationPart != null && distanceParts.isNotEmpty()))) {
                if (etaMinutes == null) {
                    etaMinutes = durationMinutes(line)
                }
                if (arrivalClock == null) {
                    arrivalClock = findClock(line)
                }
                if (remainingMeters == null && distanceParts.isNotEmpty()) {
                    remainingMeters = parseMeters(distanceParts.last())
                }
                continue
            }

            // "distance · instruction" on one line, e.g. "140 m · Turn right onto MG Road".
            if (parts.size >= 2 && distanceParts.isNotEmpty()) {
                if (distanceMeters == null) distanceMeters = parseMeters(distanceParts.first())
                val rest = parts.filter { !isDistanceOnly(it) }.joinToString(" ").trim()
                if (instruction.isEmpty() && rest.isNotEmpty()) instruction = rest
                continue
            }

            // "500 m Turn right onto MG Road" without a separator.
            if (instruction.isEmpty()) {
                val inline = INLINE_DISTANCE.matchEntire(line)
                if (inline != null) {
                    val distanceText = inline.groupValues[1].trim()
                    val rest = inline.groupValues[2].trim()
                    if (isDistanceOnly(distanceText)) {
                        if (distanceMeters == null) distanceMeters = parseMeters(distanceText)
                        if (rest.isNotEmpty()) instruction = rest
                        continue
                    }
                }
            }

            when {
                isDistanceOnly(line) -> if (distanceMeters == null) distanceMeters = parseMeters(line)
                clockOnly(line) != null -> if (arrivalClock == null) arrivalClock = clockOnly(line)
                durationOnly(line) != null -> if (etaMinutes == null) etaMinutes = durationOnly(line)
                else -> {
                    if (instruction.isEmpty()) {
                        instruction = line
                    } else if (distanceMeters == null) {
                        // e.g. text = "In 300 m" when title already holds the instruction.
                        distanceMeters = parseMeters(line)
                    }
                }
            }
        }

        // Legacy instructions sometimes embed the distance: "In 300 m, turn right onto MG Road".
        if (distanceMeters == null && instruction.isNotEmpty()) {
            distanceMeters = parseMeters(instruction)
        }

        // Android 16 ProgressStyle / Live Updates: the distance is not a plain string.
        val segmentLength = input.firstSegmentLengthMeters?.takeIf { it in 1..5_000_000 }
        if (distanceMeters == null && segmentLength != null) {
            val progress = input.progress ?: 0
            // Maps reports progress within the current leg (and a meaningless 0 at nav start).
            val covered = if (progress in 1 until segmentLength) progress else 0
            distanceMeters = (segmentLength - covered).coerceAtLeast(0)
        }

        if (remainingMeters == null) {
            val progressMax = input.progressMax ?: 0
            val progress = input.progress ?: 0
            if (progressMax > 0) {
                val rem = progressMax - progress
                if (rem > 0) remainingMeters = rem
            }
        }

        if (etaMinutes == null && arrivalClock != null && input.nowMinutesOfDay != null) {
            etaMinutes = minutesUntil(arrivalClock, input.nowMinutesOfDay)
        }

        val maneuver = guessManeuver(instruction)
        val roadName = if (maneuver == RoninManeuver.DESTINATION) {
            null
        } else {
            extractRoadName(instruction)
                ?: input.firstSegmentName?.trim()?.takeIf { it.isNotEmpty() }
                ?: instruction.takeIf { isBareRoadName(it) }
        }
        val lcdText = buildLcdText(maneuver, roadName)

        val finalDistance = distanceMeters
        val finalRemaining = when {
            remainingMeters == null && finalDistance == null -> null
            remainingMeters == null -> finalDistance
            finalDistance == null -> remainingMeters
            else -> maxOf(remainingMeters, finalDistance)
        }

        return MapsNavGuidance(
            maneuver = maneuver,
            distanceToTurnMeters = finalDistance,
            etaMinutes = etaMinutes,
            remainingDistanceMeters = finalRemaining,
            instruction = instruction.replace(Regex("\\s+"), " ").trim(),
            roadName = roadName,
            lcdText = lcdText,
            arrivalClock = arrivalClock,
        )
    }

    /**
     * Maps' maneuver wording -> Ronin `5A 4E` byte 9 pictogram code.
     * Order matters: roundabout / U-turn / sharp / keep are checked before bare left/right.
     */
    fun guessManeuver(instruction: String): RoninManeuver {
        val t = instruction.lowercase(Locale.ROOT)
        fun has(vararg words: String) = words.any { it in t }
        return when {
            t.isBlank() -> RoninManeuver.GO_STRAIGHT
            has("u-turn", "u turn", "uturn", "make a u") -> RoninManeuver.U_TURN
            has("roundabout", "rotary", "traffic circle") -> RoninManeuver.ROUNDABOUT
            has("destination", "arriving", "arrived", "arrive") -> RoninManeuver.DESTINATION
            has("sharp left") -> RoninManeuver.SHARP_LEFT
            has("sharp right") -> RoninManeuver.SHARP_RIGHT
            has("slight left", "slightly left", "bear left") -> RoninManeuver.SLIGHT_LEFT
            has("slight right", "slightly right", "bear right") -> RoninManeuver.SLIGHT_RIGHT
            has("keep left", "stay left", "keep to the left") -> RoninManeuver.KEEP_LEFT
            has("keep right", "stay right", "keep to the right") -> RoninManeuver.KEEP_RIGHT
            has("ramp", "exit", "merge") -> when {
                has("left") -> RoninManeuver.KEEP_LEFT
                has("right") -> RoninManeuver.KEEP_RIGHT
                else -> RoninManeuver.GO_STRAIGHT
            }
            has("turn left", "left onto", "left on", "left turn", "left at") -> RoninManeuver.TURN_LEFT
            has("turn right", "right onto", "right on", "right turn", "right at") -> RoninManeuver.TURN_RIGHT
            has("left") -> RoninManeuver.TURN_LEFT
            has("right") -> RoninManeuver.TURN_RIGHT
            else -> RoninManeuver.GO_STRAIGHT
        }
    }

    /** Road name from "Turn right onto MG Road" / "Head north on Main St" / "toward E Virginia Ave". */
    fun extractRoadName(instruction: String): String? {
        val s = instruction.trim()
        if (s.isEmpty()) return null
        for (marker in ROAD_MARKERS) {
            val idx = s.indexOf(marker, ignoreCase = true)
            if (idx >= 0) {
                val road = s.substring(idx + marker.length).trim().trimEnd('.', ',', ';')
                if (road.isNotEmpty()) return road
            }
        }
        val lower = s.lowercase(Locale.ROOT)
        if (lower.startsWith("toward ")) return s.substring(7).trim().ifEmpty { null }
        if (lower.startsWith("towards ")) return s.substring(8).trim().ifEmpty { null }
        return null
    }

    /** Some Maps layouts put only the road name in the instruction ("3.7 km · Jl. ..."). */
    private fun isBareRoadName(instruction: String): Boolean {
        val t = instruction.trim().lowercase(Locale.ROOT)
        if (t.isEmpty()) return false
        val genericPrefixes = listOf(
            "go straight", "straight", "continue", "head ", "keep ", "turn ", "make ",
            "at roundabout", "roundabout", "sharp ", "slight ", "merge", "exit ", "take ",
            "arriv", "destination", "toward ",
        )
        return genericPrefixes.none { t.startsWith(it) }
    }

    /**
     * Text sent in `5B 4F` (max 16 ASCII chars): the road name when known (what the cluster
     * cannot already show as an arrow), otherwise the captured-style maneuver label ("Turn Left").
     */
    fun buildLcdText(maneuver: RoninManeuver, roadName: String?): String {
        if (maneuver == RoninManeuver.DESTINATION) return toLcdAscii(maneuver.defaultText)
        val source = roadName?.takeIf { it.isNotBlank() } ?: maneuver.defaultText
        return toLcdAscii(source)
    }

    fun toLcdAscii(text: String, maxChars: Int = MAX_LCD_CHARS): String {
        // Fold Latin accents (e.g. "Röad" -> "Road") before stripping non-ASCII glyphs.
        val folded = Normalizer.normalize(text, Normalizer.Form.NFD)
        val sb = StringBuilder()
        var lastSpace = false
        var i = 0
        while (i < folded.length) {
            val cp = folded.codePointAt(i)
            i += Character.charCount(cp)
            if (Character.getType(cp) == Character.NON_SPACING_MARK.toInt()) continue
            val c = if (cp in 0x20..0x7E) cp.toChar() else ' '
            if (c == ' ') {
                if (!lastSpace && sb.isNotEmpty()) sb.append(' ')
                lastSpace = true
            } else {
                sb.append(c)
                lastSpace = false
            }
        }
        val clean = sb.toString().trim()
        if (clean.length <= maxChars) return clean
        val cut = clean.substring(0, maxChars)
        val lastSep = cut.lastIndexOf(' ')
        return (if (lastSep >= 8) cut.substring(0, lastSep) else cut).trimEnd()
    }

    /** Distance rounding verified with TVS Connect: meters rounded to 50 m buckets. */
    fun clusterDistanceMeters(meters: Int): Int {
        if (meters <= 0) return 0
        return if (meters >= 100) ((meters + 25) / 50) * 50 else meters
    }

    // ---- internals ----------------------------------------------------------

    private fun splitParts(line: String): List<String> =
        line.split(SEPARATOR).map { it.trim() }.filter { it.isNotEmpty() }

    private fun isDistanceOnly(text: String): Boolean = DISTANCE_ONLY.matches(text.trim())

    private fun parseMeters(text: String): Int? {
        val m = DISTANCE_UNIT.find(text) ?: return null
        val value = parseDecimal(m.groupValues[1]) ?: return null
        val unit = m.groupValues[2].lowercase(Locale.ROOT)
        val meters = when (unit) {
            "km" -> value * 1000.0
            "mi" -> value * 1609.344
            "ft" -> value * 0.3048
            "yd" -> value * 0.9144
            else -> value
        }
        return meters.roundToInt().coerceAtLeast(0)
    }

    private fun parseDecimal(raw: String): Double? {
        val s = raw.trim()
        return when {
            Regex("""^\d{1,3}(?:,\d{3})+(?:\.\d+)?$""").matches(s) -> s.replace(",", "").toDoubleOrNull()
            Regex("""^\d+,\d+$""").matches(s) -> s.replace(',', '.').toDoubleOrNull()
            else -> s.toDoubleOrNull()
        }
    }

    private fun durationMinutes(text: String): Int? {
        val hours = DURATION_HOURS.find(text)?.groupValues?.get(1)?.toIntOrNull() ?: 0
        val minutes = DURATION_MINUTES.find(text)?.groupValues?.get(1)?.toIntOrNull() ?: 0
        return if (hours == 0 && minutes == 0) null else hours * 60 + minutes
    }

    private fun durationOnly(text: String): Int? {
        if (!DURATION_ONLY.matches(text)) return null
        return durationMinutes(text)
    }

    private fun findClock(text: String): String? =
        CLOCK_12H.find(text)?.value ?: CLOCK_24H.find(text)?.value

    private fun clockOnly(text: String): String? {
        val m = CLOCK_12H.find(text) ?: CLOCK_24H.find(text) ?: return null
        val rest = (text.substring(0, m.range.first) + " " + text.substring(m.range.last + 1))
            .replace(ETA_WORDS, " ")
            .replace(Regex("""[^\p{L}]"""), " ")
            .trim()
        return if (rest.isEmpty()) m.value else null
    }

    private fun minutesUntil(clock: String, nowMinutesOfDay: Int): Int? {
        val arrival = clockToMinutes(clock) ?: return null
        val now = ((nowMinutesOfDay % 1440) + 1440) % 1440
        return ((arrival - now) % 1440 + 1440) % 1440
    }

    private fun clockToMinutes(clock: String): Int? {
        val m12 = CLOCK_12H.find(clock)
        if (m12 != null) {
            var hour = m12.groupValues[1].toIntOrNull() ?: return null
            val minute = m12.groupValues[2].toIntOrNull() ?: return null
            val pm = m12.groupValues[3].equals("p", ignoreCase = true)
            if (hour !in 1..12 || minute !in 0..59) return null
            if (pm && hour < 12) hour += 12
            if (!pm && hour == 12) hour = 0
            return hour * 60 + minute
        }
        val m24 = CLOCK_24H.find(clock) ?: return null
        val hour = m24.groupValues[1].toIntOrNull() ?: return null
        val minute = m24.groupValues[2].toIntOrNull() ?: return null
        if (hour !in 0..23 || minute !in 0..59) return null
        return hour * 60 + minute
    }
}
