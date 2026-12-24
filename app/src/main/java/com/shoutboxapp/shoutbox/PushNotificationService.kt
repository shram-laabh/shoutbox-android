package com.shoutboxapp.shoutbox

import android.util.Log
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import com.shoutboxapp.shoutbox.data.ChatRepository
import com.shoutboxapp.shoutbox.data.FcmTokenRepository
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.runBlocking
import javax.inject.Inject

private const val TAG = "PushNotificationService"

/**
 * Receives FCM pushes. The server sends them only while we're not connected (the app closes its
 * connection in the background), as two separate pushes per message (wire-format.md):
 *
 * - a **data** push with the message: it always comes here, even in the background, and is saved
 *   to Room, so the chat has it when the app opens;
 * - a **notification** push: in the background Android shows it by itself (channel and icon from
 *   AndroidManifest.xml) and tapping it opens the app. It only comes here while the app is open, and
 *   then the message is already in the chat on screen, so it's not shown.
 */
@AndroidEntryPoint
class PushNotificationService : FirebaseMessagingService() {
    @Inject lateinit var chatRepository: ChatRepository
    @Inject lateinit var fcmTokens: FcmTokenRepository

    override fun onMessageReceived(remoteMessage: RemoteMessage) {
        // The notification push's data (channelId, channelName: for a tap) has no "type" and isn't a message.
        if (remoteMessage.data["type"] == "message") {
            // Firebase calls this on a background thread, so blocking here briefly is fine.
            runBlocking { chatRepository.saveFromFcm(remoteMessage.data) }
        }
        if (remoteMessage.notification != null) {
            Log.d(TAG, "Notification while the app is open; the chat already shows the message")
        }
    }

    override fun onNewToken(token: String) {
        Log.d(TAG, "New FCM token")
        // Sent to the server with updateFcmToken (SessionManager).
        fcmTokens.onNewToken(token)
    }
}
