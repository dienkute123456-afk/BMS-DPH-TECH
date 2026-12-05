package vn.bms.app.ble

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
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeout
import vn.bms.app.protocol.Jbd
import vn.bms.app.protocol.Reassembler
import vn.bms.app.protocol.Reply
import java.util.UUID

data class FoundDevice(val name: String, val address: String, val rssi: Int)

enum class Link { IDLE, SCANNING, CONNECTING, CONNECTED, LOST }

/** BLE link to a JBD BMS: service FF00, notify FF01, write FF02. */
@SuppressLint("MissingPermission")
class BleClient(private val context: Context, private val log: (String) -> Unit) {
    companion object {
        val SERVICE: UUID = UUID.fromString("0000ff00-0000-1000-8000-00805f9b34fb")
        val NOTIFY: UUID = UUID.fromString("0000ff01-0000-1000-8000-00805f9b34fb")
        val WRITE: UUID = UUID.fromString("0000ff02-0000-1000-8000-00805f9b34fb")
        val CCCD: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")
        const val TIMEOUT_MS = 2500L
    }

    private val adapter: BluetoothAdapter? =
        (context.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager).adapter

    private val _devices = MutableStateFlow<List<FoundDevice>>(emptyList())
    val devices: StateFlow<List<FoundDevice>> = _devices
    private val _link = MutableStateFlow(Link.IDLE)
    val link: StateFlow<Link> = _link

    private var gatt: BluetoothGatt? = null
    private var writeChar: BluetoothGattCharacteristic? = null
    private val reassembler = Reassembler()
    private val mutex = Mutex()
    private var pending: Pair<Int, CompletableDeferred<Reply>>? = null
    private var setupDone: CompletableDeferred<Boolean>? = null
    private var writeDone: CompletableDeferred<Boolean>? = null

    val bluetoothOn: Boolean get() = adapter?.isEnabled == true

    private val scanCb = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            val name = result.scanRecord?.deviceName ?: result.device.name ?: return
            val d = FoundDevice(name, result.device.address, result.rssi)
            _devices.value = (_devices.value.filter { it.address != d.address } + d).sortedByDescending { it.rssi }
        }
    }

    fun startScan() {
        val s = adapter?.bluetoothLeScanner ?: return
        _devices.value = emptyList()
        _link.value = Link.SCANNING
        s.startScan(null, ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build(), scanCb)
    }

    fun stopScan() {
        adapter?.bluetoothLeScanner?.stopScan(scanCb)
        if (_link.value == Link.SCANNING) _link.value = Link.IDLE
    }

    private val gattCb = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
            if (newState == BluetoothProfile.STATE_CONNECTED) {
                log("GATT connected, discovering services")
                if (!g.requestMtu(185)) g.discoverServices()
            } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                log("GATT disconnected (status $status)")
                _link.value = if (_link.value == Link.CONNECTED) Link.LOST else Link.IDLE
                setupDone?.complete(false)
                pending?.second?.completeExceptionally(IllegalStateException("disconnected"))
                writeDone?.complete(false)
                g.close()
                if (gatt === g) gatt = null
            }
        }

        override fun onMtuChanged(g: BluetoothGatt, mtu: Int, status: Int) {
            log("MTU $mtu")
            g.discoverServices()
        }

        override fun onServicesDiscovered(g: BluetoothGatt, status: Int) {
            val svc = g.getService(SERVICE)
            val n = svc?.getCharacteristic(NOTIFY)
            val w = svc?.getCharacteristic(WRITE)
            if (n == null || w == null) {
                log("Service FF00 not found: not a JBD BMS")
                setupDone?.complete(false); return
            }
            writeChar = w
            g.setCharacteristicNotification(n, true)
            val desc = n.getDescriptor(CCCD)
            if (desc == null) { setupDone?.complete(true); return }
            @Suppress("DEPRECATION")
            desc.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
            @Suppress("DEPRECATION")
            g.writeDescriptor(desc)
        }

        override fun onDescriptorWrite(g: BluetoothGatt, d: BluetoothGattDescriptor, status: Int) {
            setupDone?.complete(status == BluetoothGatt.GATT_SUCCESS)
        }

        override fun onCharacteristicWrite(g: BluetoothGatt, c: BluetoothGattCharacteristic, status: Int) {
            writeDone?.complete(status == BluetoothGatt.GATT_SUCCESS)
        }

        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic, value: ByteArray) {
            onBytes(value)
        }

        @Deprecated("Android 12 and older")
        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic) {
            @Suppress("DEPRECATION")
            onBytes(c.value ?: return)
        }
    }

    private fun onBytes(bytes: ByteArray) {
        for (r in reassembler.feed(bytes)) {
            log("← " + Jbd.hex(r.raw) + if (r.checksumOk) "" else "  (checksum sai)")
            val p = pending
            if (p != null && p.first == r.reg) p.second.complete(r)
        }
    }

    suspend fun connect(address: String): Boolean {
        stopScan()
        disconnect()
        val dev: BluetoothDevice = adapter?.getRemoteDevice(address) ?: return false
        _link.value = Link.CONNECTING
        reassembler.clear()
        val done = CompletableDeferred<Boolean>()
        setupDone = done
        gatt = dev.connectGatt(context, false, gattCb, BluetoothDevice.TRANSPORT_LE)
        val ok = try { withTimeout(15000) { done.await() } } catch (e: Exception) { false }
        _link.value = if (ok) Link.CONNECTED else Link.IDLE
        if (!ok) disconnect()
        return ok
    }

    fun disconnect() {
        gatt?.let { it.disconnect(); it.close() }
        gatt = null
        writeChar = null
        if (_link.value != Link.SCANNING) _link.value = Link.IDLE
    }

    private suspend fun writeRaw(bytes: ByteArray) {
        val g = gatt ?: throw IllegalStateException("not connected")
        val c = writeChar ?: throw IllegalStateException("not connected")
        log("→ " + Jbd.hex(bytes))
        var i = 0
        while (i < bytes.size) {
            val part = bytes.copyOfRange(i, minOf(i + 20, bytes.size))
            val wd = CompletableDeferred<Boolean>()
            writeDone = wd
            @Suppress("DEPRECATION")
            c.writeType = BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
            @Suppress("DEPRECATION")
            c.value = part
            @Suppress("DEPRECATION")
            if (!g.writeCharacteristic(c)) throw IllegalStateException("write refused")
            withTimeout(TIMEOUT_MS) { wd.await() }
            i += 20
        }
    }

    /** Sends one frame and waits for the reply with the same register. Throws on timeout or error status. */
    suspend fun request(reg: Int, data: ByteArray = ByteArray(0), write: Boolean = false): ByteArray = mutex.withLock {
        val d = CompletableDeferred<Reply>()
        pending = reg to d
        try {
            writeRaw(Jbd.frame(reg, data, write))
            val r = withTimeout(TIMEOUT_MS) { d.await() }
            if (!r.ok) throw IllegalStateException("BMS error 0x%02X for reg 0x%02X".format(r.status, reg))
            r.data
        } finally {
            pending = null
        }
    }
}
