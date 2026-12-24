package com.shoutboxapp.shoutbox

import android.app.Application
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import com.shoutboxapp.shoutbox.data.BlockRepository
import com.shoutboxapp.shoutbox.data.ChannelRepository
import com.shoutboxapp.shoutbox.data.ChatRepository
import com.shoutboxapp.shoutbox.data.auth.SessionManager
import com.shoutboxapp.shoutbox.notifications.MessageNotifications
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject

/** Application entry point. `@HiltAndroidApp` sets up dependency injection for the whole app. */
@HiltAndroidApp
class ShoutboxApp : Application() {
    // Asking for it here creates it when the app starts, so it is already saving incoming messages
    // before any screen needs them.
    @Inject lateinit var chatRepository: ChatRepository

    // Same for channels: it fetches the zone's channel list on every login and follows channel pushes.
    @Inject lateinit var channelRepository: ChannelRepository

    // And the block list: it is cleared on logout even if no screen asked for it.
    @Inject lateinit var blockRepository: BlockRepository

    @Inject lateinit var session: SessionManager

    override fun onCreate() {
        super.onCreate() // Hilt fills the @Inject fields here
        MessageNotifications.createChannel(this)

        // Connected only while the app is on screen. In the background the server sees us offline and
        // sends FCM pushes instead, so the user gets notifications (an open connection would get the
        // messages silently). ProcessLifecycleOwner waits a moment before "stopped", so turning the
        // phone doesn't reconnect.
        ProcessLifecycleOwner.get().lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) = session.start()
            override fun onStop(owner: LifecycleOwner) = session.stop()
        })
    }
}
