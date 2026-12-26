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
import android.bluetooth.BluetoothStatusCodes
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.annotation.RequiresApi
import com.mysmartconnect.app.ClusterLinkService
import com.mysmartconnect.app.nav.LiveNavBridge
import com.mysmartconnect.protocol.FrameCodec
import com.mysmartconnect.protocol.MapsNavGuidance
import com.mysmartconnect.protocol.MapsNavParser
import com.mysmartconnect.protocol.Ronin2026Driver
import com.mysmartconnect.protocol.RoninManeuver
import com.mysmartconnect.protocol.RoninPacketBuilder
import com.mysmartconnect.protocol.RoninTelemetry
import com.mysmartconnect.protocol.TvsConstants
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.Calendar
import java.util.UUID

@SuppressLint("MissingPermission")
@Suppress("DEPRECATION")
class BleManager(private val context: Context) {

    private val adapter: BluetoothAdapter? =
        (context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter

    private val batteryManager: BatteryManager? =
        context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager

    private val handler = Handler(Looper.getMainLooper())
    private val gattLock = Any()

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
    private var inFlightPayload: ByteArray? = null
    private var notificationsEnabled = false
    private var servicesPrepared = false
    private var scanning = false
    private var nextFrameId = 1L
    private var heartbeatActive = false
    /** Incremented on every live-nav send/stop so a stale delayed `5B 4F` text is dropped. */
    private var navTextGeneration = 0

    @Volatile
    private var riderName: String = "RIDER"

    @Volatile
    private var onDeviceConnected: ((deviceName: String?, address: String?) -> Unit)? = null

    private data class PendingWrite(
        val characteristic: BluetoothGattCharacteristic,
        val payload: ByteArray,
    )

    private val heartbeatRunnable = object : Runnable {
        override fun run() {
            val shouldRun = synchronized(gattLock) {
                heartbeatActive && notificationsEnabled && gatt != null
            }
            if (!shouldRun) return
            sendStatusHeartbeatNow()
            handler.postDelayed(this, HEARTBEAT_INTERVAL_MS)
        }
    }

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

    fun setRiderName(name: String) {
        riderName = name.trim().ifEmpty { "RIDER" }
    }

    /** Invoked once per successful GATT connection so the app can remember the vehicle. */
    fun setOnDeviceConnectedListener(listener: ((deviceName: String?, address: String?) -> Unit)?) {
        onDeviceConnected = listener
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
        _state.update {
            it.copy(
                scanning = false,
                statusMessage = if (it.connectionState == ConnectionState.Connected) {
                    it.statusMessage
                } else {
                    "Scan stopped"
                },
            )
        }
    }

    private val gattCallback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
            when (newState) {
                BluetoothProfile.STATE_CONNECTED -> {
                    val name = runCatching { gatt.device.name }.getOrNull()?.takeIf { it.isNotBlank() }
                        ?: scannedDevices[gatt.device.address]?.name?.takeIf { it.isNotBlank() && it != "Unnamed device" }
                        ?: "TVS"
                    _state.update {
                        it.copy(
                            connectionState = ConnectionState.Connected,
                            connectedName = name,
                            connectedAddress = gatt.device.address,
                            telemetry = RoninTelemetry(),
                            statusMessage = "Connected — discovering services…",
                        )
                    }
                    logSystem("Connected to ${gatt.device.address} (status=$status)")
                    runCatching { onDeviceConnected?.invoke(name, gatt.device.address) }
                    gatt.discoverServices()
                }

                BluetoothProfile.STATE_DISCONNECTED -> {
                    val wasConnected = _state.value.connectionState != ConnectionState.Disconnected
                    stopRoninSession()
                    synchronized(gattLock) {
                        writeQueue.clear()
                        descriptorQueue.clear()
                        isWriting = false
                        inFlightPayload = null
                        notificationsEnabled = false
                        servicesPrepared = false
                        if (this@BleManager.gatt === gatt) {
                            this@BleManager.gatt = null
                        }
                    }
                    gatt.close()
                    ClusterLinkService.stop(context)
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
                    statusMessage = "Services discovered (${chars.size} chars) — enabling notifications…",
                )
            }
            logSystem("Services discovered: ${chars.size} characteristics")
            gatt.requestConnectionPriority(BluetoothGatt.CONNECTION_PRIORITY_HIGH)

            // Verified on 2026 Ronin Mid: fixed 20-byte frames work on default MTU 23;
            // official U368HelperService does not request an MTU upgrade.
            synchronized(gattLock) {
                servicesPrepared = false
            }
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
            val payload = synchronized(gattLock) {
                isWriting = false
                val sent = inFlightPayload ?: characteristic.value ?: ByteArray(0)
                inFlightPayload = null
                sent
            }
            val desc = FrameCodec.describe(payload)
            val label = desc.label ?: "Write"
            val note = if (status == BluetoothGatt.GATT_SUCCESS) {
                "$label · OK"
            } else {
                "$label · GATT write failed ($status)"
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
        val chkTag = when (desc.checksumValid) {
            true -> " · chk OK"
            false -> " · chk BAD"
            null -> ""
        }
        val note = (desc.label ?: "Raw notification") + chkTag
        appendFrame(FrameDirection.RX, uuid, value, note)
        // Decode and stamp atomically so trip sampling can detect genuinely fresh telemetry.
        _state.update { s ->
            val updated = Ronin2026Driver.decodeTelemetry(value, s.telemetry) ?: return@update s
            s.copy(
                telemetry = updated,
                telemetrySeq = s.telemetrySeq + 1L,
                telemetryUpdatedAtElapsedMs = SystemClock.elapsedRealtime(),
                telemetryUpdatedAtWallMs = System.currentTimeMillis(),
            )
        }
    }

    private fun prepareCharacteristics(gatt: BluetoothGatt) {
        synchronized(gattLock) {
            if (servicesPrepared) return
            servicesPrepared = true
            descriptorQueue.clear()
            notificationsEnabled = false

            val chars = gatt.services.orEmpty().flatMap { it.characteristics.orEmpty() }
            // Prioritize the verified TVS notify characteristic (0x5354) first
            val sortedChars = chars.sortedByDescending {
                it.uuid.toString().equals(TvsConstants.CHAR_NOTIFY_UUID, ignoreCase = true)
            }

            for (characteristic in sortedChars) {
                val props = characteristic.properties
                val notify = (props and BluetoothGattCharacteristic.PROPERTY_NOTIFY) != 0
                val indicate = (props and BluetoothGattCharacteristic.PROPERTY_INDICATE) != 0
                if (!notify && !indicate) continue

                val localOk = gatt.setCharacteristicNotification(characteristic, true)
                logSystem("setCharacteristicNotification(${characteristic.uuid}) = $localOk")

                val cccd = characteristic.getDescriptor(CCCD_UUID) ?: continue
                val value = if (notify) {
                    BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                } else {
                    BluetoothGattDescriptor.ENABLE_INDICATION_VALUE
                }
                descriptorQueue.addLast(cccd to value)
            }
        }

        val isEmpty = synchronized(gattLock) { descriptorQueue.isEmpty() }
        if (isEmpty) {
            synchronized(gattLock) { notificationsEnabled = true }
            _state.update {
                it.copy(
                    notificationsEnabled = true,
                    statusMessage = "Connected — no notifiable characteristics found",
                )
            }
            logSystem("No notifiable characteristics found")
        } else {
            writeNextDescriptor(gatt)
        }
    }

    private fun writeNextDescriptor(gatt: BluetoothGatt) {
        val next = synchronized(gattLock) { descriptorQueue.removeFirstOrNull() }
        if (next == null) {
            synchronized(gattLock) { notificationsEnabled = true }
            _state.update {
                it.copy(
                    notificationsEnabled = true,
                    statusMessage = "Connected to bike — live telemetry active",
                )
            }
            logSystem("Notifications enabled — starting cluster handshake & heartbeat")
            startRoninSession()
            return
        }
        val (descriptor, value) = next
        val started = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            gatt.writeDescriptor(descriptor, value) == BluetoothStatusCodes.SUCCESS
        } else {
            descriptor.value = value
            gatt.writeDescriptor(descriptor)
        }
        if (!started) {
            logSystem("Descriptor write failed to start (${descriptor.characteristic.uuid})")
            writeNextDescriptor(gatt)
        }
    }

