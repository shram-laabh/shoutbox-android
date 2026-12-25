package com.shoutboxapp.shoutbox.screens

import android.widget.Toast
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imeNestedScroll
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.ui.semantics.Role
import com.shoutboxapp.shoutbox.data.MAX_REPORT_DETAILS
import com.shoutboxapp.shoutbox.data.remote.v2.ReportReason
import androidx.compose.material3.Button
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.shoutboxapp.shoutbox.R
import com.shoutboxapp.shoutbox.data.ChannelAccess
import com.shoutboxapp.shoutbox.data.ConnectionStatus
import com.shoutboxapp.shoutbox.data.local.MessageEntity
import com.shoutboxapp.shoutbox.data.remote.v2.ChannelMember
import com.shoutboxapp.shoutbox.screenstates.ChatMessage
import com.shoutboxapp.shoutbox.screenstates.ChatState
import com.shoutboxapp.shoutbox.screenstates.MembersState
import com.shoutboxapp.shoutbox.viewmodels.ChatViewModel
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** One channel's chat. Which channel is decided by the route (see [ChatViewModel.CHANNEL_ID]). */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ChatAppScreen(
    onBack: () -> Unit,
    connection: ConnectionStatus = ConnectionStatus.ONLINE,
    viewModel: ChatViewModel = hiltViewModel(),
) {
    val uiState by viewModel.state.collectAsStateWithLifecycle()
    val draft by viewModel.draft.collectAsStateWithLifecycle()
    val error by viewModel.error.collectAsStateWithLifecycle()
    val members by viewModel.members.collectAsStateWithLifecycle()
    val closed by viewModel.closed.collectAsStateWithLifecycle()
    var menuOpen by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf<Confirm?>(null) }
    val blockedIds by viewModel.blockedIds.collectAsStateWithLifecycle()
    val replyingTo by viewModel.replyingTo.collectAsStateWithLifecycle()
    // Someone to block, mute, remove or vote against, once confirmed: from a message's long-press menu or the
    // members list.
    var target by remember { mutableStateOf<Target?>(null) }

    if (closed) LaunchedEffect(Unit) { onBack() }

    val context = LocalContext.current
    val listState = rememberLazyListState()
    val coroutineScope = rememberCoroutineScope()
    val lastIndex = (uiState.chatHistory.size - 1).coerceAtLeast(0)

    // Keep the newest message in view.
    LaunchedEffect(uiState.chatHistory.size) {
        listState.animateScrollToItem(lastIndex)
    }

    error?.let {
        LaunchedEffect(it) {
            Toast.makeText(context, it, Toast.LENGTH_SHORT).show()
            viewModel.clearError()
        }
    }

    Scaffold(
        modifier = Modifier.testTag("ChatScreen"),
        topBar = {
            Column {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("BackButton")) {
                        Icon(
                            painterResource(R.drawable.ic_arrow_back),
                            contentDescription = stringResource(R.string.chat_back),
                            tint = Color.White,
                        )
                    }
                },
                title = {
                    Column {
                        Text(
                            uiState.name ?: stringResource(
                                if (uiState.isDefaultChannel) R.string.chat_title else R.string.chat_channel,
                            ),
                            color = Color.Green,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        val subtitle = when {
                            !uiState.canAct -> null // an earlier area's or removed channel: the count is out of date
                            uiState.memberCount != null ->
                                pluralStringResource(R.plurals.channels_members, uiState.memberCount!!, uiState.memberCount!!)
                            else -> null
                        }
                        if (subtitle != null) {
                            Text(
                                subtitle,
                                color = Color.LightGray,
                                fontSize = 14.sp,
                                modifier = Modifier.testTag("ConnectingText"),
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(Color.Black),
                actions = {
                    if (uiState.canAct) {
                        IconButton(onClick = { menuOpen = true }, modifier = Modifier.testTag("ChannelMenu")) {
                            Icon(
                                painterResource(R.drawable.ic_more_vert),
                                contentDescription = stringResource(R.string.chat_menu),
                                tint = Color.White,
                            )
                        }
                        ChannelMenu(
                            expanded = menuOpen,
                            state = uiState,
                            onDismiss = { menuOpen = false },
                            onMembers = { menuOpen = false; viewModel.showMembers() },
                            onNotifications = { viewModel.setNotifications(!uiState.notifications) },
                            onLeave = { menuOpen = false; confirm = Confirm.LEAVE },
                            onDelete = { menuOpen = false; confirm = Confirm.DELETE },
                        )
                    }
                },
            )
            ConnectionBanner(connection)
            }
        },
        bottomBar = {
            val notice = uiState.access.noticeRes()
            if (uiState.access == ChannelAccess.NOT_JOINED) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(stringResource(R.string.chat_readonly_not_joined), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(8.dp))
                    Button(
                        onClick = viewModel::join,
                        enabled = uiState.canAct && !uiState.acting,
                        modifier = Modifier.testTag("JoinButton"),
                    ) { Text(stringResource(R.string.chat_join)) }
                }
            } else if (notice == null && uiState.isMuted) {
                Text(
                    stringResource(R.string.chat_muted_until, formatTime(uiState.mutedUntil!!)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(16.dp)
                        .testTag("MutedNotice"),
                    color = MaterialTheme.colorScheme.error,
                    textAlign = TextAlign.Center,
                )
            } else if (notice != null) {
                Text(
                    stringResource(notice),
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(16.dp)
                        .testTag("ReadOnlyNotice"),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            } else {
                Column(modifier = Modifier.imePadding()) {
                replyingTo?.let { original ->
                    ReplyBar(
                        original,
                        hidden = original.senderId in blockedIds,
                        onCancel = viewModel::cancelReply,
                    )
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    TextField(
                        value = draft,
                        onValueChange = viewModel::onDraftChange,
                        placeholder = { Text(stringResource(R.string.chat_hint)) },
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .testTag("ChatMessage")
                            .onFocusChanged { focusState ->
                                if (focusState.isFocused) {
                                    coroutineScope.launch { listState.animateScrollToItem(lastIndex) }
                                }
                            },
                        keyboardOptions = KeyboardOptions.Default.copy(imeAction = ImeAction.Send),
                        keyboardActions = KeyboardActions(onSend = { viewModel.send() })
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        onClick = viewModel::send,
                        enabled = uiState.isConnected && uiState.access == ChannelAccess.CAN_SEND &&
                            !uiState.sending && draft.isNotBlank(),
                        modifier = Modifier.testTag("SendChatButton"),
                    ) {
                        Text(stringResource(R.string.chat_send))
                    }
                }
                }
            }
        },
        content = { padding ->
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .padding(8.dp)
                    .imeNestedScroll(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
                state = listState
            ) {
                // The key lets Compose keep each row in place when new messages arrive.
                items(uiState.chatHistory, key = { it.messageId }) { msg ->
                    if (msg.event != null) {
                        EventLine(msg)
                    } else {
                        MessageBox(
                            msg,
                            quoteHidden = msg.replyToSenderId != null && msg.replyToSenderId in blockedIds,
                            onQuoteClick = {
                                val i = uiState.chatHistory.indexOfFirst { it.messageId == msg.replyOf }
                                if (i >= 0) coroutineScope.launch { listState.animateScrollToItem(i) }
                            },
                            onReply = if (uiState.access == ChannelAccess.CAN_SEND && !uiState.isMuted) {
                                { viewModel.startReply(msg) }
                            } else null,
                            onBlock = { target = Target(Action.BLOCK, msg.senderId, msg.username) },
                            onReport = { target = Target(Action.REPORT, msg.senderId, msg.username, msg.messageId) },
                            onVote = if (uiState.canVote) {
                                { target = Target(Action.VOTE, msg.senderId, msg.username) }
                            } else null,
                            onMute = if (uiState.canModerate) {
                                { target = Target(Action.MUTE, msg.senderId, msg.username) }
                            } else null,
                        )
                    }
                }
            }
        }
    )

    val title = uiState.name.orEmpty()
    when (confirm) {
        Confirm.LEAVE -> ConfirmDialog(
            title = stringResource(R.string.chat_leave_title, title),
            body = stringResource(
                when {
                    (uiState.memberCount ?: 0) <= 1 -> R.string.chat_leave_body_last
                    uiState.isCreator -> R.string.chat_leave_body_creator
                    else -> R.string.chat_leave_body
                },
            ),
            confirmText = stringResource(R.string.chat_leave),
            onConfirm = { confirm = null; viewModel.leave() },
            onDismiss = { confirm = null },
        )
        Confirm.DELETE -> ConfirmDialog(
            title = stringResource(R.string.chat_delete_title, title),
            body = stringResource(R.string.chat_delete_body),
            confirmText = stringResource(R.string.chat_delete),
            onConfirm = { confirm = null; viewModel.delete() },
            onDismiss = { confirm = null },
        )
        null -> Unit
    }

    members?.let {
        MembersDialog(
            it,
            blockedIds = blockedIds,
            acting = uiState.acting,
            onAction = { action, member ->
                when (action) {
                    Action.UNBLOCK -> viewModel.unblock(member.userId)
                    Action.UNMUTE -> viewModel.unmute(member.userId, member.username)
                    else -> target = Target(action, member.userId, member.username)
                }
            },
            onDismiss = viewModel::hideMembers,
        )
    }

    target?.takeIf { it.action == Action.REPORT }?.let { t ->
        ReportDialog(
            username = t.username,
            aboutMessage = t.messageId != null,
            alreadyBlocked = t.userId in blockedIds,
            onSend = { reason, details, alsoBlock ->
                target = null
                viewModel.report(t.userId, t.username, t.messageId, reason, details, alsoBlock)
            },
            onDismiss = { target = null },
        )
    }

    target?.takeIf { it.action != Action.REPORT }?.let { t ->
        val (titleRes, bodyRes, confirmRes) = when (t.action) {
            Action.MUTE -> Triple(R.string.mute_title, R.string.mute_body, R.string.mute)
            Action.REMOVE -> Triple(R.string.remove_title, R.string.remove_body, R.string.remove)
            Action.VOTE -> Triple(R.string.vote_title, R.string.vote_body, R.string.vote)
            else -> Triple(R.string.block_title, R.string.block_body, R.string.block)
        }
        ConfirmDialog(
            title = stringResource(titleRes, t.username),
            body = stringResource(bodyRes),
            confirmText = stringResource(confirmRes),
            onConfirm = {
                target = null
                when (t.action) {
                    Action.MUTE -> viewModel.mute(t.userId, t.username)
                    Action.REMOVE -> viewModel.removeMember(t.userId, t.username)
                    Action.VOTE -> viewModel.voteMute(t.userId)
                    else -> viewModel.block(t.userId, t.username)
                }
            },
            onDismiss = { target = null },
        )
    }
}

private enum class Confirm { LEAVE, DELETE }

/** What can be done to another user from a message or the members list. */
private enum class Action { BLOCK, UNBLOCK, MUTE, UNMUTE, REMOVE, VOTE, REPORT }

/** [messageId]: the message a report is about (null: the user, from the members list). */
private data class Target(val action: Action, val userId: String, val username: String, val messageId: String? = null)

private val reasonLabels = listOf(
    ReportReason.SPAM to R.string.report_reason_spam,
    ReportReason.HARASSMENT to R.string.report_reason_harassment,
    ReportReason.HATE to R.string.report_reason_hate,
    ReportReason.SEXUAL to R.string.report_reason_sexual,
    ReportReason.VIOLENCE to R.string.report_reason_violence,
    ReportReason.OTHER to R.string.report_reason_other,
)

/**
 * Report [username] (or, [aboutMessage], their message): pick a reason, add an optional note, and block them too
 * (ticked unless [alreadyBlocked]). Reports go to the operator, never to the reported person.
 */
@Composable
private fun ReportDialog(
    username: String,
    aboutMessage: Boolean,
    alreadyBlocked: Boolean,
    onSend: (ReportReason, String, Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    var reason by remember { mutableStateOf<ReportReason?>(null) }
    var details by remember { mutableStateOf("") }
    var alsoBlock by remember { mutableStateOf(!alreadyBlocked) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(stringResource(if (aboutMessage) R.string.report_message_title else R.string.report_user_title, username))
        },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(stringResource(R.string.report_body), style = MaterialTheme.typography.bodyMedium)
                reasonLabels.forEach { (r, label) ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .selectable(selected = reason == r, onClick = { reason = r }, role = Role.RadioButton)
                            .testTag("ReportReason-${r.wire}"),
                    ) {
                        RadioButton(selected = reason == r, onClick = null)
                        Text(stringResource(label), modifier = Modifier.padding(start = 8.dp))
                    }
                }
                OutlinedTextField(
                    value = details,
                    onValueChange = { details = it.take(MAX_REPORT_DETAILS) },
                    label = { Text(stringResource(R.string.report_details)) },
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp).testTag("ReportDetails"),
                )
                if (!alreadyBlocked) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp)
                            .toggleable(value = alsoBlock, onValueChange = { alsoBlock = it }, role = Role.Checkbox)
                            .testTag("ReportAlsoBlock"),
                    ) {
                        Checkbox(checked = alsoBlock, onCheckedChange = null)
                        Text(stringResource(R.string.report_also_block, username), modifier = Modifier.padding(start = 8.dp))
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { reason?.let { onSend(it, details, alsoBlock && !alreadyBlocked) } },
                enabled = reason != null,
                modifier = Modifier.testTag("ReportSend"),
            ) { Text(stringResource(R.string.report)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
private fun ChannelMenu(
    expanded: Boolean,
    state: ChatState,
    onDismiss: () -> Unit,
    onMembers: () -> Unit,
    onNotifications: () -> Unit,
    onLeave: () -> Unit,
    onDelete: () -> Unit,
) {
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        DropdownMenuItem(
            text = { Text(stringResource(R.string.chat_members)) },
            onClick = onMembers,
            modifier = Modifier.testTag("MenuMembers"),
        )
        if (state.joined) {
            DropdownMenuItem(
                text = {
                    Text(
                        stringResource(
                            if (state.isDefaultChannel) R.string.chat_notifications_default else R.string.chat_notifications,
                        ),
                    )
                },
                trailingIcon = {
                    Switch(checked = state.notifications, onCheckedChange = null, enabled = !state.acting)
                },
                onClick = onNotifications,
                enabled = !state.acting,
                modifier = Modifier.testTag("MenuNotifications"),
            )
        }
        if (!state.isDefaultChannel && state.joined) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.chat_leave)) },
                onClick = onLeave,
                enabled = !state.acting,
                modifier = Modifier.testTag("MenuLeave"),
            )
        }
        if (!state.isDefaultChannel && state.isCreator) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.chat_delete), color = MaterialTheme.colorScheme.error) },
                onClick = onDelete,
                enabled = !state.acting,
                modifier = Modifier.testTag("MenuDelete"),
            )
        }
    }
}

