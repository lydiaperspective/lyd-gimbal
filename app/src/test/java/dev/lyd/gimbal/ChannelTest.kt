package dev.lyd.gimbal

import org.junit.Assert.*
import org.junit.Test

class ChannelTest {
    @Test fun earlyMtuWaitsForDiscovery() {
        val channel = Channel<String>()
        channel.mtu = 517
        assertNull(channel.ready)
        channel.writable = "FFF5"
        assertEquals("FFF5", channel.ready)
    }

    @Test fun discoveryWaitsForLargeEnoughMtu() {
        val channel = Channel<String>()
        channel.writable = "FFF5"
        assertNull(channel.ready)
        channel.mtu = 23
        assertNull(channel.ready)
        channel.mtu = 24
        assertEquals("FFF5", channel.ready)
    }
}
