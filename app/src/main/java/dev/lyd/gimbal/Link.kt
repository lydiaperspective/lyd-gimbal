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
class Link(private val context: Context, private val stop: () -> Unit) : BluetoothGattCallback() {
    private val ui = Handler(Looper.getMainLooper())
    private val timeout = Runnable { close("Bluetooth timed out") }
    private var scanner: BluetoothLeScanner? = null
    private var scan by mutableStateOf<ScanCallback?>(null)
    private var current by mutableStateOf<BluetoothGatt?>(null)
    private var output by mutableStateOf<BluetoothGattCharacteristic?>(null)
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
    private fun BluetoothGatt.channel() = getService(uuid("fff0"))?.getCharacteristic(uuid("fff5"))

    override fun onConnectionStateChange(g: BluetoothGatt, code: Int, state: Int) {
        ui.post {
            if (current === g && (code != 0 || state != BluetoothProfile.STATE_CONNECTED || !g.discoverServices()))
                close("Disconnected ($code)")
        }
    }

    override fun onServicesDiscovered(g: BluetoothGatt, code: Int) {
        ui.post {
            if (current !== g) return@post
            val flags = BluetoothGattCharacteristic.PROPERTY_WRITE or BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE
            if (code != 0 || (g.channel()?.properties ?: 0) and flags == 0)
                close("No writable Osmo channel")
            else if (!g.requestMtu(64)) close("Cannot negotiate packet size")
        }
    }

    override fun onMtuChanged(g: BluetoothGatt, mtu: Int, code: Int) {
        ui.post {
            if (current !== g) return@post
            // 21 bytes of data and the three-byte ATT header.
            if (code != 0 || mtu < 24) return@post close("Bluetooth packet size too small")
            output = g.channel() ?: return@post close("Missing Osmo channel")
            ui.removeCallbacks(timeout)
            status = "Connected · Check arrow directions"
        }
    }

    fun move(yaw: Int, pitch: Int) {
        val channel = output ?: return
        if (busy || (yaw == 0 && pitch == 0)) return
        busy = true
        ui.postDelayed(timeout, 2000)
        val type = if (channel.properties and BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE != 0)
            BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE else BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
        if (current?.writeCharacteristic(channel, step(++sequence, yaw, pitch), type) != 0)
            close("Bluetooth write rejected")
    }

    override fun onCharacteristicWrite(g: BluetoothGatt, c: BluetoothGattCharacteristic, code: Int) {
        ui.post {
            if (current !== g) return@post
            busy = false
            ui.removeCallbacks(timeout)
            if (code != 0) close("Write failed ($code)")
        }
    }

    fun close(reason: String = "Disconnected") {
        stop()
        stopScan()
        output = null
        busy = false
        current?.close()
        current = null
        status = reason
    }
}
