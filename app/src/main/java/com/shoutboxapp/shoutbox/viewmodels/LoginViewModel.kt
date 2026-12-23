package com.shoutboxapp.shoutbox.viewmodels

import android.app.Activity
import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.shoutboxapp.shoutbox.R
import com.shoutboxapp.shoutbox.data.auth.CODE_DIGITS
import com.shoutboxapp.shoutbox.data.auth.CODE_TIMEOUT_SECONDS
import com.shoutboxapp.shoutbox.data.auth.COUNTRY_CODE
import com.shoutboxapp.shoutbox.data.auth.FirebaseIdTokens
import com.shoutboxapp.shoutbox.data.auth.PhoneAuth
import com.shoutboxapp.shoutbox.data.auth.PhoneAuthError
import com.shoutboxapp.shoutbox.data.auth.PhoneAuthEvent
import com.shoutboxapp.shoutbox.data.auth.SessionManager
import com.shoutboxapp.shoutbox.data.auth.SignInResult
import com.shoutboxapp.shoutbox.data.auth.digitsOnly
import com.shoutboxapp.shoutbox.data.auth.isValidIndianMobile
import com.shoutboxapp.shoutbox.data.auth.phoneDigits
import com.shoutboxapp.shoutbox.data.remote.v2.ErrorCode
import com.shoutboxapp.shoutbox.data.remote.v2.V2Error
import com.shoutboxapp.shoutbox.data.remote.v2.messageRes
import com.shoutboxapp.shoutbox.location.LocationRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

enum class LoginStep {
    /** Type the phone number. */
    PHONE,

    /** Type the SMS code. */
    CODE,

    /** Firebase sign-in done; logging in to our server. */
    FINISHING,
}

data class LoginUiState(
    val step: LoginStep = LoginStep.PHONE,
    /** The 10 digits after +91. */
    val phoneDigits: String = "",
    val code: String = "",
    /** Waiting for Firebase or the server; buttons are disabled. */
    val busy: Boolean = false,
    @StringRes val error: Int? = null,
    /** Seconds until "Resend code" can be pressed; 0 = now. */
    val resendInSeconds: Int = 0,
) {
    val canSendCode: Boolean get() = !busy && isValidIndianMobile(phoneDigits)
    val canVerify: Boolean get() = !busy && code.length == CODE_DIGITS
    val canResend: Boolean get() = !busy && resendInSeconds == 0
    val fullNumber: String get() = "$COUNTRY_CODE $phoneDigits"
}

/**
 * The login screen's steps: phone number → SMS code (Firebase) → login to our server
 * ([SessionManager.completeSignIn]). When that succeeds the session becomes signed in and
 * MainActivity moves on to the username or chat screen by itself.
 */
