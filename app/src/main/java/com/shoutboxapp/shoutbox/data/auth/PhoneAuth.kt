package com.shoutboxapp.shoutbox.data.auth

import android.app.Activity
import android.util.Log
import com.google.firebase.FirebaseException
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.FirebaseTooManyRequestsException
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.PhoneAuthCredential
import com.google.firebase.auth.PhoneAuthOptions
import com.google.firebase.auth.PhoneAuthProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

private const val TAG = "PhoneAuth"

/** How long Firebase waits to read the SMS by itself; also the wait before "Resend code". */
const val CODE_TIMEOUT_SECONDS = 60L

/** What happens after asking Firebase to send a code. */
sealed interface PhoneAuthEvent {
    /** The SMS is on its way; ask the user for the code. */
    data object CodeSent : PhoneAuthEvent

    /** Signed in with Firebase: the number was verified (by the code, or by Firebase on its own). */
    data object SignedIn : PhoneAuthEvent

    data class Failed(val error: PhoneAuthError) : PhoneAuthEvent
}

enum class PhoneAuthError { INVALID_NUMBER, TOO_MANY_REQUESTS, WRONG_CODE, CODE_EXPIRED, NETWORK, OTHER }

/**
 * Phone number + SMS code sign-in with Firebase. [FirebasePhoneAuth] is the real one.
 * After [PhoneAuthEvent.SignedIn], [SessionManager.completeSignIn] logs in to our backend.
 */
interface PhoneAuth {
    /**
     * Asks Firebase to text a code to [phoneNumber] (international format, e.g. +919876543210).
     * Firebase needs the [activity] in case it has to show a "are you a robot" check.
     * Events arrive on the flow until it's cancelled. With [resend], the same number gets a new code.
     */
    fun sendCode(activity: Activity, phoneNumber: String, resend: Boolean): Flow<PhoneAuthEvent>

    /** Signs in with the code the user typed. Returns [PhoneAuthEvent.SignedIn] or [PhoneAuthEvent.Failed]. */
    suspend fun verifyCode(code: String): PhoneAuthEvent
}

@Singleton
class FirebasePhoneAuth @Inject constructor() : PhoneAuth {
    private val auth get() = FirebaseAuth.getInstance()

    // From the last onCodeSent: which verification the typed code belongs to, and the token that
    // lets "Resend code" go to the same number without starting over.
    @Volatile private var verificationId: String? = null
    @Volatile private var resendToken: PhoneAuthProvider.ForceResendingToken? = null

    override fun sendCode(activity: Activity, phoneNumber: String, resend: Boolean): Flow<PhoneAuthEvent> = callbackFlow {
        val callbacks = object : PhoneAuthProvider.OnVerificationStateChangedCallbacks() {
            override fun onCodeSent(id: String, token: PhoneAuthProvider.ForceResendingToken) {
                verificationId = id
                resendToken = token
                trySend(PhoneAuthEvent.CodeSent)
            }

            // Called when Firebase verifies the number without the user typing the code: on some
            // phones instantly, or by reading the incoming SMS itself.
            override fun onVerificationCompleted(credential: PhoneAuthCredential) {
                launch { trySend(signIn(credential)) }
            }

            override fun onVerificationFailed(e: FirebaseException) {
                Log.w(TAG, "Verification failed", e)
                trySend(PhoneAuthEvent.Failed(e.toError(whileSendingCode = true)))
            }
        }
        val options = PhoneAuthOptions.newBuilder(auth)
            .setPhoneNumber(phoneNumber)
            .setTimeout(CODE_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .setActivity(activity)
            .setCallbacks(callbacks)
        if (resend) resendToken?.let { options.setForceResendingToken(it) }
        PhoneAuthProvider.verifyPhoneNumber(options.build())
        awaitClose { }
    }

    override suspend fun verifyCode(code: String): PhoneAuthEvent {
        val id = verificationId ?: return PhoneAuthEvent.Failed(PhoneAuthError.CODE_EXPIRED)
        return signIn(PhoneAuthProvider.getCredential(id, code))
    }

    private suspend fun signIn(credential: PhoneAuthCredential): PhoneAuthEvent = try {
        auth.signInWithCredential(credential).await()
        verificationId = null
        resendToken = null
        PhoneAuthEvent.SignedIn
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w(TAG, "Sign-in with the code failed", e)
        PhoneAuthEvent.Failed(e.toError(whileSendingCode = false))
    }

    private fun Exception.toError(whileSendingCode: Boolean): PhoneAuthError = when (this) {
        is FirebaseAuthInvalidCredentialsException -> when {
            whileSendingCode -> PhoneAuthError.INVALID_NUMBER
            errorCode == "ERROR_SESSION_EXPIRED" -> PhoneAuthError.CODE_EXPIRED
            else -> PhoneAuthError.WRONG_CODE
        }
        is FirebaseTooManyRequestsException -> PhoneAuthError.TOO_MANY_REQUESTS
        is FirebaseNetworkException -> PhoneAuthError.NETWORK
        else -> PhoneAuthError.OTHER
    }
}
