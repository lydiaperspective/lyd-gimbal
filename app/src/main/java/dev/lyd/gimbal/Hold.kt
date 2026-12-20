package dev.lyd.gimbal

import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sign

// Learn motor polarity from user-requested steps, independent of camera mirroring.
class Hold {
    private var panSign = 0
    private var tiltSign = 0
    val calibrated get() = panSign != 0 && tiltSign != 0
    private var target: Attitude? = null
    private var outsideSince: Long? = null
    private var previousError = 0.0
    private var lastStep = 0L
    private var attempts = 0

    fun learn(yaw: Int, pitch: Int, delta: Attitude) {
        val movement = if (yaw != 0) delta.pan else delta.tilt
        val other = if (yaw != 0) delta.tilt else delta.pan
        val polarity = if (abs(movement) in .6..4.0 && abs(other) < 1.0)
            sign(movement * (yaw + pitch)).toInt() else 0
        if (yaw != 0) panSign = polarity else tiltSign = polarity
    }

    fun start(pose: Attitude) {
        require(calibrated)
        target = pose
        outsideSince = null
        attempts = 0
    }

    // Null tells the caller to disengage. A zero pair means wait.
    fun update(pose: Attitude, now: Long): Pair<Int, Int>? {
        val delta = pose.change(target ?: return null)
        val error = maxOf(abs(delta.pan), abs(delta.tilt))
        if (error > 6 || abs(delta.roll) > 4) return null
        val idle = 0 to 0
        if (attempts > 0 && now - lastStep < 800) return idle
        if (error < 1.2) {
            attempts = 0
            outsideSince = null
            return idle
        }
        if (attempts >= 4 || (attempts > 0 && error > previousError - .2)) return null
        val since = outsideSince ?: now.also { outsideSince = it }
        if (now - since < 600) return idle
        previousError = error
        lastStep = now
        attempts++
        fun step(offset: Double, polarity: Int) = (-offset * 8 * polarity).roundToInt().coerceIn(-10,10)
        return step(delta.pan, panSign) to step(delta.tilt, tiltSign)
    }
}
