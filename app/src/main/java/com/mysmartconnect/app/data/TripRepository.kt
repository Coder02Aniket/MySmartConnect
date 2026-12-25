package com.mysmartconnect.app.data

import android.content.ContentValues
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteException
import com.mysmartconnect.app.data.TripDatabase.Companion.TABLE_PARKED_SPOTS
import com.mysmartconnect.app.data.TripDatabase.Companion.TABLE_TRIPS
import com.mysmartconnect.app.parking.ParkedSpot
import com.mysmartconnect.app.parking.ParkingQuality
import com.mysmartconnect.app.parking.ParkingTrigger
import com.mysmartconnect.app.trips.domain.AnalyticsConfig
import com.mysmartconnect.app.trips.domain.SampleCodec
import com.mysmartconnect.app.trips.domain.TripAnalyzer
import com.mysmartconnect.app.trips.domain.TripConfig
import com.mysmartconnect.app.trips.domain.TripSegmenter
import com.mysmartconnect.app.trips.model.ChartPanelData
import com.mysmartconnect.app.trips.model.EndReason
import com.mysmartconnect.app.trips.model.QualityFlag
import com.mysmartconnect.app.trips.model.RideSample
import com.mysmartconnect.app.trips.model.TripListItem
import com.mysmartconnect.app.trips.model.TripRecord
import com.mysmartconnect.app.trips.model.TripSample
import com.mysmartconnect.app.trips.model.TripStatus
import com.mysmartconnect.app.trips.model.TripSummary
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

data class OpenedTrip(
    val tripId: Long,
    val merged: Boolean,
    val startedAtMs: Long,
    val preRollCount: Int,
    val initialSampleCount: Int,
)

data class TripDetail(
    val trip: TripRecord,
    val samples: List<TripSample>,
    val summary: TripSummary,
    val panels: List<ChartPanelData>,
)

enum class CloseOutcome { CLOSED, PENDING_SHORT, DELETED }

data class CloseResult(
    val tripId: Long,
    val outcome: CloseOutcome,
    val summary: TripSummary?,
)

/**
 * Single-writer repository around [TripDatabase]. All DB work runs on one limited IO
 * dispatcher; every mutation bumps [invalidation] so UI flows reload.
 */
