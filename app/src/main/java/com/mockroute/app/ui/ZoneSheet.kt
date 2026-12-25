package com.mockroute.app.ui

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mockroute.app.ui.theme.AppColors
import com.mockroute.app.ui.theme.AppMotion
import com.mockroute.core.route.RoutingProfile
import com.mockroute.core.zone.Polygon2
import com.mockroute.core.zone.StoredComponent
import com.mockroute.core.zone.WanderMode
import com.mockroute.core.zone.ZoneDefinition
import com.mockroute.core.zone.ZoneKind
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** Everything about the area being made. It leads through the steps: shape, start, end; the rest is optional. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ZoneSheet(
    vm: MainViewModel,
    state: ZoneEditorState,
    status: ZoneStatus,
    starting: Boolean,
    /** A trip step is open: it starts with its trip, and "Done" is above. */
    inTrip: Boolean,
    onOpenPlan: () -> Unit,
) {
    val z = vm.zone
    val def = state.def
    var show3d by remember { mutableStateOf(false) }
    val streets = def.kind == ZoneKind.Streets
    val chosenTime by vm.leaveAt.collectAsStateWithLifecycle()
    val leaveAt = chosenTime?.takeIf { it > System.currentTimeMillis() / 1000 }
    Card(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp), elevation = CardDefaults.cardElevation(defaultElevation = 6.dp)) {
        Column(
            Modifier.weight(1f, fill = false).animateContentSize(AppMotion.spec()).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // What to do now, or what came out.
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    val ready = (status as? ZoneStatus.Ready)?.generated
                    when {
                        ready != null && !(state.tool == ZoneTool.Exit && z.exitNotPlaced(def)) -> {
                            Text("${fmtHmm(ready.zone.durationSeconds)} · ${formatDistance(ready.zone.plan.distanceM)}", style = MaterialTheme.typography.titleLarge)
                            toolHint(state, z, streets)?.let { Hint(it) }
                        }
                        else -> Text(
                            toolHint(state, z, streets) ?: (status as? ZoneStatus.NotReady)?.reason ?: "Working out the way…",
                            style = MaterialTheme.typography.titleMedium,
                        )
                    }
                }
                if (def.closed && status is ZoneStatus.Generating) CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
            }
            if (def.closed) when (status) {
                is ZoneStatus.NotReady -> if (toolHint(state, z, streets) != status.reason) Hint(status.reason)
                is ZoneStatus.Infeasible -> Text("There isn't enough time to get from the start to the end. Stay longer or go faster.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                is ZoneStatus.Ready -> status.generated.zone.warning?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
                ZoneStatus.Generating -> Unit
            }
            state.problem?.takeIf { !def.closed && it == Polygon2.Companion.Problem.SelfIntersecting }?.let {
                Text("The outline crosses itself: move a corner, or remove the last one.", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
            if (streets && def.closed) RoadsRow(vm, def)

            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Choice(!streets, "Building", AppColors.Purple, modifier = Modifier.coach(Spot.Building)) { vm.setZoneKind(ZoneKind.Indoor) }
                Choice(streets, "Streets", AppColors.Purple) { vm.setZoneKind(ZoneKind.Streets) }
            }
            if (streets) ProfileChoices(def.profile, vm::setZoneProfile)

            if (!def.closed) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { z.close()?.let(vm::refuse) }, modifier = Modifier.coach(Spot.FinishShape), enabled = state.problem == null) { Text("Finish shape") }
                OutlinedButton(onClick = z::undoVertex, enabled = z.canUndo(def)) { Text("Undo last corner") }
                TextButton(onClick = vm::clearArea, enabled = z.canUndo(def)) { Text("Clear") }
            } else {
                // What a tap on the map changes now.
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ZoneTool.entries.forEach { t ->
                        val label = when (t) {
                            ZoneTool.Draw -> "Shape"
                            ZoneTool.Entry -> "Start point"
                            ZoneTool.Exit -> "End point"
                            ZoneTool.Hotspots -> "Favourite spots"
                        }
                        // A point fixed by a neighbouring step can't be placed.
                        Choice(state.tool == t, label, enabled = !(t == ZoneTool.Entry && z.lockEntry) && !(t == ZoneTool.Exit && z.lockExit)) { z.setTool(t) }
                    }
                }
                when (state.tool) {
                    ZoneTool.Draw -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = z::reopen) { Text("Add corners") }
                        TextButton(onClick = vm::clearArea) { Text("Clear") }
                    }
                    ZoneTool.Hotspots -> HotspotControls(vm, state, onShow3d = { show3d = true })
                    ZoneTool.Entry, ZoneTool.Exit -> Unit
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    OutlinedButton(onClick = onOpenPlan) { Text("Speed & time") }
                    if (!inTrip) LeaveButton(vm)
                    OutlinedButton(onClick = vm::previewArea, modifier = Modifier.coach(Spot.Preview), enabled = status is ZoneStatus.Ready) { Text("Preview") }
                }
                Expander("How you move around") { MovingAround(vm, def, streets) }
            }
        }
        SheetActions(
            visible = def.closed, ready = status is ZoneStatus.Ready, starting = starting, inTrip = inTrip,
            leaveAt = leaveAt, onShuffle = vm.zonePlanner::reroll, onStart = vm::playZone,
        )
    }
    if (show3d) {
        val grid = remember(def) { previewGrid(state) }
        AlertDialog(
            onDismissRequest = { show3d = false },
            title = { Text("Where you'll be most") },
            text = { if (grid != null) Surface3D(grid, 40) else Text("Finish the shape first.") },
            confirmButton = { TextButton(onClick = { show3d = false }) { Text("Close") } },
        )
    }
}

