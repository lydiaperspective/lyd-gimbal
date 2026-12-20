package dev.lyd.gimbal

import org.junit.Assert.*
import org.junit.Test

class RotationTest {
    @Test fun landscapeFrontAndRear() {
        for (degrees in listOf(90,270)) {
            val expected = if (degrees == 90) 0 else 180
            assertEquals(expected, cameraRotation(90,degrees,false))
            assertEquals(expected, cameraRotation(270,degrees,true))
            val rear = previewPoint(.25f,.75f,expected,false)
            val front = previewPoint(.25f,.75f,expected,true)
            assertEquals(1f-rear.first,front.first)
            assertEquals(rear.second,front.second)
        }
        assertEquals(90, cameraRotation(90,0,false))
        assertEquals(270, cameraRotation(270,0,true))
    }

    @Test fun bothLandscapeMountsAreLevel() {
        for (degrees in listOf(90,270)) {
            val up = if (degrees == 90) 1f else -1f
            val matrix = floatArrayOf(0f,-up,0f,0f,0f,-1f,up,0f,0f)
            assertTrue(Attitude.fromMatrix(matrix,degrees).upright)
            assertFalse(Attitude.fromMatrix(matrix,0).upright)
        }
    }
}
