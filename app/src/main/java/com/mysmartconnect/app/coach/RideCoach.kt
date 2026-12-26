package com.mysmartconnect.app.coach

import com.mysmartconnect.app.trips.domain.TripFormat
import com.mysmartconnect.app.trips.model.QualityFlag
import com.mysmartconnect.app.trips.model.TripRecord
import com.mysmartconnect.app.trips.model.TripSummary
import kotlin.math.roundToInt

enum class CoachTone { GOOD, INFO, WARN, ALERT }

data class CoachInsight(
    val id: String,
    val title: String,
    val detail: String,
    val tone: CoachTone,
)

data class CoachReport(
    val score: Int,
    val grade: String,
    val headline: String,
    val summaryLine: String,
    val focus: CoachInsight?,
    val insights: List<CoachInsight>,
    val lowConfidence: Boolean,
    val disclaimers: List<String>,
)

/**
 * Deterministic, offline ride-coaching heuristics derived only from a trip's stored metrics.
 * This is a friendly review aid, never a safety rating and never a fuel-consumption measurement.
 */
object RideCoach {

    private const val WARMUP_OK_MS = 3 * 60_000L
    private const val WARMUP_REACHED_C = 60
    private const val MIN_STOPS_DISTANCE_KM = 0.5
    private const val LOW_SAMPLE_COUNT = 10
    private const val LOW_COVERAGE = 0.6f
    private const val MAX_INSIGHTS = 6
    private const val NEUTRAL_SCORE = 60

    private const val COMPONENT_WARMUP = 1.0
    private const val COMPONENT_IDLE = 1.5
    private const val COMPONENT_RPM = 1.5
    private const val COMPONENT_THROTTLE = 1.5
    private const val COMPONENT_SPEED = 1.5
    private const val COMPONENT_STOPS = 1.0

    private data class WeightedScore(val weight: Double, val score: Double)

    private data class RankedInsight(
        val insight: CoachInsight,
        val rank: Int,
        val order: Int,
    )

    private val comparator = compareBy<RankedInsight>({ it.rank }, { it.order })

