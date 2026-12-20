package dev.lyd.gimbal

import org.junit.Assert.*
import org.junit.Test

class MotionTest {
    @Test fun bounds() {
        assertEquals(0, correction(.06f))
        assertEquals(-18, correction(-.5f))
        assertEquals(18, correction(.5f))
        assertThrows(IllegalArgumentException::class.java) { step(2,21,0) }
    }

    @Test fun portrait() {
        assertEquals(.25f to .75f, previewPoint(.25f,.75f,270,true))
        assertEquals(.75f to .25f, previewPoint(.25f,.75f,90,true))
    }

    @Test fun rearPreviewAndPan() {
        assertEquals(.25f to .25f, previewPoint(.25f,.75f,90,false))
        assertEquals(.75f to .75f, previewPoint(.25f,.75f,270,false))
        assertEquals(20, panCommand(20, true, false))
        assertEquals(-20, panCommand(20, false, false))
        assertEquals(20, panCommand(20, false, true))
        assertEquals(-20, panCommand(20, true, true))
    }

    @Test fun packet() {
        val bytes = step(1,-20,10)
        assertEquals(21, bytes.size)
        assertEquals(0xa9.toByte(), bytes[3])
        assertEquals((-20).toByte(), bytes[11])
        assertEquals((-1).toByte(), bytes[12])
        assertEquals(10.toByte(), bytes[15])
    }
}

class FollowTest {
    @Test fun independentAxes() {
        assertEquals(-10 to 6, directions(10,6,true,true,false))
        assertEquals(10 to 6, directions(10,6,true,false,false))
        assertEquals(10 to -6, directions(10,6,false,true,true))
    }
    @Test fun readyWithoutArrowHistory() {
        assertTrue(canFollow(connected = true, armed = true, face = true, measuring = false))
        assertFalse(canFollow(false, true, true, false))
        assertFalse(canFollow(true, false, true, false))
        assertFalse(canFollow(true, true, false, false))
        assertFalse(canFollow(true, true, true, true))
    }
}
