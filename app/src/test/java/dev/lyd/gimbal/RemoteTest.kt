package dev.lyd.gimbal

import org.junit.Assert.*
import org.junit.Test

class RemoteTest {
    @Test fun splitAndJoinedFrames() {
        val decoder = RemoteFrames()
        val data = step(1, 20, 0)
        assertTrue(decoder.feed(data.copyOf(8)).isEmpty())
        val frames = decoder.feed(data.copyOfRange(8,data.size) + data)
        assertEquals(2, frames.size)
        assertEquals(20, frames.first()["2.4.20.0"])
        data[11] = 3
        assertTrue(decoder.feed(data).isEmpty())
    }

    @Test fun requireTwoPressesAndNoIdleMatch() {
        val samples = Samples()
        samples.add(0,mapOf("noise" to 1))
        samples.add(1,mapOf("noise" to 1, "button" to 4, "once" to 3))
        samples.add(2,mapOf("button" to 0))
        samples.add(3,mapOf("noise" to 1, "button" to 4))
        assertEquals(setOf("button=4"),samples.candidates())
    }
}
