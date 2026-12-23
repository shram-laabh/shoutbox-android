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
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.shoutboxapp.shoutbox.R
import com.shoutboxapp.shoutbox.screenstates.ChatMessage
import com.shoutboxapp.shoutbox.viewmodels.ChatViewModel
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ChatAppScreen(onLogout: () -> Unit, viewModel: ChatViewModel = hiltViewModel()) {
    val uiState by viewModel.state.collectAsStateWithLifecycle()
    val draft by viewModel.draft.collectAsStateWithLifecycle()
    val error by viewModel.error.collectAsStateWithLifecycle()
    var confirmLogout by remember { mutableStateOf(false) }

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
                title = {
                    Column {
                        Text(stringResource(R.string.chat_title), color = Color.Green)
                        if (!uiState.isConnected) {
                            Text(
                                stringResource(R.string.chat_connecting),
                                color = Color.LightGray,
                                fontSize = 14.sp,
                                modifier = Modifier.testTag("ConnectingText"),
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(Color.Black),
                actions = {
                    TextButton(onClick = { confirmLogout = true }, modifier = Modifier.testTag("LogoutButton")) {
                        Text(stringResource(R.string.chat_logout), color = Color.White)
                    }
                },
            )
        },
        bottomBar = {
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
                    enabled = uiState.isConnected && !uiState.sending && draft.isNotBlank(),
                    modifier = Modifier.testTag("SendChatButton"),
                ) {
                    Text(stringResource(R.string.chat_send))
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

    if (confirmLogout) {
        AlertDialog(
            onDismissRequest = { confirmLogout = false },
            title = { Text(stringResource(R.string.chat_logout_confirm_title)) },
            text = { Text(stringResource(R.string.chat_logout_confirm_body)) },
            confirmButton = {
                TextButton(onClick = { confirmLogout = false; onLogout() }) { Text(stringResource(R.string.chat_logout)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmLogout = false }) { Text(stringResource(R.string.cancel)) }
            },
        )
    }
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
