package com.shoutboxapp.shoutbox.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.shoutboxapp.shoutbox.R
import com.shoutboxapp.shoutbox.viewmodels.UsernameViewModel

/** Shown once, after the first login: pick the permanent username. */
@Composable
fun UsernameScreen(viewModel: UsernameViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val connected by viewModel.isConnected.collectAsStateWithLifecycle()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .imePadding()
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Title(stringResource(R.string.username_title))
        Hint(stringResource(R.string.username_body))
        Spacer(Modifier.height(16.dp))
        OutlinedTextField(
            value = state.username,
            onValueChange = viewModel::onUsernameChange,
            label = { Text(stringResource(R.string.username_label)) },
            supportingText = { Text(stringResource(R.string.username_rules)) },
            singleLine = true,
            enabled = !state.busy,
            isError = state.error != null,
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.None,
                autoCorrectEnabled = false,
                imeAction = ImeAction.Done,
            ),
            keyboardActions = KeyboardActions(onDone = { if (connected) viewModel.submit() }),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("UsernameField"),
        )
        ErrorText(state.error)
        Spacer(Modifier.height(16.dp))
        BusyButton(
            label = stringResource(if (connected) R.string.username_continue else R.string.username_waiting),
            busy = state.busy,
            enabled = connected && !state.busy && state.username.isNotEmpty(),
            onClick = viewModel::submit,
            tag = "UsernameContinueButton",
        )
    }

    if (state.confirming) {
        AlertDialog(
            onDismissRequest = viewModel::cancelConfirm,
            title = { Text(stringResource(R.string.username_confirm_title, state.username)) },
            text = { Text(stringResource(R.string.username_confirm_body)) },
            confirmButton = {
                TextButton(onClick = viewModel::confirm, modifier = Modifier.testTag("UsernameConfirmButton")) { Text(stringResource(R.string.username_confirm_yes)) }
            },
            dismissButton = {
                TextButton(onClick = viewModel::cancelConfirm) { Text(stringResource(R.string.username_confirm_no)) }
            },
        )
    }
}
