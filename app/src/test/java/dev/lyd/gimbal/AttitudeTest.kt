package dev.lyd.gimbal

import org.junit.Assert.*
import org.junit.Test

class AttitudeTest {
    @Test fun levelAndFlat() {
        val level = Attitude.fromMatrix(floatArrayOf(1f,0f,0f,0f,0f,-1f,0f,1f,0f))
        assertTrue(level.upright)
        assertFalse(Attitude.fromMatrix(floatArrayOf(1f,0f,0f,0f,1f,0f,0f,0f,1f)).upright)
        assertFalse(Attitude(0.0,0.0,13.0).upright)
    }

    @Test fun headingWrap() {
        val from = Attitude(179.8, 0.0, 0.0)
        val to = Attitude(-179.8, 0.0, 0.0)
        assertEquals(.4, to.change(from).pan, .001)
        assertTrue(to.steadyFrom(from))
        assertFalse(to.copy(tilt = 2.0).steadyFrom(from))
    }

    @Test fun replies() {
        val reply = byteArrayOf(85,14,4,102,4,2,1,0,-128,4,20,0,52,-56)
        assertEquals(0, responseCode(reply, 1))
        assertNull(responseCode(reply, 2))
        assertNull(responseCode(reply.copyOf(10), 1))
        reply[11] = 1
        assertNull(responseCode(reply, 1))
        assertEquals(64, step(1, 20, 0)[8].toInt())
    }
}
