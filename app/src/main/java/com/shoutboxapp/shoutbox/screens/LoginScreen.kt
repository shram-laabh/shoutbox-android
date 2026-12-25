package com.shoutboxapp.shoutbox.screens

import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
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
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.shoutboxapp.shoutbox.R
import com.shoutboxapp.shoutbox.data.auth.COUNTRY_CODE
import com.shoutboxapp.shoutbox.viewmodels.LoginStep
import com.shoutboxapp.shoutbox.viewmodels.LoginUiState
import com.shoutboxapp.shoutbox.viewmodels.LoginViewModel

/**
 * Phone number → SMS code → "Signing you in…". One screen with three steps, so the number and
 * the Firebase verification survive going back and forth between them.
 */
@Composable
fun LoginScreen(viewModel: LoginViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    // Firebase needs the activity in case it shows a robot check (reCAPTCHA).
    val activity = LocalActivity.current

    // On the code step, Back returns to the number instead of leaving the app.
    BackHandler(enabled = state.step == LoginStep.CODE) { viewModel.changeNumber() }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .imePadding()
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        when (state.step) {
            LoginStep.PHONE -> PhoneStep(
                state = state,
                onPhoneChange = viewModel::onPhoneChange,
                onSend = { activity?.let(viewModel::sendCode) },
            )
            LoginStep.CODE -> CodeStep(
                state = state,
                onCodeChange = viewModel::onCodeChange,
                onVerify = viewModel::verifyCode,
                onResend = { activity?.let(viewModel::resendCode) },
                onChangeNumber = viewModel::changeNumber,
            )
            LoginStep.FINISHING -> FinishingStep(state = state, onRetry = viewModel::retryFinish)
        }
    }
}

@Composable
private fun PhoneStep(state: LoginUiState, onPhoneChange: (String) -> Unit, onSend: () -> Unit) {
    Title(stringResource(R.string.login_title))
    OutlinedTextField(
        value = state.phoneDigits,
        onValueChange = onPhoneChange,
        label = { Text(stringResource(R.string.login_phone_label)) },
        prefix = { Text("$COUNTRY_CODE ") },
        singleLine = true,
        enabled = !state.busy,
        isError = state.error != null,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { if (state.canSendCode) onSend() }),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("PhoneField"),
    )
    Hint(stringResource(R.string.login_phone_hint))
    ErrorText(state.error)
    Spacer(Modifier.height(16.dp))
    BusyButton(stringResource(R.string.login_send_code), busy = state.busy, enabled = state.canSendCode, onClick = onSend, tag = "SendCodeButton")
    LegalNotice()
}

@Composable
private fun CodeStep(
    state: LoginUiState,
    onCodeChange: (String) -> Unit,
    onVerify: () -> Unit,
    onResend: () -> Unit,
    onChangeNumber: () -> Unit,
) {
    Title(stringResource(R.string.login_code_title))
    Hint(stringResource(R.string.login_code_sent_to, state.fullNumber))
    Spacer(Modifier.height(8.dp))
    OutlinedTextField(
        value = state.code,
        onValueChange = onCodeChange,
        label = { Text(stringResource(R.string.login_code_label)) },
        singleLine = true,
        enabled = !state.busy,
        isError = state.error != null,
        // On most phones Firebase reads the SMS itself and signs in without the user typing anything.
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { if (state.canVerify) onVerify() }),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("CodeField"),
    )
    ErrorText(state.error)
    Spacer(Modifier.height(16.dp))
    BusyButton(stringResource(R.string.login_verify), busy = state.busy, enabled = state.canVerify, onClick = onVerify, tag = "VerifyButton")
    TextButton(onClick = onResend, enabled = state.canResend) {
        Text(
            if (state.resendInSeconds > 0) stringResource(R.string.login_resend_in, state.resendInSeconds)
            else stringResource(R.string.login_resend),
        )
    }
    TextButton(onClick = onChangeNumber, enabled = !state.busy) {
        Text(stringResource(R.string.login_change_number))
    }
}

@Composable
private fun FinishingStep(state: LoginUiState, onRetry: () -> Unit) {
    if (state.busy) {
        CircularProgressIndicator()
        Spacer(Modifier.height(16.dp))
        Text(stringResource(R.string.login_finishing))
    } else {
        ErrorText(state.error)
        Spacer(Modifier.height(16.dp))
        Button(onClick = onRetry) { Text(stringResource(R.string.login_retry)) }
    }
}

// ---- Small shared pieces (also used by UsernameScreen) ----

@Composable
internal fun Title(text: String) {
    Text(text, style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
    Spacer(Modifier.height(24.dp))
}

@Composable
internal fun Hint(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        textAlign = TextAlign.Center,
        modifier = Modifier.padding(top = 8.dp),
    )
}

@Composable
internal fun ErrorText(error: Int?) {
    if (error == null) return
    Text(
        stringResource(error),
        color = MaterialTheme.colorScheme.error,
        style = MaterialTheme.typography.bodyMedium,
        textAlign = TextAlign.Center,
        modifier = Modifier
            .padding(top = 8.dp)
            .testTag("ErrorText"),
    )
}

/** A full-width button that shows a spinner instead of its label while [busy]. */
@Composable
internal fun BusyButton(label: String, busy: Boolean, enabled: Boolean, onClick: () -> Unit, tag: String) {
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier
            .fillMaxWidth()
            .testTag(tag),
    ) {
        if (busy) CircularProgressIndicator(modifier = Modifier.height(20.dp)) else Text(label)
    }
}
