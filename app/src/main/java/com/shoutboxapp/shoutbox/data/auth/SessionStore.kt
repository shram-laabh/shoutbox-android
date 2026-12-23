package com.shoutboxapp.shoutbox.data.auth

/** What the app remembers about the logged-in user between launches. */
data class StoredSession(
    /** The backend's access token (wire-format.md: opaque, valid 30 days, renewed on each `tokenAuth`). */
    val accessToken: String,
    val userId: String,
    /** null until the user has chosen one with `setUsername`. */
    val username: String?,
)

/** Saves the [StoredSession] on the phone. [DataStoreSessionStore] is the real one; tests use a fake. */
interface SessionStore {
    /** The saved session, or null if there is none (or it can no longer be read). */
    suspend fun read(): StoredSession?

    suspend fun save(session: StoredSession)

    suspend fun clear()
}
