package dev.lyd.gimbal

import org.junit.Assert.*
import org.junit.Test

class PalmTriggerTest {
    @Test fun heldHandFiresOnceUntilLowered() {
        val trigger = PalmTrigger()
        assertFalse(trigger.sample(true,false))
        assertTrue(trigger.sample(true,false))
        repeat(10) { assertFalse(trigger.sample(false,true)) }
        repeat(30) { assertFalse(trigger.sample(true,false)) }
        repeat(3) { assertFalse(trigger.sample(false,false)) }
        repeat(3) { assertFalse(trigger.sample(true,false)) }
        repeat(4) { assertFalse(trigger.sample(false,false)) }
        assertFalse(trigger.sample(true,false))
        assertTrue(trigger.sample(true,false))
    }

    @Test fun noTimeoutAndNoIsolatedTriggers() {
        val trigger = PalmTrigger()
        repeat(500) {
            assertFalse(trigger.sample(true,false))
            assertFalse(trigger.sample(false,false))
        }
        assertFalse(trigger.sample(true,false))
        assertTrue(trigger.sample(true,false))
    }
}
