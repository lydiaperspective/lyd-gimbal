package dev.lyd.gimbal

import org.junit.Assert.*
import org.junit.Test

class FollowSpeedTest {
    @Test fun fasterLevelsIncreaseCommandRate() {
        FollowSpeed.entries.zipWithNext().forEach { (a,b) ->
            assertTrue(b.intervalMs < a.intervalMs)
            assertTrue(b.travel <= a.travel)
            assertTrue(correction(.2f, b) > correction(.2f, a))
        }
    }

    @Test fun boundedAndCenteredAtEverySpeed() {
        for (speed in FollowSpeed.entries) {
            assertEquals(0, correction(.065f, speed))
            for (i in 0..500) {
                val offset = i/1000f
                val amount = correction(offset, speed)
                assertTrue(amount in 0..20)
                assertEquals(-amount, correction(-offset, speed))
            }
            val packet = step(1,20,-20,speed.travel)
            assertEquals(speed.travel, packet[18].toInt())
            assertTrue(frameValid(packet))
        }
    }

    @Test fun preserveManualTiming() {
        assertArrayEquals(step(1,20,0),step(1,20,0,FollowSpeed.ORIGINAL.travel))
        assertEquals(165L, FollowSpeed.ORIGINAL.intervalMs)
        assertThrows(IllegalArgumentException::class.java) { step(1,1,1,0) }
    }
}
