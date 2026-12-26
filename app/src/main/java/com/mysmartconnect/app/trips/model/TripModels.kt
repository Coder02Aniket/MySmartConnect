package com.mysmartconnect.app.trips.model

import com.mysmartconnect.protocol.RoninTelemetry

/** Lifecycle state of a persisted trip row. Stored as an integer code, never by name. */
enum class TripStatus(val code: Int) {
    ACTIVE(0),
    CLOSED(1),
    PENDING_SHORT(2),
    ;

    companion object {
        fun fromCode(code: Int): TripStatus = entries.firstOrNull { it.code == code } ?: CLOSED
    }
}

/** Why a trip was closed. Integer codes are persisted so R8 renames cannot break old rows. */
enum class EndReason(val code: Int) {
    STOP_TIMEOUT(0),
    DISCONNECT_STATIONARY(1),
    DISCONNECT_UNKNOWN(2),
    TELEMETRY_LOST(3),
    RECORDING_DISABLED(4),
    PROCESS_RESTART(5),
    ;

    /** BLE / telemetry loss closes may be reopened and merged if movement resumes quickly. */
    val mergeEligible: Boolean
        get() = this == DISCONNECT_STATIONARY || this == DISCONNECT_UNKNOWN || this == TELEMETRY_LOST

    companion object {
        fun fromCode(code: Int?): EndReason? = entries.firstOrNull { it.code == code }
    }
}

/** Quality warnings computed by the analyzer, persisted as a bitmask. */
enum class QualityFlag(val bit: Int) {
    PARTIAL_START(0),
    DISTANCE_SPEED_FALLBACK(1),
    CLOCK_FALLBACK(2),
    MERGED_GAP(3),
    UNKNOWN_SPEED(4),
    TELEMETRY_GAPS(5),
    FUEL_NO_DROP(6),
    MISSING_ENGINE_TEMP(7),
    MISSING_BATTERY(8),
    ;

    val mask: Int get() = 1 shl bit

    companion object {
        fun has(flags: Int, flag: QualityFlag): Boolean = (flags and flag.mask) != 0

        fun set(flags: Int, flag: QualityFlag): Int = flags or flag.mask

        fun describe(flags: Int): List<QualityFlag> = entries.filter { has(flags, it) }
    }
}

/** A sample as produced by the 1 Hz sampler, before it is assigned a per-trip sequence. */
data class RideSample(
    val wallMs: Long,
    val monoMs: Long,
    val telemetry: RoninTelemetry,
    val isPreRoll: Boolean = false,
)

/** A persisted sample with its trip-local sequence number. */
data class TripSample(
    val seq: Int,
    val wallMs: Long,
    val monoMs: Long,
    val telemetry: RoninTelemetry,
    val isPreRoll: Boolean = false,
)

/** Optional GPS fix recorded while a trip is active (only when the rider enables route saving). */
data class TripTrackPoint(
    val seq: Int,
    val wallMs: Long,
    val lat: Double,
    val lon: Double,
    val accuracyM: Double,
    val altitudeM: Double? = null,
    val speedKph: Double? = null,
)

/** Full trip row as stored in SQLite plus decoded sample data where needed. */
data class TripRecord(
    val id: Long = 0L,
    val status: TripStatus = TripStatus.ACTIVE,
    val startedAtMs: Long,
    val lastMovingAtMs: Long,
    val endedAtMs: Long? = null,
    val closedAtMs: Long? = null,
    val startUtcOffsetMin: Int = 0,
    val startOdoKm: Double? = null,
    val endOdoKm: Double? = null,
    val bikeAddress: String? = null,
    val clusterMac: String? = null,
    val endReason: EndReason? = null,
    val distanceKm: Double? = null,
    val durationMs: Long? = null,
    val movingMs: Long? = null,
    val stoppedMs: Long? = null,
    val gapMs: Long? = null,
    val maxSpeedKph: Int? = null,
    val avgSpeedKph: Double? = null,
    val sampleCount: Int = 0,
    val qualityFlags: Int = 0,
    val summaryVersion: Int = 1,
    val createdAtMs: Long = 0L,
)

