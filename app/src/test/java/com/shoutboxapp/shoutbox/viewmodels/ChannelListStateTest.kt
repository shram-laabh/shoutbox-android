package com.shoutboxapp.shoutbox.viewmodels

import com.shoutboxapp.shoutbox.data.local.ChannelEntity
import com.shoutboxapp.shoutbox.data.local.ZoneEntity
import com.shoutboxapp.shoutbox.data.remote.v2.Zone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChannelListStateTest {
    private val here = Zone("d7", "defined", "IIT Delhi Main Building")
    private val before = "872a1072bffffff"

    private fun channel(id: String, zoneId: String = here.zoneId, kind: String = "custom", name: String? = "Chai") =
        ChannelEntity(id, zoneId, kind, name, 3, true, false, "ravi", false, true, 1, 9, null)

    @Test
    fun `before login there is no zone`() {
        val state = channelListState(null, false, emptyList(), emptyList(), emptyList())
        assertFalse(state.hasZone)
        assertTrue(state.channels.isEmpty())
    }

    @Test
    fun `the default channel is first, named after the zone, even before the list arrives`() {
        val state = channelListState(here, true, emptyList(), emptyList(), emptyList())
        assertEquals(listOf("d7.0"), state.channels.map { it.channelId })
        assertTrue(state.channels[0].isDefault)
        assertEquals("IIT Delhi Main Building", state.channels[0].name)
    }

    @Test
    fun `stored channels are shown in the order Room gives them`() {
        val stored = listOf(channel("d7.0", kind = "default", name = null), channel("c9"), channel("c3"))
        val state = channelListState(here, true, stored, emptyList(), emptyList())
        assertEquals(listOf("d7.0", "c9", "c3"), state.channels.map { it.channelId })
        assertEquals("IIT Delhi Main Building", state.channels[0].name)
        assertEquals("Chai", state.channels[1].name)
    }

    @Test
    fun `earlier zones list their channels with messages, most recent zone first`() {
        val zones = listOf(
            ZoneEntity(here.zoneId, "defined", here.zoneName, lastSeenAt = 300),
            ZoneEntity("d2", "defined", "Stadium", lastSeenAt = 200),
            ZoneEntity(before, "default", null, lastSeenAt = 100),
        )
        val withMessages = listOf(
            channel("c1", zoneId = before),
            channel("$before.0", zoneId = before, kind = "default", name = null),
            channel("d2.0", zoneId = "d2", kind = "default", name = null),
            channel("c9"), // current zone: not "previous"
        )
        val state = channelListState(here, true, emptyList(), zones, withMessages)
        assertEquals(listOf("d2", before), state.previous.map { it.zoneId })
        assertEquals("Stadium", state.previous[0].channels[0].name)
        assertEquals("default channel first", listOf("$before.0", "c1"), state.previous[1].channels.map { it.channelId })
        assertNull("a default zone has no name", state.previous[1].channels[0].name)
    }
}
