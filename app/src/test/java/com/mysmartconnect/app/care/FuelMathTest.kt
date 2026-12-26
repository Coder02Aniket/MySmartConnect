package com.mysmartconnect.app.care

import com.mysmartconnect.app.care.domain.FuelFill
import com.mysmartconnect.app.care.domain.FuelMath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FuelMathTest {

    private fun fill(
        odo: Double,
        litres: Double,
        full: Boolean = true,
        price: Double? = null,
        atMs: Long = 1_000L,
        id: Long = 0L,
    ) = FuelFill(
        id = id,
        atMs = atMs,
        odometerKm = odo,
        litres = litres,
        pricePerLitre = price,
        fullTank = full,
    )

    @Test
    fun validatesInputs() {
        assertNull(FuelMath.validate(0.0, 10.0, null))
        assertNull(FuelMath.validate(1234.5, 12.0, 105.5))
        assertNull(FuelMath.validate(1234.5, 12.0, 0.0))

        assertNotNull(FuelMath.validate(Double.NaN, 10.0, null))
        assertNotNull(FuelMath.validate(Double.POSITIVE_INFINITY, 10.0, null))
        assertNotNull(FuelMath.validate(-1.0, 10.0, null))
        assertNotNull(FuelMath.validate(100.0, 0.0, null))
        assertNotNull(FuelMath.validate(100.0, -3.0, null))
        assertNotNull(FuelMath.validate(100.0, Double.NaN, null))
        assertNotNull(FuelMath.validate(100.0, Double.POSITIVE_INFINITY, null))
        assertNotNull(FuelMath.validate(100.0, 10.0, -0.1))
        assertNotNull(FuelMath.validate(100.0, 10.0, Double.NaN))
        assertNotNull(FuelMath.validate(100.0, 10.0, Double.POSITIVE_INFINITY))
    }

    @Test
    fun computesTotalCostSafely() {
        assertEquals(1050.0, FuelMath.totalCost(10.0, 105.0)!!, 1e-9)
        assertEquals(0.0, FuelMath.totalCost(10.0, 0.0)!!, 0.0)
        assertNull(FuelMath.totalCost(10.0, null))
        assertNull(FuelMath.totalCost(10.0, -5.0))
        assertNull(FuelMath.totalCost(10.0, Double.NaN))
        assertNull(FuelMath.totalCost(Double.NaN, 100.0))
    }

    @Test
    fun emptyListIsSafe() {
        val summary = FuelMath.summarize(emptyList())
        assertEquals(0, summary.fillCount)
        assertEquals(0, summary.fullTankCount)
        assertNull(summary.latestKmPerLitre)
        assertNull(summary.averageKmPerLitre)
        assertNull(summary.latestLitresPer100Km)
        assertEquals(0.0, summary.totalLitres, 0.0)
        assertNull(summary.totalCost)
        assertEquals(0.0, summary.trackedDistanceKm, 0.0)
        assertNull(summary.firstFullOdoKm)
        assertNull(summary.lastFullOdoKm)
    }

    @Test
    fun partialFillIsExcludedFromMileageButCountsInTotals() {
        val fills = listOf(
            fill(1000.0, 10.0),
            fill(1020.0, 4.0, full = false, price = 100.0),
            fill(1100.0, 8.0, price = 100.0),
        )
        val summary = FuelMath.summarize(fills)
        assertEquals(3, summary.fillCount)
        assertEquals(2, summary.fullTankCount)
        assertEquals(22.0, summary.totalLitres, 1e-9)
        assertEquals(1200.0, summary.totalCost!!, 1e-9)
        assertEquals(100.0, summary.trackedDistanceKm, 1e-9)
        assertEquals(12.5, summary.latestKmPerLitre!!, 1e-9)
        assertEquals(12.5, summary.averageKmPerLitre!!, 1e-9)
        assertEquals(8.0, summary.latestLitresPer100Km!!, 1e-9)
        assertEquals(1000.0, summary.firstFullOdoKm!!, 0.0)
        assertEquals(1100.0, summary.lastFullOdoKm!!, 0.0)
    }

    @Test
    fun computesLatestAndAverageMileageForFullTankSequence() {
        val fills = listOf(
            fill(1000.0, 10.0, atMs = 100L),
            fill(1300.0, 10.0, atMs = 200L),
            fill(1550.0, 10.0, atMs = 300L),
        )
        val summary = FuelMath.summarize(fills)
        assertEquals(3, summary.fullTankCount)
        assertEquals(550.0, summary.trackedDistanceKm, 1e-9)
        assertEquals(25.0, summary.latestKmPerLitre!!, 1e-9)
        assertEquals(27.5, summary.averageKmPerLitre!!, 1e-9)
        assertEquals(4.0, summary.latestLitresPer100Km!!, 1e-9)
        assertEquals(30.0, summary.totalLitres, 1e-9)
        assertEquals(1000.0, summary.firstFullOdoKm!!, 0.0)
        assertEquals(1550.0, summary.lastFullOdoKm!!, 0.0)
    }

    @Test
    fun sortsUnsortedInputByOdometer() {
        val fills = listOf(
            fill(1300.0, 10.0, atMs = 200L),
            fill(1000.0, 10.0, atMs = 100L),
            fill(1550.0, 10.0, atMs = 300L),
        )
        val summary = FuelMath.summarize(fills)
        assertEquals(25.0, summary.latestKmPerLitre!!, 1e-9)
        assertEquals(550.0, summary.trackedDistanceKm, 1e-9)
        assertEquals(1000.0, summary.firstFullOdoKm!!, 0.0)
        assertEquals(1550.0, summary.lastFullOdoKm!!, 0.0)
    }

    @Test
    fun ignoresDecreasingOrDuplicateOdometerPairs() {
        val decreasing = listOf(
            fill(1000.0, 10.0, atMs = 1L),
            fill(1300.0, 10.0, atMs = 2L),
            fill(1200.0, 10.0, atMs = 3L),
        )
        val summary = FuelMath.summarize(decreasing)
        assertEquals(30.0, summary.latestKmPerLitre!!, 1e-9)
        assertEquals(300.0, summary.trackedDistanceKm, 1e-9)
        assertEquals(30.0, summary.averageKmPerLitre!!, 1e-9)
        assertTrue(summary.latestLitresPer100Km!! > 0.0)

        val duplicate = listOf(
            fill(1000.0, 10.0, atMs = 1L),
            fill(1300.0, 10.0, atMs = 2L),
            fill(1300.0, 10.0, atMs = 3L),
        )
        val duplicateSummary = FuelMath.summarize(duplicate)
        assertEquals(30.0, duplicateSummary.latestKmPerLitre!!, 1e-9)
        assertEquals(300.0, duplicateSummary.trackedDistanceKm, 1e-9)
    }

    @Test
    fun realMileageRequiresFullTankAndValidIncrease() {
        val previous = fill(1000.0, 10.0)
        assertEquals(25.0, FuelMath.realMileageFor(fill(1250.0, 10.0), previous)!!, 1e-9)
        assertNull(FuelMath.realMileageFor(fill(1250.0, 10.0, full = false), previous))
        assertNull(FuelMath.realMileageFor(fill(1250.0, 10.0), null))
        assertNull(FuelMath.realMileageFor(fill(1000.0, 10.0), previous))
        assertNull(FuelMath.realMileageFor(fill(900.0, 10.0), previous))
        assertNull(FuelMath.realMileageFor(fill(1250.0, 0.0), previous))
        assertNull(FuelMath.realMileageFor(fill(Double.NaN, 10.0), previous))
        assertNull(FuelMath.realMileageFor(fill(1250.0, Double.POSITIVE_INFINITY), previous))
    }

    @Test
    fun singleFullTankHasNoMileageYet() {
        val summary = FuelMath.summarize(listOf(fill(500.0, 12.0)))
        assertEquals(1, summary.fillCount)
        assertEquals(1, summary.fullTankCount)
        assertNull(summary.latestKmPerLitre)
        assertNull(summary.averageKmPerLitre)
        assertNull(summary.latestLitresPer100Km)
        assertEquals(0.0, summary.trackedDistanceKm, 0.0)
        assertEquals(500.0, summary.firstFullOdoKm!!, 0.0)
        assertEquals(500.0, summary.lastFullOdoKm!!, 0.0)
    }

    @Test
    fun sumsTotalsAndOnlyPricedEntriesForCost() {
        val fills = listOf(
            fill(1000.0, 10.0, price = 100.0),
            fill(1100.0, 5.0, full = false),
        )
        val summary = FuelMath.summarize(fills)
        assertEquals(15.0, summary.totalLitres, 1e-9)
        assertEquals(1000.0, summary.totalCost!!, 1e-9)

        val noPrices = FuelMath.summarize(listOf(fill(1000.0, 10.0), fill(1300.0, 10.0)))
        assertNull(noPrices.totalCost)
    }

    @Test
    fun neverReturnsNaNOrInfinity() {
        val fills = listOf(
            fill(Double.NaN, 10.0),
            fill(1000.0, 10.0, price = 100.0),
            fill(1300.0, Double.POSITIVE_INFINITY, price = Double.NaN),
            fill(1600.0, 10.0, price = Double.POSITIVE_INFINITY),
            fill(1900.0, 10.0),
        )
        val summary = FuelMath.summarize(fills)
        assertFinite(summary.totalLitres)
        assertFinite(summary.trackedDistanceKm)
        summary.totalCost?.let { assertFinite(it) }
        summary.latestKmPerLitre?.let { assertFinite(it) }
        summary.averageKmPerLitre?.let { assertFinite(it) }
        summary.latestLitresPer100Km?.let { assertFinite(it) }
        summary.firstFullOdoKm?.let { assertFinite(it) }
        summary.lastFullOdoKm?.let { assertFinite(it) }
        assertEquals(30.0, summary.latestKmPerLitre!!, 1e-9)
    }

    private fun assertFinite(value: Double) {
        assertTrue("Expected finite but was $value", value.isFinite())
    }
}
