package com.mysmartconnect.app.care

import com.mysmartconnect.app.care.domain.MaintenanceCalculator
import com.mysmartconnect.app.care.domain.MaintenanceCatalog
import com.mysmartconnect.app.care.domain.MaintenanceRecord
import com.mysmartconnect.app.care.domain.MaintenanceUrgency
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MaintenanceCalculatorTest {

    private val dayMs = 86_400_000L
    private val now = 1_700_000_000_000L // fixed clock, no real time
    private val chain = MaintenanceCatalog.find("CHAIN_LUBE")!!

    private fun record(atMs: Long? = null, odo: Double? = null) =
        MaintenanceRecord(code = "CHAIN_LUBE", lastDoneAtMs = atMs, lastDoneOdoKm = odo)

    @Test
    fun catalogDefaultsAreSane() {
        assertEquals(
            listOf("CHAIN_LUBE", "ENGINE_OIL", "PERIODIC_SERVICE"),
            MaintenanceCatalog.defaults.map { it.code },
        )
        assertEquals("Chain lube", chain.title)
        assertEquals(500.0, chain.intervalKm, 0.0)
        assertEquals(30, chain.intervalDays)

        val oil = MaintenanceCatalog.find("ENGINE_OIL")!!
        assertEquals("Engine oil", oil.title)
        assertEquals(5000.0, oil.intervalKm, 0.0)
        assertEquals(180, oil.intervalDays)

        val service = MaintenanceCatalog.find("PERIODIC_SERVICE")!!
        assertEquals("Periodic service", service.title)
        assertEquals(10000.0, service.intervalKm, 0.0)
        assertEquals(365, service.intervalDays)

        for (item in MaintenanceCatalog.defaults) {
            assertTrue(item.description.isNotBlank())
            assertTrue(item.description.contains("default", ignoreCase = true))
            assertTrue(item.description.contains("OEM", ignoreCase = true))
        }
        assertNull(MaintenanceCatalog.find("NOPE"))
    }

    @Test
    fun missingRecordIsNotLogged() {
        val due = MaintenanceCalculator.evaluate(chain, null, 1000.0, now)
        assertEquals(MaintenanceUrgency.NOT_LOGGED, due.urgency)
        assertEquals("No record yet", due.headline)
        assertNull(due.remainingKm)
        assertNull(due.remainingDays)
        assertNull(due.lastDoneAtMs)
        assertNull(due.lastDoneOdoKm)

        val emptyRecord = MaintenanceCalculator.evaluate(chain, record(), 1000.0, now)
        assertEquals(MaintenanceUrgency.NOT_LOGGED, emptyRecord.urgency)
        assertEquals("No record yet", emptyRecord.headline)
    }

    @Test
    fun okWhenBothDimensionsHaveRoom() {
        val due = MaintenanceCalculator.evaluate(
            item = chain,
            record = record(atMs = now - 5 * dayMs, odo = 1000.0),
            currentOdometerKm = 1200.0,
            nowMs = now,
        )
        assertEquals(MaintenanceUrgency.OK, due.urgency)
        assertEquals(300.0, due.remainingKm!!, 1e-9)
        assertEquals(25, due.remainingDays)
        assertEquals("Due in 300 km · 25 days", due.headline)
        assertEquals(1000.0, due.lastDoneOdoKm!!, 0.0)
        assertEquals(now - 5 * dayMs, due.lastDoneAtMs)
    }

    @Test
    fun dueSoonByKmAndByDays() {
        val byKm = MaintenanceCalculator.evaluate(
            chain,
            record(atMs = now - 5 * dayMs, odo = 1000.0),
            currentOdometerKm = 1410.0,
            nowMs = now,
        )
        assertEquals(MaintenanceUrgency.DUE_SOON, byKm.urgency)
        assertEquals(90.0, byKm.remainingKm!!, 1e-9)
        assertEquals("Due in 90 km · 25 days", byKm.headline)

        val byKmThreshold = MaintenanceCalculator.evaluate(
            chain,
            record(atMs = now - 5 * dayMs, odo = 1000.0),
            currentOdometerKm = 1400.0, // 100 km left; threshold = max(50, 500 * 0.2) = 100
            nowMs = now,
        )
        assertEquals(MaintenanceUrgency.DUE_SOON, byKmThreshold.urgency)

        val byDays = MaintenanceCalculator.evaluate(
            chain,
            record(atMs = now - 23 * dayMs, odo = 1000.0), // 7 days left; threshold = max(7, 30 / 5) = 7
            currentOdometerKm = 1200.0,
            nowMs = now,
        )
        assertEquals(MaintenanceUrgency.DUE_SOON, byDays.urgency)
        assertEquals(7, byDays.remainingDays)
        assertEquals("Due in 300 km · 7 days", byDays.headline)

        val okByDays = MaintenanceCalculator.evaluate(
            chain,
            record(atMs = now - 22 * dayMs, odo = 1000.0), // 8 days left
            currentOdometerKm = 1200.0,
            nowMs = now,
        )
        assertEquals(MaintenanceUrgency.OK, okByDays.urgency)
        assertEquals(8, okByDays.remainingDays)
    }

    @Test
    fun overdueByKmDaysOrBoth() {
        val kmOnly = MaintenanceCalculator.evaluate(
            chain,
            record(atMs = now - 5 * dayMs, odo = 1000.0),
            currentOdometerKm = 1540.0,
            nowMs = now,
        )
        assertEquals(MaintenanceUrgency.OVERDUE, kmOnly.urgency)
        assertEquals(-40.0, kmOnly.remainingKm!!, 1e-9)
        assertEquals(25, kmOnly.remainingDays)
        assertEquals("Overdue by 40 km", kmOnly.headline)

        val both = MaintenanceCalculator.evaluate(
            chain,
            record(atMs = now - 35 * dayMs, odo = 1000.0),
            currentOdometerKm = 1540.0,
            nowMs = now,
        )
        assertEquals(MaintenanceUrgency.OVERDUE, both.urgency)
        assertEquals(-40.0, both.remainingKm!!, 1e-9)
        assertEquals(-5, both.remainingDays)
        assertEquals("Overdue by 40 km · 5 days", both.headline)

        val daysOnly = MaintenanceCalculator.evaluate(
            chain,
            record(atMs = now - 40 * dayMs, odo = 1000.0),
            currentOdometerKm = 1200.0,
            nowMs = now,
        )
        assertEquals(MaintenanceUrgency.OVERDUE, daysOnly.urgency)
        assertEquals(-10, daysOnly.remainingDays)
        assertEquals("Overdue by 10 days", daysOnly.headline)
    }

    @Test
    fun missingCurrentOdometerStillEvaluatesDays() {
        val ok = MaintenanceCalculator.evaluate(
            chain,
            record(atMs = now - 10 * dayMs, odo = 1000.0),
            currentOdometerKm = null,
            nowMs = now,
        )
        assertEquals(MaintenanceUrgency.OK, ok.urgency)
        assertNull(ok.remainingKm)
        assertEquals(20, ok.remainingDays)
        assertEquals("Due in 20 days", ok.headline)
        assertEquals(1000.0, ok.lastDoneOdoKm!!, 0.0)

        val overdue = MaintenanceCalculator.evaluate(
            chain,
            record(atMs = now - 31 * dayMs, odo = 1000.0),
            currentOdometerKm = null,
            nowMs = now,
        )
        assertEquals(MaintenanceUrgency.OVERDUE, overdue.urgency)
        assertEquals("Overdue by 1 day", overdue.headline)
    }

    @Test
    fun missingLastDoneAtStillEvaluatesKm() {
        val due = MaintenanceCalculator.evaluate(
            chain,
            record(atMs = null, odo = 1000.0),
            currentOdometerKm = 1300.0,
            nowMs = now,
        )
        assertEquals(MaintenanceUrgency.OK, due.urgency)
        assertEquals(200.0, due.remainingKm!!, 1e-9)
        assertNull(due.remainingDays)
        assertNull(due.lastDoneAtMs)
        assertEquals("Due in 200 km", due.headline)

        val soon = MaintenanceCalculator.evaluate(
            chain,
            record(atMs = null, odo = 1000.0),
            currentOdometerKm = 1460.0,
            nowMs = now,
        )
        assertEquals(MaintenanceUrgency.DUE_SOON, soon.urgency)
        assertEquals(40.0, soon.remainingKm!!, 1e-9)
    }

    @Test
    fun recordWithOnlyOdoAndNoCurrentOdoHasNoUsableDimension() {
        val due = MaintenanceCalculator.evaluate(
            chain,
            record(atMs = null, odo = 1000.0),
            currentOdometerKm = null,
            nowMs = now,
        )
        assertEquals(MaintenanceUrgency.OK, due.urgency)
        assertNull(due.remainingKm)
        assertNull(due.remainingDays)
        assertEquals("Due in —", due.headline)
    }

    @Test
    fun headlineRoundsKmAndHandlesSingularDays() {
        val small = MaintenanceCalculator.evaluate(
            chain,
            record(atMs = now - 29 * dayMs, odo = 1000.0),
            currentOdometerKm = 1491.6, // 8.4 km and 1 day left
            nowMs = now,
        )
        assertEquals(MaintenanceUrgency.DUE_SOON, small.urgency)
        assertEquals("Due in 8.4 km · 1 day", small.headline)

        val whole = MaintenanceCalculator.evaluate(
            chain,
            record(atMs = now - 5 * dayMs, odo = 1000.0),
            currentOdometerKm = 1200.4, // 299.6 km -> 300 km
            nowMs = now,
        )
        assertEquals("Due in 300 km · 25 days", whole.headline)

        val smallOverdue = MaintenanceCalculator.evaluate(
            chain,
            record(atMs = now - 5 * dayMs, odo = 1000.0),
            currentOdometerKm = 1505.24, // 5.24 km overdue -> 5.2 km
            nowMs = now,
        )
        assertEquals(MaintenanceUrgency.OVERDUE, smallOverdue.urgency)
        assertEquals("Overdue by 5.2 km", smallOverdue.headline)
    }

    @Test
    fun hugeTimestampsDoNotOverflow() {
        val due = MaintenanceCalculator.evaluate(
            chain,
            record(atMs = Long.MIN_VALUE, odo = 1000.0),
            currentOdometerKm = 1200.0,
            nowMs = Long.MAX_VALUE,
        )
        assertEquals(MaintenanceUrgency.OVERDUE, due.urgency)
        assertEquals(Int.MIN_VALUE, due.remainingDays)
        assertEquals(300.0, due.remainingKm!!, 1e-9)
        assertTrue(due.headline.startsWith("Overdue by "))
        assertTrue(due.headline.endsWith(" days"))

        val future = MaintenanceCalculator.evaluate(
            chain,
            record(atMs = now + 10 * dayMs, odo = 1000.0),
            currentOdometerKm = 1200.0,
            nowMs = now,
        )
        assertEquals(MaintenanceUrgency.OK, future.urgency)
        assertEquals(40, future.remainingDays)
        assertNotNull(future.headline)
    }

    @Test
    fun evaluateAllUsesCatalogOrderAndMissingRecords() {
        val records = mapOf(
            "CHAIN_LUBE" to MaintenanceRecord(
                code = "CHAIN_LUBE",
                lastDoneAtMs = now - 5 * dayMs,
                lastDoneOdoKm = 1000.0,
            ),
            "ENGINE_OIL" to MaintenanceRecord(
                code = "ENGINE_OIL",
                lastDoneAtMs = now - 10 * dayMs,
                lastDoneOdoKm = 1000.0,
            ),
        )
        val all = MaintenanceCalculator.evaluateAll(
            records = records,
            currentOdometerKm = 1200.0,
            nowMs = now,
        )
        assertEquals(3, all.size)
        assertEquals(
            listOf("CHAIN_LUBE", "ENGINE_OIL", "PERIODIC_SERVICE"),
            all.map { it.item.code },
        )
        assertEquals(MaintenanceUrgency.OK, all[0].urgency)
        assertEquals(4800.0, all[1].remainingKm!!, 1e-9)
        assertEquals(MaintenanceUrgency.NOT_LOGGED, all[2].urgency)
        assertEquals("No record yet", all[2].headline)
    }
}
