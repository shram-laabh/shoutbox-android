package com.shoutboxapp.shoutbox.data

import android.util.Log
import com.shoutboxapp.shoutbox.data.auth.SessionManager
import com.shoutboxapp.shoutbox.data.auth.SessionState
import com.shoutboxapp.shoutbox.data.local.ChannelDao
import com.shoutboxapp.shoutbox.data.local.ChannelEntity
import com.shoutboxapp.shoutbox.data.local.ZoneEntity
import com.shoutboxapp.shoutbox.data.remote.v2.ChannelInfo
import com.shoutboxapp.shoutbox.data.remote.v2.ChannelMembersReply
import com.shoutboxapp.shoutbox.data.remote.v2.ChannelRemovedPush
import com.shoutboxapp.shoutbox.data.remote.v2.ChannelRequest
import com.shoutboxapp.shoutbox.data.remote.v2.CreateChannelRequest
import com.shoutboxapp.shoutbox.data.remote.v2.Empty
import com.shoutboxapp.shoutbox.data.remote.v2.ListChannelsReply
import com.shoutboxapp.shoutbox.data.remote.v2.ListChannelsRequest
import com.shoutboxapp.shoutbox.data.remote.v2.MemberRequest
import com.shoutboxapp.shoutbox.data.remote.v2.MuteReply
import com.shoutboxapp.shoutbox.data.remote.v2.Operations
import com.shoutboxapp.shoutbox.data.remote.v2.Push
import com.shoutboxapp.shoutbox.data.remote.v2.SetChannelNotificationsRequest
import com.shoutboxapp.shoutbox.data.remote.v2.V2Client
import com.shoutboxapp.shoutbox.data.remote.v2.V2Error
import com.shoutboxapp.shoutbox.data.remote.v2.V2Result
import com.shoutboxapp.shoutbox.data.remote.v2.Zone
import com.shoutboxapp.shoutbox.data.remote.v2.zoneOfDefaultChannel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

private const val TAG = "ChannelRepository"

/**
 * Zones and channels (protocol v2, wire-format.md "Zones" / "Channels").
 *
 * Room is the single source of truth, as for messages: the screens read [channelsOf] / [zones], and this class keeps
 * Room up to date:
 * - every time the connection logs in, it asks for the zone's channel list (`listChannels`) with the login location;
 * - channel pushes (created, removed, creator changed, members joined or left) update the stored channels;
 * - actions (create, join, leave, delete, notifications) update them from the server's reply;
 * - moderation (wire-format.md "Moderation"): my own mute and removal are stored on the channel; the lines in the
 *   chat about anyone's are [ChatRepository]'s.
 *
 * Old zones and removed channels stay stored, so their messages stay readable; only the current zone's channels can
 * be sent to. Everything is cleared on logout.
 */
