package nyx.sdui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private data class LanguageOption(val tag: String?, val label: String)

private val languageOptions = listOf(
    LanguageOption(null, "System"),
    LanguageOption("en", "English"),
    LanguageOption("de", "Deutsch"),
)

private val appearanceOptions = listOf(
    LanguageOption(null, "System"),
    LanguageOption("light", "Light"),
    LanguageOption("dark", "Dark"),
)

@Composable
fun SettingsScreen(
    username: String?,
    language: String?,
    onLanguageChange: (String?) -> Unit,
    darkMode: String? = null,
    onDarkModeChange: (String?) -> Unit = {},
    exportStatus: String?,
    onExportLogs: () -> Unit,
    onLogout: () -> Unit,
    onClose: () -> Unit,
) {
    Surface(Modifier.fillMaxSize()) {
        // Cap the settings column width so buttons don't stretch across
        // tablets/desktop windows.
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            Modifier
                .widthIn(max = 640.dp)
                .fillMaxHeight()
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Settings", fontSize = 22.sp)

            Text("Signed in as ${username ?: "-"}", fontSize = 16.sp)

            HorizontalDivider(Modifier.padding(vertical = 8.dp))

            Text("Language", style = MaterialTheme.typography.titleMedium)
            Text(
                "Applies to the content the server sends.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                languageOptions.forEach { option ->
                    FilterChip(
                        selected = language == option.tag,
                        onClick = { onLanguageChange(option.tag) },
                        label = { Text(option.label) },
                    )
                }
            }

            HorizontalDivider(Modifier.padding(vertical = 8.dp))

            Text("Appearance", style = MaterialTheme.typography.titleMedium)
            Text(
                "Dark mode applies immediately and is remembered on this device.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                appearanceOptions.forEach { option ->
                    FilterChip(
                        selected = darkMode == option.tag,
                        onClick = { onDarkModeChange(option.tag) },
                        label = { Text(option.label) },
                    )
                }
            }

            HorizontalDivider(Modifier.padding(vertical = 8.dp))

            Text("Logs", style = MaterialTheme.typography.titleMedium)
            OutlinedButton(onClick = onExportLogs, modifier = Modifier.fillMaxWidth()) {
                Text("Export app logs")
            }
            exportStatus?.let { status ->
                Text(status, style = MaterialTheme.typography.bodySmall)
            }

            HorizontalDivider(Modifier.padding(vertical = 8.dp))

            Button(
                onClick = onLogout,
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError,
                ),
            ) {
                Text("Log out")
            }

            OutlinedButton(onClick = onClose, modifier = Modifier.fillMaxWidth()) {
                Text("Close")
            }
        }
        }
    }
}
