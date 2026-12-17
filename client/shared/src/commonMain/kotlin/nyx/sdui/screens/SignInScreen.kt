package nyx.sdui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import nyx.sdui.UiState

/** Demo accounts of the test server; the password equals the username. */
private val DEMO_USERS = listOf("admin", "pos", "delivery", "inhouse", "warehouse", "user")

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SignInScreen(
    state: UiState.SignIn,
    onSignIn: (username: String, password: String) -> Unit,
) {
    var username by rememberSaveable { mutableStateOf(state.username) }
    var password by rememberSaveable { mutableStateOf(state.password) }
    var passwordVisible by rememberSaveable { mutableStateOf(false) }
    val canSubmit = username.isNotEmpty() && password.isNotEmpty() && !state.submitting

    // Material3 has no secure text field yet, and BasicSecureTextField would lose
    // the Material decoration - keep the deprecated masking until that lands.
    @Suppress("DEPRECATION")
    val passwordMask = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation()

    AuthScaffold(
        title = "Sign in",
        subtitle = "Your account decides which apps you see.",
    ) {
        OutlinedTextField(
            value = username,
            onValueChange = { username = it },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            isError = state.usernameError,
            leadingIcon = { Icon(Icons.Filled.Person, contentDescription = null) },
            label = { Text("Username") },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
            supportingText = if (state.usernameError) {
                { Text("We couldn't find this username - check the spelling and try again.") }
            } else {
                null
            },
        )

        OutlinedTextField(
            value = password,
            onValueChange = { password = it },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            isError = state.passwordError,
            leadingIcon = { Icon(Icons.Filled.Lock, contentDescription = null) },
            trailingIcon = {
                IconButton(onClick = { passwordVisible = !passwordVisible }) {
                    Icon(
                        if (passwordVisible) {
                            Icons.Filled.VisibilityOff
                        } else {
                            Icons.Filled.Visibility
                        },
                        contentDescription = if (passwordVisible) "Hide password" else "Show password",
                    )
                }
            },
            visualTransformation = passwordMask,
            label = { Text("Password") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { if (canSubmit) onSignIn(username, password) }),
            supportingText = if (state.passwordError) {
                { Text("That password doesn't seem right - please try again.") }
            } else {
                null
            },
        )

        Button(
            onClick = { onSignIn(username, password) },
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .testTag("sign-in-submit"),
            enabled = canSubmit,
            // While submitting the button is disabled, but keep the primary
            // colors so the spinner stays visible instead of washing out.
            colors = if (state.submitting) {
                ButtonDefaults.buttonColors(
                    disabledContainerColor = MaterialTheme.colorScheme.primary,
                    disabledContentColor = MaterialTheme.colorScheme.onPrimary,
                )
            } else {
                ButtonDefaults.buttonColors()
            },
        ) {
            if (state.submitting) {
                CircularProgressIndicator(Modifier.size(18.dp), color = MaterialTheme.colorScheme.onPrimary, strokeWidth = 2.dp)
            } else {
                Text("Sign in")
            }
        }

        HorizontalDivider(Modifier.padding(vertical = 4.dp))
        Text(
            "Demo accounts - tap one to fill in the form (password = username)",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            DEMO_USERS.forEach { demo ->
                SuggestionChip(
                    onClick = {
                        username = demo
                        password = demo
                    },
                    label = { Text(demo) },
                )
            }
        }
    }
}

