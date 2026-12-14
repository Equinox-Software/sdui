package nyx.sdui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import nyx.sdui.UiState

@Composable
fun ServerSelectionScreen(
    state: UiState.ServerSelection,
    onUrlChange: (String) -> Unit,
    onAutoConnectChange: (Boolean) -> Unit,
    onConnect: () -> Unit,
    onScanQr: (() -> Unit)? = null,
) {
    // Cap the form width so it stays a tidy column on tablets/desktop instead
    // of stretching across the whole window.
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
    Column(
        Modifier
            .widthIn(max = 560.dp)
            .fillMaxHeight()
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Text("Connect to a server", fontSize = 18.sp)

        OutlinedTextField(
            value = state.url,
            onValueChange = onUrlChange,
            modifier = Modifier
                .padding(top = 16.dp)
                .fillMaxWidth(),
            singleLine = true,
            isError = state.invalidUrl,
            label = { Text("Server URL") },
            supportingText = if (state.invalidUrl) {
                { Text("That doesn't look like a complete address yet - e.g. https://sdui.example.com") }
            } else {
                null
            },
        )

        if (onScanQr != null) {
            OutlinedButton(
                onClick = onScanQr,
                modifier = Modifier
                    .padding(top = 8.dp)
                    .fillMaxWidth(),
            ) {
                Text("Scan QR code")
            }
        }

        Row(
            Modifier
                .padding(top = 8.dp)
                .fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Checkbox(checked = state.autoConnect, onCheckedChange = onAutoConnectChange)
            Text("Auto connect on next start")
        }

        Button(
            onClick = onConnect,
            modifier = Modifier
                .padding(top = 8.dp)
                .fillMaxWidth(),
        ) {
            Text("Connect")
        }

        if (state.history.isNotEmpty()) {
            Text(
                "Previously used",
                Modifier.padding(top = 24.dp, bottom = 8.dp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            LazyColumn {
                items(state.history) { url ->
                    Text(
                        url,
                        Modifier
                            .fillMaxWidth()
                            .clickable { onUrlChange(url) }
                            .padding(vertical = 10.dp),
                    )
                    HorizontalDivider()
                }
            }
        }
    }
    }
}
