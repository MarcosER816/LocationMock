package com.mockroute.app.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.mockroute.app.R
import com.mockroute.app.data.Arrival
import com.mockroute.app.sim.SimStatus
import com.mockroute.app.sim.SimulationState
import com.mockroute.app.sim.TrajectorySpec
import com.mockroute.app.sim.handControl
import com.mockroute.app.ui.theme.AppMotion
import com.mockroute.core.route.RoutingProfile
import java.util.Locale
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.min

/** How far along it is, whichever way it goes. */
internal class SimProgress(sim: SimulationState) {
    private val spec = sim.spec
    val totalS: Double? = when (spec) {
        is TrajectorySpec.Timeline -> spec.trajectory.durationSeconds
        is TrajectorySpec.Plan -> spec.plan.totalTimeS
        is TrajectorySpec.Zone -> spec.zone.durationSeconds
        is TrajectorySpec.Static, null -> null
    }
    /** Where it is on the original way; on the way back that runs backwards. */
    val wayS: Double = if (sim.returning && totalS != null) (totalS - sim.elapsedSeconds).coerceAtLeast(0.0) else sim.elapsedSeconds
    val leftS: Double? = totalS?.let { if (sim.finished) 0.0 else (it - sim.elapsedSeconds).coerceAtLeast(0.0) }
    val done: Float? = totalS?.takeIf { it > 0 }?.let { if (sim.finished) 1f else (sim.elapsedSeconds / it).toFloat().coerceIn(0f, 1f) }
    val leftM: Double? = when (spec) {
        is TrajectorySpec.Plan -> spec.plan
        is TrajectorySpec.Zone -> spec.zone.plan
        else -> null
    }?.let { p ->
        val at = p.stateAtTime(wayS).distanceM
        (if (sim.returning) at else p.distanceM - at).coerceAtLeast(0.0)
    }
    /** The step of the trip it is in. */
    val step: String? = (spec as? TrajectorySpec.Timeline)?.trajectory?.labelAt(wayS)
}

