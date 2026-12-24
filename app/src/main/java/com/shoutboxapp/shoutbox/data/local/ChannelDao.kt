package com.shoutboxapp.shoutbox.data.local

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

/** Zones and channels; see [ChannelEntity]. */
@Dao
interface ChannelDao {

    @Upsert
    suspend fun upsertZone(zone: ZoneEntity)

    @Upsert
    suspend fun upsertChannels(channels: List<ChannelEntity>)

    /** Every zone the user has been in, most recent first. */
    @Query("SELECT * FROM zones ORDER BY lastSeenAt DESC")
    fun zones(): Flow<List<ZoneEntity>>

    /** A zone's channels: the default channel first, then the custom ones, newest first. */
    @Query("SELECT * FROM channels WHERE zoneId = :zoneId ORDER BY kind = 'default' DESC, createdAt DESC, channelId DESC")
    fun channelsOf(zoneId: String): Flow<List<ChannelEntity>>

    @Query("SELECT * FROM zones WHERE zoneId = :zoneId")
    fun zone(zoneId: String): Flow<ZoneEntity?>

    /** Channels of every zone that have at least one stored message (for "Previous areas"). */
    @Query("SELECT * FROM channels WHERE EXISTS(SELECT 1 FROM messages WHERE messages.channelId = channels.channelId)")
    fun channelsWithMessages(): Flow<List<ChannelEntity>>

    @Query("SELECT * FROM channels WHERE channelId = :channelId")
    suspend fun channel(channelId: String): ChannelEntity?

    @Query("SELECT * FROM channels WHERE channelId = :channelId")
    fun channelFlow(channelId: String): Flow<ChannelEntity?>

    @Query("SELECT * FROM channels WHERE zoneId = :zoneId")
    suspend fun channelsOfNow(zoneId: String): List<ChannelEntity>

    @Query("DELETE FROM channels WHERE channelId IN (:channelIds)")
    suspend fun deleteChannels(channelIds: List<String>)

    @Query("UPDATE channels SET removed = :reason, joined = 0 WHERE channelId = :channelId")
    suspend fun markRemoved(channelId: String, reason: String)

    @Query("UPDATE channels SET memberCount = :count WHERE channelId = :channelId")
    suspend fun setMemberCount(channelId: String, count: Int)

    @Query("UPDATE channels SET joined = :joined, notifications = :joined WHERE channelId = :channelId")
    suspend fun setJoined(channelId: String, joined: Boolean)

    @Query("UPDATE channels SET notifications = :on WHERE channelId = :channelId")
    suspend fun setNotifications(channelId: String, on: Boolean)

    /** My mute in [channelId] ends at [until]; null: not muted. */
    @Query("UPDATE channels SET mutedUntil = :until WHERE channelId = :channelId")
    suspend fun setMutedUntil(channelId: String, until: Long?)

    /** The creator removed me from [channelId]. */
    @Query(
        "UPDATE channels SET removedFromChannel = 1, joined = 0, notifications = 0, mutedUntil = NULL, " +
            "memberCount = MAX(memberCount - 1, 0) WHERE channelId = :channelId",
    )
    suspend fun markRemovedFromChannel(channelId: String)

    /** Default channels share one switch per user (wire-format.md "setChannelNotifications"). */
    @Query("UPDATE channels SET notifications = :on WHERE kind = 'default'")
    suspend fun setDefaultNotifications(on: Boolean)

    @Query(
        "UPDATE channels SET isCreator = 1, creatorPromoted = 1, creatorUsername = :username WHERE channelId = :channelId",
    )
    suspend fun becameCreator(channelId: String, username: String?)

    /** Whether any message of [channelId] is stored. */
    @Query("SELECT EXISTS(SELECT 1 FROM messages WHERE channelId = :channelId)")
    suspend fun hasMessages(channelId: String): Boolean

    /**
     * The zone's channel list as the server just sent it. Channels of this zone that are no longer listed expired or
     * were deleted meanwhile: kept as removed if they have messages, else dropped.
     */
    @Transaction
    suspend fun replaceZone(zone: ZoneEntity, channels: List<ChannelEntity>) {
        upsertZone(zone)
        val listed = channels.map { it.channelId }.toSet()
        val gone = channelsOfNow(zone.zoneId).filter { it.channelId !in listed && it.removed == null }
        val (keep, drop) = gone.partition { hasMessages(it.channelId) }
        keep.forEach { markRemoved(it.channelId, ChannelEntity.REMOVED_GONE) }
        if (drop.isNotEmpty()) deleteChannels(drop.map { it.channelId })
        upsertChannels(channels)
    }

    @Query("DELETE FROM channels")
    suspend fun deleteAllChannels()

    @Query("DELETE FROM zones")
    suspend fun deleteAllZones()

    @Transaction
    suspend fun deleteAll() {
        deleteAllChannels()
        deleteAllZones()
    }
}
