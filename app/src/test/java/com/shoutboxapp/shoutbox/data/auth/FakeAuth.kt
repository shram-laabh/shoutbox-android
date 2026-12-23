package com.shoutboxapp.shoutbox.data.auth

/** Test stand-ins for the saved session and Firebase (no Android, no network). */
class FakeStore(var saved: StoredSession? = null) : SessionStore {
    override suspend fun read() = saved
    override suspend fun save(session: StoredSession) { saved = session }
    override suspend fun clear() { saved = null }
}

class FakeFirebase(var token: String? = "firebase-id-token") : FirebaseIdTokens {
    var signedOut = false
    var failWith: Exception? = null
    override val isSignedIn get() = token != null
    override suspend fun idToken(): String? {
        failWith?.let { throw it }
        return token
    }
    override fun signOut() {
        signedOut = true
        token = null
    }
}
