package com.shoutboxapp.shoutbox

import android.app.Application
import android.content.Context
import androidx.test.runner.AndroidJUnitRunner
import dagger.hilt.android.testing.HiltTestApplication

/**
 * Runs instrumented tests in [HiltTestApplication] instead of ShoutboxApp, so `@TestInstallIn` modules
 * (testing/TestModules.kt) can replace the server, database, Firebase and location with fakes.
 */
class HiltTestRunner : AndroidJUnitRunner() {
    override fun newApplication(cl: ClassLoader?, className: String?, context: Context?): Application =
        super.newApplication(cl, HiltTestApplication::class.java.name, context)
}
