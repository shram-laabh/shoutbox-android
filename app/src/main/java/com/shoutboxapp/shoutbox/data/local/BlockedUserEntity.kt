package com.shoutboxapp.shoutbox.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * A user I blocked (personal block, open-questions #12). Kept on this phone only: their messages are hidden from me
 * in every channel and zone. [username] is kept so the "Blocked users" screen can show who it is.
 */
@Entity(tableName = "blocked_users")
data class BlockedUserEntity(
    @PrimaryKey val userId: String,
    val username: String,
    /** When I blocked them, epoch milliseconds. */
    val blockedAt: Long,
)
