package com.shoutboxapp.shoutbox

import android.app.Application
import com.shoutboxapp.shoutbox.data.ChatRepository
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject

/** Application entry point. `@HiltAndroidApp` sets up dependency injection for the whole app. */
@HiltAndroidApp
class ShoutboxApp : Application() {
    // Asking for it here creates it when the app starts, so it is already saving incoming messages
    // before any screen needs them.
    @Inject lateinit var chatRepository: ChatRepository
}