    private fun startRoninSession() {
        stopRoninSession()
        synchronized(gattLock) { heartbeatActive = true }

        // Verified 2026 Ronin connect sequence:
        // Rider Name (5B 52) 3x spaced 400 ms apart, then 2 s status heartbeat (5B 4A).
        val nameFrame = RoninPacketBuilder.buildRiderName(riderName)
        handler.postDelayed({ sendToRoninWriteChar(nameFrame) }, 150L)
        handler.postDelayed({ sendToRoninWriteChar(nameFrame) }, 550L)
        handler.postDelayed({ sendToRoninWriteChar(nameFrame) }, 950L)
        handler.postDelayed(heartbeatRunnable, 1350L)
        // Keep the BLE link and Maps bridge alive while the rider is in Google Maps.
        ClusterLinkService.start(context)
        // If a Maps route is already active, mirror the current turn onto the fresh session.
        handler.postDelayed({ LiveNavBridge.onBikeSessionStarted(context) }, 2200L)
    }

    private fun stopRoninSession() {
        synchronized(gattLock) { heartbeatActive = false }
        handler.removeCallbacksAndMessages(null)
    }

    private fun sendStatusHeartbeatNow() {
        val cal = Calendar.getInstance()
        val battPct = batteryManager?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
            ?.takeIf { it in 0..100 } ?: 75
        val frame = RoninPacketBuilder.buildStatusHeartbeat(
            signalLevel = 3,
            batteryPercent = battPct,
            hour24 = cal.get(Calendar.HOUR_OF_DAY),
            minute = cal.get(Calendar.MINUTE),
            second = cal.get(Calendar.SECOND),
            day = cal.get(Calendar.DAY_OF_MONTH),
            month = cal.get(Calendar.MONTH) + 1,
            year = cal.get(Calendar.YEAR),
            overspeedLimitKph = 80,
        )
        sendToRoninWriteChar(frame)
    }