@HiltViewModel
class LoginViewModel @Inject constructor(
    private val phoneAuth: PhoneAuth,
    private val firebase: FirebaseIdTokens,
    private val session: SessionManager,
    private val locations: LocationRepository,
) : ViewModel() {

    private val _state = MutableStateFlow(LoginUiState())
    val state: StateFlow<LoginUiState> = _state.asStateFlow()

    private var sendJob: Job? = null
    private var countdownJob: Job? = null

    init {
        // Signed in with Firebase but not with our server: the app was closed after the code was
        // accepted but before the server answered. Finish without another SMS.
        if (firebase.isSignedIn) finishSignIn()
    }

    fun onPhoneChange(input: String) {
        _state.update { it.copy(phoneDigits = phoneDigits(input), error = null) }
    }

    fun sendCode(activity: Activity) {
        if (!_state.value.canSendCode) return
        requestCode(activity, resend = false)
    }

    fun resendCode(activity: Activity) {
        if (!_state.value.canResend) return
        _state.update { it.copy(code = "") }
        requestCode(activity, resend = true)
    }

    fun onCodeChange(input: String) {
        val code = digitsOnly(input, CODE_DIGITS)
        _state.update { it.copy(code = code, error = null) }
        if (code.length == CODE_DIGITS) verifyCode() // no need to press the button
    }

    fun verifyCode() {
        if (!_state.value.canVerify) return
        _state.update { it.copy(busy = true, error = null) }
        viewModelScope.launch { onPhoneAuthEvent(phoneAuth.verifyCode(_state.value.code)) }
    }

    /** Back from the code step to the number. */
    fun changeNumber() {
        sendJob?.cancel()
        countdownJob?.cancel()
        _state.update { LoginUiState(phoneDigits = it.phoneDigits) }
    }

    /** Try the server login again after it failed (offline, no location, …). */
    fun retryFinish() = finishSignIn()

    private fun requestCode(activity: Activity, resend: Boolean) {
        _state.update { it.copy(busy = true, error = null) }
        sendJob?.cancel()
        sendJob = viewModelScope.launch {
            phoneAuth.sendCode(activity, COUNTRY_CODE + _state.value.phoneDigits, resend).collect(::onPhoneAuthEvent)
        }
    }

    private fun onPhoneAuthEvent(event: PhoneAuthEvent) {
        when (event) {
            PhoneAuthEvent.CodeSent -> {
                _state.update { it.copy(step = LoginStep.CODE, busy = false) }
                startResendCountdown()
            }
            PhoneAuthEvent.SignedIn -> finishSignIn()
            is PhoneAuthEvent.Failed -> _state.update {
                it.copy(
                    busy = false,
                    error = event.error.messageRes(),
                    // A wrong code is cleared so the next one can be typed straight away.
                    code = if (event.error == PhoneAuthError.WRONG_CODE) "" else it.code,
                )
            }
        }
    }

    private fun finishSignIn() {
        sendJob?.cancel() // Firebase is done; ignore any late events from it
        countdownJob?.cancel()
        _state.update { it.copy(step = LoginStep.FINISHING, busy = true, error = null) }
        viewModelScope.launch {
            locations.refresh() // the server needs a location to log in
            when (val result = session.completeSignIn()) {
                is SignInResult.Ok -> Unit // MainActivity moves on when the session is signed in
                SignInResult.NotSignedInToFirebase -> backToPhone(R.string.login_error_generic)
                SignInResult.FirebaseUnavailable -> failedFinishing(R.string.error_not_connected)
                SignInResult.NoLocation -> failedFinishing(R.string.login_error_no_location)
                is SignInResult.Failed -> {
                    val error = result.error
                    if (error is V2Error.Server && error.code == ErrorCode.FIREBASE_TOKEN_INVALID) {
                        backToPhone(error.messageRes()) // the session signed out of Firebase too
                    } else {
                        failedFinishing(error.messageRes())
                    }
                }
            }
        }
    }

    private fun failedFinishing(@StringRes error: Int) {
        _state.update { it.copy(step = LoginStep.FINISHING, busy = false, error = error) }
    }

    private fun backToPhone(@StringRes error: Int) {
        _state.update { LoginUiState(phoneDigits = it.phoneDigits, error = error) }
    }

    private fun startResendCountdown() {
        countdownJob?.cancel()
        countdownJob = viewModelScope.launch {
            for (left in CODE_TIMEOUT_SECONDS.toInt() downTo 0) {
                _state.update { it.copy(resendInSeconds = left) }
                if (left > 0) delay(1_000)
            }
        }
    }
}

@StringRes
fun PhoneAuthError.messageRes(): Int = when (this) {
    PhoneAuthError.INVALID_NUMBER -> R.string.login_error_invalid_number
    PhoneAuthError.TOO_MANY_REQUESTS -> R.string.login_error_too_many_requests
    PhoneAuthError.WRONG_CODE -> R.string.login_error_wrong_code
    PhoneAuthError.CODE_EXPIRED -> R.string.login_error_code_expired
    PhoneAuthError.NETWORK -> R.string.error_not_connected
    PhoneAuthError.OTHER -> R.string.login_error_generic
}
