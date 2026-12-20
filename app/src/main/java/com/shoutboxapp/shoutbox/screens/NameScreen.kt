package com.shoutboxapp.shoutbox.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.shoutboxapp.shoutbox.Routes
import com.shoutboxapp.shoutbox.viewmodels.NameViewModel

private fun isNameValid(name: String) = name.length > 3

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NameScreen(navController: NavController, viewModel: NameViewModel) {
    var nameOfShouter by remember { mutableStateOf("") }

    Column(
        verticalArrangement = Arrangement.Center,
        modifier = Modifier
            .padding(24.dp)
    ) {
        TextField(
            value = nameOfShouter,
            label = { Text("Enter a Name to identify with") },
            onValueChange = { nameOfShouter = it },
            modifier = Modifier
                .fillMaxWidth()
                .padding(8.dp)
                .testTag("NameInputField")
        )
        Button(
            onClick = {
                viewModel.setName(nameOfShouter)
                navController.navigate(Routes.CHAT) {
                    popUpTo(Routes.NAME) { inclusive = true }
                }
            },
            enabled = isNameValid(nameOfShouter),
            modifier = Modifier
                .testTag("ShoutButton")
                .align(Alignment.CenterHorizontally)
        ) {
            Text("Shout")
        }
    }
}
