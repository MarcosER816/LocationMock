package com.mockroute.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.mockroute.app.net.RoutingChoice
import com.mockroute.core.geo.LatLon
import com.mockroute.core.route.RoutingProfile
import org.maplibre.compose.camera.CameraState
import org.maplibre.spatialk.geojson.Position
import java.util.Locale
import kotlin.math.roundToInt

private enum class ToolbarItem(val label: String, val color: Color) {
    Explore("Map", com.mockroute.app.ui.theme.AppColors.Text),
    P2P("Route", com.mockroute.app.ui.theme.AppColors.Blue),
    Streets("Trace", com.mockroute.app.ui.theme.AppColors.Cyan),
    Free("Draw", com.mockroute.app.ui.theme.AppColors.Amber),
    Indoor("Area", com.mockroute.app.ui.theme.AppColors.Purple),
}

@Composable
fun ModeToolbar(
    mode: EditMode,
    snap: Boolean,
    /** A trip's route step is open: only Route / Trace / Draw. */
    editingStep: Boolean,
    onMode: (EditMode) -> Unit,
    /** Trace (true: follow the streets) or draw freely (false). */
    onTrace: (Boolean) -> Unit,
) {
    val items = if (editingStep) listOf(ToolbarItem.P2P, ToolbarItem.Streets, ToolbarItem.Free) else ToolbarItem.entries
    val selected = when (mode) {
        EditMode.Explore -> ToolbarItem.Explore
        EditMode.PointToPoint -> ToolbarItem.P2P
        EditMode.Streets -> if (snap) ToolbarItem.Streets else ToolbarItem.Free
        EditMode.Indoor -> ToolbarItem.Indoor
    }
    Surface(shape = MaterialTheme.shapes.extraLarge, shadowElevation = 4.dp, modifier = Modifier.fillMaxWidth()) {
        SingleChoiceSegmentedButtonRow(Modifier.padding(4.dp).fillMaxWidth()) {
            items.forEachIndexed { i, item ->
                SegmentedButton(
                    selected = item == selected,
                    onClick = {
                        when (item) {
                            ToolbarItem.Explore -> onMode(EditMode.Explore)
                            ToolbarItem.P2P -> onMode(EditMode.PointToPoint)
                            ToolbarItem.Streets -> onTrace(true)
                            ToolbarItem.Free -> onTrace(false)
                            ToolbarItem.Indoor -> onMode(EditMode.Indoor)
                        }
                    },
                    shape = SegmentedButtonDefaults.itemShape(i, items.size, baseShape = com.mockroute.app.ui.theme.AppShapes.Button),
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

@Composable
fun SegmentSheet(
    state: RouteEditorState,
    onProfile: (RoutingProfile) -> Unit,
    onUndo: () -> Unit,
    onClear: () -> Unit,
    onPick: (Endpoint) -> Unit,
    onUseRealA: () -> Unit,
    onStartAtReal: () -> Unit,
    onRetry: () -> Unit,
    plan: com.mockroute.core.plan.SegmentPlanSettings?,
    onOpenPlan: () -> Unit,
    planStatus: PlanStatus,
    starting: Boolean,
    /** A trip step is open: it starts with its trip, and "Done" is above. */
    inTrip: Boolean,
    lockTime: Boolean,
    onReroll: () -> Unit,
    onLockTime: (Boolean) -> Unit,
    onPlayPlan: () -> Unit,
    trafficStatus: TrafficStatus,
    departure: Long,
    requestsToday: Int,
    onDeparture: (Long) -> Unit,
    onRefetch: () -> Unit,
    trafficCacheInfo: String = "",
) {
    val result = state.result
    Card(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 6.dp),
    ) {
        // Scrolls inside the bottom area so the map keeps at least half of the screen.
        Column(
            Modifier.weight(1f, fill = false).animateContentSize(com.mockroute.app.ui.theme.AppMotion.spec()).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // Summary line.
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        if (result != null) formatDistance(result.distanceM) else hint(state),
                        style = if (result != null) MaterialTheme.typography.titleLarge else MaterialTheme.typography.bodyMedium,
                    )
                    if (result != null) {
                        val provider = providerLabel(result.providerId)
                        val eta = result.durationS?.let { " · ${com.mockroute.core.Units.formatDuration(it)} (provider)" } ?: ""
                        Text(
                            "$provider · ${state.profile.label}$eta",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                if (state.loading) CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
            }
            result?.notice?.let {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(it, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    TextButton(onClick = onRetry, enabled = !state.loading) { Text("Retry") }
                }
            }

            // Profile.
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                RoutingProfile.entries.forEach { p ->
                    FilterChip(selected = state.profile == p, onClick = { onProfile(p) }, label = { Text(p.label) })
                }
            }

            // Mode-specific controls.
            when (state.mode) {
                EditMode.PointToPoint -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (!state.lockA) {
                        val picking = state.pickTarget == Endpoint.A
                        // Tapped again: B is next, as usual.
                        if (state.a != null && !state.lockB) OutlinedButton(onClick = { onPick(if (picking) Endpoint.B else Endpoint.A) }) {
                            Text(if (picking) "Tap map for A…" else "Move A")
                        }
                        if (!state.aIsRealLocation) TextButton(onClick = onUseRealA) { Text("A = my location") }
                    }
                    if (state.b != null && !state.lockB) TextButton(onClick = onClear) { Text("Clear B") }
                    if (state.lockA || state.lockB) {
                        Text(
                            when {
                                state.lockA && state.lockB -> "Start and end are fixed by the neighbouring steps"
                                state.lockA -> "The start is fixed by the neighbouring step"
                                else -> "The end is fixed by the neighbouring step"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                EditMode.Streets -> {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedButton(onClick = onUndo, enabled = state.canUndo) { Text("Undo") }
                        OutlinedButton(onClick = onClear, enabled = state.canClear) { Text("Clear") }
                        if (state.waypoints.isEmpty()) TextButton(onClick = onStartAtReal) { Text("Start at my location") }
                    }
                }
                EditMode.Explore, EditMode.Indoor -> Unit
            }

            // Stage 5: traffic (Car/Bus).
            if (result != null && state.profile != RoutingProfile.Walk) {
                TrafficRow(trafficStatus, departure, requestsToday, onDeparture, onRefetch, trafficCacheInfo)
            }

            // Stage 3: speed/time distributions + feasibility.
            if (result != null && result.geometry.size >= 2) {
                val d = result.geometry.lengthM
                val feas = plan?.feasibility(d)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        when {
                            plan == null || feas == null -> "Speed & time not set"
                            feas.feasible -> "✓ ${fmtSpeedRange(plan)} · ${fmtHmm(plan.tMin)} – ${fmtHmm(plan.tMax)}"
                            else -> "✗ Not feasible — tap to fix"
                        },
                        Modifier.weight(1f),
                        style = MaterialTheme.typography.bodySmall,
                        color = if (feas?.feasible == false) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                    )
                    OutlinedButton(onClick = onOpenPlan) { Text("Speed & time") }
                }
            }

            // Stage 4: generated plan.
            if (result != null && result.geometry.size >= 2) {
                when (planStatus) {
                    is PlanStatus.Ready -> {
                        val g = planStatus.generated
                        Text(
                            "${I18n.tr("Plan")}: ${g.label}",
                            style = MaterialTheme.typography.titleSmall,
                        )
                        g.plan.warning?.let {
                            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                        }
                        SpeedOverTimeChart(g.plan, g.scale, Modifier.fillMaxWidth())
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("Keep duration", style = MaterialTheme.typography.bodyMedium)
                            Switch(checked = lockTime, onCheckedChange = onLockTime)
                        }
                    }
                    PlanStatus.Generating -> Text("Generating plan…", style = MaterialTheme.typography.bodySmall)
                    PlanStatus.Infeasible -> Text(
                        "Fix speed & time to get a plan.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                    PlanStatus.NoRoute -> Unit
                }
            }
        }
        // Always in sight, below the part that scrolls.
        SheetActions(
            visible = result != null && result.geometry.size >= 2,
            ready = planStatus is PlanStatus.Ready && !state.loading, starting = starting, inTrip = inTrip, onShuffle = onReroll, onStart = onPlayPlan,
        )
    }
}

/** Shuffle + Start, fixed at the bottom of a sheet. */
@Composable
internal fun SheetActions(visible: Boolean, ready: Boolean, starting: Boolean, inTrip: Boolean, onShuffle: () -> Unit, onStart: () -> Unit) {
    Reveal(visible) {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = onShuffle, enabled = ready && !starting, modifier = if (inTrip) Modifier.weight(1f) else Modifier) { Text("Shuffle") }
            if (!inTrip) Button(onClick = onStart, enabled = ready, busy = starting, modifier = Modifier.weight(1f)) { Text(if (starting) "Starting…" else "Start") }
        }
    }
}

private fun fmtSpeedRange(p: com.mockroute.core.plan.SegmentPlanSettings) =
    "${UiUnits.speed(p.vMin)} – ${UiUnits.speed(p.vMax)}"

private fun hint(s: RouteEditorState): String = when (s.mode) {
    EditMode.PointToPoint -> when {
        s.a == null || (s.pickTarget == Endpoint.A && !s.loading) -> "Tap the map to set the start"
        s.b == null || com.mockroute.core.geo.GeoMath.haversineMeters(s.a, s.b) < 1.0 -> "Tap the map to set where to go"
        else -> "Routing…"
    }
    EditMode.Streets -> when {
        s.waypoints.isEmpty() -> if (s.snap) "Tap the map street by street" else "Tap points to draw freely"
        s.waypoints.size == 1 -> "Tap the next point"
        else -> "Routing…"
    }
    EditMode.Explore, EditMode.Indoor -> ""
}

private fun providerLabel(id: String): String = id.split("+").joinToString(" + ") { part ->
    RoutingChoice.entries.firstOrNull { it.id == part }?.label?.substringBefore(" (") ?: part
}
