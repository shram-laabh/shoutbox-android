package com.shoutboxapp.shoutbox

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import com.shoutboxapp.shoutbox.data.ChatRepository
import com.shoutboxapp.shoutbox.data.FcmTokenRepository
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.runBlocking
import javax.inject.Inject

@AndroidEntryPoint
class PushNotificationService : FirebaseMessagingService() {
    @Inject lateinit var chatRepository: ChatRepository
    @Inject lateinit var fcmTokens: FcmTokenRepository

    override fun onMessageReceived(remoteMessage: RemoteMessage) {
        super.onMessageReceived(remoteMessage)
        // Handle FCM notification
        Log.d("FCM_svc", "Got Message")
        val notification = remoteMessage.notification
        // The data part carries the message itself (wire-format.md); saving it by messageId means a
        // message that also arrives over the WebSocket isn't shown twice.
        if (remoteMessage.data.isNotEmpty()) {
            // Firebase calls onMessageReceived on a background thread, so blocking here briefly is fine.
            runBlocking { chatRepository.saveFromFcm(remoteMessage.data) }
        }
        if (notification != null) {
            Log.d("FCM_svc", "Message Notification Body: ${notification.title} ${notification.body}")
            sendNotification(notification.title, notification.body)
        }
    }

    override fun onNewToken(token: String) {
        super.onNewToken(token)
        Log.d("FCM_svc", "On New Token")
        // v1 re-registers with it; v2 sends updateFcmToken.
        fcmTokens.onNewToken(token)
    }
    private fun sendNotification(title: String?, message: String?) {
        val intent = Intent(this, MainActivity::class.java)
        intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP)
        val pendingIntent = PendingIntent.getActivity(this, 0, intent,
            PendingIntent.FLAG_ONE_SHOT or PendingIntent.FLAG_IMMUTABLE)

        Log.d("FCM_svc", "Send Notification")
        val channelId = "default_channel"
        val notificationBuilder = NotificationCompat.Builder(this, channelId)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(title)
            .setContentText(message)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)

        val notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(channelId, "Default Channel", NotificationManager.IMPORTANCE_DEFAULT)
            notificationManager.createNotificationChannel(channel)
        }

        notificationManager.notify(0, notificationBuilder.build())
    }
}

