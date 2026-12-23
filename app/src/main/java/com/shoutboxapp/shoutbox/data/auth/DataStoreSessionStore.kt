package com.shoutboxapp.shoutbox.data.auth

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import android.util.Log
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.first
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.inject.Inject
import javax.inject.Singleton

private const val TAG = "SessionStore"

/**
 * The file is `files/datastore/session.preferences_pb`; res/xml/backup_rules.xml and
 * data_extraction_rules.xml keep it out of backups, because the key that decrypts the token never
 * leaves this phone.
 */
private val Context.sessionDataStore: DataStore<Preferences> by preferencesDataStore(name = "session")

private val ACCESS_TOKEN = stringPreferencesKey("access_token_encrypted")
private val USER_ID = stringPreferencesKey("user_id")
private val USERNAME = stringPreferencesKey("username")

/**
 * Keeps the session in a DataStore file (Android's recommended replacement for SharedPreferences).
 * The access token is encrypted with a key held by the Android Keystore, which stays inside the
 * phone's secure hardware where there is some and can't be copied out of the app.
 */
@Singleton
class DataStoreSessionStore @Inject constructor(
    @ApplicationContext private val context: Context,
) : SessionStore {
    private val cipher = KeystoreCipher("shoutbox_session")

    override suspend fun read(): StoredSession? {
        val prefs = context.sessionDataStore.data.first()
        val encrypted = prefs[ACCESS_TOKEN] ?: return null
        val userId = prefs[USER_ID] ?: return null
        val token = cipher.decrypt(encrypted) ?: run {
            // E.g. the key was lost. Without the token the rest is no use; log in again.
            Log.w(TAG, "Can't decrypt the saved access token; forgetting the session")
            clear()
            return null
        }
        return StoredSession(accessToken = token, userId = userId, username = prefs[USERNAME])
    }

    override suspend fun save(session: StoredSession) {
        val encrypted = cipher.encrypt(session.accessToken)
        context.sessionDataStore.edit { prefs ->
            prefs[ACCESS_TOKEN] = encrypted
            prefs[USER_ID] = session.userId
            if (session.username != null) prefs[USERNAME] = session.username else prefs.remove(USERNAME)
        }
    }

    override suspend fun clear() {
        context.sessionDataStore.edit { it.clear() }
    }
}

/** AES-GCM with a key that lives in the Android Keystore under [alias]. Output is Base64 of IV + ciphertext. */
private class KeystoreCipher(private val alias: String) {

    fun encrypt(plain: String): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val iv = cipher.iv // the Keystore picks a fresh random IV each time
        val sealed = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        return Base64.encodeToString(iv + sealed, Base64.NO_WRAP)
    }

    /** null if [encoded] can't be decrypted (wrong key, damaged data). */
    fun decrypt(encoded: String): String? = try {
        val bytes = Base64.decode(encoded, Base64.NO_WRAP)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(TAG_BITS, bytes, 0, IV_BYTES))
        String(cipher.doFinal(bytes, IV_BYTES, bytes.size - IV_BYTES), Charsets.UTF_8)
    } catch (e: Exception) {
        Log.w(TAG, "Decrypt failed", e)
        null
    }

    private fun key(): SecretKey {
        val keyStore = KeyStore.getInstance(KEYSTORE).apply { load(null) }
        (keyStore.getKey(alias, null) as SecretKey?)?.let { return it }
        val spec = KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE).run {
            init(spec)
            generateKey()
        }
    }

    private companion object {
        const val KEYSTORE = "AndroidKeyStore"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val IV_BYTES = 12
        const val TAG_BITS = 128
    }
}
