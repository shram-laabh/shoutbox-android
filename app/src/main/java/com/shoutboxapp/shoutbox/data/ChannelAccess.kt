package com.shoutboxapp.shoutbox.data

import com.shoutboxapp.shoutbox.data.local.ChannelEntity
import com.shoutboxapp.shoutbox.data.remote.v2.ChannelInfo
import com.shoutboxapp.shoutbox.data.remote.v2.Zone
import com.shoutboxapp.shoutbox.data.remote.v2.zoneOfDefaultChannel

/** Whether the user can send to a channel, and if not, why (wire-format.md "sendMessage"). */
enum class ChannelAccess {
    CAN_SEND,

    /** Not logged in yet, so the zone isn't known. */
    UNKNOWN_ZONE,

    /** A channel of a zone the user was in before: readable, not sendable. */
    OLD_ZONE,
    DELETED,
    EXPIRED,

    /** Missing from the list when the app came back: expired or deleted meanwhile. */
    GONE,

    /** A custom channel of this zone the user hasn't joined. */
    NOT_JOINED,

    /** The creator removed the user: readable, and they can't join again while it exists. */
    REMOVED,
}

/**
 * Decides [ChannelAccess] for [channelId]. [channel] is the stored row (null if the app hasn't listed it yet),
 * [currentZone] the zone of this login, [listLoaded] whether that zone's channel list has arrived (until then a
 * missing channel may still be listed, e.g. one opened from a notification right after start).
 */
fun channelAccess(
    channelId: String,
    channel: ChannelEntity?,
    currentZone: Zone?,
    listLoaded: Boolean = true,
): ChannelAccess {
    if (currentZone == null) return ChannelAccess.UNKNOWN_ZONE
    // The current zone's default channel always works, even before the list arrived.
    if (channelId == currentZone.defaultChannelId) return ChannelAccess.CAN_SEND
    if (zoneOfDefaultChannel(channelId) != null) return ChannelAccess.OLD_ZONE
    if (channel == null) return if (listLoaded) ChannelAccess.GONE else ChannelAccess.UNKNOWN_ZONE
    return when {
        channel.zoneId != currentZone.zoneId -> ChannelAccess.OLD_ZONE
        channel.removed == ChannelEntity.REMOVED_DELETED -> ChannelAccess.DELETED
        channel.removed == ChannelEntity.REMOVED_EXPIRED -> ChannelAccess.EXPIRED
        channel.removed != null -> ChannelAccess.GONE
        channel.removedFromChannel -> ChannelAccess.REMOVED
        channel.kind == ChannelInfo.KIND_DEFAULT || channel.joined -> ChannelAccess.CAN_SEND
        else -> ChannelAccess.NOT_JOINED
    }
}