/** What a tap on the map does now. */
private fun toolHint(state: ZoneEditorState, z: ZoneEditor, streets: Boolean): String? = when (state.tool) {
    ZoneTool.Draw -> when {
        state.def.closed -> "Drag a corner to change the shape."
        streets && (z.lockEntry || z.lockExit) -> "Tap the corners of the area, around the fixed point"
        state.def.vertices.size < 3 -> "Tap the corners of the area on the map"
        else -> "Tap more corners, or the first one again to finish"
    }
    ZoneTool.Entry -> if (z.lockEntry) null else if (streets) "Tap the street where it starts" else "Tap the door where you come in"
    ZoneTool.Exit -> if (z.lockExit) null else if (streets) "Tap the street where it ends" else "Tap the door where you go out"
    ZoneTool.Hotspots -> null
}

private enum class Stops(val label: String, val chance: Double) { Never("Never", 0.0), Sometimes("Sometimes", 0.3), Often("Often", 0.7) }

@Composable
private fun MovingAround(vm: MainViewModel, def: ZoneDefinition, streets: Boolean) {
    val z = vm.zone
    Choices(
        listOf(WanderMode.Waypoints to "From spot to spot", WanderMode.entries.first { it != WanderMode.Waypoints } to "Without a plan"),
        def.mode, onPick = z::setMode,
    )
    // Cars and buses don't make stops of their own in a streets area.
    if (!streets || def.profile == RoutingProfile.Walk) {
        Text("Stops on the way", style = MaterialTheme.typography.titleSmall)
        Choices(Stops.entries.map { it to it.label }, Stops.entries.minBy { abs(it.chance - def.dwellProbability) }) { z.setDwellProbability(it.chance) }
        if (def.dwellProbability > 0.01) {
            Text(I18n.f("Each stop: about %s", fmtHmm(def.dwellMeanS)), style = MaterialTheme.typography.bodyMedium)
            Slider(
                value = def.dwellMeanS.toFloat(), onValueChange = { z.setDwellMean((it / 5).roundToInt() * 5.0) }, valueRange = 5f..180f,
                modifier = Modifier.semantics { contentDescription = I18n.tr("Stops on the way") },
            )
        }
    }
    if (!streets) SwitchRow("Sway a little", def.wobble, "Nobody walks in a perfectly straight line.", onChange = z::setWobble)
}

