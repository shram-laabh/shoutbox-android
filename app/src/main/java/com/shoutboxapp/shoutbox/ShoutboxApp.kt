package com.shoutboxapp.shoutbox

import android.app.Application
import dagger.hilt.android.HiltAndroidApp

/** Application entry point. `@HiltAndroidApp` sets up dependency injection for the whole app. */
@HiltAndroidApp
class ShoutboxApp : Application()
