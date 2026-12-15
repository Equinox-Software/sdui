package nyx.sdui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.material3.OutlinedButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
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
 * Technical details stay in the app log, not on screen. Tapping the request
 * id copies it; "Save error report" writes id, message and log to Downloads.
 */
@Suppress("DEPRECATION") // LocalClipboardManager: the only clipboard API with plain text on every target
@Composable
fun ErrorScreen(
    errorTitle: String,
    errorMessage: String,
    onRetry: (() -> Unit)? = null,
    onChangeServer: (() -> Unit)? = null,
    /** Server request id of the failed request - lets support find the log line. */
    requestId: String? = null,
    /** Saves an error report file; null hides the button. */
    onExportReport: (() -> Unit)? = null,
    /** Result of the last report export ("Saved ... to Downloads"). */
    exportStatus: String? = null,
) {
    val clipboard = LocalClipboardManager.current
    var copied by remember(requestId) { mutableStateOf(false) }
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
                Icon(
                    Icons.Filled.ErrorOutline,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(36.dp),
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
                    Icon(Icons.Filled.Refresh, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Try again")
                }
            }
            onChangeServer?.let {
                TextButton(onClick = it, modifier = Modifier.padding(top = 8.dp)) {
                    Icon(Icons.Filled.Dns, contentDescription = null)
                    Spacer(Modifier.width(4.dp))
                    Text("Change server")
                }
            }
            requestId?.let { id ->
                Text(
                    "Request ID: $id",
                    Modifier
                        .padding(top = 32.dp)
                        .clickable(onClickLabel = "Copy request ID", role = Role.Button) {
                            clipboard.setText(AnnotatedString(id))
                            copied = true
                        }
                        .padding(4.dp),
                    color = MaterialTheme.colorScheme.primary,
                    fontSize = 12.sp,
                    textDecoration = TextDecoration.Underline,
                    textAlign = TextAlign.Center,
                )
                Text(
                    if (copied) "Copied to the clipboard." else "Tap the code to copy it. Quoting it helps support find your request.",
                    Modifier.padding(top = 4.dp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 12.sp,
                    textAlign = TextAlign.Center,
                )
            }
            onExportReport?.let {
                OutlinedButton(onClick = it, modifier = Modifier.padding(top = 16.dp)) {
                    Icon(Icons.Filled.FileDownload, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Save error report")
                }
            }
            exportStatus?.let {
                Text(
                    it,
                    Modifier.padding(top = 8.dp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 12.sp,
                    textAlign = TextAlign.Center,
                )
            }
        }
        }
    }
}
