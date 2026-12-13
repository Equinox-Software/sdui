package nyx.sdui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
        CircularProgressIndicator(
            Modifier
                .padding(top = 16.dp)
                .size(20.dp),
            strokeWidth = 2.dp,
            color = MaterialTheme.colorScheme.onPrimary,
        )
    }
}
