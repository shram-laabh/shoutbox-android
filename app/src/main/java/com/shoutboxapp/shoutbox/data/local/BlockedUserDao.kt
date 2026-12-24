package com.shoutboxapp.shoutbox.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

/** The personal block list. Messages from these users are left out by [MessageDao.latest]. */
@Dao
interface BlockedUserDao {
    /** Everyone I blocked, by name. Emits again whenever the list changes. */
    @Query("SELECT * FROM blocked_users ORDER BY username COLLATE NOCASE")
    fun all(): Flow<List<BlockedUserEntity>>

    /** Blocking someone again keeps a single row (with the newer name). */
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(user: BlockedUserEntity)

    @Query("DELETE FROM blocked_users WHERE userId = :userId")
    suspend fun delete(userId: String)

    @Query("DELETE FROM blocked_users")
    suspend fun deleteAll()
}
