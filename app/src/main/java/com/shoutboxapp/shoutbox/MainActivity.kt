package com.shoutboxapp.shoutbox

import android.Manifest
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
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.shoutboxapp.shoutbox.data.auth.SessionState
import com.shoutboxapp.shoutbox.location.LocationProvider
import com.shoutboxapp.shoutbox.screens.ChatAppScreen
import com.shoutboxapp.shoutbox.screens.LaunchScreen
import com.shoutboxapp.shoutbox.screens.LoginScreen
import com.shoutboxapp.shoutbox.screens.UsernameScreen
import com.shoutboxapp.shoutbox.ui.theme.ShoutboxTheme
import com.shoutboxapp.shoutbox.viewmodels.SessionViewModel
import com.shoutboxapp.shoutbox.viewmodels.ShoutsViewModel
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

object Routes {
    const val LAUNCH = "launch"
    const val LOGIN = "login"
    const val USERNAME = "username"
    const val CHAT = "chat"

    /** The screen for [state]: signed out → login, no username yet → username, else chat. */
    fun forSession(state: SessionState): String? = when (state) {
        SessionState.Loading -> null
        SessionState.SignedOut -> LOGIN
        is SessionState.SignedIn -> if (state.username == null) USERNAME else CHAT
    }
}

/** `@AndroidEntryPoint` lets Hilt supply the ViewModels and the injected fields below. */
@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    // `by viewModels()` keeps the same ViewModel across rotations.
    private val sessionViewModel: SessionViewModel by viewModels()
    private val shoutsViewModel: ShoutsViewModel by viewModels()

    @Inject lateinit var locationProvider: LocationProvider

    private lateinit var networkMonitor: NetworkMonitor

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        val locationGranted = results[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            results[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        if (locationGranted) {
            Toast.makeText(this, "Location permission granted", Toast.LENGTH_SHORT).show()
            sessionViewModel.onLocationPermissionGranted()
            shoutsViewModel.onLocationPermissionGranted()
        } else {
            Toast.makeText(this, "Location Permission Denied", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        if (savedInstanceState == null && !locationProvider.hasPermission()) {
            requestPermissions()
        }

        networkMonitor = NetworkMonitor(this)
        lifecycle.addObserver(networkMonitor)
        networkMonitor.isConnected.observe(this) { isConnected ->
            if (isConnected) {
                sessionViewModel.onNetworkAvailable()
                shoutsViewModel.onNetworkAvailable()
            } else {
                Toast.makeText(this, "Connecting back to Internet", Toast.LENGTH_SHORT).show()
            }
        }

        setContent {
            ShoutboxTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    val navController = rememberNavController()
                    FollowSession(navController)
                    NavHost(navController, startDestination = Routes.LAUNCH) {
                        composable(Routes.LAUNCH) { LaunchScreen() }
                        composable(Routes.LOGIN) { LoginScreen() }
                        composable(Routes.USERNAME) { UsernameScreen() }
                        composable(Routes.CHAT) {
                            ChatAppScreen(viewModel = shoutsViewModel, onLogout = sessionViewModel::logout)
                        }
                    }
                }
            }
        }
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
            if (navController.currentDestination?.route == target) return@LaunchedEffect
            navController.navigate(target) {
                popUpTo(navController.graph.id) { inclusive = true }
                launchSingleTop = true
            }
        }
    }

    override fun onResume() {
        super.onResume()
        sessionViewModel.onAppResumed()
        shoutsViewModel.onAppResumed()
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
