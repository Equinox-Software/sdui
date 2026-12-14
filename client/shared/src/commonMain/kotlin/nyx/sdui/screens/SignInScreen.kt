package nyx.sdui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import nyx.sdui.UiState

@Composable
fun SignInScreen(
    state: UiState.SignIn,
    onSignIn: (username: String, password: String) -> Unit,
) {
    var username by rememberSaveable { mutableStateOf(state.username) }
    var password by rememberSaveable { mutableStateOf(state.password) }

    // Cap the form width so it stays a tidy column on tablets/desktop instead
    // of stretching across the whole window.
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
    Column(
        Modifier
            .widthIn(max = 480.dp)
            .fillMaxHeight()
            .padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("Sign In", fontSize = 18.sp)
        Text("Demo users, password = username:\nadmin, pos, delivery, inhouse, warehouse, user")

        TextField(
            value = username,
            onValueChange = { username = it },
            modifier = Modifier.padding(top = 16.dp),
            isError = state.usernameError,
            label = { Text("username") },
            supportingText = if (state.usernameError) {
                { Text("We couldn't find this username - check the spelling and try again.") }
            } else {
                null
            },
        )

        TextField(
            value = password,
            onValueChange = { password = it },
            modifier = Modifier.padding(top = 16.dp),
            isError = state.passwordError,
            visualTransformation = PasswordVisualTransformation(),
            label = { Text("password") },
            supportingText = if (state.passwordError) {
                { Text("That password doesn't seem right - please try again.") }
            } else {
                null
            },
        )

        Button(
            onClick = { onSignIn(username, password) },
            modifier = Modifier
                .padding(top = 16.dp)
                .fillMaxWidth(),
            enabled = username.isNotEmpty() && password.isNotEmpty() && !state.submitting,
        ) {
            if (state.submitting) {
                CircularProgressIndicator(Modifier.size(16.dp), color = MaterialTheme.colorScheme.onPrimary)
            } else {
                Text("Sign in!")
            }
        }
    }
    }
}
