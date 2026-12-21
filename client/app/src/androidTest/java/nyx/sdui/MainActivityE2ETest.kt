package nyx.sdui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * End-to-end smoke test on a real Android runtime: launches [MainActivity] and
 * walks the server selection screen. Runs on a device/emulator, or headless
 * via apksim (`apksim --instrument app-debug-androidTest.apk app-debug.apk`).
 */
@RunWith(AndroidJUnit4::class)
class MainActivityE2ETest {

    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    @Test
    fun serverSelectionScreenIsShown() {
        compose.onNodeWithText("Connect to a server").assertIsDisplayed()
        compose.onNodeWithText("Server URL").assertIsDisplayed()
        compose.onNodeWithText("Connect").assertIsDisplayed()
    }

    @Test
    fun invalidServerUrlIsFlagged() {
        compose.onNode(hasSetTextAction()).performTextReplacement("not a url")
        compose.onNodeWithText("Connect").performClick()

        compose.onNodeWithText(
            "That doesn't look like a complete address yet - e.g. https://sdui.example.com",
        ).assertIsDisplayed()
    }
}