    fun sendToRoninWriteChar(bytes: ByteArray) {
        sendRaw(TvsConstants.CHAR_WRITE_UUID, bytes)
    }

    /**
     * Verified 2026 Ronin brightness control: shows `"BRIGHTNESS XX%"` banner 3x + `5A F1 <level>`.
     */
    fun sendBrightness(level1to10: Int) {
        val clamped = level1to10.coerceIn(1, 10)
        val banner = RoninPacketBuilder.buildCustomBanner("BRIGHTNESS ${clamped * 10}%")
        val ctrl = RoninPacketBuilder.buildBrightness(clamped)
        sendToRoninWriteChar(banner)
        handler.postDelayed({ sendToRoninWriteChar(banner) }, 180L)
        handler.postDelayed({ sendToRoninWriteChar(banner) }, 360L)
        handler.postDelayed({ sendToRoninWriteChar(ctrl) }, 560L)
    }

    /**
     * Verified 2026 Ronin custom LCD banner (`5B 4C`, repeated 3x).
     */
    fun sendCustomBanner(text: String) {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return
        val banner = RoninPacketBuilder.buildCustomBanner(trimmed)
        sendToRoninWriteChar(banner)
        handler.postDelayed({ sendToRoninWriteChar(banner) }, 220L)
        handler.postDelayed({ sendToRoninWriteChar(banner) }, 440L)
    }

    /**
     * Verified 2026 Ronin turn-by-turn navigation test (`5A 4E` + 350 ms + `5B 4F`, repeated 3x).
     */
    fun sendTestNavigation(
        maneuver: RoninManeuver,
        distanceMeters: Int = 50,
        etaMinutes: Int = 12,
        remainingMeters: Int = 4500,
        text: String = maneuver.defaultText,
    ) {
        val ctrl = RoninPacketBuilder.buildNavControl(
            distanceToTurnMeters = distanceMeters,
            etaMinutes = etaMinutes,
            remainingDistanceMeters = remainingMeters,
            maneuverCode = maneuver.code,
            lines = 1,
            active = true,
            stage = 0,
        )
        val txt = RoninPacketBuilder.buildNavText(text)
        for (round in 0 until 3) {
            val baseDelay = round * 1400L
            handler.postDelayed({ sendToRoninWriteChar(ctrl) }, baseDelay)
            handler.postDelayed({ sendToRoninWriteChar(txt) }, baseDelay + 350L)
        }
    }

    /**
     * Phase 2 live bridge: mirrors Google Maps guidance onto the cluster
     * (`5A 4E` control frame, then 350 ms later `5B 4F` instruction text).
     * Throttling and change detection live in [LiveNavBridge].
     */
    fun sendLiveNavigation(guidance: MapsNavGuidance) {
        val distance = MapsNavParser.clusterDistanceMeters(guidance.distanceToTurnMeters ?: 0)
        val remaining = maxOf(guidance.remainingDistanceMeters ?: 0, distance)
        val ctrl = RoninPacketBuilder.buildNavControl(
            distanceToTurnMeters = distance,
            etaMinutes = guidance.etaMinutes ?: 0,
            remainingDistanceMeters = remaining,
            maneuverCode = guidance.maneuver.code,
            lines = 1,
            active = true,
            stage = 0,
        )
        val txt = RoninPacketBuilder.buildNavText(guidance.lcdText)
        val generation = synchronized(gattLock) { ++navTextGeneration }
        handler.post {
            if (synchronized(gattLock) { navTextGeneration } != generation) return@post
            sendToRoninWriteChar(ctrl)
            handler.postDelayed(
                {
                    if (synchronized(gattLock) { navTextGeneration } == generation) {
                        sendToRoninWriteChar(txt)
                    }
                },
                350L,
            )
        }
    }

