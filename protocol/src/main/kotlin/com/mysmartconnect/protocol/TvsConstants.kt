package com.mysmartconnect.protocol

/**
 * Hardware-verified BLE constants for the 2026 TVS Ronin Mid (U368 SmartXonnect cluster).
 * Verified from an Android Bluetooth HCI snoop capture (see docs/RONIN_2026_PROTOCOL.md).
 */
object TvsConstants {
    const val SERVICE_UUID = "5456534d-5647-5341-5342-454e544f5251"

    // 16-bit expanded Bluetooth base UUIDs (write = 0x5352 with response, notify = 0x5354)
    const val CHAR_WRITE_UUID = "00005352-0000-1000-8000-00805f9b34fb"
    const val CHAR_NOTIFY_UUID = "00005354-0000-1000-8000-00805f9b34fb"

    const val CCCD_UUID = "00002902-0000-1000-8000-00805f9b34fb"

    const val FRAME_SIZE = 20
    val XOR_KEY: Byte = 0xEB.toByte()
    val FRAME_PREFIX_5A: Byte = 0x5A
    val FRAME_PREFIX_5B: Byte = 0x5B
    val FOOTER_FF: Byte = 0xFF.toByte()

    // Verified inbound Data IDs (prefix 0x5A, checksum at byte 18, XOR 0xEB)
    const val DID_RX_SPEEDO_1 = 0x10
    const val DID_RX_SPEEDO_2 = 0x11
    const val DID_RX_EXTRA = 0x12
    const val DID_RX_ENGINE_BATT = 0x18
    const val DID_RX_TRIPS_RANGE = 0x19
    // Plain un-XORed cluster MAC announcement (prefix 0x5B)
    const val DID_RX_CLUSTER_MAC = 0x42

    // Verified outbound Data IDs (XOR 0xEB on bytes 2..18)
    const val DID_TX_CALLER = 0x43       // 5B 43, no checksum
    const val DID_TX_STATUS = 0x4A       // 5B 4A, no checksum, 2 s heartbeat
    const val DID_TX_CUSTOM_TEXT = 0x4C  // 5B 4C, no checksum
    const val DID_TX_NAV_CONTROL = 0x4E  // 5A 4E, WITH checksum
    const val DID_TX_NAV_TEXT = 0x4F     // 5B 4F, WITH checksum (16 chars max)
    const val DID_TX_RIDER_NAME = 0x52   // 5B 52, no checksum (17 chars max)
    const val DID_TX_LOCATION = 0x5C     // 5B 5C, no checksum
    const val DID_TX_VEHICLE_CTRL = 0xF1 // 5A F1, no checksum (brightness)
}
