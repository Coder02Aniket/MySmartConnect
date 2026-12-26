package com.mysmartconnect.app.care.domain

/** A single fuel fill-up logged by the rider. Pure JVM model, no Android dependencies. */
data class FuelFill(
    val id: Long = 0L,
    val atMs: Long,
    val odometerKm: Double,
    val litres: Double,
    val pricePerLitre: Double? = null,
    val fullTank: Boolean = true,
    val note: String? = null,
)

/** Derived fuel economy figures computed from the fill history. */
data class FuelSummary(
    val fillCount: Int,
    val fullTankCount: Int,
    val latestKmPerLitre: Double?,
    val averageKmPerLitre: Double?,
    val latestLitresPer100Km: Double?,
    val totalLitres: Double,
    val totalCost: Double?,
    val trackedDistanceKm: Double,
    val firstFullOdoKm: Double?,
    val lastFullOdoKm: Double?,
)

enum class MaintenanceUrgency { OK, DUE_SOON, OVERDUE, NOT_LOGGED }

/** A maintenance task with default guidance intervals (not OEM-certified). */
data class MaintenanceItemDef(
    val code: String,
    val title: String,
    val description: String,
    val intervalKm: Double,
    val intervalDays: Int,
)

/** Last known completion of a maintenance task. */
data class MaintenanceRecord(
    val code: String,
    val lastDoneAtMs: Long? = null,
    val lastDoneOdoKm: Double? = null,
    val note: String? = null,
)

/** Evaluated maintenance status for one item at a given odometer and time. */
data class MaintenanceDue(
    val item: MaintenanceItemDef,
    val lastDoneAtMs: Long?,
    val lastDoneOdoKm: Double?,
    val remainingKm: Double?,
    val remainingDays: Int?,
    val urgency: MaintenanceUrgency,
    val headline: String,
)

/** A completed maintenance event shown in the service log. */
data class MaintenanceLogEntry(
    val id: Long = 0L,
    val code: String,
    val title: String,
    val performedAtMs: Long,
    val odometerKm: Double,
    val note: String? = null,
)
