package dev.lyd.gimbal

import android.annotation.SuppressLint
import android.bluetooth.*
import android.bluetooth.le.*
import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.*
import java.util.UUID

@SuppressLint("MissingPermission")
class Link(private val context: Context, private val remote: RemoteControls, private val stop: () -> Unit) : BluetoothGattCallback() {
    private val ui = Handler(Looper.getMainLooper())
    private val timeout = Runnable { close("Bluetooth timed out") }
    private var scanner: BluetoothLeScanner? = null
    private var scan by mutableStateOf<ScanCallback?>(null)
    private var current by mutableStateOf<BluetoothGatt?>(null)
    private var output by mutableStateOf<BluetoothGattCharacteristic?>(null)
    private var channel = Channel<BluetoothGattCharacteristic>()
    private var subscribing = false
    private var subscribed = false
    private var tail: ByteArray? = null
    var feedback by mutableStateOf("")
        private set
    private var busy = false
    private var sequence = 0
    val devices = mutableStateMapOf<BluetoothDevice, String>()
    val searching get() = scan != null
    val active get() = current != null || searching
    val ready get() = output != null
    var status by mutableStateOf("Disconnected")
        private set

    fun search() {
        val manager = context.getSystemService(BluetoothManager::class.java)
        scanner = manager.adapter?.bluetoothLeScanner ?: return close("Turn on Bluetooth first")
        devices.clear()
        scan = object : ScanCallback() {
            override fun onScanFailed(code: Int) {
                if (scan === this) close("Scan failed ($code)")
            }

            override fun onScanResult(type: Int, result: ScanResult) {
                if (scan !== this || !result.isConnectable) return
                val device = result.device
                val name = result.scanRecord?.deviceName ?: device.name ?: return
                if (Regex("osmo|dji|om[ -]?3", RegexOption.IGNORE_CASE).containsMatchIn(name))
                    devices[device] = "$name · ${device.address.takeLast(5)}"
            }
        }
        status = "Looking for Osmo…"
        ui.postDelayed(timeout, 20000)
        scanner?.startScan(scan!!)
    }

    private fun stopScan() {
        scan?.let { runCatching { scanner?.stopScan(it) } }
        scan = null
        ui.removeCallbacks(timeout)
    }

    fun connect(device: BluetoothDevice) {
        stopScan()
        status = "Connecting…"
        current = device.connectGatt(context, false, this, BluetoothDevice.TRANSPORT_LE)
            ?: return close("Connection failed")
        ui.postDelayed(timeout, 15000)
    }

    private fun uuid(code: String) = UUID.fromString("0000$code-0000-1000-8000-00805f9b34fb")
    override fun onConnectionStateChange(g: BluetoothGatt, code: Int, state: Int) {
        ui.post {
            if (current === g && (code != 0 || state != BluetoothProfile.STATE_CONNECTED || !g.discoverServices()))
                close("Disconnected ($code)")
        }
    }

    override fun onServicesDiscovered(g: BluetoothGatt, code: Int) {
        ui.post {
            if (current !== g) return@post
            if (code != 0) return@post close("Service discovery failed ($code)")
            val flags = BluetoothGattCharacteristic.PROPERTY_WRITE or BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE
            val services = g.services.filter { it.uuid == uuid("fff0") }
            if (services.isEmpty()) return@post close("Osmo service FFF0 unavailable")
            val commands = services.flatMap { it.characteristics }.filter { it.uuid == uuid("fff5") }
            if (commands.isEmpty()) return@post close("Osmo command FFF5 unavailable")
            channel.writable = commands.firstOrNull { it.properties and flags != 0 }
                ?: return@post close("Osmo FFF5 is read-only")
            if (channel.ready != null) finishSetup()
            else if (!g.requestMtu(64)) close("Cannot negotiate packet size")
        }
    }

    override fun onMtuChanged(g: BluetoothGatt, mtu: Int, code: Int) {
        ui.post {
            if (current !== g) return@post
            if (code == 0) channel.mtu = mtu
            if (channel.writable == null) return@post
            if (channel.ready == null) return@post close("Bluetooth packet size too small ($mtu)")
            finishSetup()
        }
    }

    private fun finishSetup() {
        if (ready || subscribing) return
        val g = current ?: return
        val tx = channel.ready ?: return
        val rx = tx.service.getCharacteristic(uuid("fff4"))
        val descriptor = rx?.getDescriptor(uuid("2902"))
        if (rx != null && descriptor != null && g.setCharacteristicNotification(rx, true)) {
            val value = if (rx.properties and BluetoothGattCharacteristic.PROPERTY_NOTIFY != 0)
                BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
            else BluetoothGattDescriptor.ENABLE_INDICATION_VALUE
            subscribing = g.writeDescriptor(descriptor, value) == 0
            if (subscribing) return
        }
        connected(false)
    }

    override fun onDescriptorWrite(g: BluetoothGatt, d: BluetoothGattDescriptor, code: Int) {
        ui.post {
            if (current === g && subscribing) connected(code == 0)
        }
    }

    private fun connected(notifications: Boolean) {
        subscribing = false
        subscribed = notifications
        output = channel.ready ?: return
        ui.removeCallbacks(timeout)
        status = if (notifications) "Connected · Replies enabled" else "Connected · No reply channel"
    }

    override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic, value: ByteArray) {
        ui.post {
            if (current !== g || c.uuid != uuid("fff4")) return@post
            remote.notification(value)
            val code = responseCode(value, sequence) ?: return@post
            feedback = "Osmo reply 0x%02X".format(code)
        }
    }

    fun move(yaw: Int, pitch: Int, split: Boolean, travel: Int = 2): Boolean {
        if (!ready || busy || (yaw == 0 && pitch == 0)) return false
        val bytes = step(++sequence, yaw, pitch, travel)
        busy = true
        feedback = "Sending"
        ui.postDelayed(timeout, 2000)
        tail = if (split) bytes.copyOfRange(20, bytes.size) else null
        return write(if (split) bytes.copyOf(20) else bytes)
    }

    private fun write(bytes: ByteArray): Boolean {
        val tx = output ?: return false
        val type = if (tx.properties and BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE != 0)
            BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE else BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
        if (current?.writeCharacteristic(tx, bytes, type) == 0) return true
        close("Bluetooth write rejected")
        return false
    }

    override fun onCharacteristicWrite(g: BluetoothGatt, c: BluetoothGattCharacteristic, code: Int) {
        ui.post {
            if (current !== g) return@post
            if (code != 0) return@post close("Write failed ($code)")
            val remaining = tail
            tail = null
            if (remaining != null) {
                write(remaining)
                return@post
            }
            busy = false
            ui.removeCallbacks(timeout)
            if (feedback == "Sending") feedback = if (subscribed) "Sent · No reply yet" else "Sent"
        }
    }

    fun close(reason: String = "Disconnected") {
        remote.clear()
        stop()
        stopScan()
        channel = Channel()
        subscribing = false
        subscribed = false
        tail = null
        feedback = ""
        output = null
        busy = false
        current?.close()
        current = null
        status = reason
    }
}