class TripRepository(
    private val helper: TripDatabase,
    private val tripConfig: TripConfig = TripConfig(),
    private val analyticsConfig: AnalyticsConfig = AnalyticsConfig(),
    dispatcher: CoroutineDispatcher = Dispatchers.IO.limitedParallelism(1),
) {
    private val dbDispatcher: CoroutineDispatcher = dispatcher

    private val _invalidation = MutableStateFlow(0L)
    val invalidation: StateFlow<Long> = _invalidation.asStateFlow()

    private fun bump() {
        _invalidation.value = _invalidation.value + 1
    }

    // ---------------------------------------------------------------------------------------
    // Recovery & housekeeping
    // ---------------------------------------------------------------------------------------

    /** Closes ACTIVE rows left by a killed process and expires stale PENDING_SHORT trips. */
    suspend fun recoverInterruptedTrips(nowWallMs: Long = System.currentTimeMillis()): Int =
        withContext(dbDispatcher) {
            val db = helper.writableDatabase
            var recovered = 0
            db.beginTransaction()
            try {
                val active = queryTripsWhere(db, "status = ?", arrayOf(TripStatus.ACTIVE.code.toString()))
                for (trip in active) {
                    val lastSampleWall = scalarLong(
                        db,
                        "SELECT MAX(wall_ms) FROM $TABLE_SAMPLES WHERE trip_id = ?",
                        arrayOf(trip.id.toString()),
                    )
                    val endedAt = (lastSampleWall ?: trip.lastMovingAtMs).coerceAtLeast(trip.startedAtMs)
                    finalizeTrip(
                        db = db,
                        trip = trip,
                        endedAtWallMs = endedAt,
                        closedAtWallMs = nowWallMs,
                        reason = EndReason.PROCESS_RESTART,
                        mergeEligible = false,
                        nowWallMs = nowWallMs,
                        prune = false,
                    )
                    recovered++
                }
                // PENDING_SHORT trips that never merged within the merge window are discarded.
                db.delete(
                    TABLE_TRIPS,
                    "status = ? AND closed_at_ms IS NOT NULL AND closed_at_ms < ?",
                    arrayOf(
                        TripStatus.PENDING_SHORT.code.toString(),
                        (nowWallMs - tripConfig.mergeWindowMs).toString(),
                    ),
                )
                pruneClosedTrips(db, nowWallMs)
                db.setTransactionSuccessful()
            } finally {
                db.endTransaction()
            }
            if (recovered > 0) bump()
            recovered
        }

    // ---------------------------------------------------------------------------------------
    // Trip recording
    // ---------------------------------------------------------------------------------------

    /**
     * Opens a new ACTIVE trip, or reopens a recently closed merge-eligible trip for the same
     * bike when movement resumes within the merge window. Atomic.
     */
    suspend fun openTrip(
        firstSample: RideSample,
        preRoll: List<RideSample>,
        bikeAddress: String?,
        clusterMac: String?,
        utcOffsetMin: Int,
        nowWallMs: Long = System.currentTimeMillis(),
    ): OpenedTrip = withContext(dbDispatcher) {
        val db = helper.writableDatabase
        var result: OpenedTrip? = null
        db.beginTransaction()
        try {
            val candidate = findMergeCandidate(db, bikeAddress, nowWallMs)
            if (candidate != null) {
                val maxSeq = scalarLong(
                    db,
                    "SELECT MAX(seq) FROM $TABLE_SAMPLES WHERE trip_id = ?",
                    arrayOf(candidate.id.toString()),
                ) ?: -1L
                val mergedFlags = QualityFlag.set(candidate.qualityFlags, QualityFlag.MERGED_GAP)
                val values = ContentValues().apply {
                    put("status", TripStatus.ACTIVE.code)
                    putNull("ended_at_ms")
                    putNull("closed_at_ms")
                    putNull("end_reason")
                    put("quality_flags", mergedFlags)
                    put("last_moving_at_ms", maxOf(candidate.lastMovingAtMs, firstSample.wallMs))
                    if (clusterMac != null) {
                        put("cluster_mac", clusterMac)
                    }
                }
                db.update(TABLE_TRIPS, values, "id = ?", arrayOf(candidate.id.toString()))
                insertSample(db, candidate.id, (maxSeq + 1L).toInt(), firstSample)
                result = OpenedTrip(
                    tripId = candidate.id,
                    merged = true,
                    startedAtMs = candidate.startedAtMs,
                    preRollCount = 0,
                    initialSampleCount = (maxSeq + 2L).coerceAtMost(Int.MAX_VALUE.toLong()).toInt(),
                )
            } else {
                val partialStart = preRoll.isEmpty() && (firstSample.telemetry.speedKph ?: 0) > 0
                val flags = if (partialStart) QualityFlag.set(0, QualityFlag.PARTIAL_START) else 0
                val values = ContentValues().apply {
                    put("status", TripStatus.ACTIVE.code)
                    put("started_at_ms", firstSample.wallMs)
                    put("last_moving_at_ms", firstSample.wallMs)
                    put("start_utc_offset_min", utcOffsetMin)
                    putOdo("start_odo_tenths", firstSample.telemetry.odometerKm)
                    put("bike_address", bikeAddress)
                    put("cluster_mac", clusterMac)
                    put("quality_flags", flags)
                    put("sample_count", 0)
                    put("summary_version", TripAnalyzer.ANALYZER_VERSION)
                    put("created_at_ms", nowWallMs)
                }
                val tripId = db.insertOrThrow(TABLE_TRIPS, null, values)
                var seq = 0
                for (s in preRoll) {
                    insertSample(db, tripId, seq++, s)
                }
                insertSample(db, tripId, seq, firstSample)
                result = OpenedTrip(
                    tripId = tripId,
                    merged = false,
                    startedAtMs = firstSample.wallMs,
                    preRollCount = preRoll.size,
                    initialSampleCount = preRoll.size + 1,
                )
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        bump()
        result!!
    }

    /** Appends one sample; returns false when the trip no longer exists. */
    suspend fun appendSample(tripId: Long, sample: RideSample): Boolean = withContext(dbDispatcher) {
        val db = helper.writableDatabase
        try {
            val maxSeq = scalarLong(
                db,
                "SELECT MAX(seq) FROM $TABLE_SAMPLES WHERE trip_id = ?",
                arrayOf(tripId.toString()),
            ) ?: -1L
            insertSample(db, tripId, (maxSeq + 1L).toInt(), sample)
            true
        } catch (_: SQLiteException) {
            false
        }
    }

    /**
     * Closes [tripId]: updates the end metadata, recomputes analytics from raw samples,
     * caches list columns and applies short-trip/recovery/retention rules. Atomic.
     */
    suspend fun closeTrip(
        tripId: Long,
        endedAtWallMs: Long,
        closedAtWallMs: Long,
        reason: EndReason,
        mergeEligible: Boolean,
    ): CloseResult? = withContext(dbDispatcher) {
        val db = helper.writableDatabase
        var result: CloseResult? = null
        db.beginTransaction()
        try {
            val trip = queryTripById(db, tripId)
            if (trip != null) {
                result = finalizeTrip(
                    db = db,
                    trip = trip,
                    endedAtWallMs = endedAtWallMs,
                    closedAtWallMs = closedAtWallMs,
                    reason = reason,
                    mergeEligible = mergeEligible,
                    nowWallMs = closedAtWallMs,
                    prune = true,
                )
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        if (result != null) bump()
        result
    }

    // ---------------------------------------------------------------------------------------
    // Trip reads / deletes
    // ---------------------------------------------------------------------------------------

    suspend fun listTrips(): List<TripListItem> = withContext(dbDispatcher) {
        val db = helper.readableDatabase
        val items = mutableListOf<TripListItem>()
        db.rawQuery(
            "SELECT * FROM $TABLE_TRIPS WHERE status = ? ORDER BY started_at_ms DESC, id DESC LIMIT 500",
            arrayOf(TripStatus.CLOSED.code.toString()),
        ).use { c ->
            while (c.moveToNext()) {
                val trip = cursorToTrip(c)
                items += TripListItem(
                    id = trip.id,
                    status = trip.status,
                    startedAtMs = trip.startedAtMs,
                    endedAtMs = trip.endedAtMs,
                    startUtcOffsetMin = trip.startUtcOffsetMin,
                    distanceKm = trip.distanceKm,
                    durationMs = trip.durationMs,
                    movingMs = trip.movingMs,
                    stoppedMs = trip.stoppedMs,
                    avgSpeedKph = trip.avgSpeedKph,
                    maxSpeedKph = trip.maxSpeedKph,
                    endReason = trip.endReason,
                    qualityFlags = trip.qualityFlags,
                    sampleCount = trip.sampleCount,
                    lastMovingAtMs = trip.lastMovingAtMs,
                )
            }
        }
        items
    }

    suspend fun loadTripDetail(tripId: Long): TripDetail? = withContext(dbDispatcher) {
        val db = helper.readableDatabase
        val trip = queryTripById(db, tripId) ?: return@withContext null
        val samples = querySamples(db, tripId)
        val summary = TripAnalyzer.analyze(trip, samples, analyticsConfig)
        val panels = TripAnalyzer.buildChartPanels(trip, samples, analyticsConfig.defaultMaxPoints)
        TripDetail(trip = trip, samples = samples, summary = summary, panels = panels)
    }

    suspend fun deleteTrip(tripId: Long) = withContext(dbDispatcher) {
        helper.writableDatabase.delete(TABLE_TRIPS, "id = ?", arrayOf(tripId.toString()))
        bump()
    }

    suspend fun deleteAllTrips() = withContext(dbDispatcher) {
        val db = helper.writableDatabase
        db.beginTransaction()
        try {
            db.delete(TABLE_SAMPLES, null, null)
            db.delete(TABLE_TRIPS, null, null)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        bump()
    }

    /** Most recent trip to link a parked spot to: active trip, or one closed within 10 min. */
    suspend fun tripIdForParkingLink(nowWallMs: Long = System.currentTimeMillis()): Long? =
        withContext(dbDispatcher) {
            val db = helper.readableDatabase
            val active = scalarLong(
                db,
                "SELECT id FROM $TABLE_TRIPS WHERE status = ? ORDER BY started_at_ms DESC LIMIT 1",
                arrayOf(TripStatus.ACTIVE.code.toString()),
            )
            if (active != null) return@withContext active
            scalarLong(
                db,
                "SELECT id FROM $TABLE_TRIPS WHERE status = ? AND closed_at_ms IS NOT NULL AND closed_at_ms >= ? ORDER BY closed_at_ms DESC LIMIT 1",
                arrayOf(
                    TripStatus.CLOSED.code.toString(),
                    (nowWallMs - 10 * 60_000L).toString(),
                ),
            )
        }

    // ---------------------------------------------------------------------------------------
    // Parked spots
    // ---------------------------------------------------------------------------------------

    suspend fun saveParkedSpot(spot: ParkedSpot, maxSpots: Int = 50): Long = withContext(dbDispatcher) {
        val db = helper.writableDatabase
        var id = -1L
        db.beginTransaction()
        try {
            db.update(TABLE_PARKED_SPOTS, ContentValues().apply { put("is_latest", 0) }, null, null)
            val cv = ContentValues().apply {
                put("saved_at_ms", spot.savedAtMs)
                put("lat", spot.lat)
                put("lon", spot.lon)
                put("accuracy_m", spot.accuracyM)
                put("fix_wall_ms", spot.fixWallMs)
                put("fix_age_ms", spot.fixAgeMs)
                put("provider", spot.provider)
                put("trigger", spot.trigger.code)
                put("quality", spot.quality.code)
                putOdo("odometer_tenths", spot.odometerKm)
                if (spot.tripId != null && tripExists(db, spot.tripId)) {
                    put("trip_id", spot.tripId)
                } else {
                    putNull("trip_id")
                }
                put("road_name", spot.roadName)
                put("is_latest", 1)
            }
            id = db.insertOrThrow(TABLE_PARKED_SPOTS, null, cv)
            // Prune keeping newest + the latest flag always.
            db.execSQL(
                "DELETE FROM $TABLE_PARKED_SPOTS WHERE id NOT IN (" +
                    "SELECT id FROM $TABLE_PARKED_SPOTS ORDER BY is_latest DESC, saved_at_ms DESC, id DESC LIMIT ?)",
                arrayOf(maxSpots.coerceAtLeast(1)),
            )
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        bump()
        id
    }

    suspend fun listParkedSpots(limit: Int = 100): List<ParkedSpot> = withContext(dbDispatcher) {
        val db = helper.readableDatabase
        val list = mutableListOf<ParkedSpot>()
        db.rawQuery(
            "SELECT * FROM $TABLE_PARKED_SPOTS ORDER BY is_latest DESC, saved_at_ms DESC, id DESC LIMIT ?",
            arrayOf(limit.coerceAtLeast(1).toString()),
        ).use { c ->
            while (c.moveToNext()) list += cursorToParkedSpot(c)
        }
        list
    }

    suspend fun latestParkedSpot(): ParkedSpot? = withContext(dbDispatcher) {
        val db = helper.readableDatabase
        db.rawQuery(
            "SELECT * FROM $TABLE_PARKED_SPOTS WHERE is_latest = 1 ORDER BY saved_at_ms DESC, id DESC LIMIT 1",
            null,
        ).use { c -> if (c.moveToFirst()) cursorToParkedSpot(c) else null }
    }

    /** Deletes only the current/latest spot; older history is not promoted. */
    suspend fun clearLatestParkedSpot() = withContext(dbDispatcher) {
        helper.writableDatabase.delete(TABLE_PARKED_SPOTS, "is_latest = 1", null)
        bump()
    }

    suspend fun deleteParkedSpot(id: Long) = withContext(dbDispatcher) {
        helper.writableDatabase.delete(TABLE_PARKED_SPOTS, "id = ?", arrayOf(id.toString()))
        bump()
    }

    suspend fun deleteAllParkedSpots() = withContext(dbDispatcher) {
        helper.writableDatabase.delete(TABLE_PARKED_SPOTS, null, null)
        bump()
    }

    suspend fun deleteAllRideData() = withContext(dbDispatcher) {
        val db = helper.writableDatabase
        db.beginTransaction()
        try {
            db.delete(TABLE_SAMPLES, null, null)
            db.delete(TABLE_TRIPS, null, null)
            db.delete(TABLE_PARKED_SPOTS, null, null)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        bump()
    }

    // ---------------------------------------------------------------------------------------
    // Internals (blocking, called on dbDispatcher)
    // ---------------------------------------------------------------------------------------

    private fun finalizeTrip(
        db: SQLiteDatabase,
        trip: TripRecord,
        endedAtWallMs: Long,
        closedAtWallMs: Long,
        reason: EndReason,
        mergeEligible: Boolean,
        nowWallMs: Long,
        prune: Boolean,
    ): CloseResult {
        val samples = querySamples(db, trip.id)
        val updatedTrip = trip.copy(
            endedAtMs = endedAtWallMs,
            closedAtMs = closedAtWallMs,
            lastMovingAtMs = endedAtWallMs,
            endReason = reason,
        )
        val summary = TripAnalyzer.analyze(updatedTrip, samples, analyticsConfig)
        val short = TripSegmenter.isShortTrip(tripConfig, summary.durationMs, summary.distanceKm)
        val endOdo = samples
            .filter { !it.isPreRoll && it.wallMs <= endedAtWallMs }
            .lastOrNull { it.telemetry.odometerKm != null }
            ?.telemetry?.odometerKm

        if (short && !mergeEligible) {
            db.delete(TABLE_TRIPS, "id = ?", arrayOf(trip.id.toString()))
            return CloseResult(trip.id, CloseOutcome.DELETED, null)
        }

        val status = if (short) TripStatus.PENDING_SHORT else TripStatus.CLOSED
        val cached = TripAnalyzer.cachedColumns(summary)
        val values = ContentValues().apply {
            put("status", status.code)
            put("ended_at_ms", endedAtWallMs)
            put("closed_at_ms", closedAtWallMs)
            put("last_moving_at_ms", endedAtWallMs)
            put("end_reason", reason.code)
            putOdo("end_odo_tenths", endOdo)
            put("distance_km", cached.distanceKm)
            put("duration_ms", cached.durationMs)
            put("moving_ms", cached.movingMs)
            put("stopped_ms", cached.stoppedMs)
            put("gap_ms", cached.gapMs)
            if (cached.maxSpeedKph != null) put("max_speed_kph", cached.maxSpeedKph) else putNull("max_speed_kph")
            if (cached.avgSpeedKph != null) put("avg_speed_kph", cached.avgSpeedKph) else putNull("avg_speed_kph")
            put("sample_count", cached.sampleCount)
            put("quality_flags", cached.qualityFlags)
            put("summary_version", TripAnalyzer.ANALYZER_VERSION)
        }
        db.update(TABLE_TRIPS, values, "id = ?", arrayOf(trip.id.toString()))
        if (prune) pruneClosedTrips(db, nowWallMs)
        return CloseResult(
            tripId = trip.id,
            outcome = if (short) CloseOutcome.PENDING_SHORT else CloseOutcome.CLOSED,
            summary = summary,
        )
    }

    private fun pruneClosedTrips(db: SQLiteDatabase, nowWallMs: Long) {
        // Pending short trips that did not merge inside the merge window are discarded.
        db.delete(
            TABLE_TRIPS,
            "status = ? AND closed_at_ms IS NOT NULL AND closed_at_ms < ?",
            arrayOf(
                TripStatus.PENDING_SHORT.code.toString(),
                (nowWallMs - tripConfig.mergeWindowMs).toString(),
            ),
        )
        // Keep closed trips within 24 months OR among the newest 500 (whichever keeps more).
        val cutoff = nowWallMs - 730L * 24L * 60L * 60L * 1000L
        db.execSQL(
            "DELETE FROM $TABLE_TRIPS WHERE status = ? AND started_at_ms < ? AND id NOT IN (" +
                "SELECT id FROM $TABLE_TRIPS WHERE status = ? ORDER BY started_at_ms DESC, id DESC LIMIT 500)",
            arrayOf(
                TripStatus.CLOSED.code.toString(),
                cutoff.toString(),
                TripStatus.CLOSED.code.toString(),
            ),
        )
    }

    private fun findMergeCandidate(db: SQLiteDatabase, bikeAddress: String?, nowWallMs: Long): TripRecord? {
        val mergeReasons = EndReason.entries.filter { it.mergeEligible }.joinToString(",") { it.code.toString() }
        val cutoff = nowWallMs - tripConfig.mergeWindowMs
        val args = mutableListOf<String>()
        val sql = StringBuilder(
            "SELECT * FROM $TABLE_TRIPS WHERE status IN (?, ?) AND end_reason IN ($mergeReasons) " +
                "AND closed_at_ms IS NOT NULL AND closed_at_ms >= ?",
        )
        args += TripStatus.CLOSED.code.toString()
        args += TripStatus.PENDING_SHORT.code.toString()
        args += cutoff.toString()
        if (bikeAddress != null) {
            sql.append(" AND bike_address = ?")
            args += bikeAddress
        } else {
            sql.append(" AND bike_address IS NULL")
        }
        sql.append(" ORDER BY closed_at_ms DESC, id DESC LIMIT 1")
        db.rawQuery(sql.toString(), args.toTypedArray()).use { c ->
            return if (c.moveToFirst()) cursorToTrip(c) else null
        }
    }

    private fun insertSample(db: SQLiteDatabase, tripId: Long, seq: Int, sample: RideSample) {
        val cv = ContentValues().apply {
            put("trip_id", tripId)
            put("seq", seq)
            put("wall_ms", sample.wallMs)
            put("mono_ms", sample.monoMs)
            put("data", SampleCodec.encode(sample.telemetry, sample.isPreRoll))
        }
        db.insertOrThrow(TABLE_SAMPLES, null, cv)
    }

    private fun queryTripById(db: SQLiteDatabase, id: Long): TripRecord? {
        db.rawQuery("SELECT * FROM $TABLE_TRIPS WHERE id = ?", arrayOf(id.toString())).use { c ->
            return if (c.moveToFirst()) cursorToTrip(c) else null
        }
    }

    private fun queryTripsWhere(db: SQLiteDatabase, where: String, args: Array<String>): List<TripRecord> {
        val list = mutableListOf<TripRecord>()
        db.rawQuery("SELECT * FROM $TABLE_TRIPS WHERE $where", args).use { c ->
            while (c.moveToNext()) list += cursorToTrip(c)
        }
        return list
    }

    private fun querySamples(db: SQLiteDatabase, tripId: Long): List<TripSample> {
        val list = mutableListOf<TripSample>()
        db.rawQuery(
            "SELECT seq, wall_ms, mono_ms, data FROM $TABLE_SAMPLES WHERE trip_id = ? ORDER BY seq ASC",
            arrayOf(tripId.toString()),
        ).use { c ->
            while (c.moveToNext()) {
                val seq = c.getInt(0)
                val wall = c.getLong(1)
                val mono = c.getLong(2)
                val blob = c.getBlob(3)
                val decoded = SampleCodec.decode(blob) ?: continue
                list += TripSample(
                    seq = seq,
                    wallMs = wall,
                    monoMs = mono,
                    telemetry = decoded.telemetry,
                    isPreRoll = decoded.isPreRoll,
                )
            }
        }
        return list
    }

    private fun tripExists(db: SQLiteDatabase, tripId: Long): Boolean =
        scalarLong(
            db,
            "SELECT id FROM $TABLE_TRIPS WHERE id = ?",
            arrayOf(tripId.toString()),
        ) != null

    private fun scalarLong(db: SQLiteDatabase, sql: String, args: Array<String>): Long? {
        db.rawQuery(sql, args).use { c ->
            if (c.moveToFirst() && !c.isNull(0)) return c.getLong(0)
        }
        return null
    }

    private fun cursorToTrip(c: Cursor): TripRecord = TripRecord(
        id = c.getLong(c.getColumnIndexOrThrow("id")),
        status = TripStatus.fromCode(c.getInt(c.getColumnIndexOrThrow("status"))),
        startedAtMs = c.getLong(c.getColumnIndexOrThrow("started_at_ms")),
        lastMovingAtMs = c.getLong(c.getColumnIndexOrThrow("last_moving_at_ms")),
        endedAtMs = c.getLongOrNull("ended_at_ms"),
        closedAtMs = c.getLongOrNull("closed_at_ms"),
        startUtcOffsetMin = c.getInt(c.getColumnIndexOrThrow("start_utc_offset_min")),
        startOdoKm = c.getIntOrNull("start_odo_tenths")?.let { it / 10.0 },
        endOdoKm = c.getIntOrNull("end_odo_tenths")?.let { it / 10.0 },
        bikeAddress = c.getStringOrNull("bike_address"),
        clusterMac = c.getStringOrNull("cluster_mac"),
        endReason = c.getIntOrNull("end_reason")?.let { EndReason.fromCode(it) },
        distanceKm = c.getDoubleOrNull("distance_km"),
        durationMs = c.getLongOrNull("duration_ms"),
        movingMs = c.getLongOrNull("moving_ms"),
        stoppedMs = c.getLongOrNull("stopped_ms"),
        gapMs = c.getLongOrNull("gap_ms"),
        maxSpeedKph = c.getIntOrNull("max_speed_kph"),
        avgSpeedKph = c.getDoubleOrNull("avg_speed_kph"),
        sampleCount = c.getIntOrNull("sample_count") ?: 0,
        qualityFlags = c.getIntOrNull("quality_flags") ?: 0,
        summaryVersion = c.getIntOrNull("summary_version") ?: TripAnalyzer.ANALYZER_VERSION,
        createdAtMs = c.getLong(c.getColumnIndexOrThrow("created_at_ms")),
    )

    private fun cursorToParkedSpot(c: Cursor): ParkedSpot = ParkedSpot(
        id = c.getLong(c.getColumnIndexOrThrow("id")),
        savedAtMs = c.getLong(c.getColumnIndexOrThrow("saved_at_ms")),
        lat = c.getDouble(c.getColumnIndexOrThrow("lat")),
        lon = c.getDouble(c.getColumnIndexOrThrow("lon")),
        accuracyM = c.getDouble(c.getColumnIndexOrThrow("accuracy_m")),
        fixWallMs = c.getLong(c.getColumnIndexOrThrow("fix_wall_ms")),
        fixAgeMs = c.getLong(c.getColumnIndexOrThrow("fix_age_ms")),
        provider = c.getStringOrNull("provider"),
        trigger = ParkingTrigger.fromCode(c.getInt(c.getColumnIndexOrThrow("trigger"))),
        quality = ParkingQuality.fromCode(c.getInt(c.getColumnIndexOrThrow("quality"))),
        odometerKm = c.getIntOrNull("odometer_tenths")?.let { it / 10.0 },
        tripId = c.getLongOrNull("trip_id"),
        roadName = c.getStringOrNull("road_name"),
        isLatest = c.getIntOrNull("is_latest") == 1,
    )

    private fun Cursor.getLongOrNull(name: String): Long? {
        val i = getColumnIndexOrThrow(name)
        return if (isNull(i)) null else getLong(i)
    }

    private fun Cursor.getIntOrNull(name: String): Int? {
        val i = getColumnIndexOrThrow(name)
        return if (isNull(i)) null else getInt(i)
    }

    private fun Cursor.getDoubleOrNull(name: String): Double? {
        val i = getColumnIndexOrThrow(name)
        return if (isNull(i)) null else getDouble(i)
    }

    private fun Cursor.getStringOrNull(name: String): String? {
        val i = getColumnIndexOrThrow(name)
        return if (isNull(i)) null else getString(i)
    }

    private fun ContentValues.putOdo(key: String, km: Double?) {
        if (km != null && km.isFinite() && km >= 0.0) {
            put(key, (km * 10.0).roundToInt())
        } else {
            putNull(key)
        }
    }

    companion object {
        private const val TABLE_SAMPLES = "trip_samples"
    }
}
