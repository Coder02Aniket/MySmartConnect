package com.mysmartconnect.app.care.domain

import java.util.Locale
import kotlin.math.abs
import kotlin.math.max

/** Default guidance maintenance items. Intervals are sensible starting points, not OEM-certified. */
object MaintenanceCatalog {

    val defaults: List<MaintenanceItemDef> = listOf(
        MaintenanceItemDef(
            code = "CHAIN_LUBE",
            title = "Chain lube",
            description = "Default guidance interval for chain lubrication. Not OEM-certified; adjust for riding conditions and check your owner's manual.",
            intervalKm = 500.0,
            intervalDays = 30,
        ),
        MaintenanceItemDef(
            code = "ENGINE_OIL",
            title = "Engine oil",
            description = "Default guidance interval for engine oil changes. Not OEM-certified; follow your manufacturer's schedule.",
            intervalKm = 5000.0,
            intervalDays = 180,
        ),
        MaintenanceItemDef(
            code = "PERIODIC_SERVICE",
            title = "Periodic service",
            description = "Default guidance interval for periodic workshop service. Not OEM-certified; confirm requirements in your owner's manual.",
            intervalKm = 10000.0,
            intervalDays = 365,
        ),
    )

    fun find(code: String): MaintenanceItemDef? = defaults.firstOrNull { it.code == code }
}

/** Pure-JVM maintenance due calculator. No clock reads; callers pass nowMs explicitly. */
object MaintenanceCalculator {

    private const val DAY_MS = 86_400_000L

    fun evaluate(
        item: MaintenanceItemDef,
        record: MaintenanceRecord?,
        currentOdometerKm: Double?,
        nowMs: Long,
    ): MaintenanceDue {
        val lastDoneAtMs = record?.lastDoneAtMs
        val lastDoneOdoKm = record?.lastDoneOdoKm?.takeIf { it.isFinite() }
        val currentOdo = currentOdometerKm?.takeIf { it.isFinite() }

        if (lastDoneAtMs == null && lastDoneOdoKm == null) {
            return MaintenanceDue(
                item = item,
                lastDoneAtMs = null,
                lastDoneOdoKm = null,
                remainingKm = null,
                remainingDays = null,
                urgency = MaintenanceUrgency.NOT_LOGGED,
                headline = "No record yet",
            )
        }

        val remainingKm: Double? = if (lastDoneOdoKm != null && currentOdo != null && item.intervalKm.isFinite()) {
            val remaining = item.intervalKm - (currentOdo - lastDoneOdoKm)
            remaining.takeIf { it.isFinite() }
        } else {
            null
        }

        val remainingDays: Int? = if (lastDoneAtMs != null) {
            val elapsedDays = floorDayDiff(nowMs, lastDoneAtMs)
            val remaining = item.intervalDays.toLong() - elapsedDays
            remaining.coerceIn(Int.MIN_VALUE.toLong(), Int.MAX_VALUE.toLong()).toInt()
        } else {
            null
        }

        val dueSoonKm = max(50.0, item.intervalKm * 0.2)
        val dueSoonDays = max(7, item.intervalDays / 5)

        val urgency = when {
            (remainingKm != null && remainingKm <= 0.0) ||
                (remainingDays != null && remainingDays <= 0) -> MaintenanceUrgency.OVERDUE
            (remainingKm != null && remainingKm <= dueSoonKm) ||
                (remainingDays != null && remainingDays <= dueSoonDays) -> MaintenanceUrgency.DUE_SOON
            else -> MaintenanceUrgency.OK
        }

        return MaintenanceDue(
            item = item,
            lastDoneAtMs = lastDoneAtMs,
            lastDoneOdoKm = lastDoneOdoKm,
            remainingKm = remainingKm,
            remainingDays = remainingDays,
            urgency = urgency,
            headline = headlineFor(remainingKm, remainingDays, urgency),
        )
    }

    fun evaluateAll(
        items: List<MaintenanceItemDef> = MaintenanceCatalog.defaults,
        records: Map<String, MaintenanceRecord>,
        currentOdometerKm: Double?,
        nowMs: Long,
    ): List<MaintenanceDue> = items.map { item ->
        evaluate(item, records[item.code], currentOdometerKm, nowMs)
    }

    /**
     * Whole days between [earlierMs] and [laterMs] (floor division), computed without
     * subtracting the two timestamps directly so extreme Long values cannot overflow.
     */
    private fun floorDayDiff(laterMs: Long, earlierMs: Long): Long {
        val qLater = Math.floorDiv(laterMs, DAY_MS)
        val qEarlier = Math.floorDiv(earlierMs, DAY_MS)
        val rLater = Math.floorMod(laterMs, DAY_MS)
        val rEarlier = Math.floorMod(earlierMs, DAY_MS)
        return (qLater - qEarlier) - if (rLater < rEarlier) 1L else 0L
    }

    private fun headlineFor(
        remainingKm: Double?,
        remainingDays: Int?,
        urgency: MaintenanceUrgency,
    ): String = when (urgency) {
        MaintenanceUrgency.NOT_LOGGED -> "No record yet"
        MaintenanceUrgency.OVERDUE -> {
            val kmOverdue = remainingKm?.takeIf { it <= 0.0 }
            val daysOverdue = remainingDays?.takeIf { it <= 0 }?.toLong()?.let { -it }
            when {
                kmOverdue != null && daysOverdue != null ->
                    "Overdue by ${formatKm(-kmOverdue)} km · ${formatDays(daysOverdue)}"
                kmOverdue != null -> "Overdue by ${formatKm(-kmOverdue)} km"
                daysOverdue != null -> "Overdue by ${formatDays(daysOverdue)}"
                else -> "Overdue"
            }
        }
        else -> {
            val parts = buildList {
                if (remainingKm != null) add("${formatKm(remainingKm)} km")
                if (remainingDays != null) add(formatDays(remainingDays.toLong()))
            }
            if (parts.isEmpty()) "Due in —" else "Due in ${parts.joinToString(" · ")}"
        }
    }

    private fun formatKm(km: Double): String {
        if (!km.isFinite() || km == 0.0) return "0"
        return if (abs(km) < 10.0) {
            val formatted = String.format(Locale.US, "%.1f", km)
            val stripped = if (formatted.endsWith(".0")) formatted.dropLast(2) else formatted
            if (stripped == "-0") "0" else stripped
        } else {
            String.format(Locale.US, "%.0f", km)
        }
    }

    private fun formatDays(days: Long): String = "$days ${if (days == 1L) "day" else "days"}"
}
