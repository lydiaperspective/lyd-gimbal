package dev.lyd.gimbal

import org.junit.Assert.*
import org.junit.Test

class HoldTest {
    private val level = Attitude(0.0,0.0,0.0)
    private fun calibrated() = Hold().apply {
        learn(20,0,level.copy(pan = -2.0))
        learn(0,20,level.copy(tilt = 2.0))
        start(level)
    }

    @Test fun correctPersistentDriftThenStopIfIneffective() {
        val hold = calibrated()
        val drift = level.copy(pan=2.0, tilt=1.5)
        assertEquals(0 to 0, hold.update(drift, 0))
        assertEquals(10 to -10, hold.update(drift, 600))
        assertEquals(0 to 0, hold.update(drift, 900))
        assertNull(hold.update(drift, 1400))
    }

    @Test fun ignoreSmallMotionAndReleaseOnLargeChange() {
        val hold = calibrated()
        assertEquals(0 to 0, hold.update(level.copy(pan=.8), 500))
        assertNull(hold.update(level.copy(tilt=8.0), 1000))
        assertFalse(Hold().calibrated)
    }
}
