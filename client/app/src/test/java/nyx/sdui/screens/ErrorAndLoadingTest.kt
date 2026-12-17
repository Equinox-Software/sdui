package nyx.sdui.screens

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import android.content.ClipboardManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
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
    fun `tapping the request id copies it`() {
        compose.setContent {
            ErrorScreen(errorTitle = "Boom", errorMessage = "broken", requestId = "req-7")
        }

        compose.onNodeWithText("Request ID: req-7").performClick()

        compose.onNodeWithText("Copied to the clipboard.").assertIsDisplayed()
        val clipboard = ApplicationProvider.getApplicationContext<Context>()
            .getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        assertEquals("req-7", clipboard.primaryClip?.getItemAt(0)?.text?.toString())
    }

    @Test
    fun `save error report runs the export and shows its result`() {
        var exported = 0
        compose.setContent {
            ErrorScreen(
                errorTitle = "Boom",
                errorMessage = "broken",
                onExportReport = { exported++ },
                exportStatus = "Saved sdui-error-1.txt to Downloads",
            )
        }

        compose.onNodeWithText("Save error report").performClick()

        assertEquals(1, exported)
        compose.onNodeWithText("Saved sdui-error-1.txt to Downloads").assertIsDisplayed()
    }

    @Test
    fun `big loading screen explains the wait`() {
        compose.setContent { BigLoadingScreen() }

        compose.onNodeWithText("Waiting for the service").assertIsDisplayed()
    }

    @Test
    fun `loading overlay is announced to accessibility services`() {
        compose.setContent { LoadingOverlay(slow = false) }

        compose.onNodeWithContentDescription("Loading").assertExists()
        compose.onNodeWithText("Waiting for the backend…").assertIsDisplayed()
    }

    @Test
    fun `slow loading overlay shows the big spinner`() {
        compose.setContent { LoadingOverlay(slow = true) }

        compose.onNodeWithText("Waiting for the service").assertIsDisplayed()
    }

    @Test
    fun `loading overlay without a message is just the spinner`() {
        compose.setContent { LoadingOverlay(slow = false, message = null) }

        compose.onNodeWithContentDescription("Loading").assertExists()
        compose.onNodeWithText("Waiting for the backend…").assertDoesNotExist()
    }
}
