package com.shoutboxapp.shoutbox.viewmodels

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.shoutboxapp.shoutbox.data.BlockRepository
import com.shoutboxapp.shoutbox.data.local.BlockedUserEntity
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** The "Blocked users" screen: who I blocked, and unblocking them. */
@HiltViewModel
class BlockedUsersViewModel @Inject constructor(private val blocks: BlockRepository) : ViewModel() {
    /** null until the list has been read. */
    val blocked: StateFlow<List<BlockedUserEntity>?> =
        blocks.blocked.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun unblock(userId: String) {
        viewModelScope.launch { blocks.unblock(userId) }
    }
}
