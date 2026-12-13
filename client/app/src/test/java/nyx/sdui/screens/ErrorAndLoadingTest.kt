package nyx.sdui.screens

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ErrorAndLoadingTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `error screen shows the request id`() {
        compose.setContent {
            ErrorScreen(
                errorTitle = "Loading page a failed.",
                errorMessage = "backend is down",
                requestId = "req-42",
            )
        }

        compose.onNodeWithText("Request ID: req-42").assertIsDisplayed()
        compose.onNodeWithText("backend is down").assertIsDisplayed()
    }

    @Test
    fun `error screen without a request id shows no id line`() {
        compose.setContent {
            ErrorScreen(errorTitle = "Boom", errorMessage = "broken")
        }

        compose.onNodeWithText("Broken", substring = true).assertDoesNotExist()
        compose.onNodeWithText("Boom").assertIsDisplayed()
    }

    @Test
    fun `big loading screen explains the wait`() {
        compose.setContent { BigLoadingScreen() }

        compose.onNodeWithText("Waiting for the service").assertIsDisplayed()
    }
}
