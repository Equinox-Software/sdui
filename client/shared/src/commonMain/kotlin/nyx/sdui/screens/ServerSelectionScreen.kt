package nyx.sdui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import nyx.sdui.UiState

@Composable
fun ServerSelectionScreen(
    state: UiState.ServerSelection,
    onUrlChange: (String) -> Unit,
    onAutoConnectChange: (Boolean) -> Unit,
    onConnect: () -> Unit,
    onScanQr: (() -> Unit)? = null,
) {
    AuthScaffold(
        title = "Connect to a server",
        subtitle = "Every screen in this app comes from the server you pick here.",
    ) {
        OutlinedTextField(
            value = state.url,
            onValueChange = onUrlChange,
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            isError = state.invalidUrl,
            leadingIcon = { Icon(Icons.Filled.Dns, contentDescription = null) },
            // Always an icon button next to the address; only platforms with a
            // scanner can actually scan, elsewhere it stays disabled.
            trailingIcon = {
                IconButton(onClick = { onScanQr?.invoke() }, enabled = onScanQr != null) {
                    Icon(Icons.Filled.QrCodeScanner, contentDescription = "Scan QR code")
                }
            },
            label = { Text("Server URL") },
            placeholder = { Text("https://sdui.example.com") },
            supportingText = if (state.invalidUrl) {
                { Text("That doesn't look like a complete address yet - e.g. https://sdui.example.com") }
            } else {
                null
            },
        )

        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .toggleable(value = state.autoConnect, role = Role.Checkbox, onValueChange = onAutoConnectChange),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Checkbox(checked = state.autoConnect, onCheckedChange = null, modifier = Modifier.padding(12.dp))
            Text("Auto connect on next start", style = MaterialTheme.typography.bodyMedium)
        }

        Button(
            onClick = onConnect,
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp),
        ) {
            Text("Connect")
        }

        if (state.history.isNotEmpty()) {
            Text(
                "Previously used",
                Modifier.padding(top = 8.dp),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Column {
                state.history.forEachIndexed { index, url ->
                    if (index > 0) HorizontalDivider()
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { onUrlChange(url) }
                            .padding(horizontal = 4.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            Icons.Filled.History,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            url,
                            Modifier.padding(start = 12.dp).weight(1f),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}
