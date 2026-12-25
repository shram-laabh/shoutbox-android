package com.shoutboxapp.shoutbox.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.ui.platform.LocalUriHandler
import com.shoutboxapp.shoutbox.viewmodels.DeleteAccountUi
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.shoutboxapp.shoutbox.R
import com.shoutboxapp.shoutbox.data.ConnectionStatus
import com.shoutboxapp.shoutbox.data.local.ChannelEntity
import com.shoutboxapp.shoutbox.screenstates.ChannelListState
import com.shoutboxapp.shoutbox.screenstates.ChannelRow
import com.shoutboxapp.shoutbox.screenstates.PreviousZone
import com.shoutboxapp.shoutbox.viewmodels.ChannelListViewModel
import com.shoutboxapp.shoutbox.viewmodels.CreateChannelState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** The home screen: the channels of the area the user is in, then earlier areas (read only). */
@Composable
fun ChannelListScreen(
    connection: ConnectionStatus,
    onOpenChannel: (String) -> Unit,
    onLogout: () -> Unit,
    onBlockedUsers: () -> Unit,
    deleteAccount: DeleteAccountUi = DeleteAccountUi(),
    onDeleteAccount: () -> Unit = {},
    onDeleteAccountDone: () -> Unit = {},
    viewModel: ChannelListViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val create by viewModel.create.collectAsStateWithLifecycle()
    val created by viewModel.created.collectAsStateWithLifecycle()

    created?.let { channelId ->
        LaunchedEffect(channelId) {
            viewModel.onCreatedOpened()
            onOpenChannel(channelId)
        }
    }

    ChannelListContent(
        state, onOpenChannel, onLogout, onNewChannel = viewModel::openCreate, onBlockedUsers = onBlockedUsers,
        connection = connection,
        deleteAccount = deleteAccount, onDeleteAccount = onDeleteAccount, onDeleteAccountDone = onDeleteAccountDone,
    )

    create?.let { dialog ->
        CreateChannelDialog(
            dialog,
            onNameChange = viewModel::onNameChange,
            onCreate = viewModel::submitCreate,
            onCancel = viewModel::cancelCreate,
        )
    }
}

@Composable
private fun CreateChannelDialog(
    state: CreateChannelState,
    onNameChange: (String) -> Unit,
    onCreate: () -> Unit,
    onCancel: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text(stringResource(R.string.channels_new)) },
        text = {
            Column {
                OutlinedTextField(
                    value = state.name,
                    onValueChange = onNameChange,
                    label = { Text(stringResource(R.string.channels_new_label)) },
                    singleLine = true,
                    enabled = !state.busy,
                    isError = state.error != null,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { onCreate() }),
                    modifier = Modifier.fillMaxWidth().testTag("ChannelNameField"),
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    state.error?.let { stringResource(it) } ?: stringResource(R.string.channels_new_rules),
                    fontSize = 13.sp,
                    color = if (state.error != null) MaterialTheme.colorScheme.error
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onCreate, enabled = state.canSubmit, modifier = Modifier.testTag("CreateChannelButton")) {
                Text(stringResource(R.string.channels_new_create))
            }
        },
        dismissButton = {
            TextButton(onClick = onCancel, enabled = !state.busy) { Text(stringResource(R.string.cancel)) }
        },
    )
}

