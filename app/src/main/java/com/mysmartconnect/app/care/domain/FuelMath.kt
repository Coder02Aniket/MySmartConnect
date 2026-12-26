package com.mysmartconnect.app.care.domain

/**
 * Pure-JVM fuel economy math. Mileage is only computed between consecutive full-tank fills;
 * partial fills still contribute to totals (litres and cost) but never produce km/L.
 */
object FuelMath {

    /** Returns null when the input is valid, otherwise a human-readable error message. */
    fun validate(odometerKm: Double, litres: Double, pricePerLitre: Double?): String? {
        if (!odometerKm.isFinite()) return "Odometer must be a finite number"
        if (odometerKm < 0.0) return "Odometer cannot be negative"
        if (!litres.isFinite()) return "Litres must be a finite number"
        if (litres <= 0.0) return "Litres must be greater than 0"
        if (pricePerLitre != null) {
            if (!pricePerLitre.isFinite()) return "Price per litre must be a finite number"
            if (pricePerLitre < 0.0) return "Price per litre cannot be negative"
        }
        return null
    }

    /** Cost for one fill, or null when the price is missing/invalid or litres are invalid. */
    fun totalCost(litres: Double, pricePerLitre: Double?): Double? {
        if (pricePerLitre == null || !pricePerLitre.isFinite() || pricePerLitre < 0.0) return null
        if (!litres.isFinite() || litres <= 0.0) return null
        val cost = litres * pricePerLitre
        return cost.takeIf { it.isFinite() }
    }

    /**
     * Real km/L for [fill] measured from the previous full-tank fill [previousFull].
     * Returns null when [fill] is partial, has no previous full fill, does not advance the
     * odometer, or has a non-positive/non-finite litre amount.
     */
    fun realMileageFor(fill: FuelFill, previousFull: FuelFill?): Double? {
        if (!fill.fullTank || previousFull == null) return null
        if (!fill.litres.isFinite() || fill.litres <= 0.0) return null
        if (!fill.odometerKm.isFinite() || !previousFull.odometerKm.isFinite()) return null
        val distance = fill.odometerKm - previousFull.odometerKm
        if (!distance.isFinite() || distance <= 0.0) return null
        val kmPerLitre = distance / fill.litres
        return kmPerLitre.takeIf { it.isFinite() && it > 0.0 }
    }

    /** Summarizes fills regardless of input order. Never returns NaN or Infinity. */
    fun summarize(fills: List<FuelFill>): FuelSummary {
        val sorted = fills
            .filter { it.odometerKm.isFinite() && it.odometerKm >= 0.0 }
            .sortedWith(compareBy<FuelFill>({ it.atMs }, { it.odometerKm }, { it.id }))

        var totalLitres = 0.0
        var pricedEntries = 0
        var totalCost = 0.0
        var fullTankCount = 0
        var trackedDistanceKm = 0.0
        var matchedLitres = 0.0
        var latestKmPerLitre: Double? = null
        var firstFullOdoKm: Double? = null
        var lastFullOdoKm: Double? = null
        var prevFull: FuelFill? = null

        for (fill in sorted) {
            if (fill.litres.isFinite() && fill.litres > 0.0) {
                val nextLitres = totalLitres + fill.litres
                if (nextLitres.isFinite()) totalLitres = nextLitres
            }

            val cost = totalCost(fill.litres, fill.pricePerLitre)
            if (cost != null) {
                val nextCost = totalCost + cost
                if (nextCost.isFinite()) {
                    totalCost = nextCost
                    pricedEntries++
                }
            }

            if (!fill.fullTank) continue

            fullTankCount++
            if (firstFullOdoKm == null) firstFullOdoKm = fill.odometerKm
            lastFullOdoKm = fill.odometerKm

            val previous = prevFull
            val mileage = realMileageFor(fill, previous)
            if (mileage != null && previous != null) {
                val distance = fill.odometerKm - previous.odometerKm
                val nextDistance = trackedDistanceKm + distance
                val nextMatched = matchedLitres + fill.litres
                if (nextDistance.isFinite() && nextMatched.isFinite()) {
                    trackedDistanceKm = nextDistance
                    matchedLitres = nextMatched
                    latestKmPerLitre = mileage
                }
            }
            // Invalid (decreasing/duplicate) pairs are skipped, but the latest reading still
            // becomes the baseline for the following full-tank fill.
            prevFull = fill
        }

        val averageKmPerLitre = if (trackedDistanceKm > 0.0 && matchedLitres > 0.0) {
            (trackedDistanceKm / matchedLitres).takeIf { it.isFinite() }
        } else {
            null
        }

        val latestLitresPer100Km = latestKmPerLitre?.let { kmPerLitre ->
            if (kmPerLitre > 0.0) {
                (100.0 / kmPerLitre).takeIf { it.isFinite() }
            } else {
                null
            }
        }

        return FuelSummary(
            fillCount = fills.size,
            fullTankCount = fullTankCount,
            latestKmPerLitre = latestKmPerLitre?.takeIf { it.isFinite() },
            averageKmPerLitre = averageKmPerLitre,
            latestLitresPer100Km = latestLitresPer100Km,
            totalLitres = totalLitres.takeIf { it.isFinite() } ?: 0.0,
            totalCost = if (pricedEntries > 0 && totalCost.isFinite()) totalCost else null,
            trackedDistanceKm = trackedDistanceKm.takeIf { it.isFinite() } ?: 0.0,
            firstFullOdoKm = firstFullOdoKm?.takeIf { it.isFinite() },
            lastFullOdoKm = lastFullOdoKm?.takeIf { it.isFinite() },
        )
    }
}
