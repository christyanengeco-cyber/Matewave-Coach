package cc.skysparkle.matewave.eboard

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
import android.content.Context
import android.os.Build
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.util.UUID

enum class EBoardStatus { OFF, SCANNING, CONNECTING, CONNECTED, FAILED }

/** A board found nearby. */
data class FoundBoard(val address: String, val name: String, val kind: String)

/**
 * The electronic board: finds it over Bluetooth LE, connects, reads the position it reports and
 * lights its LEDs. One board at a time; the last one connected is remembered and reconnected
 * when the board screen or a game asks for it.
 */
@SuppressLint("MissingPermission")
object EBoardManager {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val CCCD: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")

    private val _status = MutableStateFlow(EBoardStatus.OFF)
    val status: StateFlow<EBoardStatus> = _status

    private val _found = MutableStateFlow<List<FoundBoard>>(emptyList())
    val found: StateFlow<List<FoundBoard>> = _found

    private val _reading = MutableStateFlow<BoardReading?>(null)
    /** The latest position the board reported. */
    val reading: StateFlow<BoardReading?> = _reading

    private val _connectedName = MutableStateFlow<String?>(null)
    val connectedName: StateFlow<String?> = _connectedName

    private var gatt: BluetoothGatt? = null
    private var driver: EBoardDriver? = null
    private var scanCallback: ScanCallback? = null
    private var keepAliveJob: Job? = null

    /** GATT operations must go one at a time; each waits for its callback. */
    private val ops = Channel<suspend () -> Unit>(Channel.UNLIMITED)
    private val opDone = Channel<Boolean>(Channel.CONFLATED)
    private var opsJob: Job? = null

    private const val PREFS = "eboard"
    private const val KEY_ADDRESS = "address"
    private const val KEY_NAME = "name"
    private const val KEY_LEDS = "leds"

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun ledsEnabled(context: Context): Boolean = prefs(context).getBoolean(KEY_LEDS, true)

    fun setLedsEnabled(context: Context, on: Boolean) {
        prefs(context).edit().putBoolean(KEY_LEDS, on).apply()
        if (!on) setLeds(emptySet())
    }

    /** The board connected last time, if any. */
    fun remembered(context: Context): FoundBoard? {
        val p = prefs(context)
        val address = p.getString(KEY_ADDRESS, null) ?: return null
        val name = p.getString(KEY_NAME, null) ?: return null
        return FoundBoard(address, name, EBoardDriver.forName(name)?.displayName ?: name)
    }

    fun forget(context: Context) {
        disconnect()
        prefs(context).edit().remove(KEY_ADDRESS).remove(KEY_NAME).apply()
    }

