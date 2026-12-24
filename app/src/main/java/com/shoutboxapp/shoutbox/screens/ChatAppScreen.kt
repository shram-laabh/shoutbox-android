package com.shoutboxapp.shoutbox.screens

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.material3.Button
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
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
import com.shoutboxapp.shoutbox.screenstates.ChatMessage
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
                            uiState.access != ChannelAccess.CAN_SEND -> null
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
            )
        },
        bottomBar = {
            val notice = uiState.access.noticeRes()
            if (notice != null) {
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
                    MessageBox(msg)
                }
            }
        }
    )
}

/** Why the user can't send here, or null if they can (or the zone isn't known yet: "Connecting…"). */
private fun ChannelAccess.noticeRes(): Int? = when (this) {
    ChannelAccess.CAN_SEND, ChannelAccess.UNKNOWN_ZONE -> null
    ChannelAccess.OLD_ZONE -> R.string.chat_readonly_old_zone
    ChannelAccess.DELETED -> R.string.chat_readonly_deleted
    ChannelAccess.EXPIRED -> R.string.chat_readonly_expired
    ChannelAccess.GONE -> R.string.chat_readonly_gone
    ChannelAccess.NOT_JOINED -> R.string.chat_readonly_not_joined
}

@Composable
fun MessageBox(message: ChatMessage) {
    ElevatedCard(
        colors = CardDefaults.cardColors(containerColor = Color.Black),
        modifier = Modifier
            .fillMaxWidth()
            .background(Color.Black)
    ) {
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
    MessageBox(ChatMessage("m1", "chaiwala42", "Hello from nearby!", System.currentTimeMillis(), isMine = false))
}
