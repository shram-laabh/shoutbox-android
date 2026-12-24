package com.shoutboxapp.shoutbox.data

import com.shoutboxapp.shoutbox.data.local.ChannelEntity
import com.shoutboxapp.shoutbox.data.remote.v2.Zone
import org.junit.Assert.assertEquals
import org.junit.Test

class ChannelAccessTest {
    private val here = Zone("873da1012ffffff", "default")

    private fun custom(zoneId: String = here.zoneId, joined: Boolean = true, removed: String? = null) =
        ChannelEntity("c5", zoneId, "custom", "Chai", 3, joined, false, "ravi", false, joined, 1, null, removed)

    @Test
    fun `the current zone's default channel can always be sent to, even before the list arrives`() =
        assertEquals(ChannelAccess.CAN_SEND, channelAccess(here.defaultChannelId, null, here))

    @Test
    fun `an earlier zone's default channel is read only`() =
        assertEquals(ChannelAccess.OLD_ZONE, channelAccess("872a1072bffffff.0", null, here))

    @Test
    fun `custom channels`() {
        assertEquals(ChannelAccess.CAN_SEND, channelAccess("c5", custom(), here))
        assertEquals(ChannelAccess.NOT_JOINED, channelAccess("c5", custom(joined = false), here))
        assertEquals(ChannelAccess.OLD_ZONE, channelAccess("c5", custom(zoneId = "872a1072bffffff"), here))
        assertEquals(ChannelAccess.DELETED, channelAccess("c5", custom(removed = ChannelEntity.REMOVED_DELETED), here))
        assertEquals(ChannelAccess.EXPIRED, channelAccess("c5", custom(removed = ChannelEntity.REMOVED_EXPIRED), here))
        assertEquals(ChannelAccess.GONE, channelAccess("c5", custom(removed = ChannelEntity.REMOVED_GONE), here))
        assertEquals("not stored at all", ChannelAccess.GONE, channelAccess("c5", null, here))
    }

    @Test
    fun `a channel not stored yet is only gone once the list has arrived`() {
        assertEquals("opened from a notification at start", ChannelAccess.UNKNOWN_ZONE,
            channelAccess("c5", null, here, listLoaded = false))
        assertEquals(ChannelAccess.GONE, channelAccess("c5", null, here, listLoaded = true))
    }

    @Test
    fun `before login nothing can be sent`() =
        assertEquals(ChannelAccess.UNKNOWN_ZONE, channelAccess(here.defaultChannelId, null, null))

    @Test
    fun `a channel I was removed from is read only, not joinable`() =
        assertEquals(ChannelAccess.REMOVED, channelAccess("c5", custom(joined = false).copy(removedFromChannel = true), here))
}
