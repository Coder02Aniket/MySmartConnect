package com.mysmartconnect.protocol

/**
 * Community-observed TVS SmartXonnect BLE constants (Ntorq / Raider / Apache).
 * These are provisional until verified against a capture from the 2026 TVS Ronin Mid.
 */
object TvsConstants {
    const val SERVICE_UUID = "5456534d-5647-5341-5342-454e544f5251"

    // 16-bit expanded Bluetooth base UUIDs (write = 0x5352, notify = 0x5354)
    const val CHAR_WRITE_UUID = "00005352-0000-1000-8000-00805f9b34fb"
    const val CHAR_NOTIFY_UUID = "00005354-0000-1000-8000-00805f9b34fb"

    const val CCCD_UUID = "00002902-0000-1000-8000-00805f9b34fb"

    const val FRAME_SIZE = 20
    val XOR_KEY: Byte = 0xEB.toByte()
    val FRAME_PREFIX_5A: Byte = 0x5A
    val FRAME_PREFIX_5B: Byte = 0x5B
    val FOOTER_FF: Byte = 0xFF.toByte()
}
