package dev.lyd.gimbal

import android.content.Context
import android.hardware.*
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.compose.runtime.*
import kotlin.math.abs

class Mount(context: Context, private val halt: () -> Unit) : SensorEventListener {
    private val sensors = context.getSystemService(SensorManager::class.java)
    private val ui = Handler(Looper.getMainLooper())
    private val matrix = FloatArray(9)
    private var anchor: Attitude? = null
    private var zero: Attitude? = null
    private var since = 0L
    private var last = 0L
    private var pose by mutableStateOf<Attitude?>(null)
    private var steady by mutableStateOf(false)
    private val stale = Runnable { reset(); pose = null }
    var armed by mutableStateOf(false)
        private set
    var checking by mutableStateOf(false)
        private set
    var result by mutableStateOf("")
        private set
    private var panSeen by mutableStateOf(false)
    private var tiltSeen by mutableStateOf(false)
    val tested get() = armed && panSeen && tiltSeen
    val canArm get() = steady && pose?.upright == true
    val label get() = pose?.let {
        val pan = zero?.let { base -> it.change(base).pan } ?: 0.0
        val prefix = if (armed) "Pan %.1f°   ".format(pan) else ""
        prefix + "Tilt %.1f°   Roll %.1f°".format(it.tilt, it.roll)
    } ?: "Waiting for orientation sensor"

    fun start() {
        val sensor = sensors.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR)
            ?: sensors.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR) ?: return
        sensors.registerListener(this, sensor, SensorManager.SENSOR_DELAY_GAME)
    }

    fun close() {
        sensors.unregisterListener(this)
        stale.run()
    }

    fun reset() {
        halt()
        ui.removeCallbacksAndMessages(null)
        zero = null
        anchor = null
        steady = false
        armed = false
        checking = false
        result = ""
        panSeen = false
        tiltSeen = false
    }

    fun arm() {
        if (!canArm) return
        zero = pose
        armed = true
        result = "Test pan and tilt with the arrows"
    }

    fun check(horizontal: Boolean) {
        val start = pose ?: return
        checking = true
        result = "Measuring movement…"
        ui.postDelayed({
            checking = false
            val delta = pose?.change(start) ?: return@postDelayed
            val amount = if (horizontal) delta.pan else delta.tilt
            val moved = abs(amount) >= .6
            if (horizontal) panSeen = moved else tiltSeen = moved
            result = if (moved) "Measured %.1f°".format(amount) else "No movement detected"
        }, 800)
    }

    override fun onSensorChanged(event: SensorEvent) {
        val now = SystemClock.elapsedRealtime()
        if (now - last < 50) return
        last = now
        SensorManager.getRotationMatrixFromVector(matrix, event.values)
        val next = Attitude.fromMatrix(matrix)
        if (armed && !next.upright) reset()
        pose = next
        if (!next.upright || anchor?.let { next.steadyFrom(it) } != true) {
            anchor = next
            since = now
        }
        steady = next.upright && now - since >= 900
        ui.removeCallbacks(stale)
        ui.postDelayed(stale, 500)
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
}
