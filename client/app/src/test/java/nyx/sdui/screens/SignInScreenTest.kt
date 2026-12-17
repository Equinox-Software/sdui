package nyx.sdui.screens

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import nyx.sdui.UiState
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.assertEquals

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SignInScreenTest {

    @get:Rule
    val compose = createComposeRule()

    private fun submitButton() = compose.onNodeWithTag("sign-in-submit")

    @Test
    fun `sign in stays disabled until both fields are filled`() {
        var submitted: Pair<String, String>? = null
        compose.setContent {
            SignInScreen(UiState.SignIn(), onSignIn = { user, pass -> submitted = user to pass })
        }

        submitButton().assertIsNotEnabled()

        compose.onAllNodes(hasSetTextAction())[0].performTextInput("admin")
        submitButton().assertIsNotEnabled()

        compose.onAllNodes(hasSetTextAction())[1].performTextInput("secret")
        submitButton().assertIsEnabled().performClick()

        assertEquals("admin" to "secret", submitted)
    }

    @Test
    fun `the submitting state keeps the button disabled`() {
        compose.setContent {
            SignInScreen(UiState.SignIn(username = "admin", password = "admin", submitting = true), onSignIn = { _, _ -> })
        }

        submitButton().assertIsNotEnabled()
    }

    @Test
    fun `the password visibility toggle flips its label`() {
        compose.setContent { SignInScreen(UiState.SignIn(), onSignIn = { _, _ -> }) }

        compose.onNodeWithContentDescription("Show password").performClick()

        compose.onNodeWithContentDescription("Hide password").assertIsDisplayed()
    }

    @Test
    fun `field errors show their supporting texts`() {
        compose.setContent {
            SignInScreen(UiState.SignIn(usernameError = true, passwordError = true), onSignIn = { _, _ -> })
        }

        compose.onNodeWithText("We couldn't find this username - check the spelling and try again.").assertIsDisplayed()
        compose.onNodeWithText("That password doesn't seem right - please try again.").assertIsDisplayed()
    }

    @Test
    fun `a demo account chip fills the form`() {
        compose.setContent { SignInScreen(UiState.SignIn(), onSignIn = { _, _ -> }) }

        compose.onNodeWithText("warehouse").performScrollTo().performClick()

        submitButton().assertIsEnabled()
    }
}