class ChannelRepository(
    private val client: V2Client,
    private val session: SessionManager,
    private val dao: ChannelDao,
    scope: CoroutineScope,
    private val clock: () -> Long = System::currentTimeMillis,
    private val log: (String) -> Unit = { Log.w(TAG, it) },
) {
    /** The zone of the current login; null before it (and after logout). */
    val currentZone: StateFlow<Zone?> = session.zone

    /** Every zone the user has been in, most recent first (the current one included). */
    fun zones(): Flow<List<ZoneEntity>> = dao.zones()

    /** A zone's channels, the default channel first. */
    fun channelsOf(zoneId: String): Flow<List<ChannelEntity>> = dao.channelsOf(zoneId)

    fun channel(channelId: String): Flow<ChannelEntity?> = dao.channelFlow(channelId)

    private val _listedZone = MutableStateFlow<String?>(null)
    /** The zone whose channel list was last stored in this run; until it is the current zone, a channel missing from
     * Room may just not be listed yet. */
    val listedZone: StateFlow<String?> = _listedZone.asStateFlow()

    fun zone(zoneId: String): Flow<ZoneEntity?> = dao.zone(zoneId)

    /** Channels (any zone) with stored messages. */
    fun channelsWithMessages(): Flow<List<ChannelEntity>> = dao.channelsWithMessages()

    init {
        scope.launch {
            // Each new login (ready again, possibly in a new zone) refreshes the list.
            combine(session.isReady, session.zone) { ready, zone -> zone.takeIf { ready } }
                .distinctUntilChanged()
                .collect { zone -> if (zone != null) refresh() }
        }
        scope.launch { client.pushes.collect(::onPush) }
        scope.launch {
            session.state.collect {
                if (it == SessionState.SignedOut) {
                    _listedZone.value = null
                    dao.deleteAll()
                }
            }
        }
    }

    /** Asks for the current zone's channel list and stores it. */
    suspend fun refresh(): V2Result<ListChannelsReply> {
        val loc = session.loginLocation.value
        if (!session.isReady.value || loc == null) return V2Result.Failed(V2Error.NotConnected)
        val result = client.call(Operations.listChannels, ListChannelsRequest(loc.latitude, loc.longitude))
        if (result is V2Result.Ok) {
            val zone = result.value.zone
            dao.replaceZone(
                ZoneEntity(zone.zoneId, zone.kind, zone.zoneName, lastSeenAt = clock()),
                result.value.channels.map { it.toEntity(zone.zoneId) },
            )
            _listedZone.value = zone.zoneId
        } else {
            log("listChannels failed: $result")
        }
        return result
    }

    suspend fun create(name: String): V2Result<ChannelInfo> = inCurrentZone { zone ->
        client.call(Operations.createChannel, CreateChannelRequest(name.trim()))
            .map { it.channel }
            .also { if (it is V2Result.Ok) dao.upsertChannels(listOf(it.value.toEntity(zone.zoneId))) }
    }

    suspend fun join(channelId: String): V2Result<ChannelInfo> = inCurrentZone { zone ->
        client.call(Operations.joinChannel, ChannelRequest(channelId))
            .map { it.channel }
            .also { if (it is V2Result.Ok) dao.upsertChannels(listOf(it.value.toEntity(zone.zoneId))) }
    }

    /**
     * Leaves a custom channel. Its messages stay on the phone. The last member leaving deletes the channel; the
     * server doesn't tell the one who caused it (no `channelRemoved`), so that is noted here. A creator leaving
     * hands the channel to someone else: the list is fetched again to learn who.
     */
    suspend fun leave(channelId: String): V2Result<Empty> = inCurrentZone {
        val result = client.call(Operations.leaveChannel, ChannelRequest(channelId))
        if (result is V2Result.Ok) {
            val stored = dao.channel(channelId)
            dao.setJoined(channelId, false)
            if (stored != null && stored.memberCount <= 1) {
                dao.markRemoved(channelId, ChannelEntity.REMOVED_DELETED)
            } else {
                stored?.let { dao.setMemberCount(channelId, it.memberCount - 1) }
                refresh()
            }
        }
        result
    }

    /** Deletes a custom channel (creator only). Its messages stay on the phone, read-only. */
    suspend fun delete(channelId: String): V2Result<Empty> = inCurrentZone {
        client.call(Operations.deleteChannel, ChannelRequest(channelId))
            .also { if (it is V2Result.Ok) dao.markRemoved(channelId, ChannelEntity.REMOVED_DELETED) }
    }

    /** The member list (custom channels), or only the count (the default channel). Not stored. */
    suspend fun members(channelId: String): V2Result<ChannelMembersReply> = inCurrentZone {
        client.call(Operations.channelMembers, ChannelRequest(channelId))
            .also { if (it is V2Result.Ok) dao.setMemberCount(channelId, it.value.memberCount) }
    }

    suspend fun setNotifications(channelId: String, on: Boolean): V2Result<Empty> = inCurrentZone {
        client.call(Operations.setChannelNotifications, SetChannelNotificationsRequest(channelId, on)).also {
            if (it !is V2Result.Ok) return@also
            if (zoneOfDefaultChannel(channelId) != null) dao.setDefaultNotifications(on) else dao.setNotifications(channelId, on)
        }
    }

    /** Mutes [userId] in a custom channel for 30 minutes (creator only). */
    suspend fun mute(channelId: String, userId: String): V2Result<MuteReply> = inCurrentZone {
        client.call(Operations.muteMember, MemberRequest(channelId, userId))
    }

    /** Ends [userId]'s mute early (creator only). */
    suspend fun unmute(channelId: String, userId: String): V2Result<Empty> = inCurrentZone {
        client.call(Operations.unmuteMember, MemberRequest(channelId, userId))
    }

    /** A vote to mute [userId] in this zone's default channel; the server never says how many votes there are. */
    suspend fun voteMute(channelId: String, userId: String): V2Result<Empty> = inCurrentZone {
        client.call(Operations.voteMute, MemberRequest(channelId, userId))
    }

    /** Removes [userId] from a custom channel for good (creator only). */
    suspend fun removeMember(channelId: String, userId: String): V2Result<Empty> = inCurrentZone {
        client.call(Operations.removeMember, MemberRequest(channelId, userId)).also {
            if (it is V2Result.Ok) dao.channel(channelId)?.let { c -> dao.setMemberCount(channelId, c.memberCount - 1) }
        }
    }

    /** The server refused my message with MUTED: store when that mute ends (the push may have been missed). */
    suspend fun noteMuted(channelId: String, until: Long) = dao.setMutedUntil(channelId, until)

    private suspend fun onPush(push: Push) {
        when (push) {
            is Push.ChannelCreated -> {
                // Pushes are about the zone of this connection.
                val zone = session.zone.value ?: return
                dao.upsertChannels(listOf(push.channel.toEntity(zone.zoneId)))
            }
            is Push.ChannelRemoved -> {
                val id = push.removed.channelId
                val stored = dao.channel(id) ?: return
                if (stored.joined || dao.hasMessages(id)) {
                    val reason = if (push.removed.reason == ChannelRemovedPush.REASON_EXPIRED) {
                        ChannelEntity.REMOVED_EXPIRED
                    } else {
                        ChannelEntity.REMOVED_DELETED
                    }
                    dao.markRemoved(id, reason)
                } else {
                    dao.deleteChannels(listOf(id)) // never joined, nothing to read: just gone from the list
                }
            }
            is Push.CreatorChanged -> {
                val me = session.state.value as? SessionState.SignedIn
                dao.becameCreator(push.channelId, me?.username)
            }
            is Push.MemberJoined -> dao.setMemberCount(push.member.channelId, push.member.memberCount)
            is Push.MemberLeft -> dao.setMemberCount(push.member.channelId, push.member.memberCount)
            is Push.MemberMuted -> if (push.muted.userId == myUserId()) {
                dao.setMutedUntil(push.muted.channelId, push.muted.mutedUntil)
            }
            is Push.MemberUnmuted -> if (push.unmuted.userId == myUserId()) dao.setMutedUntil(push.unmuted.channelId, null)
            is Push.RemovedFromChannel -> dao.markRemovedFromChannel(push.channelId)
            is Push.Message -> Unit // ChatRepository's
        }
    }

    private fun myUserId(): String? = (session.state.value as? SessionState.SignedIn)?.userId

    /** Runs [block] when logged in with a zone; otherwise NotConnected. */
    private suspend fun <T> inCurrentZone(block: suspend (Zone) -> V2Result<T>): V2Result<T> {
        val zone = session.zone.value
        if (!session.isReady.value || zone == null) return V2Result.Failed(V2Error.NotConnected)
        return block(zone)
    }
}

private fun <T, R> V2Result<T>.map(transform: (T) -> R): V2Result<R> = when (this) {
    is V2Result.Ok -> V2Result.Ok(transform(value))
    is V2Result.Failed -> this
}

fun ChannelInfo.toEntity(zoneId: String) = ChannelEntity(
    channelId = channelId,
    zoneId = zoneId,
    kind = kind,
    name = name,
    memberCount = memberCount,
    joined = joined,
    isCreator = isCreator,
    creatorUsername = creatorUsername,
    creatorPromoted = creatorPromoted,
    notifications = notifications,
    createdAt = createdAt,
    lastMessageAt = lastMessageAt,
    removed = null,
    mutedUntil = mutedUntil,
    removedFromChannel = removedFromChannel,
)
