package com.mysmartconnect.app.ble

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import androidx.annotation.RequiresApi
import com.mysmartconnect.protocol.FrameCodec
import com.mysmartconnect.protocol.RoninDriverPlaceholder
import com.mysmartconnect.protocol.TvsConstants
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.UUID

@SuppressLint("MissingPermission")
@Suppress("DEPRECATION")
class BleManager(private val context: Context) {

    private val adapter: BluetoothAdapter? =
        (context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter

    private val _state = MutableStateFlow(
        BleUiState(
            bluetoothEnabled = adapter?.isEnabled == true,
            statusMessage = if (adapter == null) "Bluetooth LE not available on this device" else "Ready",
        ),
    )
    val state: StateFlow<BleUiState> = _state.asStateFlow()

    private val scannedDevices = LinkedHashMap<String, ScannedDevice>()
    private val writeQueue = ArrayDeque<PendingWrite>()
    private val descriptorQueue = ArrayDeque<Pair<BluetoothGattDescriptor, ByteArray>>()

    private var gatt: BluetoothGatt? = null
    private var isWriting = false
    private var notificationsEnabled = false
    private var servicesPrepared = false
    private var scanning = false
    private var nextFrameId = 1L

    private data class PendingWrite(
        val characteristic: BluetoothGattCharacteristic,
        val payload: ByteArray,
    )

    private val bluetoothStateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action != BluetoothAdapter.ACTION_STATE_CHANGED) return
            val newState = intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, BluetoothAdapter.ERROR)
            val enabled = newState == BluetoothAdapter.STATE_ON
            _state.update { it.copy(bluetoothEnabled = enabled) }
            if (!enabled) stopScan()
        }
    }

    init {
        val filter = IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.registerReceiver(bluetoothStateReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            context.registerReceiver(bluetoothStateReceiver, filter)
        }
    }

    fun refreshBluetoothState() {
        val enabled = adapter?.isEnabled == true
        _state.update { it.copy(bluetoothEnabled = enabled) }
    }

    private val scanCallback = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            val recordName = result.scanRecord?.deviceName
            val deviceName = recordName ?: runCatching { result.device.name }.getOrNull()
            val name = deviceName?.takeIf { it.isNotBlank() } ?: "Unnamed device"
            val device = ScannedDevice(name = name, address = result.device.address, rssi = result.rssi)
            scannedDevices[device.address] = device
            val sorted = scannedDevices.values.sortedWith(
                compareByDescending<ScannedDevice> { it.name.startsWith("TVS", ignoreCase = true) }
                    .thenByDescending { it.rssi },
            )
            _state.update { it.copy(devices = sorted) }
        }

        override fun onScanFailed(errorCode: Int) {
            scanning = false
            _state.update { it.copy(scanning = false, statusMessage = "Scan failed (code $errorCode)") }
        }
    }

    fun startScan() {
        refreshBluetoothState()
        val bluetoothAdapter = adapter
        if (bluetoothAdapter == null || !bluetoothAdapter.isEnabled) {
            _state.update { it.copy(statusMessage = "Turn on Bluetooth to scan") }
            return
        }
        if (scanning) return

        val scanner = bluetoothAdapter.bluetoothLeScanner
        if (scanner == null) {
            _state.update { it.copy(statusMessage = "BLE scanner unavailable") }
            return
        }

        scannedDevices.clear()
        val settings = ScanSettings.Builder()
            .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
            .setReportDelay(0L)
            .build()

        try {
            // Unfiltered scan: TVS clusters may not advertise the GATT service UUID.
            scanner.startScan(null, settings, scanCallback)
            scanning = true
            _state.update {
                it.copy(
                    scanning = true,
                    devices = emptyList(),
                    statusMessage = "Scanning for nearby BLE devices…",
                )
            }
        } catch (e: SecurityException) {
            _state.update { it.copy(scanning = false, statusMessage = "Bluetooth permission required to scan") }
        }
    }

    fun stopScan() {
        if (!scanning) return
        try {
            adapter?.bluetoothLeScanner?.stopScan(scanCallback)
        } catch (_: SecurityException) {
        }
        scanning = false
        _state.update { it.copy(scanning = false) }
    }

    private val gattCallback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
            when (newState) {
                BluetoothProfile.STATE_CONNECTED -> {
                    val name = runCatching { gatt.device.name }.getOrNull() ?: "TVS Cluster"
                    _state.update {
                        it.copy(
                            connectionState = ConnectionState.Connected,
                            connectedName = name,
                            connectedAddress = gatt.device.address,
                            statusMessage = "Connected — discovering services…",
                        )
                    }
                    logSystem("Connected to ${gatt.device.address} (status=$status)")
                    gatt.discoverServices()
                }

                BluetoothProfile.STATE_DISCONNECTED -> {
                    val wasConnected = _state.value.connectionState != ConnectionState.Disconnected
                    writeQueue.clear()
                    descriptorQueue.clear()
                    isWriting = false
                    notificationsEnabled = false
                    servicesPrepared = false
                    gatt.close()
                    if (this@BleManager.gatt === gatt) {
                        this@BleManager.gatt = null
                    }
                    _state.update {
                        it.copy(
                            connectionState = ConnectionState.Disconnected,
                            connectedName = null,
                            connectedAddress = null,
                            characteristics = emptyList(),
                            notificationsEnabled = false,
                            statusMessage = if (wasConnected) "Disconnected (status=$status)" else "Disconnected",
                        )
                    }
                    logSystem("Disconnected (status=$status)")
                }
            }
        }

        override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
            if (status != BluetoothGatt.GATT_SUCCESS) {
                _state.update { it.copy(statusMessage = "Service discovery failed ($status)") }
                logSystem("Service discovery failed (status=$status)")
                return
            }

            val chars = mutableListOf<GattCharInfo>()
            gatt.services.orEmpty().forEach { service ->
                service.characteristics.orEmpty().forEach { characteristic ->
                    val props = characteristic.properties
                    val isWritable =
                        (props and BluetoothGattCharacteristic.PROPERTY_WRITE) != 0 ||
                            (props and BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE) != 0
                    val isNotifiable =
                        (props and BluetoothGattCharacteristic.PROPERTY_NOTIFY) != 0 ||
                            (props and BluetoothGattCharacteristic.PROPERTY_INDICATE) != 0
                    chars += GattCharInfo(
                        uuid = characteristic.uuid.toString(),
                        properties = props,
                        isWritable = isWritable,
                        isNotifiable = isNotifiable,
                    )
                }
            }

            _state.update {
                it.copy(
                    characteristics = chars,
                    statusMessage = "Services discovered (${chars.size} characteristics) — negotiating MTU…",
                )
            }
            logSystem("Services discovered: ${chars.size} characteristics")
            servicesPrepared = false

            // requestMtu() triggers onMtuChanged(); if it fails to start, continue immediately.
            if (!gatt.requestMtu(65)) {
                prepareCharacteristics(gatt)
            }
        }

        override fun onMtuChanged(gatt: BluetoothGatt, mtu: Int, status: Int) {
            _state.update { it.copy(mtu = mtu) }
            logSystem("MTU changed to $mtu (status=$status)")
            prepareCharacteristics(gatt)
        }

        override fun onDescriptorWrite(
            gatt: BluetoothGatt,
            descriptor: BluetoothGattDescriptor,
            status: Int,
        ) {
            logSystem("CCCD write ${descriptor.characteristic.uuid} status=$status")
            writeNextDescriptor(gatt)
        }

        override fun onCharacteristicWrite(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            status: Int,
        ) {
            isWriting = false
            val payload = characteristic.value ?: ByteArray(0)
            val note = if (status == BluetoothGatt.GATT_SUCCESS) {
                "GATT write OK"
            } else {
                "GATT write failed ($status)"
            }
            appendFrame(FrameDirection.TX, characteristic.uuid.toString(), payload, note)
            processWriteQueue(gatt)
        }

        override fun onCharacteristicChanged(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
        ) {
            handleIncoming(characteristic.uuid.toString(), characteristic.value ?: ByteArray(0))
        }

        @RequiresApi(Build.VERSION_CODES.TIRAMISU)
        override fun onCharacteristicChanged(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            value: ByteArray,
        ) {
            handleIncoming(characteristic.uuid.toString(), value)
        }
    }

    private fun handleIncoming(uuid: String, value: ByteArray) {
        val desc = FrameCodec.describe(value)
        val note = desc.candidateLabel ?: "Raw notification"
        appendFrame(FrameDirection.RX, uuid, value, note)
        val updated = RoninDriverPlaceholder.decodeTelemetry(value, _state.value.telemetry)
        if (updated != null) {
            _state.update { it.copy(telemetry = updated) }
        }
    }

    private fun prepareCharacteristics(gatt: BluetoothGatt) {
        if (servicesPrepared) return
        servicesPrepared = true

        val chars = gatt.services.orEmpty().flatMap { it.characteristics.orEmpty() }
        descriptorQueue.clear()
        notificationsEnabled = false

        for (characteristic in chars) {
            val props = characteristic.properties
            val notify = (props and BluetoothGattCharacteristic.PROPERTY_NOTIFY) != 0
            val indicate = (props and BluetoothGattCharacteristic.PROPERTY_INDICATE) != 0
            if (!notify && !indicate) continue

            val cccd = characteristic.getDescriptor(CCCD_UUID) ?: continue
            val value = if (notify) {
                BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
            } else {
                BluetoothGattDescriptor.ENABLE_INDICATION_VALUE
            }
            descriptorQueue.addLast(cccd to value)
        }

        if (descriptorQueue.isEmpty()) {
            notificationsEnabled = true
            _state.update {
                it.copy(
                    notificationsEnabled = true,
                    statusMessage = "Connected — no notifiable characteristics found; diagnostic writes available",
                )
            }
            logSystem("No notifiable characteristics found")
        } else {
            writeNextDescriptor(gatt)
        }
    }

    private fun writeNextDescriptor(gatt: BluetoothGatt) {
        val next = descriptorQueue.removeFirstOrNull()
        if (next == null) {
            notificationsEnabled = true
            _state.update {
                it.copy(
                    notificationsEnabled = true,
                    statusMessage = "Connected — notifications enabled",
                )
            }
            logSystem("All notifications enabled")
            return
        }
        val (descriptor, value) = next
        descriptor.value = value
        val started = gatt.writeDescriptor(descriptor)
        if (!started) {
            logSystem("Descriptor write failed to start (${descriptor.characteristic.uuid})")
            writeNextDescriptor(gatt)
        }
    }

    fun sendRaw(uuidString: String, bytes: ByteArray) {
        val current = gatt ?: run {
            logSystem("Not connected — cannot send")
            return
        }
        if (!notificationsEnabled) {
            logSystem("Waiting for GATT setup to finish before sending")
            return
        }
        val characteristic = current.services.orEmpty()
            .flatMap { it.characteristics.orEmpty() }
            .firstOrNull { it.uuid.toString().equals(uuidString, ignoreCase = true) }
        if (characteristic == null) {
            logSystem("Characteristic $uuidString not found")
            return
        }
        val canWrite =
            (characteristic.properties and BluetoothGattCharacteristic.PROPERTY_WRITE) != 0 ||
                (characteristic.properties and BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE) != 0
        if (!canWrite) {
            logSystem("Characteristic $uuidString is not writable")
            return
        }
        writeQueue.addLast(PendingWrite(characteristic, bytes.copyOf()))
        processWriteQueue(current)
    }

    private fun processWriteQueue(gatt: BluetoothGatt) {
        if (isWriting) return
        val next = writeQueue.removeFirstOrNull() ?: return
        val props = next.characteristic.properties
        next.characteristic.writeType =
            if ((props and BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE) != 0) {
                BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
            } else {
                BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
            }
        next.characteristic.value = next.payload
        isWriting = true
        val started = gatt.writeCharacteristic(next.characteristic)
        if (!started) {
            isWriting = false
            logSystem("Write could not be started for ${next.characteristic.uuid}")
            processWriteQueue(gatt)
        }
    }

    fun connect(address: String) {
        val bluetoothAdapter = adapter
        if (bluetoothAdapter == null || !bluetoothAdapter.isEnabled) {
            _state.update { it.copy(statusMessage = "Turn on Bluetooth to connect") }
            return
        }
        stopScan()
        try {
            gatt?.disconnect()
            gatt?.close()
        } catch (_: Exception) {
        }
        gatt = null
        writeQueue.clear()
        descriptorQueue.clear()
        isWriting = false
        notificationsEnabled = false
        servicesPrepared = false

        _state.update {
            it.copy(
                connectionState = ConnectionState.Connecting,
                connectedName = null,
                connectedAddress = address,
                characteristics = emptyList(),
                notificationsEnabled = false,
                statusMessage = "Connecting to $address…",
            )
        }

        try {
            val device = bluetoothAdapter.getRemoteDevice(address)
            gatt = device.connectGatt(context, false, gattCallback, BluetoothDevice.TRANSPORT_LE)
            if (gatt == null) {
                _state.update {
                    it.copy(
                        connectionState = ConnectionState.Disconnected,
                        statusMessage = "Could not start GATT connection",
                    )
                }
            }
        } catch (e: SecurityException) {
            _state.update {
                it.copy(
                    connectionState = ConnectionState.Disconnected,
                    statusMessage = "Bluetooth permission required",
                )
            }
        } catch (e: IllegalArgumentException) {
            _state.update {
                it.copy(
                    connectionState = ConnectionState.Disconnected,
                    statusMessage = "Invalid Bluetooth address",
                )
            }
        }
    }

    fun disconnect() {
        val current = gatt ?: return
        try {
            current.disconnect()
            current.close()
        } catch (_: Exception) {
        }
        gatt = null
        writeQueue.clear()
        descriptorQueue.clear()
        isWriting = false
        notificationsEnabled = false
        servicesPrepared = false
        _state.update {
            it.copy(
                connectionState = ConnectionState.Disconnected,
                connectedName = null,
                connectedAddress = null,
                characteristics = emptyList(),
                notificationsEnabled = false,
                statusMessage = "Disconnected",
            )
        }
        logSystem("Disconnected by user")
    }

    fun clearFrames() {
        _state.update { it.copy(frames = emptyList()) }
    }

    fun close() {
        stopScan()
        try {
            gatt?.disconnect()
            gatt?.close()
        } catch (_: Exception) {
        }
        gatt = null
        try {
            context.unregisterReceiver(bluetoothStateReceiver)
        } catch (_: IllegalArgumentException) {
        }
    }

    private fun appendFrame(direction: FrameDirection, uuid: String?, bytes: ByteArray, note: String) {
        val entry = FrameLogEntry(
            id = nextFrameId++,
            timestampMs = System.currentTimeMillis(),
            direction = direction,
            uuid = uuid,
            bytes = bytes.copyOf(),
            note = note,
        )
        _state.update { state ->
            state.copy(frames = (listOf(entry) + state.frames).take(MAX_FRAMES))
        }
    }

    private fun logSystem(message: String) {
        appendFrame(FrameDirection.SYSTEM, null, ByteArray(0), message)
    }

    companion object {
        private const val MAX_FRAMES = 300
        private val CCCD_UUID: UUID = UUID.fromString(TvsConstants.CCCD_UUID)
    }
}
