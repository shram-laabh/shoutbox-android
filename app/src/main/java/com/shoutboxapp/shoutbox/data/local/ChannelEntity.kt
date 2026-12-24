package com.shoutboxapp.shoutbox.data.local

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * A zone the user has been in (wire-format.md "Zones"). Kept after moving away, so the old zone's channels and
 * messages stay readable.
 */
@Entity(tableName = "zones")
data class ZoneEntity(
    @PrimaryKey val zoneId: String,
    /** "default" or "defined". */
    val kind: String,
    /** The place's name for a defined zone; null for a default zone. */
    val name: String?,
    /** When the app was last logged in to this zone (phone time, epoch ms): orders "previous areas". */
    val lastSeenAt: Long,
)

/**
 * A channel as the app last heard of it (wire-format.md "Channel object"). Rows stay after a channel is deleted or
 * expires ([removed]), or after moving to another zone, so its messages stay readable.
 */
@Entity(tableName = "channels", indices = [Index("zoneId")])
data class ChannelEntity(
    @PrimaryKey val channelId: String,
    val zoneId: String,
    /** "default" or "custom". */
    val kind: String,
    /** null for the default channel. */
    val name: String?,
    val memberCount: Int,
    val joined: Boolean,
    val isCreator: Boolean,
    val creatorUsername: String?,
    val creatorPromoted: Boolean,
    val notifications: Boolean,
    /** null for the default channel. */
    val createdAt: Long?,
    val lastMessageAt: Long?,
    /** null while it exists; [REMOVED_DELETED], [REMOVED_EXPIRED] or [REMOVED_GONE] once it doesn't. */
    val removed: String?,
    /** When my mute here ends (server time, epoch ms); null when I'm not muted. */
    val mutedUntil: Long? = null,
    /** The creator removed me: I can read what's stored, but can't join again while the channel exists. */
    @ColumnInfo(defaultValue = "0") val removedFromChannel: Boolean = false,
) {
    companion object {
        const val REMOVED_DELETED = "deleted"
        const val REMOVED_EXPIRED = "expired"

        /** Missing from the list when the app came back: it expired or was deleted meanwhile. */
        const val REMOVED_GONE = "gone"
    }
}
