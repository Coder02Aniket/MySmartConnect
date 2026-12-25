package com.mysmartconnect.app

import com.mysmartconnect.app.trips.model.RideSample
import com.mysmartconnect.app.trips.model.TripRecord
import com.mysmartconnect.app.trips.model.TripSample
import com.mysmartconnect.protocol.RoninTelemetry

const val BASE_WALL_MS = 1_700_000_000_000L
const val BASE_MONO_MS = 100_000L

fun telemetry(
    speed: Int? = null,
    rpm: Int? = null,
    gear: Int? = null,
    fuel: Int? = null,
    odo: Double? = null,
    engineTemp: Int? = null,
    intakeTemp: Int? = null,
    battery: Double? = null,
    throttle: Int? = null,
    topSpeed: Int? = null,
    avgMileage: Int? = null,
    tripA: Double? = null,
    tripB: Double? = null,
    dte: Int? = null,
    brightness: Int? = null,
    rideMode: Int? = null,
    firmware: Int? = null,
    model: Int? = null,
    switchByte: Int? = null,
): RoninTelemetry = RoninTelemetry(
    speedKph = speed,
    rpm = rpm,
    gear = gear,
    fuelRaw = fuel,
    odometerKm = odo,
    tripAKm = tripA,
    tripBKm = tripB,
    distanceToEmptyKm = dte,
    topSpeedKph = topSpeed,
    avgMileageKmpl = avgMileage,
    throttlePercent = throttle,
    intakeTempC = intakeTemp,
    engineTempC = engineTemp,
    batteryVoltage = battery,
    brightnessPercent = brightness,
    rideModeCode = rideMode,
    firmwareVersion = firmware,
    modelCode = model,
    switchByte = switchByte,
)

fun rideSample(
    wallMs: Long,
    monoMs: Long,
    telemetry: RoninTelemetry,
    isPreRoll: Boolean = false,
): RideSample = RideSample(wallMs = wallMs, monoMs = monoMs, telemetry = telemetry, isPreRoll = isPreRoll)

fun tripSample(
    seq: Int,
    wallMs: Long,
    monoMs: Long,
    telemetry: RoninTelemetry,
    isPreRoll: Boolean = false,
): TripSample = TripSample(seq = seq, wallMs = wallMs, monoMs = monoMs, telemetry = telemetry, isPreRoll = isPreRoll)

fun testTrip(
    startedAtMs: Long,
    lastMovingAtMs: Long,
    endedAtMs: Long? = lastMovingAtMs,
    startOdoKm: Double? = null,
    endOdoKm: Double? = null,
    qualityFlags: Int = 0,
    id: Long = 1L,
): TripRecord = TripRecord(
    id = id,
    startedAtMs = startedAtMs,
    lastMovingAtMs = lastMovingAtMs,
    endedAtMs = endedAtMs,
    startOdoKm = startOdoKm,
    endOdoKm = endOdoKm,
    qualityFlags = qualityFlags,
    createdAtMs = startedAtMs,
)
