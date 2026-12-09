package com.shoutboxapp.shoutbox

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import com.shoutboxapp.shoutbox.data.ShoutRepository
import com.shoutboxapp.shoutbox.data.local.NotificationDao
import com.shoutboxapp.shoutbox.data.local.NotificationEntity
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.runBlocking
import javax.inject.Inject

@AndroidEntryPoint
class PushNotificationService : FirebaseMessagingService() {
    @Inject lateinit var messageDao: NotificationDao
    // The same single ShoutRepository the chat screen uses (it is @Singleton), so a new token
    // reaches the live connection.
    @Inject lateinit var shoutRepository: ShoutRepository

    override fun onMessageReceived(remoteMessage: RemoteMessage) {
        super.onMessageReceived(remoteMessage)
        // Handle FCM notification
        Log.d("FCM_svc", "Got Message")
        val notification = remoteMessage.notification
        if (remoteMessage.data.isNotEmpty()) {
            val data = remoteMessage.data
            saveDataToRoom(data["user"], data["body"], data["distance"])
            Log.d("PushNotf", "${data["nearbyusers"]}")
        }
        if (notification != null) {
            Log.d("FCM_svc", "Message Notification Body: ${notification.title} ${notification.body}")
            sendNotification(notification.title, notification.body)
        }
    }

    // Firebase calls onMessageReceived on a background thread, so blocking here briefly is fine.
    private fun saveDataToRoom(title: String?, body: String?, distance: String?) {
        if (title == null || body == null) return
        val entity = NotificationEntity(
            title = title,
            message = body,
            timestamp = System.currentTimeMillis(),
            distance = distance?.toDoubleOrNull() ?: 0.0,
        )
        runBlocking { messageDao.insert(entity) }
    }
    override fun onNewToken(token: String) {
        super.onNewToken(token)
        Log.d("FCM_svc", "On New Token")
        shoutRepository.onNewFcmToken(token)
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

