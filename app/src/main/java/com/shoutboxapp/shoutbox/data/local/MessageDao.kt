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

    /** The newest [limit] messages of [channelId], newest first. Emits again whenever they change. */
    @Query("SELECT * FROM messages WHERE channelId = :channelId ORDER BY timestamp DESC, messageId DESC LIMIT :limit")
    fun latest(channelId: String, limit: Int): Flow<List<MessageEntity>>

    /** Keeps only the newest [keep] messages (all channels together). */
    @Query("DELETE FROM messages WHERE messageId NOT IN (SELECT messageId FROM messages ORDER BY timestamp DESC LIMIT :keep)")
    suspend fun deleteAllButNewest(keep: Int)

    @Query("DELETE FROM messages")
    suspend fun deleteAll()
}