/** The streets of the area: only shown while there's something to know or to do. */
@Composable
private fun RoadsRow(vm: MainViewModel, def: ZoneDefinition) {
    val status by vm.roads.status.collectAsStateWithLifecycle()
    val stale = vm.roads.coverageStale(def)
    when (val s = status) {
        RoadsStatus.Loading -> Hint("Loading the streets…")
        is RoadsStatus.Error -> Row(verticalAlignment = Alignment.CenterVertically) {
            Text(s.message, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            OutlinedButton(onClick = vm::refreshRoads) { Text("Try again") }
        }
        else -> if (stale) Row(verticalAlignment = Alignment.CenterVertically) {
            Text("The area has grown: its new streets aren't loaded yet.", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            OutlinedButton(onClick = vm::refreshRoads) { Text("Load") }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HotspotControls(vm: MainViewModel, state: ZoneEditorState, onShow3d: () -> Unit) {
    val z = vm.zone
    val comps = state.components()
    Hint("You spend most of the time around your favourite spots. Tap the map to move the chosen one.")
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        comps.indices.forEach { i -> Choice(state.selected == i, "${i + 1}") { z.select(i) } }
        TextButton(onClick = z::addComponent) { Text("+ Add") }
        if (comps.size > 1) TextButton(onClick = { z.removeComponent(state.selected) }) { Text("Remove") }
    }
    val i = state.selected
    val c = comps.getOrNull(i) ?: return
    fun change(f: (StoredComponent) -> StoredComponent) = z.updateComponent(i, f)
    if (comps.size > 1) LabelledSlider("How often you're there", c.weight, 0.05, 1.0) { v -> change { it.copy(weight = v) } }
    // One size; its proportions are under "Shape of the spot".
    val size = sqrt(c.sigmaXM * c.sigmaYM)
    LabelledSlider(I18n.f("Size: about %s", formatDistance(4 * size)), size, 0.5, 50.0, "Size") { v ->
        val k = v / size
        change { it.copy(sigmaXM = (it.sigmaXM * k).coerceIn(0.5, 50.0), sigmaYM = (it.sigmaYM * k).coerceIn(0.5, 50.0)) }
    }
    Expander("Shape of the spot") {
        LabelledSlider("Width", c.sigmaXM, 0.5, 50.0) { v -> change { it.copy(sigmaXM = v) } }
        LabelledSlider("Length", c.sigmaYM, 0.5, 50.0) { v -> change { it.copy(sigmaYM = v) } }
        LabelledSlider("Turn", c.rotationDeg, 0.0, 180.0) { v -> change { it.copy(rotationDeg = v.roundToInt().toDouble()) } }
        OutlinedButton(onClick = onShow3d) { Text("See it in 3D") }
    }
}

@Composable
private fun LabelledSlider(label: String, value: Double, min: Double, max: Double, name: String = label, onChange: (Double) -> Unit) = Column {
    Text(label, style = MaterialTheme.typography.bodySmall)
    Slider(
        value = value.coerceIn(min, max).toFloat(), onValueChange = { onChange(it.toDouble()) }, valueRange = min.toFloat()..max.toFloat(),
        modifier = Modifier.semantics { contentDescription = I18n.tr(name) },
    )
}

/** Mixture density on 40×40 over the polygon's bounding box, normalised to 0..1 (0 outside the zone). */
private fun previewGrid(state: ZoneEditorState): FloatArray? {
    val f = state.frame ?: return null
    val poly = state.polygon ?: return null
    val mix = runCatching { state.def.copy(components = state.components()).mixture(f, poly) }.getOrNull() ?: return null
    val g = mix.grid(40, 40, poly.minX, poly.maxX, poly.minY, poly.maxY, poly)
    val max = g.maxOrNull()?.takeIf { it > 0 } ?: return null
    for (k in g.indices) g[k] /= max
    return g
}
