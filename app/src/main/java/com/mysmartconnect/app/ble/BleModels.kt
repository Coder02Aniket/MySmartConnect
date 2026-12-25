package com.mysmartconnect.app.ble

import com.mysmartconnect.protocol.RoninTelemetry

enum class ConnectionState { Disconnected, Connecting, Connected }

data class ScannedDevice(
    val name: String,
    val address: String,
    val rssi: Int,
)

enum class FrameDirection { TX, RX, SYSTEM }

data class FrameLogEntry(
    val id: Long,
    val timestampMs: Long,
    val direction: FrameDirection,
    val uuid: String?,
    val bytes: ByteArray,
    val note: String,
)

data class GattCharInfo(
    val uuid: String,
    val properties: Int,
    val isWritable: Boolean,
    val isNotifiable: Boolean,
)

data class BleUiState(
    val bluetoothEnabled: Boolean = true,
    val scanning: Boolean = false,
    val devices: List<ScannedDevice> = emptyList(),
    val connectionState: ConnectionState = ConnectionState.Disconnected,
    val connectedName: String? = null,
    val connectedAddress: String? = null,
    val mtu: Int = 23,
    val characteristics: List<GattCharInfo> = emptyList(),
    val notificationsEnabled: Boolean = false,
    val frames: List<FrameLogEntry> = emptyList(),
    val telemetry: RoninTelemetry = RoninTelemetry(),
    /** Incremented atomically with every decoded telemetry frame (never reset on reconnect). */
    val telemetrySeq: Long = 0L,
    val telemetryUpdatedAtElapsedMs: Long = 0L,
    val telemetryUpdatedAtWallMs: Long = 0L,
    val statusMessage: String = "Ready",
)
