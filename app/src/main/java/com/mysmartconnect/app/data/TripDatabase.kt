package com.mysmartconnect.app.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

/**
 * App-private SQLite storage for trips, raw samples and parked spots.
 * Uses only android.database.sqlite (no Room/KSP) and additive, non-destructive migrations.
 */
class TripDatabase(context: Context) : SQLiteOpenHelper(
    context.applicationContext,
    DB_NAME,
    null,
    DATABASE_VERSION,
) {

    init {
        setWriteAheadLoggingEnabled(true)
    }

    override fun onConfigure(db: SQLiteDatabase) {
        super.onConfigure(db)
        db.setForeignKeyConstraintsEnabled(true)
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(SQL_CREATE_TRIPS)
        db.execSQL(SQL_CREATE_TRIPS_STARTED_INDEX)
        db.execSQL(SQL_CREATE_TRIPS_MERGE_INDEX)
        db.execSQL(SQL_CREATE_SAMPLES)
        db.execSQL(SQL_CREATE_PARKED)
        db.execSQL(SQL_CREATE_PARKED_SAVED_INDEX)
        db.execSQL(SQL_CREATE_PARKED_LATEST_INDEX)
        createV2Tables(db)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // Additive sequential migrations only; never drop user data.
        if (oldVersion < 2) {
            createV2Tables(db)
        }
    }

    private fun createV2Tables(db: SQLiteDatabase) {
        db.execSQL(SQL_CREATE_TRACK_POINTS)
        db.execSQL(SQL_CREATE_TRACK_POINTS_INDEX)
        db.execSQL(SQL_CREATE_FUEL_FILLS)
        db.execSQL(SQL_CREATE_FUEL_FILLS_INDEX)
        db.execSQL(SQL_CREATE_MAINTENANCE_LOGS)
        db.execSQL(SQL_CREATE_MAINTENANCE_LOGS_INDEX)
        db.execSQL(SQL_CREATE_MAINTENANCE_STATE)
    }

    fun clearAllTables(db: SQLiteDatabase) {
        db.delete(TABLE_TRACK_POINTS, null, null)
        db.delete(TABLE_TRIP_SAMPLES, null, null)
        db.delete(TABLE_TRIPS, null, null)
        db.delete(TABLE_PARKED_SPOTS, null, null)
        db.delete(TABLE_FUEL_FILLS, null, null)
        db.delete(TABLE_MAINTENANCE_LOGS, null, null)
        db.delete(TABLE_MAINTENANCE_STATE, null, null)
    }

    companion object {
        const val DB_NAME = "smartconnect_trips.db"
        const val DATABASE_VERSION = 2

        const val TABLE_TRIPS = "trips"
        const val TABLE_TRIP_SAMPLES = "trip_samples"
        const val TABLE_PARKED_SPOTS = "parked_spots"
        const val TABLE_TRACK_POINTS = "trip_track_points"
        const val TABLE_FUEL_FILLS = "fuel_fills"
        const val TABLE_MAINTENANCE_LOGS = "maintenance_logs"
        const val TABLE_MAINTENANCE_STATE = "maintenance_state"

        private const val SQL_CREATE_TRIPS = """
            CREATE TABLE trips (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                status INTEGER NOT NULL,
                started_at_ms INTEGER NOT NULL,
                last_moving_at_ms INTEGER NOT NULL,
                ended_at_ms INTEGER,
                closed_at_ms INTEGER,
                start_utc_offset_min INTEGER NOT NULL,
                start_odo_tenths INTEGER,
                end_odo_tenths INTEGER,
                bike_address TEXT,
                cluster_mac TEXT,
                end_reason INTEGER,
                distance_km REAL,
                duration_ms INTEGER,
                moving_ms INTEGER,
                stopped_ms INTEGER,
                gap_ms INTEGER,
                max_speed_kph INTEGER,
                avg_speed_kph REAL,
                sample_count INTEGER,
                quality_flags INTEGER NOT NULL DEFAULT 0,
                summary_version INTEGER NOT NULL DEFAULT 1,
                created_at_ms INTEGER NOT NULL
            )
        """

        private const val SQL_CREATE_TRIPS_STARTED_INDEX =
            "CREATE INDEX idx_trips_started ON trips(started_at_ms DESC)"

        private const val SQL_CREATE_TRIPS_MERGE_INDEX =
            "CREATE INDEX idx_trips_merge ON trips(status, end_reason, closed_at_ms DESC)"

        private const val SQL_CREATE_SAMPLES = """
            CREATE TABLE trip_samples (
                trip_id INTEGER NOT NULL REFERENCES trips(id) ON DELETE CASCADE,
                seq INTEGER NOT NULL,
                wall_ms INTEGER NOT NULL,
                mono_ms INTEGER NOT NULL,
                data BLOB NOT NULL,
                PRIMARY KEY (trip_id, seq)
            )
        """

        private const val SQL_CREATE_PARKED = """
            CREATE TABLE parked_spots (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                saved_at_ms INTEGER NOT NULL,
                lat REAL NOT NULL,
                lon REAL NOT NULL,
                accuracy_m REAL NOT NULL,
                fix_wall_ms INTEGER NOT NULL,
                fix_age_ms INTEGER NOT NULL,
                provider TEXT,
                trigger INTEGER NOT NULL,
                quality INTEGER NOT NULL,
                odometer_tenths INTEGER,
                trip_id INTEGER REFERENCES trips(id) ON DELETE SET NULL,
                road_name TEXT,
                is_latest INTEGER NOT NULL DEFAULT 0
            )
        """

        private const val SQL_CREATE_PARKED_SAVED_INDEX =
            "CREATE INDEX idx_parked_saved ON parked_spots(saved_at_ms DESC)"

        private const val SQL_CREATE_PARKED_LATEST_INDEX =
            "CREATE INDEX idx_parked_latest ON parked_spots(is_latest)"

        private const val SQL_CREATE_TRACK_POINTS = """
            CREATE TABLE trip_track_points (
                trip_id INTEGER NOT NULL REFERENCES trips(id) ON DELETE CASCADE,
                seq INTEGER NOT NULL,
                wall_ms INTEGER NOT NULL,
                lat REAL NOT NULL,
                lon REAL NOT NULL,
                accuracy_m REAL NOT NULL,
                altitude_m REAL,
                speed_kph REAL,
                PRIMARY KEY (trip_id, seq)
            )
        """

        private const val SQL_CREATE_TRACK_POINTS_INDEX =
            "CREATE INDEX idx_track_trip_time ON trip_track_points(trip_id, wall_ms)"

        private const val SQL_CREATE_FUEL_FILLS = """
            CREATE TABLE fuel_fills (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                filled_at_ms INTEGER NOT NULL,
                odometer_km REAL NOT NULL,
                litres REAL NOT NULL,
                price_per_litre REAL,
                full_tank INTEGER NOT NULL DEFAULT 1,
                note TEXT,
                created_at_ms INTEGER NOT NULL
            )
        """

        private const val SQL_CREATE_FUEL_FILLS_INDEX =
            "CREATE INDEX idx_fuel_filled ON fuel_fills(filled_at_ms DESC, odometer_km DESC)"

        private const val SQL_CREATE_MAINTENANCE_LOGS = """
            CREATE TABLE maintenance_logs (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                code TEXT NOT NULL,
                title TEXT NOT NULL,
                performed_at_ms INTEGER NOT NULL,
                odometer_km REAL NOT NULL,
                note TEXT,
                created_at_ms INTEGER NOT NULL
            )
        """

        private const val SQL_CREATE_MAINTENANCE_LOGS_INDEX =
            "CREATE INDEX idx_maintenance_performed ON maintenance_logs(performed_at_ms DESC)"

        private const val SQL_CREATE_MAINTENANCE_STATE = """
            CREATE TABLE maintenance_state (
                code TEXT PRIMARY KEY NOT NULL,
                last_done_at_ms INTEGER,
                last_done_odo_km REAL,
                note TEXT
            )
        """

        fun contentValuesOf(values: Map<String, Any?>): ContentValues {
            val cv = ContentValues()
            for ((key, value) in values) {
                when (value) {
                    null -> cv.putNull(key)
                    is String -> cv.put(key, value)
                    is Long -> cv.put(key, value)
                    is Int -> cv.put(key, value)
                    is Double -> cv.put(key, value)
                    is Float -> cv.put(key, value)
                    is Boolean -> cv.put(key, if (value) 1 else 0)
                    is ByteArray -> cv.put(key, value)
                    else -> cv.put(key, value.toString())
                }
            }
            return cv
        }
    }
}
