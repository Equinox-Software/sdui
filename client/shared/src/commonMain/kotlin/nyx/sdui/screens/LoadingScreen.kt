package nyx.sdui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import nyx.sdui.ui.ExpressiveLoadingIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val infoTexts = listOf(
    "I like you.",
    "How is it?",
    "Tap me!",
    "You deserve it <3",
    "Sei meraviglioso!",
    "Ti voglio bene <3",
    "Your own app!",
    "Do you like this?",
    "You are cute af",
    "Hug? :3",
    "More Lasagna?",
    "My Gnocchi goddess!",
)

/**
 * The small spinner: waiting for the backend to answer a normal request
 * (start-up, sign-in, loading a page). Kept deliberately tiny and quiet.
 */
@Composable
fun SmallLoadingIndicator(message: String? = null, modifier: Modifier = Modifier) {
    Column(
        modifier,
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        ExpressiveLoadingIndicator(Modifier.size(36.dp))
        message?.let {
            Text(
                it,
                Modifier.padding(top = 8.dp),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/**
 * The big spinner's content (no background of its own), so it can float over a
 * dimmed page as well as fill the screen.
 */
@Composable
fun BigLoadingIndicator(
    modifier: Modifier = Modifier,
    title: String = "Waiting for the service",
    message: String = "The backend is taking longer than usual - please hang on.",
) {
    Column(
        modifier,
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        ExpressiveLoadingIndicator(Modifier.size(80.dp))
        Text(
            title,
            Modifier.padding(top = 24.dp),
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
            message,
            Modifier.padding(top = 8.dp),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/**
 * The big spinner as a full screen: the backend itself is waiting for its
 * service and the request is taking unusually long.
 */
@Composable
fun BigLoadingScreen(
    title: String = "Waiting for the service",
    message: String = "The backend is taking longer than usual - please hang on.",
) {
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        BigLoadingIndicator(
            Modifier
                .fillMaxSize()
                .padding(32.dp),
            title = title,
            message = message,
        )
    }
}

/**
 * Swallows every pointer event before it reaches the page below, so the dimmed
 * content is visible but non-interactive while a request runs.
 */
private fun Modifier.blockPointerInput(): Modifier = pointerInput(Unit) {
    awaitPointerEventScope {
        while (true) {
            awaitPointerEvent().changes.forEach { it.consume() }
        }
    }
}

/**
 * Loading state drawn on top of the page instead of replacing it: a scrim that
 * blocks interaction, plus the small spinner (or the big, unmissable one once
 * the backend has been waiting for its service for a while).
 */
@Composable
fun LoadingOverlay(slow: Boolean) {
    Box(
        Modifier
            .fillMaxSize()
            .blockPointerInput()
            .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.30f))
            .semantics { contentDescription = "Loading" },
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            shape = MaterialTheme.shapes.extraLarge,
            tonalElevation = 6.dp,
            shadowElevation = 6.dp,
        ) {
            if (slow) {
                BigLoadingIndicator(Modifier.padding(28.dp))
            } else {
                SmallLoadingIndicator(
                    message = "Waiting for the backend\u2026",
                    modifier = Modifier.padding(20.dp),
                )
            }
        }
    }
}

/** Initial screen while the app boots and connects - small spinner on the brand color. */
@Composable
fun LoadingScreen() {
    var index by rememberSaveable { mutableIntStateOf(0) }

    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.primary)
            .clickable { index = (index + 1) % infoTexts.size },
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            infoTexts[index],
            color = MaterialTheme.colorScheme.onPrimary,
            fontSize = 16.sp,
        )
        ExpressiveLoadingIndicator(
            Modifier
                .padding(top = 16.dp)
                .size(40.dp),
            color = MaterialTheme.colorScheme.onPrimary,
        )
    }
}