@Composable
private fun ConfirmDialog(title: String, body: String, confirmText: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(body) },
        confirmButton = { TextButton(onClick = onConfirm, modifier = Modifier.testTag("ConfirmButton")) { Text(confirmText) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
private fun MembersDialog(
    state: MembersState,
    blockedIds: Set<String>,
    acting: Boolean,
    onAction: (Action, ChannelMember) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                if (state.loading || state.error != null) stringResource(R.string.chat_members)
                else pluralStringResource(R.plurals.channels_members, state.count, state.count),
            )
        },
        text = {
            when {
                state.loading -> CircularProgressIndicator()
                state.error != null -> Text(stringResource(state.error))
                state.members == null -> Text(stringResource(R.string.chat_members_default, state.count))
                else -> LazyColumn(modifier = Modifier.testTag("MembersList")) {
                    items(state.members, key = { it.userId }) { member ->
                        val isMe = member.userId == state.myUserId
                        val isBlocked = member.userId in blockedIds
                        val isMuted = (member.mutedUntil ?: 0) > state.loadedAt
                        val tags = buildList {
                            if (isMe) add(stringResource(R.string.chat_you, member.username)) else add(member.username)
                            if (member.isCreator) add(stringResource(R.string.chat_members_creator))
                            if (isMuted) add(stringResource(R.string.chat_members_muted, formatTime(member.mutedUntil!!)))
                            if (isBlocked) add(stringResource(R.string.chat_members_blocked))
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(tags.joinToString(" · "), modifier = Modifier.weight(1f).padding(vertical = 6.dp))
                            if (!isMe) {
                                MemberMenu(
                                    member = member,
                                    canModerate = state.canModerate,
                                    isMuted = isMuted,
                                    isBlocked = isBlocked,
                                    acting = acting,
                                    onAction = { onAction(it, member) },
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.chat_close)) } },
    )
}

/** The ⋮ next to a member: Mute / Unmute and Remove for the creator, Block / Unblock for anyone. */
@Composable
private fun MemberMenu(
    member: ChannelMember,
    canModerate: Boolean,
    isMuted: Boolean,
    isBlocked: Boolean,
    acting: Boolean,
    onAction: (Action) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    IconButton(onClick = { open = true }, modifier = Modifier.testTag("MemberMenu-${member.username}")) {
        Icon(
            painterResource(R.drawable.ic_more_vert),
            contentDescription = stringResource(R.string.member_options, member.username),
        )
    }
    DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
        @Composable
        fun item(action: Action, label: Int, tag: String, enabled: Boolean = true) = DropdownMenuItem(
            text = { Text(stringResource(label)) },
            onClick = { open = false; onAction(action) },
            enabled = enabled,
            modifier = Modifier.testTag(tag),
        )
        if (canModerate && !member.isCreator) {
            if (isMuted) item(Action.UNMUTE, R.string.unmute, "MemberUnmute", enabled = !acting)
            else item(Action.MUTE, R.string.mute, "MemberMute", enabled = !acting)
            item(Action.REMOVE, R.string.remove, "MemberRemove", enabled = !acting)
        }
        item(Action.REPORT, R.string.report, "MemberReport")
        if (isBlocked) item(Action.UNBLOCK, R.string.blocked_unblock, "MemberUnblock")
        else item(Action.BLOCK, R.string.block, "MemberBlock")
    }
}

/** Above the message box while replying: who and what is being answered, and ✕ to stop. */
@Composable
private fun ReplyBar(original: ChatMessage, hidden: Boolean, onCancel: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(start = 12.dp)
            .testTag("ReplyBar"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(vertical = 6.dp)) {
            Text(
                stringResource(R.string.reply_to, original.username),
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                if (hidden) stringResource(R.string.reply_quote_blocked) else original.text,
                fontSize = 14.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        val cancelLabel = stringResource(R.string.reply_cancel)
        IconButton(
            onClick = onCancel,
            modifier = Modifier
                .testTag("CancelReply")
                .semantics { contentDescription = cancelLabel },
        ) {
            Text("✕", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** A line about someone in the chat: muted, unmuted or removed. */
@Composable
private fun EventLine(message: ChatMessage) {
    val until = message.eventUntil?.let(::formatTime).orEmpty()
    val name = message.username
    val me = message.isMine
    val text = when (message.event) {
        MessageEntity.EVENT_MUTED ->
            if (me) stringResource(R.string.event_muted_you, until) else stringResource(R.string.event_muted, name, until)
        MessageEntity.EVENT_VOTE_MUTED ->
            if (me) stringResource(R.string.event_vote_muted_you, until)
            else stringResource(R.string.event_vote_muted, name, until)
        MessageEntity.EVENT_UNMUTED ->
            if (me) stringResource(R.string.event_unmuted_you) else stringResource(R.string.event_unmuted, name)
        MessageEntity.EVENT_REMOVED ->
            if (me) stringResource(R.string.event_removed_you) else stringResource(R.string.event_removed, name)
        else -> return
    }
    Text(
        text,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("EventLine"),
        color = Color.LightGray,
        fontSize = 14.sp,
        textAlign = TextAlign.Center,
    )
}

/** A time of day in the phone's style, e.g. 14:35 or 2:35 PM. */
private fun formatTime(epochMs: Long): String = DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(epochMs))

/** Why the user can't send here, or null if they can (or the zone isn't known yet: "Connecting…"). */
private fun ChannelAccess.noticeRes(): Int? = when (this) {
    ChannelAccess.CAN_SEND, ChannelAccess.UNKNOWN_ZONE -> null
    ChannelAccess.OLD_ZONE -> R.string.chat_readonly_old_zone
    ChannelAccess.DELETED -> R.string.chat_readonly_deleted
    ChannelAccess.EXPIRED -> R.string.chat_readonly_expired
    ChannelAccess.GONE -> R.string.chat_readonly_gone
    ChannelAccess.NOT_JOINED -> null // a Join button instead
    ChannelAccess.REMOVED -> R.string.chat_readonly_removed
}

/**
 * One message, with the quote of the original above the text if it is a reply ([quoteHidden]: its sender is
 * blocked; tapping the quote calls [onQuoteClick]). A long press opens a small menu: "Reply" ([onReply], where
 * sending works), and on someone else's message "Report" ([onReport]), "Block", and "Vote to mute" ([onVote], in the
 * default channel) or "Mute" ([onMute], for a custom channel's creator). Block, vote and mute then ask to confirm.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MessageBox(
    message: ChatMessage,
    quoteHidden: Boolean = false,
    onQuoteClick: () -> Unit = {},
    onReply: (() -> Unit)? = null,
    onBlock: () -> Unit = {},
    onReport: () -> Unit = {},
    onVote: (() -> Unit)? = null,
    onMute: (() -> Unit)? = null,
) {
    var menuOpen by remember { mutableStateOf(false) }
    val longPressLabel = stringResource(R.string.message_options)
    ElevatedCard(
        colors = CardDefaults.cardColors(containerColor = Color.Black),
        modifier = Modifier
            .fillMaxWidth()
            .background(Color.Black)
            .then(
                if (message.isMine && onReply == null) Modifier
                else Modifier.combinedClickable(
                    onClick = {},
                    onLongClick = { menuOpen = true },
                    onLongClickLabel = longPressLabel,
                ),
            )
    ) {
        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
            if (onReply != null) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.reply)) },
                    onClick = { menuOpen = false; onReply() },
                    modifier = Modifier.testTag("MessageReply"),
                )
            }
            if (message.isMine) return@DropdownMenu // the rest is about someone else
            if (onVote != null) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.vote_user, message.username)) },
                    onClick = { menuOpen = false; onVote() },
                    modifier = Modifier.testTag("MessageVote"),
                )
            }
            if (onMute != null) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.mute_user, message.username)) },
                    onClick = { menuOpen = false; onMute() },
                    modifier = Modifier.testTag("MessageMute"),
                )
            }
            DropdownMenuItem(
                text = { Text(stringResource(R.string.report)) },
                onClick = { menuOpen = false; onReport() },
                modifier = Modifier.testTag("MessageReport"),
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.block_user, message.username)) },
                onClick = { menuOpen = false; onBlock() },
                modifier = Modifier.testTag("MessageBlock"),
            )
        }
        Column(modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)) {
            Row(
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = if (message.isMine) stringResource(R.string.chat_you, message.username) else message.username,
                    style = TextStyle(
                        fontSize = 20.sp,
                        // Own messages get a different colour so they're easy to spot.
                        color = if (message.isMine) Color.Cyan else Color.White,
                        fontWeight = FontWeight.Bold
                    )
                )
                TimeDisplay(message.timestamp)
            }
            HorizontalDivider(thickness = 0.1.dp)
            if (message.replyToUsername != null) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp)
                        .background(Color(0xFF2A2A2A))
                        .combinedClickable(onClick = onQuoteClick)
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                        .testTag("ReplyQuote"),
                ) {
                    Text(message.replyToUsername, color = Color.Cyan, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    Text(
                        if (quoteHidden) stringResource(R.string.reply_quote_blocked) else message.replyToText.orEmpty(),
                        color = Color.LightGray,
                        fontSize = 14.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Text(
                text = message.text,
                style = TextStyle(
                    brush = Brush.linearGradient(colors = listOf(Color.Red, Color.White, Color.Green)),
                    fontSize = 24.sp
                )
            )
        }
    }
}

@Composable
fun TimeDisplay(timestamp: Long) {
    val formatted = SimpleDateFormat("EEE, HH:mm", Locale.getDefault()).format(Date(timestamp))
    Text(
        text = formatted,
        style = TextStyle(
            color = Color.Green,
            fontSize = 20.sp,
            textAlign = TextAlign.Right
        ),
    )
}

@Preview(showBackground = true)
@Composable
fun MessageBoxPreview() {
    MessageBox(ChatMessage("m1", "77", "chaiwala42", "Hello from nearby!", System.currentTimeMillis(), isMine = false))
}