    private fun adapter(context: Context): BluetoothAdapter? =
        (context.applicationContext.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter

    fun bluetoothOn(context: Context): Boolean = adapter(context)?.isEnabled == true

    /** Looks for boards the app knows for 15 seconds. */
    fun startScan(context: Context) {
        val scanner = adapter(context)?.bluetoothLeScanner ?: run { _status.value = EBoardStatus.FAILED; return }
        stopScan(context)
        _found.value = emptyList()
        if (_status.value != EBoardStatus.CONNECTED) _status.value = EBoardStatus.SCANNING
        val cb = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                val name = result.scanRecord?.deviceName ?: runCatching { result.device.name }.getOrNull() ?: return
                val d = EBoardDriver.forName(name) ?: return
                val board = FoundBoard(result.device.address, name, d.displayName)
                if (_found.value.none { it.address == board.address }) _found.value = _found.value + board
            }
        }
        scanCallback = cb
        runCatching {
            scanner.startScan(null, ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build(), cb)
        }.onFailure { _status.value = EBoardStatus.FAILED }
        scope.launch {
            delay(15_000)
            if (scanCallback === cb) stopScan(context)
        }
    }

    fun stopScan(context: Context) {
        val cb = scanCallback ?: return
        scanCallback = null
        runCatching { adapter(context)?.bluetoothLeScanner?.stopScan(cb) }
        if (_status.value == EBoardStatus.SCANNING) _status.value = EBoardStatus.OFF
    }

    fun connect(context: Context, board: FoundBoard) {
        stopScan(context)
        disconnect()
        if (!bluetoothOn(context)) {
            _status.value = EBoardStatus.FAILED
            return
        }
        val device: BluetoothDevice = adapter(context)?.getRemoteDevice(board.address) ?: run {
            _status.value = EBoardStatus.FAILED
            return
        }
        val d = EBoardDriver.forName(board.name) ?: return
        driver = d
        _status.value = EBoardStatus.CONNECTING
        prefs(context).edit().putString(KEY_ADDRESS, board.address).putString(KEY_NAME, board.name).apply()
        startOps()
        // Without the Bluetooth permission (taken back in the settings) this throws.
        gatt = runCatching {
            device.connectGatt(context.applicationContext, false, callback, BluetoothDevice.TRANSPORT_LE)
        }.getOrNull()
        if (gatt == null) _status.value = EBoardStatus.FAILED
    }

    /** Reconnects the remembered board if it is not connected yet. */
    fun reconnect(context: Context) {
        if (_status.value == EBoardStatus.CONNECTED || _status.value == EBoardStatus.CONNECTING) return
        if (!bluetoothOn(context)) return
        if (!cc.skysparkle.matewave.network.AppPermissions.allGranted(context, cc.skysparkle.matewave.network.AppPermissions.nearby)) return
        // A board that failed once is not retried on every screen; the board screen does that.
        if (_status.value == EBoardStatus.FAILED) return
        remembered(context)?.let { connect(context, it) }
    }

    fun disconnect() {
        keepAliveJob?.cancel()
        opsJob?.cancel()
        opsJob = null
        runCatching { gatt?.disconnect() }
        runCatching { gatt?.close() }
        gatt = null
        _reading.value = null
        _connectedName.value = null
        if (_status.value != EBoardStatus.SCANNING) _status.value = EBoardStatus.OFF
    }

    /** Lights [squares] on the board (empty turns the LEDs off). Repeats of the same set are skipped. */
    private var lastLeds: Set<Int>? = null

    fun setLeds(squares: Set<Int>) {
        if (_status.value != EBoardStatus.CONNECTED) return
        if (lastLeds == squares) return
        lastLeds = squares
        val d = driver ?: return
        for (w in d.leds(squares)) enqueueWrite(w)
    }

    private fun startOps() {
        opsJob?.cancel()
        // Anything still queued from an earlier connection is dropped.
        while (ops.tryReceive().isSuccess) { }
        opsJob = scope.launch {
            for (op in ops) {
                op()
                // Each operation waits for its callback, or gives up after a moment.
                withTimeoutOrNull(2_000) { opDone.receive() }
            }
        }
    }

    private fun enqueue(op: suspend () -> Unit) {
        ops.trySend(op)
    }

    private fun enqueueWrite(w: BoardWrite) = enqueue {
        val g = gatt ?: run { opDone.trySend(false); return@enqueue }
        val ch = findCharacteristic(g, w.characteristic) ?: run { opDone.trySend(false); return@enqueue }
        val type = if (w.withResponse) BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT else BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
        val ok = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            g.writeCharacteristic(ch, w.bytes, type) == BluetoothGatt.GATT_SUCCESS
        } else {
            @Suppress("DEPRECATION")
            run {
                ch.writeType = type
                ch.value = w.bytes
                g.writeCharacteristic(ch)
            }
        }
        if (!ok) opDone.trySend(false)
    }

    private fun enableNotify(uuid: UUID) = enqueue {
        val g = gatt ?: run { opDone.trySend(false); return@enqueue }
        val ch = findCharacteristic(g, uuid) ?: run { opDone.trySend(false); return@enqueue }
        g.setCharacteristicNotification(ch, true)
        val desc = ch.getDescriptor(CCCD) ?: run { opDone.trySend(true); return@enqueue }
        val value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
        val ok = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            g.writeDescriptor(desc, value) == BluetoothGatt.GATT_SUCCESS
        } else {
            @Suppress("DEPRECATION")
            run {
                desc.value = value
                g.writeDescriptor(desc)
            }
        }
        if (!ok) opDone.trySend(false)
    }

    private fun findCharacteristic(g: BluetoothGatt, uuid: UUID): BluetoothGattCharacteristic? =
        g.services.firstNotNullOfOrNull { it.getCharacteristic(uuid) }

    private val callback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
            scope.launch {
                if (g !== gatt) return@launch
                if (newState == BluetoothProfile.STATE_CONNECTED) {
                    val d = driver ?: return@launch
                    if (d.mtu > 23) g.requestMtu(d.mtu + 3) else g.discoverServices()
                } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                    val wasConnected = _status.value == EBoardStatus.CONNECTED
                    runCatching { g.close() }
                    gatt = null
                    _reading.value = null
                    _connectedName.value = null
                    keepAliveJob?.cancel()
                    _status.value = if (wasConnected) EBoardStatus.OFF else EBoardStatus.FAILED
                }
            }
        }

        override fun onMtuChanged(g: BluetoothGatt, mtu: Int, status: Int) {
            scope.launch { if (g === gatt) g.discoverServices() }
        }

        override fun onServicesDiscovered(g: BluetoothGatt, status: Int) {
            scope.launch {
                if (g !== gatt) return@launch
                val d = driver ?: return@launch
                if (status != BluetoothGatt.GATT_SUCCESS) {
                    _status.value = EBoardStatus.FAILED
                    return@launch
                }
                lastLeds = null
                for (uuid in d.notify) enableNotify(uuid)
                for (w in d.startup()) enqueueWrite(w)
                _status.value = EBoardStatus.CONNECTED
                _connectedName.value = d.displayName
                d.keepAlive()?.let { w ->
                    keepAliveJob = scope.launch {
                        while (isActive) {
                            delay(5_000)
                            enqueueWrite(w)
                        }
                    }
                }
            }
        }

        override fun onCharacteristicWrite(g: BluetoothGatt, characteristic: BluetoothGattCharacteristic, status: Int) {
            opDone.trySend(status == BluetoothGatt.GATT_SUCCESS)
        }

        override fun onDescriptorWrite(g: BluetoothGatt, descriptor: BluetoothGattDescriptor, status: Int) {
            opDone.trySend(status == BluetoothGatt.GATT_SUCCESS)
        }

        override fun onCharacteristicChanged(g: BluetoothGatt, characteristic: BluetoothGattCharacteristic, value: ByteArray) {
            handle(characteristic.uuid, value)
        }

        @Deprecated("Before Android 13")
        @Suppress("DEPRECATION")
        override fun onCharacteristicChanged(g: BluetoothGatt, characteristic: BluetoothGattCharacteristic) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) return
            characteristic.value?.let { handle(characteristic.uuid, it.copyOf()) }
        }
    }

    private fun handle(uuid: UUID, value: ByteArray) {
        scope.launch {
            val d = driver ?: return@launch
            val r = d.onData(uuid, value) ?: return@launch
            if (!r.sameAs(_reading.value)) _reading.value = r
        }
    }
}
