package nyx.sdui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Calm, user-facing error page: plain language, what to do next, and the
 * request reference kept small at the bottom for support conversations.
 * Technical details stay in the app log, not on screen.
 */
@Composable
fun ErrorScreen(
    errorTitle: String,
    errorMessage: String,
    onRetry: (() -> Unit)? = null,
    onChangeServer: (() -> Unit)? = null,
    /** Server request id of the failed request - lets support find the log line. */
    requestId: String? = null,
) {
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
        // Cap the text column width so lines stay readable on wide screens.
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
            Modifier
                .widthIn(max = 560.dp)
                .fillMaxHeight()
                .padding(24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                Modifier
                    .size(72.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    "!",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 32.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
            Text(
                errorTitle,
                Modifier.padding(top = 20.dp),
                color = MaterialTheme.colorScheme.onSurface,
                fontSize = 20.sp,
                fontWeight = FontWeight.Medium,
                textAlign = TextAlign.Center,
            )
            Text(
                errorMessage,
                Modifier.padding(top = 8.dp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 14.sp,
                textAlign = TextAlign.Center,
            )
            onRetry?.let {
                Button(onClick = it, modifier = Modifier.padding(top = 24.dp)) {
                    Text("Try again")
                }
            }
            onChangeServer?.let {
                TextButton(onClick = it, modifier = Modifier.padding(top = 8.dp)) {
                    Text("Change server")
                }
            }
            requestId?.let { id ->
                Text(
                    "Request ID: $id",
                    Modifier.padding(top = 32.dp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 12.sp,
                )
                Text(
                    "If you contact support, quoting this code helps them find your request.",
                    Modifier.padding(top = 4.dp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 12.sp,
                    textAlign = TextAlign.Center,
                )
            }
        }
        }
    }
}
