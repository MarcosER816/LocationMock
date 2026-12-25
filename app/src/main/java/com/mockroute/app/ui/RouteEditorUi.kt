package com.mockroute.app.ui

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mockroute.app.R
import com.mockroute.app.net.PlaceSearch
import com.mockroute.app.ui.theme.AppColors
import com.mockroute.app.ui.theme.AppMotion
import com.mockroute.app.ui.theme.AppShapes
import com.mockroute.core.geo.GeoMath
import com.mockroute.core.geo.LatLon

/** The four things one can do. */
enum class Task(val label: String, val color: Color, val spot: Spot) {
    Place("Place", AppColors.Text, Spot.PlaceTab),
    Route("Route", AppColors.Blue, Spot.RouteTab),
    Area("Area", AppColors.Purple, Spot.AreaTab),
    Trip("Trip", AppColors.Green, Spot.TripTab),
}

@Composable
fun TaskBar(selected: Task, onPick: (Task) -> Unit) {
    Surface(shape = MaterialTheme.shapes.extraLarge, shadowElevation = 4.dp, modifier = Modifier.fillMaxWidth()) {
        SingleChoiceSegmentedButtonRow(Modifier.padding(4.dp).fillMaxWidth()) {
            Task.entries.forEachIndexed { i, item ->
                SegmentedButton(
                    modifier = Modifier.coach(item.spot),
                    selected = item == selected,
                    onClick = { onPick(item) },
                    shape = SegmentedButtonDefaults.itemShape(i, Task.entries.size, baseShape = AppShapes.Button),
                    colors = SegmentedButtonDefaults.colors(
                        activeContainerColor = item.color,
                        activeContentColor = Color(0xFF0D1117),
                        inactiveContainerColor = MaterialTheme.colorScheme.surface,
                        inactiveContentColor = item.color,
                    ),
                    icon = {},
                ) { Text(item.label, style = MaterialTheme.typography.labelLarge, maxLines = 1) }
            }
        }
    }
}

/** Everything about the route being made: how to draw it, how to move, from where to where, and what comes out. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RouteSheet(
    vm: MainViewModel,
    state: RouteEditorState,
    planStatus: PlanStatus,
    trafficStatus: TrafficStatus,
    starting: Boolean,
    /** A trip step is open: it starts with its trip, and "Done" is above. */
    inTrip: Boolean,
    onOpenPlan: () -> Unit,
    onSearch: (SearchFor) -> Unit,
) {
    val result = state.result
    val hasRoute = result != null && result.geometry.size >= 2
    val chosenTime by vm.leaveAt.collectAsStateWithLifecycle()
    val leaveAt = chosenTime?.takeIf { it > System.currentTimeMillis() / 1000 }
    Card(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp), elevation = CardDefaults.cardElevation(defaultElevation = 6.dp)) {
        // Scrolls inside the bottom area so the map keeps at least half of the screen.
        Column(
            Modifier.weight(1f, fill = false).animateContentSize(AppMotion.spec()).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    val ready = (planStatus as? PlanStatus.Ready)?.generated?.takeIf { hasRoute && !state.loading }
                    if (ready != null) {
                        Text("${fmtHmm(ready.plan.totalTimeS)} · ${formatDistance(ready.geometry.lengthM)}", style = MaterialTheme.typography.titleLarge)
                        Hint(I18n.f("%s on average", UiUnits.speed(ready.geometry.lengthM / ready.plan.totalTimeS.coerceAtLeast(1.0))))
                    } else {
                        Text(hint(state), style = MaterialTheme.typography.titleMedium)
                    }
                }
                if (state.loading || (hasRoute && planStatus is PlanStatus.Generating)) CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
            }
            if (hasRoute && !state.loading && planStatus is PlanStatus.Infeasible) Text(
                "This route can't be done like that: a route takes 6 hours and goes at 100 km/h at most. Make it shorter, or change speed & time.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error,
            )
            (planStatus as? PlanStatus.Ready)?.generated?.plan?.warning?.takeIf { hasRoute }?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            }
            result?.notice?.let {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(it, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.tertiary)
                    TextButton(onClick = vm.editor::refresh, enabled = !state.loading) { Text("Try again") }
                }
            }

            // From where to where.
            when (state.mode) {
                EditMode.PointToPoint -> Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    val labels = vm.editingLabels()
                    EndRow(
                        labels.first, AppColors.Green,
                        if (state.lockA) I18n.tr("Fixed: the step before ends here") else if (state.a == null) I18n.tr("Start: tap the map") else if (state.aIsRealLocation) I18n.tr("Your location") else placeName(vm, state.a),
                        active = !state.lockA && state.pickTarget == Endpoint.A,
                        onPick = if (state.lockA) null else ({ vm.editor.pickNext(Endpoint.A) }),
                    ) {
                        if (!state.lockA) {
                            if (!state.aIsRealLocation || state.a == null) PictureButton(R.drawable.ic_my_location, "Start at your location") { vm.editor.useRealLocationAsA(vm.realLatLon()) }
                            PictureButton(R.drawable.ic_search, "Search the start") { onSearch(SearchFor.RouteStart) }
                        }
                    }
                    EndRow(
                        labels.second, AppColors.Pink,
                        if (state.lockB) I18n.tr("Fixed: the next step starts here") else if (state.b == null) I18n.tr("Destination: tap the map or search") else placeName(vm, state.b),
                        active = !state.lockB && state.pickTarget == Endpoint.B,
                        onPick = if (state.lockB) null else ({ vm.editor.pickNext(Endpoint.B) }),
                    ) {
                        if (!state.lockB) {
                            if (state.b != null) PictureButton(R.drawable.ic_close, "Remove the destination") { vm.clearRoute() }
                            PictureButton(R.drawable.ic_search, "Search the destination") { onSearch(SearchFor.RouteEnd) }
                        }
                    }
                }
                EditMode.Streets -> FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (state.waypoints.isEmpty()) OutlinedButton(onClick = { vm.realLatLon()?.let(vm.editor::addWaypoint) ?: vm.refuse("Your location isn't known yet: tap the location button on the map first") }) { Text("Start at your location") }
                    else {
                        OutlinedButton(onClick = vm.editor::undo, enabled = state.canUndo) { Text("Undo last point") }
                        OutlinedButton(onClick = vm::clearRoute, enabled = state.canClear) { Text("Clear") }
                    }
                    OutlinedButton(onClick = { onSearch(SearchFor.RoutePoint) }) { Text("Search") }
                }
                EditMode.Explore, EditMode.Indoor -> Unit
            }

            ProfileChoices(state.profile, vm::setProfile)
            // How the path is made.
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Choice(state.mode == EditMode.PointToPoint, "Best way", AppColors.Blue, modifier = Modifier.coach(Spot.BestWay)) { vm.setEditMode(EditMode.PointToPoint) }
                Choice(state.mode == EditMode.Streets && state.snap, "Street by street", AppColors.Cyan) { vm.startTracing(true) }
                Choice(state.mode == EditMode.Streets && !state.snap, "Draw freely", AppColors.Amber) { vm.startTracing(false) }
            }

            if (hasRoute) {
                if (state.profile.inTraffic) {
                    val departure by vm.traffic.departure.collectAsStateWithLifecycle()
                    TrafficRow(trafficStatus, departure, vm.traffic::refetchNow)
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    OutlinedButton(onClick = onOpenPlan, modifier = Modifier.coach(Spot.SpeedTime)) { Text("Speed & time") }
                    if (!inTrip) LeaveButton(vm)
                    OutlinedButton(onClick = vm::previewRoute, modifier = Modifier.coach(Spot.Preview), enabled = planStatus is PlanStatus.Ready) { Text("Preview") }
                }
            }
        }
        // Always in sight, below the part that scrolls.
        SheetActions(
            visible = hasRoute, ready = planStatus is PlanStatus.Ready && !state.loading, starting = starting, inTrip = inTrip,
            leaveAt = leaveAt, onShuffle = vm.planner::reroll, onStart = vm::playPlan,
        )
    }
}

