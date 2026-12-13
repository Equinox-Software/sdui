package nyx.sdui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun ErrorScreen(
    errorTitle: String,
    errorMessage: String,
    onRetry: (() -> Unit)? = null,
    onChangeServer: (() -> Unit)? = null,
) {
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.errorContainer) {
        Column(
            Modifier
                .fillMaxSize()
                .padding(16.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                errorTitle,
                color = MaterialTheme.colorScheme.onErrorContainer,
                fontSize = 16.sp,
            )
            Text(
                errorMessage,
                Modifier.padding(top = 8.dp),
                color = MaterialTheme.colorScheme.onErrorContainer,
                fontSize = 12.sp,
            )
            onRetry?.let {
                Button(onClick = it, modifier = Modifier.padding(top = 16.dp)) {
                    Text("Retry")
                }
            }
            onChangeServer?.let {
                TextButton(onClick = it, modifier = Modifier.padding(top = 8.dp)) {
                    Text("Change server")
                }
            }
        }
    }
}
