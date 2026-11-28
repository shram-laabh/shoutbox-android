package com.shoutboxapp.shoutbox

import android.Manifest
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.google.firebase.messaging.FirebaseMessaging
import com.shoutboxapp.shoutbox.location.LocationProvider
import com.shoutboxapp.shoutbox.screens.ChatAppScreen
import com.shoutboxapp.shoutbox.screens.LaunchScreen
import com.shoutboxapp.shoutbox.screens.NameScreen
import com.shoutboxapp.shoutbox.ui.theme.ShoutboxTheme
import com.shoutboxapp.shoutbox.viewmodels.NameViewModel
import com.shoutboxapp.shoutbox.viewmodels.ShoutsViewModel
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

object Routes {
    const val LAUNCH = "launch"
    const val NAME = "name"
    const val CHAT = "chat"
}

/** `@AndroidEntryPoint` lets Hilt supply the ViewModels and the injected fields below. */
@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    // `by viewModels()` keeps the same ViewModel across rotations.
    private val shoutsViewModel: ShoutsViewModel by viewModels()
    private val nameViewModel: NameViewModel by viewModels()

    @Inject lateinit var locationProvider: LocationProvider

    private lateinit var networkMonitor: NetworkMonitor

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        val locationGranted = results[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            results[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        if (locationGranted) {
            Toast.makeText(this, "Location permission granted", Toast.LENGTH_SHORT).show()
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
                    NavHost(navController, startDestination = Routes.LAUNCH) {
                        composable(Routes.LAUNCH) {
                            LaunchScreen(navController, nameViewModel)
                        }
                        composable(Routes.NAME) {
                            NameScreen(navController = navController, viewModel = nameViewModel)
                        }
                        composable(Routes.CHAT) {
                            ChatAppScreen(viewModel = shoutsViewModel)
                        }
                    }
                }
            }
        }

        FirebaseMessaging.getInstance().token.addOnCompleteListener { task ->
            if (!task.isSuccessful) {
                Log.w("FCM", "Fetching FCM registration token failed", task.exception)
                return@addOnCompleteListener
            }
            shoutsViewModel.setFcmToken(task.result)
        }
    }

    override fun onResume() {
        super.onResume()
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