@Composable
private fun placeName(vm: MainViewModel, p: LatLon): String {
    val settings by vm.settings.collectAsStateWithLifecycle()
    return vm.places.savedAt(p, settings?.savedPlaces.orEmpty())?.name ?: PlaceSearch.coordinates(p)
}

/** One end of the route, as in a map app: its letter, where it is, and ways to change it. Outlined = the next tap on the map sets it. */
@Composable
private fun EndRow(letter: String, color: Color, text: String, active: Boolean, onPick: (() -> Unit)?, actions: @Composable () -> Unit) {
    Surface(
        shape = MaterialTheme.shapes.small, color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = if (active) BorderStroke(1.5.dp, color) else null,
        modifier = Modifier.fillMaxWidth().then(if (onPick != null) Modifier.clickable(role = Role.Button, onClickLabel = I18n.tr("Set it on the map"), onClick = onPick) else Modifier),
    ) {
        Row(Modifier.heightIn(min = 48.dp).padding(start = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.size(24.dp).background(color, CircleShape), contentAlignment = Alignment.Center) {
                Text(letter, color = Color(0xFF0D1117), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
            }
            Text(text, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, maxLines = 2)
            actions()
        }
    }
}

/** Shuffle + Start, fixed at the bottom of a sheet. */
@Composable
internal fun SheetActions(visible: Boolean, ready: Boolean, starting: Boolean, inTrip: Boolean, leaveAt: Long?, onShuffle: () -> Unit, onStart: () -> Unit) {
    Reveal(visible) {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = onShuffle, enabled = ready && !starting, modifier = if (inTrip) Modifier.weight(1f) else Modifier) { Text("Shuffle") }
            if (!inTrip) Button(onClick = onStart, enabled = ready, busy = starting, modifier = Modifier.weight(1f).coach(Spot.Start)) { Text(if (starting) "Starting…" else startLabel(leaveAt)) }
        }
    }
}

private fun hint(s: RouteEditorState): String = when (s.mode) {
    EditMode.PointToPoint -> when {
        s.a == null || (s.pickTarget == Endpoint.A && !s.loading) -> "Tap the map to set the start"
        s.b == null || GeoMath.haversineMeters(s.a, s.b) < 1.0 -> "Tap the map to set where to go"
        else -> "Finding the way…"
    }
    EditMode.Streets -> when {
        s.waypoints.isEmpty() -> if (s.snap) "Tap the map corner by corner: the path follows the streets" else "Tap the map: straight lines join your points"
        s.waypoints.size == 1 -> "Tap the next point"
        else -> "Finding the way…"
    }
    EditMode.Explore, EditMode.Indoor -> ""
}
