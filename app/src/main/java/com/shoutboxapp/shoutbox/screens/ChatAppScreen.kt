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
import com.shoutboxapp.shoutbox.data.remote.v2.ChannelMember
import com.shoutboxapp.shoutbox.screenstates.ChatMessage
import com.shoutboxapp.shoutbox.screenstates.ChatState
import com.shoutboxapp.shoutbox.screenstates.MembersState
import com.shoutboxapp.shoutbox.viewmodels.ChatViewModel
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** One channel's chat. Which channel is decided by the route (see [ChatViewModel.CHANNEL_ID]). */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ChatAppScreen(onBack: () -> Unit, viewModel: ChatViewModel = hiltViewModel()) {
    val uiState by viewModel.state.collectAsStateWithLifecycle()
    val draft by viewModel.draft.collectAsStateWithLifecycle()
    val error by viewModel.error.collectAsStateWithLifecycle()
    val members by viewModel.members.collectAsStateWithLifecycle()
    val closed by viewModel.closed.collectAsStateWithLifecycle()
    var menuOpen by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf<Confirm?>(null) }
    val blockedIds by viewModel.blockedIds.collectAsStateWithLifecycle()
    // Someone to block, once confirmed: from a message's long-press menu or the members list.
    var blockTarget by remember { mutableStateOf<BlockTarget?>(null) }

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
                            !uiState.isConnected -> stringResource(R.string.chat_connecting)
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
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(8.dp)
                        .imePadding(),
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
                    MessageBox(msg, onBlock = { blockTarget = BlockTarget(msg.senderId, msg.username) })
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
            onBlock = { member -> blockTarget = BlockTarget(member.userId, member.username) },
            onUnblock = { member -> viewModel.unblock(member.userId) },
            onDismiss = viewModel::hideMembers,
        )
    }

    blockTarget?.let { target ->
        ConfirmDialog(
            title = stringResource(R.string.block_title, target.username),
            body = stringResource(R.string.block_body),
            confirmText = stringResource(R.string.block),
            onConfirm = { blockTarget = null; viewModel.block(target.userId, target.username) },
            onDismiss = { blockTarget = null },
        )
    }
}

private enum class Confirm { LEAVE, DELETE }

private data class BlockTarget(val userId: String, val username: String)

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
    onBlock: (ChannelMember) -> Unit,
    onUnblock: (ChannelMember) -> Unit,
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
                        val tags = buildList {
                            if (isMe) add(stringResource(R.string.chat_you, member.username)) else add(member.username)
                            if (member.isCreator) add(stringResource(R.string.chat_members_creator))
                            if (isBlocked) add(stringResource(R.string.chat_members_blocked))
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(tags.joinToString(" · "), modifier = Modifier.weight(1f).padding(vertical = 6.dp))
                            if (!isMe) {
                                TextButton(
                                    onClick = { if (isBlocked) onUnblock(member) else onBlock(member) },
                                    modifier = Modifier.testTag("MemberBlock-${member.username}"),
                                ) {
                                    Text(stringResource(if (isBlocked) R.string.blocked_unblock else R.string.block))
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.chat_close)) } },
    )
}

/** Why the user can't send here, or null if they can (or the zone isn't known yet: "Connecting…"). */
private fun ChannelAccess.noticeRes(): Int? = when (this) {
    ChannelAccess.CAN_SEND, ChannelAccess.UNKNOWN_ZONE -> null
    ChannelAccess.OLD_ZONE -> R.string.chat_readonly_old_zone
    ChannelAccess.DELETED -> R.string.chat_readonly_deleted
    ChannelAccess.EXPIRED -> R.string.chat_readonly_expired
    ChannelAccess.GONE -> R.string.chat_readonly_gone
    ChannelAccess.NOT_JOINED -> null // a Join button instead
}

/**
 * One message. A long press on someone else's message opens a small menu with "Block"; [onBlock] then asks to
 * confirm.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MessageBox(message: ChatMessage, onBlock: () -> Unit = {}) {
    var menuOpen by remember { mutableStateOf(false) }
    val longPressLabel = stringResource(R.string.message_options)
    ElevatedCard(
        colors = CardDefaults.cardColors(containerColor = Color.Black),
        modifier = Modifier
            .fillMaxWidth()
            .background(Color.Black)
            .then(
                if (message.isMine) Modifier
                else Modifier.combinedClickable(
                    onClick = {},
                    onLongClick = { menuOpen = true },
                    onLongClickLabel = longPressLabel,
                ),
            )
    ) {
        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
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
