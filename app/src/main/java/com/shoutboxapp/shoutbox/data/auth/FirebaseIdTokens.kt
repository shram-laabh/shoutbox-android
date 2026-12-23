package com.shoutboxapp.shoutbox.data.auth

import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.tasks.await
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The Firebase side of login: who is signed in with Firebase Phone Auth, and their ID token, which
 * the backend checks in `userAuth`. [FirebaseAuthIdTokens] is the real one; tests use a fake.
 */
interface FirebaseIdTokens {
    /** Whether someone is signed in with Firebase on this phone (it remembers across launches). */
    val isSignedIn: Boolean

    /**
     * The signed-in user's ID token, or null if nobody is signed in with Firebase.
     * Throws if Firebase can't be reached (worth retrying).
     */
    suspend fun idToken(): String?

    fun signOut()
}

@Singleton
class FirebaseAuthIdTokens @Inject constructor() : FirebaseIdTokens {
    private val auth get() = FirebaseAuth.getInstance()

    // forceRefresh = false: Firebase reuses the cached token while it's valid (1 hour) and fetches a
    // new one, without SMS, once it isn't. The backend checks expiry itself.
    override val isSignedIn: Boolean get() = auth.currentUser != null

    override suspend fun idToken(): String? =
        auth.currentUser?.getIdToken(false)?.await()?.token

    override fun signOut() = auth.signOut()
}