/** The screen itself, without the ViewModel, so it can be previewed. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChannelListContent(
    state: ChannelListState,
    onOpenChannel: (String) -> Unit,
    onLogout: () -> Unit,
    onNewChannel: () -> Unit = {},
    onBlockedUsers: () -> Unit = {},
    connection: ConnectionStatus = ConnectionStatus.ONLINE,
    deleteAccount: DeleteAccountUi = DeleteAccountUi(),
    onDeleteAccount: () -> Unit = {},
    onDeleteAccountDone: () -> Unit = {},
) {
    var confirmLogout by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    val uriHandler = LocalUriHandler.current
    var menuOpen by remember { mutableStateOf(false) }
    Scaffold(
        modifier = Modifier.testTag("ChannelListScreen"),
        topBar = {
            Column {
            TopAppBar(
                title = {
                    Text(
                        state.zoneName ?: stringResource(R.string.chat_title),
                        color = Color.Green,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                colors = TopAppBarDefaults.topAppBarColors(Color.Black),
                actions = {
                    if (state.hasZone && state.isConnected) {
                        IconButton(onClick = onNewChannel, modifier = Modifier.testTag("NewChannelButton")) {
                            Icon(
                                painterResource(R.drawable.ic_add),
                                contentDescription = stringResource(R.string.channels_new),
                                tint = Color.White,
                            )
                        }
                    }
                    IconButton(onClick = { menuOpen = true }, modifier = Modifier.testTag("ListMenu")) {
                        Icon(
                            painterResource(R.drawable.ic_more_vert),
                            contentDescription = stringResource(R.string.channels_menu),
                            tint = Color.White,
                        )
                    }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.blocked_title)) },
                            onClick = { menuOpen = false; onBlockedUsers() },
                            modifier = Modifier.testTag("MenuBlockedUsers"),
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.legal_privacy)) },
                            onClick = { menuOpen = false; uriHandler.openUri(LegalLinks.PRIVACY) },
                            modifier = Modifier.testTag("MenuPrivacy"),
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.legal_terms)) },
                            onClick = { menuOpen = false; uriHandler.openUri(LegalLinks.TERMS) },
                            modifier = Modifier.testTag("MenuTerms"),
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.chat_logout)) },
                            onClick = { menuOpen = false; confirmLogout = true },
                            modifier = Modifier.testTag("LogoutButton"),
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.delete_account), color = MaterialTheme.colorScheme.error) },
                            onClick = { menuOpen = false; confirmDelete = true },
                            modifier = Modifier.testTag("MenuDeleteAccount"),
                        )
                    }
                },
            )
            ConnectionBanner(connection)
            }
        },
    ) { padding ->
        LazyColumn(modifier = Modifier.fillMaxSize().padding(padding)) {
            if (!state.hasZone) {
                item { Note(stringResource(R.string.channels_finding_zone)) }
            }
            items(state.channels, key = { it.channelId }) { row ->
                ChannelRowItem(row, onClick = { onOpenChannel(row.channelId) })
                HorizontalDivider()
            }
            if (state.hasZone && state.channels.none { !it.isDefault }) {
                item { Note(stringResource(R.string.channels_none_custom)) }
            }
            if (state.previous.isNotEmpty()) {
                item {
                    Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 24.dp, bottom = 4.dp)) {
                        Text(stringResource(R.string.channels_previous), fontWeight = FontWeight.Bold, fontSize = 18.sp)
                        Text(
                            stringResource(R.string.channels_previous_hint),
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                state.previous.forEach { zone ->
                    items(zone.channels, key = { "prev-" + it.channelId }) { row ->
                        ChannelRowItem(row, onClick = { onOpenChannel(row.channelId) }, earlierSeenAt = zone.lastSeenAt ?: 0)
                        HorizontalDivider()
                    }
                }
            }
        }
    }

    if (confirmDelete || deleteAccount.busy || deleteAccount.error != null) {
        val close = { confirmDelete = false; onDeleteAccountDone() }
        AlertDialog(
            onDismissRequest = { if (!deleteAccount.busy) close() },
            title = { Text(stringResource(R.string.delete_account_title)) },
            text = {
                Column {
                    Text(stringResource(R.string.delete_account_body))
                    deleteAccount.error?.let {
                        Text(
                            stringResource(it),
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.padding(top = 12.dp).testTag("DeleteAccountError"),
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = onDeleteAccount,
                    enabled = !deleteAccount.busy,
                    modifier = Modifier.testTag("DeleteAccountConfirm"),
                ) {
                    if (deleteAccount.busy) CircularProgressIndicator(Modifier.size(20.dp))
                    else Text(stringResource(R.string.delete_account_confirm), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = close, enabled = !deleteAccount.busy) { Text(stringResource(R.string.cancel)) }
            },
        )
    }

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
private fun Note(text: String) {
    Text(
        text,
        modifier = Modifier.fillMaxWidth().padding(16.dp),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun ChannelRowItem(row: ChannelRow, onClick: () -> Unit, earlierSeenAt: Long? = null) {
    val dimmed = earlierSeenAt != null
    val title = if (row.isDefault) row.name ?: stringResource(R.string.chat_title) else row.name.orEmpty()
    val details = buildList {
        when {
            // Once a channel is gone, who ran it no longer matters.
            row.removed != null -> Unit
            row.isDefault && earlierSeenAt != null -> add(
                if (earlierSeenAt > 0) {
                    stringResource(R.string.channels_earlier_area_seen, formatDay(earlierSeenAt))
                } else {
                    stringResource(R.string.channels_earlier_area)
                },
            )
            row.isDefault -> add(stringResource(R.string.channels_default_subtitle))
            row.isCreator && row.creatorPromoted -> add(stringResource(R.string.channels_you_took_over))
            row.isCreator -> add(stringResource(R.string.channels_you_created))
            row.creatorUsername != null -> add(stringResource(R.string.channels_created_by, row.creatorUsername))
        }
        if (!row.isDefault && row.joined && !row.isCreator && row.removed == null) add(stringResource(R.string.channels_joined))
        when (row.removed) {
            null -> if (row.removedFromChannel) add(stringResource(R.string.channels_removed_you))
            ChannelEntity.REMOVED_DELETED -> add(stringResource(R.string.channels_deleted))
            ChannelEntity.REMOVED_EXPIRED -> add(stringResource(R.string.channels_expired))
            else -> add(stringResource(R.string.channels_gone))
        }
    }.joinToString(" · ")
    val faded = dimmed || row.removed != null
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .testTag("Channel-${row.channelId}"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                title,
                fontSize = 18.sp,
                fontWeight = if (row.isDefault) FontWeight.Bold else FontWeight.Normal,
                color = if (faded) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (details.isNotEmpty()) {
                Text(details, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        // The count of a removed or earlier channel would be out of date.
        if (!faded && row.memberCount > 0) {
            Spacer(Modifier.width(8.dp))
            Text(
                pluralStringResource(R.plurals.channels_members, row.memberCount, row.memberCount),
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private fun formatDay(time: Long): String =
    SimpleDateFormat("d MMM, HH:mm", Locale.getDefault()).format(Date(time))

@Preview(showBackground = true)
@Composable
fun ChannelListPreview() {
    ChannelListContent(
        ChannelListState(
            zoneName = "IIT Delhi Main Building",
            hasZone = true,
            isConnected = true,
            channels = listOf(
                ChannelRow("d7.0", true, "IIT Delhi Main Building", 40, true, false, null, false, null),
                ChannelRow("c12", false, "Cricket tonight", 12, true, false, "chaiwala42", false, null),
                ChannelRow("c11", false, "Lost and found", 3, true, true, "asha", true, null),
                ChannelRow("c10", false, "Chai break", 5, false, false, "ravi", false, null),
            ),
            previous = listOf(
                PreviousZone(
                    "872a1072bffffff", null, 0,
                    listOf(ChannelRow("872a1072bffffff.0", true, null, 0, true, false, null, false, null)),
                ),
            ),
        ),
        onOpenChannel = {},
        onLogout = {},
    )
}
