package com.shoutboxapp.shoutbox.notifications

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import com.shoutboxapp.shoutbox.R

/**
 * The notification channel for new messages (the switch users see under the app's notification
 * settings). Android shows our FCM notifications in it by itself, while the app is in the
 * background; AndroidManifest.xml names it as Firebase's default channel, with ic_notification as
 * the icon.
 */
object MessageNotifications {
    /** Kept from older versions so existing installs keep the user's settings for it. */
    const val CHANNEL_ID = "default_channel"

    /** Creates the channel, or updates its name. Safe to call on every start. */
    fun createChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return // no channels before Android 8
        val channel = NotificationChannel(
            CHANNEL_ID,
            context.getString(R.string.notification_channel_messages),
            NotificationManager.IMPORTANCE_DEFAULT,
        )
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }
}