    fun review(trip: TripRecord, summary: TripSummary): CoachReport {
        val durationMs = summary.durationMs.coerceAtLeast(0L)
        val movingMs = summary.movingMs.coerceAtLeast(0L)
        val idleMs = summary.idleMs.coerceAtLeast(0L)
        val distanceKm = finiteNonNegative(summary.distanceKm)
        val coverage = if (summary.coverage.isFinite()) {
            summary.coverage.coerceIn(0f, 1f)
        } else {
            0f
        }
        val coverageLow = coverage < LOW_COVERAGE
        val lowSamples = summary.sampleCount < LOW_SAMPLE_COUNT
        val flagsPresent = summary.qualityFlags != 0

        val components = mutableListOf<WeightedScore>()
        val ranked = mutableListOf<RankedInsight>()

        // ---- warm-up ----------------------------------------------------------------------
        val warmupMs = summary.warmupMs
        if (warmupMs != null) {
            val warm = warmupMs.coerceAtLeast(0L)
            val warmupScore = if (warm <= WARMUP_OK_MS) {
                100.0
            } else {
                (85.0 - ((warm - WARMUP_OK_MS) / 60_000.0) * 12.0).coerceIn(20.0, 80.0)
            }
            components += WeightedScore(COMPONENT_WARMUP, warmupScore)
            when {
                warm > WARMUP_OK_MS -> ranked += rank(
                    CoachInsight(
                        id = "warmup",
                        title = "Warm-up took a while",
                        detail = "Engine took ${TripFormat.formatDuration(warm)} to reach operating temperature. " +
                            "A gentler start can trim fuel use and wear.",
                        tone = CoachTone.WARN,
                    ),
                    order = 0,
                )
                warm == 0L -> ranked += rank(
                    CoachInsight(
                        id = "warmup",
                        title = "Already warm",
                        detail = "Engine started at operating temperature; no cold-start warm-up needed this ride.",
                        tone = CoachTone.GOOD,
                    ),
                    order = 0,
                )
                else -> ranked += rank(
                    CoachInsight(
                        id = "warmup",
                        title = "Quick warm-up",
                        detail = "Engine reached operating temperature in ${TripFormat.formatDuration(warm)}.",
                        tone = CoachTone.GOOD,
                    ),
                    order = 0,
                )
            }
        } else {
            val peakTemp = summary.engineTempMaxC
            if (peakTemp != null && peakTemp < WARMUP_REACHED_C) {
                ranked += rank(
                    CoachInsight(
                        id = "warmup",
                        title = "Warm-up never reached",
                        detail = "Engine peaked at ${TripFormat.formatTemp(peakTemp)} and never reached $WARMUP_REACHED_C °C; " +
                            "short or cold rides stay below operating temperature.",
                        tone = CoachTone.INFO,
                    ),
                    order = 0,
                )
            }
        }

        // ---- idle time --------------------------------------------------------------------
        if (durationMs > 0L) {
            val idleShare = (idleMs.toDouble() / durationMs.toDouble()).coerceIn(0.0, 1.0)
            val idleScore = when {
                idleShare <= 0.15 -> 100.0
                idleShare <= 0.25 -> 85.0
                idleShare <= 0.35 -> 70.0
                else -> (70.0 - (idleShare - 0.35) * 200.0).coerceIn(15.0, 65.0)
            }
            components += WeightedScore(COMPONENT_IDLE, idleScore)
            val pctText = TripFormat.formatDecimal(idleShare * 100.0, 0)
            when {
                idleShare > 0.35 -> ranked += rank(
                    CoachInsight(
                        id = "idle",
                        title = "Lots of idle time",
                        detail = "Idling for ${TripFormat.formatDuration(idleMs)} ($pctText% of the ride). " +
                            "Switching off during longer waits saves fuel and time.",
                        tone = CoachTone.WARN,
                    ),
                    order = 1,
                )
                idleShare > 0.20 -> ranked += rank(
                    CoachInsight(
                        id = "idle",
                        title = "Some idle time",
                        detail = "Idling for ${TripFormat.formatDuration(idleMs)} ($pctText% of the ride). " +
                            "Shortening long waits can save a little fuel.",
                        tone = CoachTone.INFO,
                    ),
                    order = 1,
                )
                idleMs > 0L -> ranked += rank(
                    CoachInsight(
                        id = "idle",
                        title = "Low idle time",
                        detail = "Idled for ${TripFormat.formatDuration(idleMs)} ($pctText% of the ride).",
                        tone = CoachTone.GOOD,
                    ),
                    order = 1,
                )
            }
        }

        // ---- high RPM ---------------------------------------------------------------------
        val rpmPeak = summary.rpmMax?.coerceAtLeast(0)
        val rpmHighMs = summary.rpmHighMs.coerceAtLeast(0L)
        if (movingMs > 0L && (rpmPeak != null || rpmHighMs > 0L)) {
            val rpmShare = (rpmHighMs.toDouble() / movingMs.toDouble()).coerceIn(0.0, 1.0)
            var rpmScore = when {
                rpmShare <= 0.08 -> 100.0
                rpmShare <= 0.15 -> 88.0
                rpmShare <= 0.25 -> 72.0
                else -> (65.0 - (rpmShare - 0.25) * 150.0).coerceIn(15.0, 60.0)
            }
            if (rpmPeak != null && rpmPeak >= 7500) {
                rpmScore = (rpmScore - 8.0).coerceAtLeast(10.0)
            }
            components += WeightedScore(COMPONENT_RPM, rpmScore)
            val pctText = TripFormat.formatDecimal(rpmShare * 100.0, 0)
            val peakText = rpmPeak?.let { ", $it RPM peak" } ?: ""
            when {
                rpmShare > 0.25 || (rpmPeak != null && rpmPeak >= 7500) -> ranked += rank(
                    CoachInsight(
                        id = "rpm",
                        title = "High RPM time",
                        detail = "Above 5,000 RPM for ${TripFormat.formatDuration(rpmHighMs)} ($pctText% of moving time$peakText). " +
                            "Shifting a little earlier keeps the ride smoother and quieter.",
                        tone = CoachTone.WARN,
                    ),
                    order = 2,
                )
                rpmShare > 0.10 || (rpmPeak != null && rpmPeak >= 6500) -> ranked += rank(
                    CoachInsight(
                        id = "rpm",
                        title = "Brisk RPM",
                        detail = "Above 5,000 RPM for ${TripFormat.formatDuration(rpmHighMs)} ($pctText% of moving time$peakText).",
                        tone = CoachTone.INFO,
                    ),
                    order = 2,
                )
                else -> ranked += rank(
                    CoachInsight(
                        id = "rpm",
                        title = "Calm RPM",
                        detail = "Above 5,000 RPM for ${TripFormat.formatDuration(rpmHighMs)} ($pctText% of moving time$peakText).",
                        tone = CoachTone.GOOD,
                    ),
                    order = 2,
                )
            }
        }

        // ---- hard throttle ----------------------------------------------------------------
        val throttleAvg = summary.throttleAvgPercent
            ?.takeIf { it.isFinite() }
            ?.coerceIn(0.0, 100.0)
        val throttleHighMs = summary.throttleHighMs.coerceAtLeast(0L)
        if (movingMs > 0L && (throttleAvg != null || throttleHighMs > 0L)) {
            val throttleShare = (throttleHighMs.toDouble() / movingMs.toDouble()).coerceIn(0.0, 1.0)
            val shareScore = when {
                throttleShare <= 0.08 -> 100.0
                throttleShare <= 0.15 -> 88.0
                throttleShare <= 0.25 -> 72.0
                else -> (65.0 - (throttleShare - 0.25) * 150.0).coerceIn(15.0, 60.0)
            }
            val avgScore = throttleAvg?.let { avg ->
                when {
                    avg <= 15.0 -> 100.0
                    avg <= 25.0 -> 90.0
                    avg <= 40.0 -> 75.0
                    else -> (75.0 - (avg - 40.0) * 1.5).coerceIn(20.0, 70.0)
                }
            }
            val throttleScore = if (avgScore != null) (shareScore + avgScore) / 2.0 else shareScore
            components += WeightedScore(COMPONENT_THROTTLE, throttleScore)
            val pctText = TripFormat.formatDecimal(throttleShare * 100.0, 0)
            val avgText = throttleAvg?.let {
                "${TripFormat.formatDecimal(it, 0)}% average throttle"
            } ?: "average throttle not recorded"
            when {
                throttleShare > 0.18 || (throttleAvg ?: 0.0) > 45.0 -> ranked += rank(
                    CoachInsight(
                        id = "throttle",
                        title = "Hard throttle time",
                        detail = "Heavy throttle (80%+) for ${TripFormat.formatDuration(throttleHighMs)} " +
                            "($pctText% of moving time); $avgText. Rolling on the throttle a touch gentler can smooth things out.",
                        tone = CoachTone.WARN,
                    ),
                    order = 3,
                )
                throttleShare > 0.08 || (throttleAvg ?: 0.0) > 25.0 -> ranked += rank(
                    CoachInsight(
                        id = "throttle",
                        title = "Brisk throttle",
                        detail = "Heavy throttle (80%+) for ${TripFormat.formatDuration(throttleHighMs)} " +
                            "($pctText% of moving time); $avgText.",
                        tone = CoachTone.INFO,
                    ),
                    order = 3,
                )
                else -> ranked += rank(
                    CoachInsight(
                        id = "throttle",
                        title = "Gentle throttle",
                        detail = "Heavy throttle (80%+) for ${TripFormat.formatDuration(throttleHighMs)} " +
                            "($pctText% of moving time); $avgText.",
                        tone = CoachTone.GOOD,
                    ),
                    order = 3,
                )
            }
        }

        // ---- speed discipline -------------------------------------------------------------
        val maxSpeed = summary.maxSpeedKph?.takeIf { it >= 0 }
        if (maxSpeed != null) {
            val speedScore = when {
                maxSpeed <= 60 -> 100.0
                maxSpeed <= 75 -> 90.0
                maxSpeed <= 90 -> 75.0
                maxSpeed <= 110 -> 55.0
                else -> (50.0 - (maxSpeed - 110) * 1.5).coerceIn(10.0, 50.0)
            }
            components += WeightedScore(COMPONENT_SPEED, speedScore)
            val maxText = TripFormat.formatSpeed(maxSpeed)
            when {
                maxSpeed > 120 -> ranked += rank(
                    CoachInsight(
                        id = "speed",
                        title = "High-speed time",
                        detail = "Peak speed reached $maxText. High-speed time uses more fuel and leaves less margin; " +
                            "keep a comfortable buffer.",
                        tone = CoachTone.ALERT,
                    ),
                    order = 4,
                )
                maxSpeed > 90 -> ranked += rank(
                    CoachInsight(
                        id = "speed",
                        title = "High-speed time",
                        detail = "Peak speed reached $maxText. Keep a comfortable margin and ease off where you can.",
                        tone = CoachTone.WARN,
                    ),
                    order = 4,
                )
                maxSpeed > 75 -> ranked += rank(
                    CoachInsight(
                        id = "speed",
                        title = "Brisk top speed",
                        detail = "Peak speed reached $maxText. A steady cruise often feels smoother.",
                        tone = CoachTone.INFO,
                    ),
                    order = 4,
                )
                else -> ranked += rank(
                    CoachInsight(
                        id = "speed",
                        title = "Modest top speed",
                        detail = "Peak speed stayed at $maxText.",
                        tone = CoachTone.GOOD,
                    ),
                    order = 4,
                )
            }
        }

        // ---- stop rhythm ------------------------------------------------------------------
        if (distanceKm >= MIN_STOPS_DISTANCE_KM && durationMs > 0L) {
            val stopCount = summary.stopCount.coerceAtLeast(0)
            val longestStop = summary.longestStopMs.coerceAtLeast(0L)
            val stopsPer10Km = stopCount.toDouble() / distanceKm * 10.0
            var stopsScore = when {
                stopsPer10Km <= 1.5 -> 100.0
                stopsPer10Km <= 2.5 -> 90.0
                stopsPer10Km <= 4.0 -> 75.0
                else -> (70.0 - (stopsPer10Km - 4.0) * 10.0).coerceIn(20.0, 65.0)
            }
            if (longestStop >= 15 * 60_000L) {
                stopsScore = (stopsScore - 10.0).coerceAtLeast(10.0)
            }
            components += WeightedScore(COMPONENT_STOPS, stopsScore)
            val rateText = TripFormat.formatDecimal(stopsPer10Km, 1)
            val longestText = if (longestStop > 0L) {
                " Longest stop: ${TripFormat.formatDuration(longestStop)}."
            } else {
                ""
            }
            val stopWord = if (stopCount == 1) "stop" else "stops"
            val stopDetail = "$stopCount $stopWord in ${TripFormat.formatDistance(distanceKm)} " +
                "($rateText per 10 km).$longestText"
            when {
                stopsPer10Km > 4.0 -> ranked += rank(
                    CoachInsight(
                        id = "stops",
                        title = "Frequent stops",
                        detail = "$stopDetail Fewer interruptions make a ride flow better.",
                        tone = CoachTone.WARN,
                    ),
                    order = 5,
                )
                stopsPer10Km > 2.5 || longestStop >= 10 * 60_000L -> ranked += rank(
                    CoachInsight(
                        id = "stops",
                        title = "Stop rhythm",
                        detail = stopDetail,
                        tone = CoachTone.INFO,
                    ),
                    order = 5,
                )
                else -> ranked += rank(
                    CoachInsight(
                        id = "stops",
                        title = "Good stop rhythm",
                        detail = stopDetail,
                        tone = CoachTone.GOOD,
                    ),
                    order = 5,
                )
            }
        }

        // ---- fuel reference (informational only, never invented) --------------------------
        val kmPerStep = summary.kmPerRawStep?.takeIf { it.isFinite() && it > 0.0 }
        val clusterMileage = summary.clusterAvgMileageKmpl?.takeIf { it > 0 }
        if (kmPerStep != null || clusterMileage != null) {
            val parts = mutableListOf<String>()
            if (kmPerStep != null) {
                parts += "1 raw gauge step covered about ${TripFormat.formatDistance(kmPerStep)} " +
                    "(raw steps only; no litres inferred)"
            }
            if (clusterMileage != null) {
                parts += "bike-reported average $clusterMileage km/L (not recalculated from the gauge)"
            }
            ranked += rank(
                CoachInsight(
                    id = "fuel",
                    title = "Fuel reference",
                    detail = parts.joinToString("; ") + ".",
                    tone = CoachTone.INFO,
                ),
                order = 6,
            )
        }

        // ---- data quality -----------------------------------------------------------------
        val availableComponents = components.size
        val lowConfidence = flagsPresent || coverageLow || lowSamples || availableComponents < 3
        if (lowConfidence) {
            val coveragePct = TripFormat.formatDecimal(coverage.toDouble() * 100.0, 0)
            val flags = QualityFlag.describe(summary.qualityFlags)
            val parts = mutableListOf<String>()
            parts += "Coverage $coveragePct% across ${summary.sampleCount} samples"
            if (flags.isNotEmpty()) {
                parts += "flags: ${flags.joinToString(", ") { flagLabel(it) }}"
            }
            if (availableComponents < 3) {
                parts += "only $availableComponents of 6 coaching metrics available"
            }
            ranked += rank(
                CoachInsight(
                    id = "data_quality",
                    title = "Partial data",
                    detail = parts.joinToString("; ") + ". Treat the score as a rougher guide.",
                    tone = if (coverage < 0.4f) CoachTone.WARN else CoachTone.INFO,
                ),
                order = 0,
            )
        }

        // ---- score ------------------------------------------------------------------------
        val totalWeight = components.sumOf { it.weight }
        val rawScore = if (totalWeight > 0.0 && totalWeight.isFinite()) {
            components.sumOf { it.weight * it.score } / totalWeight
        } else {
            NEUTRAL_SCORE.toDouble()
        }
        val score = if (rawScore.isFinite()) {
            rawScore.roundToInt().coerceIn(0, 100)
        } else {
            NEUTRAL_SCORE
        }
        val grade = when {
            score >= 85 -> "Smooth"
            score >= 70 -> "Steady"
            score >= 55 -> "Mixed"
            else -> "Needs work"
        }
        val headline = when (grade) {
            "Smooth" -> "A smooth, relaxed ride with few coaching notes."
            "Steady" -> "A steady ride with a couple of things to keep an eye on."
            "Mixed" -> "Some habits are worth a look to make the next ride smoother."
            else -> "Several habits stood out; pick one small change for the next ride."
        }

        // ---- ordering and focus -----------------------------------------------------------
        val ordered = ranked.sortedWith(comparator)
        val selected = ordered.take(MAX_INSIGHTS).toMutableList()
        if (lowConfidence && selected.none { it.insight.id == "data_quality" }) {
            val qualityInsight = ordered.firstOrNull { it.insight.id == "data_quality" }
            if (qualityInsight != null) {
                if (selected.size >= MAX_INSIGHTS) selected.removeAt(selected.lastIndex)
                selected += qualityInsight
                selected.sortWith(comparator)
            }
        }
        val insights = selected.map { it.insight }.ifEmpty {
            listOf(
                CoachInsight(
                    id = "summary",
                    title = "Short trip",
                    detail = "Not enough recorded data for detailed coaching notes on this trip.",
                    tone = CoachTone.INFO,
                )
            )
        }
        val focus = insights.firstOrNull {
            it.tone == CoachTone.ALERT || it.tone == CoachTone.WARN
        } ?: insights.firstOrNull()

        val summaryLine = buildSummaryLine(summary, distanceKm)
        val disclaimers = buildList {
            add("Offline heuristic ride review based on recorded trip metrics; not a safety rating.")
            if (lowConfidence) {
                add("Limited coverage or data-quality flags make this score less certain.")
            }
            if (kmPerStep != null || clusterMileage != null) {
                add("Fuel reference uses raw gauge steps and the bike-reported average; litres are never invented.")
            }
        }

        return CoachReport(
            score = score,
            grade = grade,
            headline = headline,
            summaryLine = summaryLine,
            focus = focus,
            insights = insights,
            lowConfidence = lowConfidence,
            disclaimers = disclaimers,
        )
    }

