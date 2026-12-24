package com.shoutboxapp.shoutbox.viewmodels

import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.shoutboxapp.shoutbox.data.ChannelRepository
import com.shoutboxapp.shoutbox.data.auth.CHANNEL_NAME_MAX_LENGTH
import com.shoutboxapp.shoutbox.data.auth.SessionManager
import com.shoutboxapp.shoutbox.data.auth.isValidChannelName
import com.shoutboxapp.shoutbox.data.local.ChannelEntity
import com.shoutboxapp.shoutbox.data.local.ZoneEntity
import com.shoutboxapp.shoutbox.data.remote.v2.ChannelInfo
import com.shoutboxapp.shoutbox.data.remote.v2.V2Result
import com.shoutboxapp.shoutbox.data.remote.v2.messageRes
import com.shoutboxapp.shoutbox.data.remote.v2.Zone
import com.shoutboxapp.shoutbox.screenstates.ChannelListState
import com.shoutboxapp.shoutbox.screenstates.ChannelRow
import com.shoutboxapp.shoutbox.screenstates.PreviousZone
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/** The "New channel" dialog. */
data class CreateChannelState(
    val name: String = "",
    val busy: Boolean = false,
    /** Why the last try failed (server error), shown under the field. */
    @StringRes val error: Int? = null,
) {
    val canSubmit: Boolean get() = !busy && isValidChannelName(name)
}

/** The channel list: the current zone's channels (kept current by [ChannelRepository]) and earlier zones. */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class ChannelListViewModel @Inject constructor(
    private val channels: ChannelRepository,
    session: SessionManager,
) : ViewModel() {

    private val _create = MutableStateFlow<CreateChannelState?>(null)
    /** The "New channel" dialog, or null when it's closed. */
    val create: StateFlow<CreateChannelState?> = _create.asStateFlow()

    private val _created = MutableStateFlow<String?>(null)
    /** A channel just created, for the screen to open; then [onCreatedOpened]. */
    val created: StateFlow<String?> = _created.asStateFlow()

    fun openCreate() {
        _create.value = CreateChannelState()
    }

    fun cancelCreate() {
        if (_create.value?.busy != true) _create.value = null
    }

    fun onNameChange(name: String) {
        _create.update { it?.copy(name = name.replace("\n", " ").take(CHANNEL_NAME_MAX_LENGTH), error = null) }
    }

    fun submitCreate() {
        val dialog = _create.value ?: return
        if (!dialog.canSubmit) return
        _create.value = dialog.copy(busy = true, error = null)
        viewModelScope.launch {
            when (val result = channels.create(dialog.name)) {
                is V2Result.Ok -> {
                    _create.value = null
                    _created.value = result.value.channelId
                }
                is V2Result.Failed -> _create.update { it?.copy(busy = false, error = result.error.messageRes()) }
            }
        }
    }

    fun onCreatedOpened() {
        _created.value = null
    }

    private val current = session.zone.flatMapLatest { zone ->
        if (zone == null) flowOf(emptyList()) else channels.channelsOf(zone.zoneId)
    }

    val state: StateFlow<ChannelListState> = combine(
        session.zone, session.isReady, current, channels.zones(), channels.channelsWithMessages(),
    ) { zone, ready, currentChannels, zones, withMessages ->
        channelListState(zone, ready, currentChannels, zones, withMessages)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ChannelListState())
}

/** Builds the list screen's state from what Room has (kept apart from the ViewModel so it can be unit tested). */
fun channelListState(
    zone: Zone?,
    ready: Boolean,
    currentChannels: List<ChannelEntity>,
    zones: List<ZoneEntity>,
    withMessages: List<ChannelEntity>,
): ChannelListState {
    if (zone == null) return ChannelListState(isConnected = ready)
    val zoneNames = zones.associate { it.zoneId to it.name }
    val rows = currentChannels.map { it.toRow(zone.zoneName) }.toMutableList()
    // Until the first list arrives, the default channel is there anyway: it always exists.
    if (rows.none { it.channelId == zone.defaultChannelId }) {
        rows.add(0, ChannelRow(zone.defaultChannelId, true, zone.zoneName, 0, true, false, null, false, null))
    }
    val seen = zones.associate { it.zoneId to it.lastSeenAt }
    val previous = withMessages
        .filter { it.zoneId != zone.zoneId }
        .groupBy { it.zoneId }
        .map { (zoneId, list) ->
            val name = zoneNames[zoneId]
            PreviousZone(
                zoneId = zoneId,
                name = name,
                lastSeenAt = seen[zoneId],
                channels = list.sortedWith(compareByDescending<ChannelEntity> { it.kind == ChannelInfo.KIND_DEFAULT }
                    .thenByDescending { it.lastMessageAt ?: 0 })
                    .map { it.toRow(name) },
            )
        }
        .sortedByDescending { it.lastSeenAt ?: 0 }
    return ChannelListState(
        zoneName = zone.zoneName,
        hasZone = true,
        isConnected = ready,
        channels = rows,
        previous = previous,
    )
}

private fun ChannelEntity.toRow(zoneName: String?): ChannelRow {
    val isDefault = kind == ChannelInfo.KIND_DEFAULT
    return ChannelRow(
        channelId = channelId,
        isDefault = isDefault,
        name = if (isDefault) zoneName else name,
        memberCount = memberCount,
        joined = joined,
        isCreator = isCreator,
        creatorUsername = creatorUsername,
        creatorPromoted = creatorPromoted,
        removed = removed,
        removedFromChannel = removedFromChannel,
    )
}
