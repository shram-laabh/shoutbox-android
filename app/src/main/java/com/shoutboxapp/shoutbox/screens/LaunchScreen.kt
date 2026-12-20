package com.shoutboxapp.shoutbox.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.shoutboxapp.shoutbox.Routes
import com.shoutboxapp.shoutbox.viewmodels.NameViewModel
import com.shoutboxapp.shoutbox.viewmodels.SavedName

/** Shows a spinner until we know whether a name is saved, then goes to the chat or name screen. */
@Composable
fun LaunchScreen(navController: NavController, viewModel: NameViewModel) {
    val savedName by viewModel.savedName.collectAsStateWithLifecycle()

    LaunchedEffect(savedName) {
        val destination = when (savedName) {
            is SavedName.Present -> Routes.CHAT
            SavedName.Missing -> Routes.NAME
            SavedName.Loading -> return@LaunchedEffect
        }
        navController.navigate(destination) {
            popUpTo(Routes.LAUNCH) { inclusive = true }
        }
    }

    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        CircularProgressIndicator()
    }
}