    fun shareText(trip: TripRecord, summary: TripSummary, report: CoachReport): String {
        val whenText = TripFormat.formatDateTime(trip.startedAtMs, trip.startUtcOffsetMin)
        val distance = TripFormat.formatDistance(finiteNonNegative(summary.distanceKm))
        val duration = TripFormat.formatDuration(summary.durationMs.coerceAtLeast(0L))
        val avgKph = summary.avgMovingKph ?: summary.avgOverallKph
        val avgText = avgKph
            ?.takeIf { it.isFinite() && it >= 0.0 }
            ?.let { TripFormat.formatSpeed(it) }
            ?: "—"
        val maxText = summary.maxSpeedKph
            ?.takeIf { it >= 0 }
            ?.let { TripFormat.formatSpeed(it) }
            ?: "—"

        val lines = mutableListOf<String>()
        lines += "Ride Coach · $whenText"
        lines += "$distance · $duration · avg $avgText · max $maxText"
        lines += "Score: ${report.score}/100 (${report.grade}) — ${report.headline}"
        lines += ""
        report.focus?.let { focus ->
            lines += "Focus: ${focus.title} — ${focus.detail}"
            lines += ""
        }
        val others = report.insights
            .filter { it.id != report.focus?.id }
            .take(5)
        if (others.isNotEmpty()) {
            for (insight in others) {
                lines += "• ${insight.title}: ${insight.detail}"
            }
            lines += ""
        }
        if (report.lowConfidence) {
            lines += "Note: limited data or quality flags make this score less certain."
            lines += ""
        }
        lines += "Generated offline by MySmartConnect · heuristic ride review, not a safety rating."
        return lines.joinToString("\n")
    }

