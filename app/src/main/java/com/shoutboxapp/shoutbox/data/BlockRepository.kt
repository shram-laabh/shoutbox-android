package com.shoutboxapp.shoutbox.data

import com.shoutboxapp.shoutbox.data.auth.SessionManager
import com.shoutboxapp.shoutbox.data.auth.SessionState
import com.shoutboxapp.shoutbox.data.local.BlockedUserDao
import com.shoutboxapp.shoutbox.data.local.BlockedUserEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * The personal block list (open-questions #12): app-only, no server involved. A blocked user's messages are hidden
 * from me everywhere (the message query leaves them out, so the chat updates at once); they aren't told. Their
 * messages still arrive and still cause notifications. The list belongs to whoever is logged in, so it is cleared on
 * logout.
 */
class BlockRepository(
    private val session: SessionManager,
    private val dao: BlockedUserDao,
    scope: CoroutineScope,
    private val now: () -> Long = System::currentTimeMillis,
) {
    /** Everyone I blocked, by name. */
    val blocked: Flow<List<BlockedUserEntity>> = dao.all()

    /** Their ids, for marking them in the members list. */
    val blockedIds: Flow<Set<String>> = blocked.map { list -> list.mapTo(HashSet()) { it.userId } }

    init {
        scope.launch {
            session.state.collect { if (it == SessionState.SignedOut) dao.deleteAll() }
        }
    }

    /** Blocks [userId]. Returns false (and does nothing) for myself. */
    suspend fun block(userId: String, username: String): Boolean {
        val me = (session.state.value as? SessionState.SignedIn)?.userId
        if (userId == me) return false
        dao.insert(BlockedUserEntity(userId, username, now()))
        return true
    }

    suspend fun unblock(userId: String) = dao.delete(userId)
}
