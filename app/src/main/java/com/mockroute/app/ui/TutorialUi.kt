package com.mockroute.app.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mockroute.app.R
import com.mockroute.app.ui.theme.AppColors
import com.mockroute.app.ui.theme.AppMotion
import com.mockroute.app.ui.theme.AppShapes
import kotlinx.coroutines.delay

/** What the tutorial points at now. */
val LocalCoach = compositionLocalOf<Spot?> { null }

/** Outlines this button while the tutorial points at it, and scrolls to it if it's out of sight. */
@Composable
fun Modifier.coach(vararg spots: Spot): Modifier {
    if (LocalCoach.current !in spots) return this
    val bring = remember { BringIntoViewRequester() }
    LaunchedEffect(Unit) {
        delay(150) // once the panels have settled
        bring.bringIntoView()
    }
    return bringIntoViewRequester(bring).drawWithContent {
        drawContent()
        // Inside the button: panels that scroll cut off whatever sticks out.
        val line = 3.dp.toPx()
        drawRoundRect(
            AppColors.Amber, topLeft = Offset(line / 2, line / 2), size = Size(size.width - line, size.height - line),
            cornerRadius = CornerRadius(10.dp.toPx()), style = Stroke(line),
        )
    }
}

/** The next thing to do in the lesson. It goes on by itself once that's done. */
@Composable
internal fun TutorialCard(
    state: TutorialState,
    onSkip: () -> Unit,
    onAction: (StepAction) -> Unit,
    /** The lesson is finished: to the list of lessons. */
    onMore: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val lesson = state.lesson
    val haptics = LocalHapticFeedback.current
    // One can feel that a step was done.
    var felt by remember { mutableIntStateOf(state.index) }
    LaunchedEffect(state.index) {
        if (state.index > felt) haptics.performHapticFeedback(HapticFeedbackType.Confirm)
        felt = state.index
    }
    Surface(
        modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp), shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerHighest, border = BorderStroke(1.5.dp, lesson.color), shadowElevation = 6.dp,
    ) {
        Column(Modifier.padding(start = 14.dp, end = 4.dp, bottom = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("${lesson.icon} ${I18n.tr(lesson.title)}", Modifier.weight(1f), color = lesson.color, style = MaterialTheme.typography.labelLarge, maxLines = 1)
                Dots(state.stepsDone, lesson.size, lesson.color)
                PictureButton(R.drawable.ic_close, "End the tutorial", onClick = onClose)
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                AnimatedContent(
                    state.text, Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite },
                    transitionSpec = { (AppMotion.enter togetherWith AppMotion.exit).using(null) }, label = "tutorial",
                ) { Text(it, style = MaterialTheme.typography.bodyMedium) }
                val action = state.action
                when {
                    state.finished -> Button(onClick = onMore, modifier = Modifier.padding(end = 8.dp)) { Text("More lessons") }
                    action != null -> {
                        Button(onClick = { onAction(action) }) { Text(action.label) }
                        TextButton(onClick = onSkip) { Text("Skip") }
                    }
                    else -> TextButton(onClick = onSkip) { Text("Skip") }
                }
            }
        }
    }
}

/** One dot for each step; the ones already done are filled. */
@Composable
private fun Dots(done: Int, of: Int, color: Color) {
    Row(
        Modifier.semantics { contentDescription = I18n.f("%s of %s steps done", done, of) },
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        repeat(of) { i ->
            Box(Modifier.size(width = 14.dp, height = 6.dp).background(if (i < done) color else MaterialTheme.colorScheme.outline, AppShapes.shapes.extraSmall))
        }
    }
}

/** The lessons to choose from. The next one that hasn't been done is offered at the bottom. */
@Composable
fun TutorialScreen(vm: MainViewModel, onBack: () -> Unit, onLesson: (Lesson) -> Unit) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val done = settings?.tutorialDone.orEmpty()
    val next = LESSONS.firstOrNull { it.id !in done }
    Scaffold(
        bottomBar = {
            if (next != null) Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh, shadowElevation = 8.dp) {
                Button(onClick = { onLesson(next) }, modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 10.dp)) {
                    Text(I18n.f("Begin: %s", I18n.tr(next.title)))
                }
            }
        },
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ScreenTitle("Tutorial", null, "Close", onBack)
            Text(
                if (next == null) "You've done all the lessons. You can repeat any of them."
                else "Short lessons that you do yourself, on the real map. A card tells you the next thing to do, and its button has a yellow outline.",
                style = MaterialTheme.typography.bodyMedium,
            )
            LESSONS.forEach { l ->
                Card(onClick = { onLesson(l) }, modifier = Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Box(Modifier.size(40.dp).background(l.color.copy(alpha = 0.2f), MaterialTheme.shapes.small), contentAlignment = Alignment.Center) {
                            Text(l.icon, style = MaterialTheme.typography.titleLarge, color = l.color)
                        }
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(l.title, style = MaterialTheme.typography.titleMedium, color = l.color)
                            Text(l.about, style = MaterialTheme.typography.bodyMedium)
                            if (l.id in done) Text("✓ Done", style = MaterialTheme.typography.labelLarge, color = AppColors.Green)
                            else Hint(I18n.f("%s steps", l.size))
                        }
                    }
                }
            }
        }
    }
}
