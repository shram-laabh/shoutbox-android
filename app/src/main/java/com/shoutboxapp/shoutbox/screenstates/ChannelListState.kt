package com.shoutboxapp.shoutbox.screenstates

/** One row of the channel list. */
data class ChannelRow(
    val channelId: String,
    val isDefault: Boolean,
    /** The custom channel's name; for a default channel the zone's name (null → "Nearby"). */
    val name: String?,
    val memberCount: Int,
    val joined: Boolean,
    val isCreator: Boolean,
    val creatorUsername: String?,
    val creatorPromoted: Boolean,
    /** null while it exists; else ChannelEntity.REMOVED_*. */
    val removed: String?,
    /** The creator removed me from it. */
    val removedFromChannel: Boolean = false,
)

/** A zone the user was in before, with its channels that still have messages on the phone. */
data class PreviousZone(
    val zoneId: String,
    /** null → "Nearby". */
    val name: String?,
    /** When the app was last logged in there (phone time, epoch ms); null if unknown. */
    val lastSeenAt: Long?,
    val channels: List<ChannelRow>,
)

data class ChannelListState(
    /** The current zone's name; null for a default zone ("Nearby"). */
    val zoneName: String? = null,
    /** False until the first login of this run: the zone isn't known yet. */
    val hasZone: Boolean = false,
    val isConnected: Boolean = false,
    /** The current zone's channels: the default channel first, then custom ones, newest first. */
    val channels: List<ChannelRow> = emptyList(),
    val previous: List<PreviousZone> = emptyList(),
)