    /**
     * Best-effort clear of the navigation display when Google Maps navigation ends:
     * `5A 4E` with the active flag (byte 11) set to 0. The active=0 rendering is inferred
     * from the captured field meaning; if the cluster ignores it, the last turn simply stays.
     */
    fun sendLiveNavigationStopped() {
        synchronized(gattLock) { navTextGeneration++ }
        val ctrl = RoninPacketBuilder.buildNavControl(
            distanceToTurnMeters = 0,
            etaMinutes = 0,
            remainingDistanceMeters = 0,
            maneuverCode = RoninManeuver.DESTINATION.code,
            lines = 1,
            active = false,
            stage = 0,
        )
        handler.post {
            sendToRoninWriteChar(ctrl)
            handler.postDelayed({ sendToRoninWriteChar(ctrl) }, 400L)
        }
    }

    /**
     * Verified 2026 Ronin incoming call alert (`5B 43`, repeated 5x every 400 ms).
     */
    fun sendTestCallerAlert(callerName: String) {
        val frame = RoninPacketBuilder.buildCallerAlert(callerName.ifBlank { "Test Call" })
        for (i in 0 until 5) {
            handler.postDelayed({ sendToRoninWriteChar(frame) }, i * 400L)
        }
    }

    fun sendRaw(uuidString: String, bytes: ByteArray) {
        val current = synchronized(gattLock) {
            val g = gatt ?: return run { logSystem("Not connected — cannot send") }
            if (!notificationsEnabled) {
                logSystem("Waiting for GATT setup to finish before sending")
                return
            }
            g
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
        synchronized(gattLock) {
            writeQueue.addLast(PendingWrite(characteristic, bytes.copyOf()))
        }
        processWriteQueue(current)
    }

    private fun processWriteQueue(gatt: BluetoothGatt) {
        val next = synchronized(gattLock) {
            if (isWriting) return
            val item = writeQueue.removeFirstOrNull() ?: return
            isWriting = true
            inFlightPayload = item.payload
            item
        }
        val props = next.characteristic.properties
        // Verified on 2026 Ronin Mid: 0x5352 uses WRITE_TYPE_DEFAULT (ATT Write Request with response).
        val writeType =
            if ((props and BluetoothGattCharacteristic.PROPERTY_WRITE) != 0) {
                BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
            } else {
                BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
            }

        val started = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            gatt.writeCharacteristic(next.characteristic, next.payload, writeType) ==
                BluetoothStatusCodes.SUCCESS
        } else {
            next.characteristic.writeType = writeType
            next.characteristic.value = next.payload
            gatt.writeCharacteristic(next.characteristic)
        }
        if (!started) {
            synchronized(gattLock) {
                isWriting = false
                inFlightPayload = null
            }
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
        stopRoninSession()
        val oldGatt = synchronized(gattLock) {
            val prev = gatt
            gatt = null
            writeQueue.clear()
            descriptorQueue.clear()
            isWriting = false
            inFlightPayload = null
            notificationsEnabled = false
            servicesPrepared = false
            prev
        }
        try {
            oldGatt?.disconnect()
            oldGatt?.close()
        } catch (_: Exception) {
        }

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
            val newGatt = device.connectGatt(context, false, gattCallback, BluetoothDevice.TRANSPORT_LE)
            synchronized(gattLock) { gatt = newGatt }
            if (newGatt == null) {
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
        stopRoninSession()
        val current = synchronized(gattLock) {
            val g = gatt
            gatt = null
            writeQueue.clear()
            descriptorQueue.clear()
            isWriting = false
            inFlightPayload = null
            notificationsEnabled = false
            servicesPrepared = false
            g
        } ?: return

        try {
            current.disconnect()
            current.close()
        } catch (_: Exception) {
        }
        ClusterLinkService.stop(context)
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
        stopRoninSession()
        val current = synchronized(gattLock) {
            val g = gatt
            gatt = null
            g
        }
        try {
            current?.disconnect()
            current?.close()
        } catch (_: Exception) {
        }
        ClusterLinkService.stop(context)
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
        private val CCCD_UUID: UUID = UUID.fromString(TvsConstants.CCCD_UUID)
        private const val MAX_FRAMES = 300
        private const val HEARTBEAT_INTERVAL_MS = 2000L

        @Volatile
        private var instance: BleManager? = null

        /**
         * Process-wide singleton so the notification listener service can drive the same
         * GATT connection that the activity owns (even while the activity is backgrounded).
         */
        fun getInstance(context: Context): BleManager =
            instance ?: synchronized(this) {
                instance ?: BleManager(context.applicationContext).also { instance = it }
            }
    }
}