/** What is going on, how long it still takes, and what one can do about it. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SimulationCard(
    sim: SimulationState,
    arrival: Arrival,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onStop: () -> Unit,
    onGoNow: () -> Unit,
    onArrival: (Arrival) -> Unit,
    onByHand: () -> Unit,
    onGoogleMaps: () -> Unit,
    onSkip: (() -> Unit)? = null,
) {
    val paused = sim.status == SimStatus.Paused
    val waiting = sim.startsAtMs
    val standing = sim.spec is TrajectorySpec.Static
    val moving = !standing && !sim.finished && waiting == null
    val progress = SimProgress(sim)
    val container by animateColorAsState(
        if (paused || waiting != null) MaterialTheme.colorScheme.tertiaryContainer else MaterialTheme.colorScheme.secondaryContainer, AppMotion.spec(), label = "status",
    )
    Surface(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp), shape = MaterialTheme.shapes.large, color = container, shadowElevation = 6.dp) {
        Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                val title = when {
                    paused -> "Paused"
                    waiting != null -> I18n.f("Leaves at %s", clock(waiting / 1000.0))
                    standing -> "You are here"
                    sim.finished -> "Arrived"
                    sim.returning -> "On the way back"
                    sim.lap > 0 -> "Once more"
                    else -> sim.spec?.label ?: ""
                }
                Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                if (moving && !paused) Text(UiUnits.speed(sim.current?.speedMps ?: 0.0), style = MaterialTheme.typography.titleMedium)
            }
            val detail = when {
                waiting != null -> "Your phone is at the starting point until then."
                standing -> sim.current?.position?.let { String.format(Locale.US, "%.5f, %.5f", it.lat, it.lon) }
                sim.finished -> "You stay here until you tap Stop."
                else -> listOfNotNull(
                    progress.step?.let(I18n::tr), progress.leftS?.let { I18n.f("%s left", fmtHmm(it)) }, progress.leftM?.let(::formatDistance),
                ).joinToString(" · ")
            }
            detail?.takeIf { it.isNotEmpty() }?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
            progress.done?.takeIf { waiting == null }?.let { done ->
                val shown by animateFloatAsState(done, AppMotion.spec(), label = "progress")
                LinearProgressIndicator(
                    progress = { shown }, modifier = Modifier.fillMaxWidth(),
                    color = LocalContentColor.current, trackColor = LocalContentColor.current.copy(alpha = 0.2f),
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                when {
                    waiting != null -> Button(onClick = onGoNow, modifier = Modifier.weight(1f)) { Text("Go now") }
                    moving -> {
                        if (paused) Button(onClick = onResume, modifier = Modifier.weight(1f)) { Text("Resume") }
                        else OutlinedButton(onClick = onPause, modifier = Modifier.weight(1f)) { Text("Pause") }
                        onSkip?.let { OutlinedButton(onClick = it, modifier = Modifier.weight(1f)) { Text("Next step") } }
                    }
                    else -> OutlinedButton(onClick = onByHand, modifier = Modifier.weight(1f).coach(Spot.ByHand)) { Text("Move by hand") }
                }
                Button(onClick = onStop, modifier = Modifier.weight(1f).coach(Spot.Stop), danger = true) { Text("Stop") }
            }
            val ink = LocalContentColor.current // inside a text button it would be blue
            FlowRow {
                if (moving || waiting != null) Box {
                    var open by remember { mutableStateOf(false) }
                    TextButton(onClick = { open = true }) { Text("${I18n.f("At the end: %s", I18n.tr(arrival.label))} ▾", color = ink) }
                    DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                        Arrival.entries.forEach { a ->
                            DropdownMenuItem(text = {
                                Column {
                                    Text((if (a == arrival) "✓ " else "") + I18n.tr(a.label), style = MaterialTheme.typography.bodyLarge)
                                    Hint(arrivalHint(a))
                                }
                            }, onClick = {
                                open = false
                                onArrival(a)
                            })
                        }
                    }
                }
                TextButton(onClick = onGoogleMaps) { Text("Check in Google Maps", color = ink) }
            }
        }
    }
}

private val HAND_SPEEDS = listOf(RoutingProfile.Walk to 5.0, RoutingProfile.Run to 10.0, RoutingProfile.Bike to 18.0, RoutingProfile.Car to 50.0)

/** Steer with the thumb. Up is up on the map, however it is turned ([mapBearing]). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun HandCard(speedMps: Double, mapBearing: () -> Double, onDone: () -> Unit, onStop: () -> Unit) {
    var top by rememberSaveable { mutableStateOf(RoutingProfile.Walk) }
    var keepGoing by rememberSaveable { mutableStateOf(false) }
    val topMps = HAND_SPEEDS.first { it.first == top }.second / 3.6
    var knob by remember { mutableStateOf(Offset.Zero) } // −1…1 in both directions
    fun steer(o: Offset) {
        knob = o
        val push = hypot(o.x, o.y)
        val angle = Math.toDegrees(atan2(o.x.toDouble(), -o.y.toDouble()))
        // The first bit from the middle is "stand still".
        handControl.steer(angle + mapBearing(), if (push < 0.12f) 0.0 else push * topMps)
    }
    val steerNow by rememberUpdatedState(::steer)
    val keepNow by rememberUpdatedState(keepGoing)
    // Gone from the screen: nobody is steering any more.
    DisposableEffect(Unit) { onDispose { if (!keepNow) handControl.release() } }
    Surface(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp), shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.secondaryContainer, shadowElevation = 6.dp) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                val ring = LocalContentColor.current
                val dot = MaterialTheme.colorScheme.secondary
                Canvas(
                    Modifier.size(136.dp).coach(Spot.Pad).semantics { contentDescription = I18n.tr("Push where you want to go") }.pointerInput(Unit) {
                        awaitEachGesture {
                            val r = min(size.width, size.height) / 2f
                            fun at(p: Offset): Offset {
                                val o = Offset((p.x - size.width / 2f) / r, (p.y - size.height / 2f) / r)
                                val l = hypot(o.x, o.y)
                                return if (l > 1f) o / l else o
                            }
                            val down = awaitFirstDown()
                            down.consume()
                            steerNow(at(down.position))
                            do {
                                val e = awaitPointerEvent()
                                val c = e.changes.firstOrNull { it.id == down.id } ?: break
                                if (c.pressed) steerNow(at(c.position))
                                c.consume()
                            } while (c.pressed)
                            if (!keepNow) steerNow(Offset.Zero)
                        }
                    },
                ) {
                    val r = size.minDimension / 2
                    drawCircle(ring.copy(alpha = 0.12f), r)
                    drawCircle(ring.copy(alpha = 0.5f), r - 1.dp.toPx(), style = androidx.compose.ui.graphics.drawscope.Stroke(2.dp.toPx()))
                    val k = center + Offset(knob.x, knob.y) * (r * 0.72f)
                    drawLine(dot.copy(alpha = 0.6f), center, k, 4.dp.toPx())
                    drawCircle(dot, r * 0.28f, k)
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(UiUnits.speed(speedMps), style = MaterialTheme.typography.titleLarge)
                    Text(I18n.f("At most %s", UiUnits.speed(topMps)), style = MaterialTheme.typography.bodySmall)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        HAND_SPEEDS.forEach { (p, _) ->
                            Choice(top == p, "${p.icon} ${I18n.tr(p.label)}") {
                                top = p
                                // Still going by itself: at the new speed from now on.
                                if (knob != Offset.Zero) {
                                    val push = hypot(knob.x, knob.y)
                                    handControl.steer(handControl.bearingDeg, push * HAND_SPEEDS.first { it.first == p }.second / 3.6)
                                }
                            }
                        }
                    }
                }
            }
            SwitchRow("Keep going when I let go", keepGoing) {
                keepGoing = it
                if (!it) steer(Offset.Zero)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onDone, modifier = Modifier.weight(1f)) { Text("Done") }
                Button(onClick = onStop, modifier = Modifier.weight(1f).coach(Spot.Stop), danger = true) { Text("Stop") }
            }
        }
    }
}

/** A route, area or trip played quickly on the map; the phone isn't told anything. */
@Composable
internal fun PreviewCard(preview: MainViewModel.Preview, atS: Double, playing: Boolean, onSeek: (Double) -> Unit, onPlay: (Boolean) -> Unit, onClose: () -> Unit) {
    Surface(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp), shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.primaryContainer, shadowElevation = 6.dp) {
        Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Preview", style = MaterialTheme.typography.titleMedium)
                    Text("Only here on the map: your phone's location doesn't change.", style = MaterialTheme.typography.bodySmall)
                }
                Text(clock(preview.startEpochS + atS), style = MaterialTheme.typography.titleLarge)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                PictureButton(if (playing) R.drawable.ic_pause else R.drawable.ic_play, if (playing) "Pause" else "Play") { onPlay(!playing) }
                Slider(
                    value = (atS / preview.totalS.coerceAtLeast(1e-3)).toFloat().coerceIn(0f, 1f), onValueChange = { onSeek(it * preview.totalS) },
                    modifier = Modifier.weight(1f).semantics { contentDescription = I18n.tr("Preview") },
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                val v = preview.trajectory.stateAt(atS).speedMps
                Text("${fmtHmm(atS)} / ${fmtHmm(preview.totalS)} · ${UiUnits.speed(v)}", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                Button(onClick = onClose, modifier = Modifier.coach(Spot.ClosePreview)) { Text("Close") }
            }
        }
    }
}
