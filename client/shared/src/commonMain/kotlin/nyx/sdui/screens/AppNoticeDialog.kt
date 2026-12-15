package nyx.sdui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import nyx.sdui.AppNotice

/**
 * Small problem dialog: the message in plain words plus the id support needs
 * (request id from the server, or this session's id for local failures).
 */
@Composable
fun AppNoticeDialog(notice: AppNotice, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Something didn't work") },
        text = {
            Column {
                Text(notice.message)
                notice.reference?.let { reference ->
                    Text(
                        reference,
                        Modifier.padding(top = 12.dp),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("OK") }
        },
    )
}