    private fun rank(insight: CoachInsight, order: Int): RankedInsight =
        RankedInsight(insight = insight, rank = rankOf(insight), order = order)

    private fun rankOf(insight: CoachInsight): Int {
        if (insight.id == "fuel") return 4
        return when (insight.tone) {
            CoachTone.ALERT -> 0
            CoachTone.WARN -> 1
            CoachTone.INFO -> 2
            CoachTone.GOOD -> 3
        }
    }

    private fun flagLabel(flag: QualityFlag): String = when (flag) {
        QualityFlag.PARTIAL_START -> "partial start"
        QualityFlag.DISTANCE_SPEED_FALLBACK -> "distance estimated from speed"
        QualityFlag.CLOCK_FALLBACK -> "clock fallback used"
        QualityFlag.MERGED_GAP -> "merged gap"
        QualityFlag.UNKNOWN_SPEED -> "unknown speed samples"
        QualityFlag.TELEMETRY_GAPS -> "telemetry gaps"
        QualityFlag.FUEL_NO_DROP -> "no fuel gauge drop"
        QualityFlag.MISSING_ENGINE_TEMP -> "engine temperature missing"
        QualityFlag.MISSING_BATTERY -> "battery voltage missing"
    }

    private fun buildSummaryLine(summary: TripSummary, distanceKm: Double): String {
        val distance = TripFormat.formatDistance(distanceKm)
        val duration = TripFormat.formatDuration(summary.durationMs.coerceAtLeast(0L))
        val avgKph = summary.avgMovingKph ?: summary.avgOverallKph
        val avg = avgKph
            ?.takeIf { it.isFinite() && it >= 0.0 }
            ?.let { TripFormat.formatSpeed(it) }
            ?: "avg —"
        val avgPart = if (avg.startsWith("avg ")) avg else "avg $avg"
        val max = summary.maxSpeedKph
            ?.takeIf { it >= 0 }
            ?.let { TripFormat.formatSpeed(it) }
            ?: "—"
        return "$distance · $duration · $avgPart · max $max"
    }

    private fun finiteNonNegative(value: Double): Double =
        if (value.isFinite() && value > 0.0) value else 0.0
}
