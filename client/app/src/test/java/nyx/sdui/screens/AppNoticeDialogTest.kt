package nyx.sdui.screens

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import nyx.sdui.AppNotice
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.assertEquals

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AppNoticeDialogTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `shows the message and the request id`() {
        compose.setContent {
            AppNoticeDialog(AppNotice("The server had a problem", requestId = "req-42"), onDismiss = {})
        }

        compose.onNodeWithText("Something didn't work").assertIsDisplayed()
        compose.onNodeWithText("The server had a problem").assertIsDisplayed()
        compose.onNodeWithText("Request ID: req-42").assertIsDisplayed()
    }

    @Test
    fun `falls back to the session id`() {
        compose.setContent {
            AppNoticeDialog(AppNotice("The camera is busy", sessionId = "3f9c2a1b"), onDismiss = {})
        }

        compose.onNodeWithText("Session ID: 3f9c2a1b").assertIsDisplayed()
    }

    @Test
    fun `prefers the request id over the session id`() {
        compose.setContent {
            AppNoticeDialog(
                AppNotice("Boom", requestId = "req-1", sessionId = "3f9c2a1b"),
                onDismiss = {},
            )
        }

        compose.onNodeWithText("Request ID: req-1").assertIsDisplayed()
        compose.onNodeWithText("Session ID", substring = true).assertDoesNotExist()
    }

    @Test
    fun `without any id no reference line is shown`() {
        compose.setContent {
            AppNoticeDialog(AppNotice("Short message"), onDismiss = {})
        }

        compose.onNodeWithText("ID:", substring = true).assertDoesNotExist()
        compose.onNodeWithText("Short message").assertIsDisplayed()
    }

    @Test
    fun `ok dismisses the dialog`() {
        var dismissed = false
        compose.setContent {
            AppNoticeDialog(AppNotice("Boom", requestId = "req-1"), onDismiss = { dismissed = true })
        }

        compose.onNodeWithText("OK").performClick()

        assertEquals(true, dismissed)
    }
}
