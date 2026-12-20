package dev.lyd.gimbal

import kotlin.math.*

data class Attitude(val pan: Double, val tilt: Double, val roll: Double) {
    val upright get() = abs(roll) <= 12 && abs(tilt) <= 45
    fun change(from: Attitude) = Attitude(
        (pan - from.pan + 540) % 360 - 180, tilt - from.tilt, roll - from.roll
    )
    fun steadyFrom(from: Attitude) = change(from).run {
        abs(pan) < 1 && abs(tilt) < 1 && abs(roll) < 1
    }

    companion object {
        // Device +Z points out of the screen. World +Z points up.
        fun fromMatrix(m: FloatArray, display: Int = 0): Attitude {
            // Express world-up in display coordinates. The screen normal is unchanged.
            val (right, top) = when (display) {
                90 -> -m[7] to m[6]
                180 -> -m[6] to -m[7]
                270 -> m[7] to -m[6]
                else -> m[6] to m[7]
            }
            return Attitude(
                Math.toDegrees(atan2(m[2].toDouble(), m[5].toDouble())),
                Math.toDegrees(asin(m[8].toDouble().coerceIn(-1.0, 1.0))),
                Math.toDegrees(atan2(right.toDouble(), top.toDouble()))
            )
        }
    }
}
