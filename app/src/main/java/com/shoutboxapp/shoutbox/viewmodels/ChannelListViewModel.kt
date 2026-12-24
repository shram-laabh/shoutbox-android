package com.shoutboxapp.shoutbox.viewmodels

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.shoutboxapp.shoutbox.data.ChannelRepository
import com.shoutboxapp.shoutbox.data.auth.SessionManager
import com.shoutboxapp.shoutbox.data.local.ChannelEntity
import com.shoutboxapp.shoutbox.data.local.ZoneEntity
import com.shoutboxapp.shoutbox.data.remote.v2.ChannelInfo
import com.shoutboxapp.shoutbox.data.remote.v2.Zone
import com.shoutboxapp.shoutbox.screenstates.ChannelListState
import com.shoutboxapp.shoutbox.screenstates.ChannelRow
import com.shoutboxapp.shoutbox.screenstates.PreviousZone
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

/** The channel list: the current zone's channels (kept current by [ChannelRepository]) and earlier zones. */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class ChannelListViewModel @Inject constructor(
    channels: ChannelRepository,
    session: SessionManager,
) : ViewModel() {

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
    )
}
