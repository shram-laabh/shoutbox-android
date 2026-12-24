package com.shoutboxapp.shoutbox.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.shoutboxapp.shoutbox.R
import com.shoutboxapp.shoutbox.data.ConnectionStatus

/** A slim bar under the top bar while the app can't reach the server; hidden when all is well. */
@Composable
fun ConnectionBanner(status: ConnectionStatus) {
    AnimatedVisibility(visible = status != ConnectionStatus.ONLINE) {
        val offline = status == ConnectionStatus.OFFLINE
        Text(
            stringResource(if (offline) R.string.connection_offline else R.string.connection_connecting),
            modifier = Modifier
                .fillMaxWidth()
                .background(if (offline) Color(0xFFB71C1C) else Color(0xFF8D6E00))
                .padding(horizontal = 12.dp, vertical = 4.dp)
                .testTag("ConnectionBanner"),
            color = Color.White,
            fontSize = 14.sp,
            textAlign = TextAlign.Center,
        )
    }
}
