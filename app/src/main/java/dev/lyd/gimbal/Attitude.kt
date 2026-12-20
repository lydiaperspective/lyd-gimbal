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
        fun fromMatrix(m: FloatArray) = Attitude(
            Math.toDegrees(atan2(m[2].toDouble(), m[5].toDouble())),
            Math.toDegrees(asin(m[8].toDouble().coerceIn(-1.0, 1.0))),
            Math.toDegrees(atan2(m[6].toDouble(), m[7].toDouble()))
        )
    }
}
