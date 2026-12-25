package com.shoutboxapp.shoutbox

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.navArgument
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.shoutboxapp.shoutbox.data.auth.SessionState
import com.shoutboxapp.shoutbox.location.LocationSource
import com.shoutboxapp.shoutbox.screens.BlockedUsersScreen
import com.shoutboxapp.shoutbox.screens.ChannelListScreen
import com.shoutboxapp.shoutbox.screens.ChatAppScreen
import com.shoutboxapp.shoutbox.screens.LaunchScreen
import com.shoutboxapp.shoutbox.screens.LoginScreen
import com.shoutboxapp.shoutbox.screens.UsernameScreen
import com.shoutboxapp.shoutbox.ui.theme.ShoutboxTheme
import com.shoutboxapp.shoutbox.viewmodels.ChatViewModel
import com.shoutboxapp.shoutbox.viewmodels.SessionViewModel
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

object Routes {
    const val LAUNCH = "launch"
    const val LOGIN = "login"
    const val USERNAME = "username"
    const val CHANNELS = "channels"

    /** The personal block list; part of the channel list's screens, like an open channel. */
    const val BLOCKED = "blocked"

    /** One channel's chat; the arguments are [ChatViewModel.CHANNEL_ID] and, optionally, [ChatViewModel.CHANNEL_NAME]. */
    const val CHANNEL = "channel/{${ChatViewModel.CHANNEL_ID}}?${ChatViewModel.CHANNEL_NAME}={${ChatViewModel.CHANNEL_NAME}}"

    /** [name] is shown until the channel is stored (a channel opened from a notification before the list arrived). */
    fun channel(channelId: String, name: String? = null): String =
        "channel/${Uri.encode(channelId)}" + (name?.let { "?${ChatViewModel.CHANNEL_NAME}=${Uri.encode(it)}" } ?: "")

    /** The screen for [state]: signed out → login, no username yet → username, else the channel list. */
    fun forSession(state: SessionState): String? = when (state) {
        SessionState.Loading -> null
        SessionState.SignedOut -> LOGIN
        is SessionState.SignedIn -> if (state.username == null) USERNAME else CHANNELS
    }

    /** Whether [route] is part of [target]'s screens (a channel's chat belongs to the channel list). */
    fun isWithin(route: String?, target: String): Boolean =
        route == target || (target == CHANNELS && (route == CHANNEL || route == BLOCKED))
}

/** `@AndroidEntryPoint` lets Hilt supply the ViewModels and the injected fields below. */
@OptIn(ExperimentalComposeUiApi::class)
@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    // `by viewModels()` keeps the same ViewModel across rotations.
    private val sessionViewModel: SessionViewModel by viewModels()

    @Inject lateinit var locationProvider: LocationSource


    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        val locationGranted = results[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            results[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        if (locationGranted) {
            Toast.makeText(this, "Location permission granted", Toast.LENGTH_SHORT).show()
            sessionViewModel.onLocationPermissionGranted()
        } else {
            Toast.makeText(this, "Location Permission Denied", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        if (savedInstanceState == null && !locationProvider.hasPermission()) {
            requestPermissions()
        }
        // Started by tapping a notification (not again after a rotation: the channel is already open).
        if (savedInstanceState == null) openChannelFrom(intent)

        setContent {
            ShoutboxTheme {
                Surface(
                    // Test tags become resource ids, so UI Automator (and adb's uiautomator dump) can find elements.
                    modifier = Modifier.fillMaxSize().semantics { testTagsAsResourceId = true },
                    color = MaterialTheme.colorScheme.background
                ) {
                    val navController = rememberNavController()
                    val connection by sessionViewModel.connection.collectAsStateWithLifecycle()
                    val deleteAccount by sessionViewModel.deleteAccount.collectAsStateWithLifecycle()
                    FollowSession(navController)
                    FollowNotificationTaps(navController)
                    NavHost(navController, startDestination = Routes.LAUNCH) {
                        composable(Routes.LAUNCH) { LaunchScreen() }
                        composable(Routes.LOGIN) { LoginScreen() }
                        composable(Routes.USERNAME) { UsernameScreen() }
                        composable(Routes.CHANNELS) {
                            ChannelListScreen(
                                connection = connection,
                                onOpenChannel = { navController.navigate(Routes.channel(it)) },
                                onLogout = sessionViewModel::logout,
                                onBlockedUsers = { navController.navigate(Routes.BLOCKED) },
                                deleteAccount = deleteAccount,
                                onDeleteAccount = sessionViewModel::deleteAccount,
                                onDeleteAccountDone = sessionViewModel::clearDeleteAccountError,
                            )
                        }
                        composable(Routes.BLOCKED) {
                            BlockedUsersScreen(onBack = { navController.popBackStack() })
                        }
                        composable(
                            Routes.CHANNEL,
                            arguments = listOf(
                                navArgument(ChatViewModel.CHANNEL_ID) { type = NavType.StringType },
                                navArgument(ChatViewModel.CHANNEL_NAME) {
                                    type = NavType.StringType
                                    nullable = true
                                    defaultValue = null
                                },
                            ),
                        ) {
                            ChatAppScreen(connection = connection, onBack = { navController.popBackStack() })
                        }
                    }
                }
            }
        }
    }

    /**
     * Opens the channel of a tapped notification once the user is in. Over whatever is open, with the channel list
     * under it, so Back goes to the list.
     */
    @Composable
    private fun FollowNotificationTaps(navController: NavHostController) {
        val session by sessionViewModel.state.collectAsStateWithLifecycle()
        val request by sessionViewModel.openChannel.collectAsStateWithLifecycle()
        LaunchedEffect(session, request) {
            val open = request ?: return@LaunchedEffect
            if (Routes.forSession(session) != Routes.CHANNELS) return@LaunchedEffect // not in yet (or no username)
            navController.navigate(Routes.channel(open.channelId, open.name)) {
                popUpTo(Routes.CHANNELS) // drops an open channel; the list stays under the new one
            }
            sessionViewModel.onChannelOpened()
        }
    }

    /** The app is already running and a notification was tapped (singleTop: this activity gets the intent). */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        openChannelFrom(intent)
    }

    private fun openChannelFrom(intent: Intent?) {
        val extras = intent?.extras ?: return
        sessionViewModel.onNotificationTapped(extras.getString("channelId"), extras.getString("channelName"))
    }

    /**
     * Whenever the login state changes (signed in, username chosen, logged out, session lost),
     * shows the matching screen and clears the back stack, so Back never returns to a login step.
     */
    @Composable
    private fun FollowSession(navController: NavHostController) {
        val session by sessionViewModel.state.collectAsStateWithLifecycle()
        LaunchedEffect(session) {
            val target = Routes.forSession(session) ?: return@LaunchedEffect
            // Also after a rotation: an open channel stays open.
            if (Routes.isWithin(navController.currentDestination?.route, target)) return@LaunchedEffect
            navController.navigate(target) {
                popUpTo(navController.graph.id) { inclusive = true }
                launchSingleTop = true
            }
        }
    }

    override fun onResume() {
        super.onResume()
        sessionViewModel.onAppResumed()
    }

    private fun requestPermissions() {
        val permissions = mutableListOf(
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION,
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            permissions += Manifest.permission.POST_NOTIFICATIONS
        }
        permissionLauncher.launch(permissions.toTypedArray())
    }
}
