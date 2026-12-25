package com.mockroute.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.mockroute.app.ui.theme.AppColors

private class Topic(val icon: String, val color: Color, val title: String, val steps: List<String>)

private val TOPICS = listOf(
    Topic("📍", AppColors.Text, "Be somewhere else", listOf(
        "Choose Place and tap the map, or search for a name or an address.",
        "Be here: the phone says it is there, at once.",
        "Go there: it travels from where you are, along the streets, on foot, by bike or by car.",
        "The star saves the place, so that you find it again in the search.",
    )),
    Topic("🕹", AppColors.Text, "Move by hand", listOf(
        "While the phone is somewhere, tap Move by hand.",
        "Push the round pad where you want to go: the further from the middle, the faster.",
    )),
    Topic("➜", AppColors.Blue, "Make a route", listOf(
        "Choose Route and tap where to go. It starts at your real location unless you change A.",
        "Best way finds the way by itself. Street by street follows the corners you tap. Draw freely joins your points with straight lines.",
        "Preview shows the whole way in a few seconds, without telling the phone.",
        "Start makes the phone travel. Shuffle does the same route a little differently.",
    )),
    Topic("⬠", AppColors.Purple, "Walk around an area", listOf(
        "Choose Area and tap its corners. Tap the first corner again to close it.",
        "Building: walks freely inside the walls. Streets: only along the streets.",
        "Then tap where it starts and where it ends.",
    )),
    Topic("⏱", AppColors.Green, "Plan a trip", listOf(
        "Choose Trip to join several things: go to a place, stay a while, walk around, come back.",
        "Each step starts where the one before ended.",
        "Save trips to use them again, or send them to somebody.",
    )),
    Topic("⏹", AppColors.Pink, "Stop", listOf(
        "Stop, in the app or in the notification, gives the phone its real location back at once.",
        "When a route ends, the phone stays there. You can also make it go back and repeat, or stop by itself.",
        "Closing the app from the recent apps also stops it.",
    )),
)

/** What the app can do and how, in a few sentences each. */
@Composable
fun HelpScreen(onBack: () -> Unit, onTutorial: () -> Unit, onIntro: () -> Unit) {
    Scaffold { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ScreenTitle("How it works", null, "Done", onBack)
            Button(onClick = onTutorial, modifier = Modifier.fillMaxWidth()) { Text("Tutorial: learn it by doing it") }
            TOPICS.forEach { t ->
                Card(Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Box(Modifier.size(40.dp).background(t.color.copy(alpha = 0.2f), MaterialTheme.shapes.small), contentAlignment = Alignment.Center) {
                            Text(t.icon, style = MaterialTheme.typography.titleLarge, color = t.color)
                        }
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(t.title, style = MaterialTheme.typography.titleMedium, color = t.color)
                            t.steps.forEach { Text(it, style = MaterialTheme.typography.bodyMedium) }
                        }
                    }
                }
            }
            TextButton(onClick = onIntro) { Text("See the introduction again") }
        }
    }
}
