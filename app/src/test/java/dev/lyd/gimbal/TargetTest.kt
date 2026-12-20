package dev.lyd.gimbal

import org.junit.Assert.*
import org.junit.Test
import kotlin.random.Random

class TargetTest {
    @Test fun tapsRoundTripForAllCameraOrientations() {
        for (angle in listOf(0,90,180,270)) for (front in listOf(false,true)) {
            val (x,y) = sensorPoint(.25f,.625f,angle,front)
            assertEquals(.25f to .625f,previewPoint(x,y,angle,front))
        }
    }

    @Test fun selectedFaceDoesNotTransfer() {
        val target = Subject(.5f,.4f,.2f,.3f,5)
        val other = target.copy(id=6)
        val moved = target.copy(x=.65f)
        assertTrue(target.contains(.54f,.45f))
        assertFalse(target.contains(.8f,.45f))
        assertEquals(moved,target.match(listOf(other,moved)))
        assertNull(target.match(listOf(other)))
        val simple = target.copy(id=null)
        assertNull(simple.match(listOf(simple,simple.copy(x=.52f))))
        assertNull(simple.match(listOf(simple.copy(x=.85f))))
        assertEquals(simple,simple.match(listOf(simple)))
    }

    @Test fun trackTranslatedDetailAndRejectLoss() {
        val random = Random(42)
        val image = IntArray(10000) { random.nextInt(256) }
        val tracker = Patch(100,100,.5f,.5f)
        assertEquals(.5f to .5f,tracker.locate(image))
        val moved = IntArray(10000)
        image.copyInto(moved,507,0,image.size-507)
        assertEquals(.57f to .55f,tracker.locate(moved))
        assertNull(tracker.locate(IntArray(10000)))
        assertNull(Patch(100,100,.5f,.5f).locate(IntArray(10000)))
        assertNull(Patch(100,100,0f,0f).locate(image))
    }
}
