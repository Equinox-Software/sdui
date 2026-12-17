package nyx.sdui.screens

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SettingsScreenTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `shows the username and dispatches every action`() {
        var language: String? = "en"
        var darkMode: String? = "light"
        var exported = false
        var loggedOut = false
        var closed = false

        compose.setContent {
            SettingsScreen(
                username = "admin",
                language = language,
                onLanguageChange = { language = it },
                darkMode = darkMode,
                onDarkModeChange = { darkMode = it },
                exportStatus = "Logs saved to /tmp/sdui-logs.txt",
                onExportLogs = { exported = true },
                onLogout = { loggedOut = true },
                onClose = { closed = true },
            )
        }

        compose.onNodeWithText("Signed in as admin").assertIsDisplayed()
        compose.onNodeWithText("Logs saved to /tmp/sdui-logs.txt").performScrollTo().assertIsDisplayed()

        compose.onNodeWithText("Deutsch").performClick()
        assertEquals("de", language)

        compose.onNodeWithText("Dark").performScrollTo().performClick()
        assertEquals("dark", darkMode)

        compose.onNodeWithText("Export app logs").performScrollTo().performClick()
        assertTrue(exported)

        compose.onNodeWithText("Log out").performScrollTo().performClick()
        assertTrue(loggedOut)

        compose.onNodeWithText("Close").performScrollTo().performClick()
        assertTrue(closed)
    }

    @Test
    fun `system language option clears the language`() {
        var language: String? = "de"
        compose.setContent {
            SettingsScreen(
                username = "user",
                language = language,
                onLanguageChange = { language = it },
                exportStatus = null,
                onExportLogs = {},
                onLogout = {},
                onClose = {},
            )
        }

        compose.onAllNodesWithText("System")[0].performClick()

        assertEquals(null, language)
    }
}
