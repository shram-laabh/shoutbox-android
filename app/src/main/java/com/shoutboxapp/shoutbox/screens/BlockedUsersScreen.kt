package com.shoutboxapp.shoutbox.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.shoutboxapp.shoutbox.R
import com.shoutboxapp.shoutbox.data.local.BlockedUserEntity
import com.shoutboxapp.shoutbox.viewmodels.BlockedUsersViewModel

/** Everyone I blocked (personal block, kept on this phone), with Unblock. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BlockedUsersScreen(onBack: () -> Unit, viewModel: BlockedUsersViewModel = hiltViewModel()) {
    val blocked by viewModel.blocked.collectAsStateWithLifecycle()
    Scaffold(
        modifier = Modifier.testTag("BlockedUsersScreen"),
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            painterResource(R.drawable.ic_arrow_back),
                            contentDescription = stringResource(R.string.chat_back),
                            tint = Color.White,
                        )
                    }
                },
                title = { Text(stringResource(R.string.blocked_title), color = Color.Green) },
                colors = TopAppBarDefaults.topAppBarColors(Color.Black),
            )
        },
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding).padding(16.dp)) {
            Text(
                stringResource(R.string.blocked_explain),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            when {
                blocked == null -> Unit
                blocked!!.isEmpty() -> Text(
                    stringResource(R.string.blocked_none),
                    modifier = Modifier.padding(top = 24.dp).testTag("BlockedNone"),
                )
                else -> LazyColumn(modifier = Modifier.padding(top = 8.dp).testTag("BlockedList")) {
                    items(blocked!!, key = { it.userId }) { user ->
                        BlockedRow(user, onUnblock = { viewModel.unblock(user.userId) })
                        HorizontalDivider()
                    }
                }
            }
        }
    }
}

@Composable
private fun BlockedRow(user: BlockedUserEntity, onUnblock: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(user.username, style = MaterialTheme.typography.titleMedium)
        TextButton(onClick = onUnblock, modifier = Modifier.testTag("Unblock-${user.username}")) {
            Text(stringResource(R.string.blocked_unblock))
        }
    }
}
