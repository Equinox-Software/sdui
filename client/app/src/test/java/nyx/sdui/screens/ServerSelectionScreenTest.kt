package nyx.sdui.screens

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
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
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ServerSelectionScreenTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `typing, toggling and connecting invoke the callbacks`() {
        var connected: Pair<String, Boolean>? = null
        compose.setContent {
            var state by remember { mutableStateOf(UiState.ServerSelection()) }
            ServerSelectionScreen(
                state = state,
                onUrlChange = { state = state.copy(url = it, invalidUrl = false) },
                onAutoConnectChange = { state = state.copy(autoConnect = it) },
                onConnect = { connected = state.url to state.autoConnect },
            )
        }

        compose.onNode(hasSetTextAction()).performTextInput("example.com")
        compose.onNode(isToggleable()).performClick()
        compose.onNodeWithText("Connect").performClick()

        assertEquals("example.com" to true, connected)
    }

    @Test
    fun `scan button invokes the scanner callback`() {
        var scanned = false
        compose.setContent {
            ServerSelectionScreen(
                state = UiState.ServerSelection(),
                onUrlChange = {},
                onAutoConnectChange = {},
                onConnect = {},
                onScanQr = { scanned = true },
            )
        }

        compose.onNodeWithContentDescription("Scan QR code").performClick()

        assertTrue(scanned)
    }

    @Test
    fun `scan icon stays but is disabled without a scanner`() {
        compose.setContent {
            ServerSelectionScreen(
                state = UiState.ServerSelection(),
                onUrlChange = {},
                onAutoConnectChange = {},
                onConnect = {},
                onScanQr = null,
            )
        }

        compose.onNodeWithContentDescription("Scan QR code").assertIsNotEnabled()
    }

    @Test
    fun `invalid url is flagged`() {
        compose.setContent {
            ServerSelectionScreen(
                state = UiState.ServerSelection(url = "nope", invalidUrl = true),
                onUrlChange = {},
                onAutoConnectChange = {},
                onConnect = {},
            )
        }

        compose.onNodeWithText("That doesn't look like a complete address yet - e.g. https://sdui.example.com").assertIsDisplayed()
    }

    @Test
    fun `history entries are shown and fill the field`() {
        var selected: String? = null
        compose.setContent {
            ServerSelectionScreen(
                state = UiState.ServerSelection(history = listOf("https://one.example", "https://two.example")),
                onUrlChange = { selected = it },
                onAutoConnectChange = {},
                onConnect = {},
            )
        }

        compose.onNodeWithText("Previously used").assertIsDisplayed()
        // The form scrolls; on a small test window the history entry can be below the fold.
        compose.onNodeWithText("https://two.example").performScrollTo().performClick()

        assertEquals("https://two.example", selected)
    }

    @Test
    fun `no history section when empty`() {
        compose.setContent {
            ServerSelectionScreen(
                state = UiState.ServerSelection(),
                onUrlChange = {},
                onAutoConnectChange = {},
                onConnect = {},
            )
        }

        assertTrue(
            runCatching { compose.onNodeWithText("Previously used").assertExists() }.isFailure,
        )
    }
}
