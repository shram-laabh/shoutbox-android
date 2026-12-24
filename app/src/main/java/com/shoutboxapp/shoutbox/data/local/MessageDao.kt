package com.shoutboxapp.shoutbox.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

/** Room turns these declarations into the SQL code; see [AppDatabase]. */
@Dao
interface MessageDao {

    /** Saves [message] unless one with the same messageId is already there. */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(message: MessageEntity)

    /**
     * The newest [limit] messages of [channelId], newest first, without those of users I blocked
     * ([BlockedUserDao]). Emits again whenever they change, also when someone is blocked or unblocked.
     */
    @Query(
        "SELECT * FROM messages WHERE channelId = :channelId " +
            "AND senderId NOT IN (SELECT userId FROM blocked_users) " +
            "ORDER BY timestamp DESC, messageId DESC LIMIT :limit",
    )
    fun latest(channelId: String, limit: Int): Flow<List<MessageEntity>>

    /** The id of the newest real message (not an event line) of [channelId], or null if none is stored. */
    @Query(
        "SELECT messageId FROM messages WHERE channelId = :channelId AND event IS NULL " +
            "ORDER BY timestamp DESC, messageId DESC LIMIT 1",
    )
    suspend fun newestMessageId(channelId: String): String?

    /** Keeps only the newest [keep] messages (all channels together). */
    @Query("DELETE FROM messages WHERE messageId NOT IN (SELECT messageId FROM messages ORDER BY timestamp DESC LIMIT :keep)")
    suspend fun deleteAllButNewest(keep: Int)

    @Query("DELETE FROM messages")
    suspend fun deleteAll()
}