/** Lightweight row for the Trips list. */
data class TripListItem(
    val id: Long,
    val status: TripStatus,
    val startedAtMs: Long,
    val endedAtMs: Long?,
    val startUtcOffsetMin: Int,
    val distanceKm: Double?,
    val durationMs: Long?,
    val movingMs: Long?,
    val stoppedMs: Long?,
    val avgSpeedKph: Double?,
    val maxSpeedKph: Int?,
    val endReason: EndReason?,
    val qualityFlags: Int,
    val sampleCount: Int,
    val lastMovingAtMs: Long,
)

data class HistogramBin(
    val label: String,
    val timeMs: Long,
    val percent: Float,
)

data class GearUsage(
    /** Known gear time in ms per gear index: 0 = N, 1..5. */
    val gearTimeMs: List<Long>,
    val totalKnownMs: Long,
    val bins: List<HistogramBin>,
    val neutralPercent: Float,
) {
    fun percentFor(gear: Int): Float {
        if (totalKnownMs <= 0L) return 0f
        val t = gearTimeMs.getOrNull(gear) ?: return 0f
        return (t.toDouble() / totalKnownMs.toDouble() * 100.0).toFloat()
    }
}

/** A single chart series point; null value means missing data and breaks the drawn line. */
data class ChartPoint(
    val elapsedMs: Long,
    val value: Float?,
)

data class ChartPanelData(
    val key: String,
    val title: String,
    val unit: String,
    val points: List<ChartPoint>,
    val minValue: Float,
    val maxValue: Float,
    val stepLine: Boolean = false,
    val series: Int = 0,
)

/** All derived analytics for one trip. Computed from raw samples; never persisted wholesale. */
data class TripSummary(
    val analyzerVersion: Int,
    val distanceKm: Double,
    val distanceBasis: DistanceBasis,
    val odoDeltaKm: Double?,
    val speedIntegralKm: Double,
    val durationMs: Long,
    val movingMs: Long,
    val stoppedMs: Long,
    val gapMs: Long,
    val unknownSpeedMs: Long,
    val idleMs: Long,
    val avgMovingKph: Double?,
    val avgOverallKph: Double?,
    val maxSpeedKph: Int?,
    val clusterTopSpeedKph: Int?,
    val stopCount: Int,
    val longestStopMs: Long,
    val warmupMs: Long?,
    val engineTempStartC: Int?,
    val engineTempEndC: Int?,
    val engineTempMinC: Int?,
    val engineTempMaxC: Int?,
    val intakeTempStartC: Int?,
    val intakeTempEndC: Int?,
    val intakeTempMinC: Int?,
    val intakeTempMaxC: Int?,
    val batteryStartV: Double?,
    val batteryEndV: Double?,
    val batteryMinV: Double?,
    val batteryMaxV: Double?,
    val batteryLowMs: Long,
    val fuelStartRaw: Int?,
    val fuelEndRaw: Int?,
    val fuelRawDelta: Int?,
    val kmPerRawStep: Double?,
    val clusterAvgMileageKmpl: Int?,
    val gear: GearUsage,
    val rpmBins: List<HistogramBin>,
    val rpmMax: Int?,
    val rpmHighMs: Long,
    val throttleBins: List<HistogramBin>,
    val throttleAvgPercent: Double?,
    val throttleHighMs: Long,
    val sampleCount: Int,
    val coverage: Float,
    val clockFallbackUsed: Boolean,
    val qualityFlags: Int,
) {
    val hasFlag: (QualityFlag) -> Boolean get() = { QualityFlag.has(qualityFlags, it) }
}

enum class DistanceBasis { ODOMETER, ODOMETER_AND_SPEED, SPEED_INTEGRAL }

/** Live state exposed to the UI while a trip is being recorded. */
data class RecorderSnapshot(
    val recordingEnabled: Boolean = true,
    val activeTripId: Long? = null,
    val activeStartedAtMs: Long? = null,
    val elapsedMs: Long = 0L,
    val distanceKm: Double = 0.0,
    val lastSampleWallMs: Long? = null,
    val lastSampleMonoMs: Long? = null,
    val sampleCount: Int = 0,
    val linked: Boolean = false,
    val status: String = "Idle",
)
