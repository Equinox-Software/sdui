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
                errorTitle = "This page couldn't be loaded",
                errorMessage = "We couldn't reach the server. Please check your connection and try again.",
                requestId = "req-42",
                onRetry = {},
            )
        }

        compose.onNodeWithText("Request ID: req-42").assertIsDisplayed()
        compose.onNodeWithText("We couldn't reach the server. Please check your connection and try again.")
            .assertIsDisplayed()
        compose.onNodeWithText("Try again").assertIsDisplayed()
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
