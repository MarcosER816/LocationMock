package com.mockroute.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.height
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.State
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import kotlinx.coroutines.flow.collectLatest
import org.maplibre.spatialk.geojson.BoundingBox
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.unit.DpOffset
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mockroute.app.R
import com.mockroute.app.map.TileStyle
import com.mockroute.app.sim.SimStatus
import com.mockroute.app.sim.TrajectorySpec
import com.mockroute.core.Units
import com.mockroute.core.geo.GeoMath
import com.mockroute.core.geo.LatLon
import kotlinx.coroutines.launch
import org.maplibre.compose.camera.CameraPosition
import org.maplibre.compose.camera.CameraState
import org.maplibre.compose.camera.rememberCameraState
import org.maplibre.compose.expressions.dsl.const
import org.maplibre.compose.expressions.value.LineCap
import org.maplibre.compose.expressions.value.LineJoin
import org.maplibre.compose.layers.CircleLayer
import org.maplibre.compose.layers.LineLayer
import org.maplibre.compose.layers.FillLayer
import org.maplibre.compose.layers.SymbolLayer
import org.maplibre.compose.expressions.dsl.feature
import org.maplibre.compose.expressions.dsl.convertToColor
import org.maplibre.compose.expressions.dsl.asString
import org.maplibre.compose.expressions.dsl.offset
import org.maplibre.compose.expressions.dsl.format
import org.maplibre.compose.expressions.dsl.span
import androidx.compose.ui.unit.em
import org.maplibre.compose.map.MaplibreMap
import org.maplibre.compose.sources.GeoJsonData
import org.maplibre.compose.sources.rememberGeoJsonSource
import org.maplibre.compose.style.BaseStyle
import org.maplibre.compose.util.ClickResult
import org.maplibre.spatialk.geojson.Position
import java.util.Locale
import kotlin.time.Duration.Companion.milliseconds

private val RealBlue = Color(0xFF1A73E8)
private val MockRed = Color(0xFFD93025)
private val PickOrange = Color(0xFFF29900)
private val RouteBlue = Color(0xFF1565C0)
private val FallbackGrey = Color(0xFF757575)
private val HandleGreen = Color(0xFF1E8E3E)

@Composable
fun MapScreen(
    vm: MainViewModel,
    onOpenSettings: () -> Unit,
    onOpenPlan: () -> Unit,
    onOpenTimeline: () -> Unit = {},
    onOpenSetup: () -> Unit = {},
    /** False while another screen covers the map (it stays behind them, so it never reloads or loses its place). */
    active: Boolean = true,
) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val sim by vm.simulation.collectAsStateWithLifecycle()
    val selected by vm.selected.collectAsStateWithLifecycle()
    val capturing by vm.capturing.collectAsStateWithLifecycle()
    val editor by vm.editor.state.collectAsStateWithLifecycle()
    val plan by vm.plan.collectAsStateWithLifecycle()
    val planStatus by vm.planner.status.collectAsStateWithLifecycle()
    val lockTime by vm.planner.lockTime.collectAsStateWithLifecycle()
    val trafficStatus by vm.traffic.status.collectAsStateWithLifecycle()
    val zoneState by vm.zone.state.collectAsStateWithLifecycle()
    val zoneStatus by vm.zonePlanner.status.collectAsStateWithLifecycle()
    val zoneLock by vm.zonePlanner.lockTime.collectAsStateWithLifecycle()
    val indoor = editor.mode == EditMode.Indoor
    val editingSegment by vm.editingSegment.collectAsStateWithLifecycle()
    val timelineOnMap by vm.timelineOnMap.collectAsStateWithLifecycle()
    val timeline by vm.timelines.timeline.collectAsStateWithLifecycle()
    val timelinePlan by vm.timelines.plan.collectAsStateWithLifecycle()
    val showTimeline = timelineOnMap && editor.mode == EditMode.Explore
    val departure by vm.traffic.departure.collectAsStateWithLifecycle()
    // Tap on the plan line → speed & ETA at that point.
    var inspect by remember { mutableStateOf<PlanInspection?>(null) }
    val scope = rememberCoroutineScope()
    val editing = editor.mode != EditMode.Explore
    val starting by vm.starting.collectAsStateWithLifecycle()
    val needsSetup by vm.needsSetup.collectAsStateWithLifecycle()
    var confirmCancel by remember { mutableStateOf(false) }

    /** Keeps what was drawn in the open step and goes back to the trip. */
    fun finishStep() {
        vm.finishEditingSegment(apply = true)
        onOpenTimeline()
    }
    fun cancelStep() {
        vm.finishEditingSegment(apply = false)
        onOpenTimeline()
    }
    val picked = selected.takeIf { !editing || sim.isActive } // otherwise its card isn't shown
    // Back closes the topmost thing instead of leaving the app. (While simulating it leaves: the simulation goes on.)
    BackHandler(enabled = active && (inspect != null || picked != null || (!sim.isActive && (editing || showTimeline)))) {
        when {
            inspect != null -> inspect = null
            picked != null -> vm.select(null)
            editingSegment != null -> finishStep()
            showTimeline -> vm.showTimelineOnMap(false)
            else -> vm.setEditMode(EditMode.Explore)
        }
    }
    LaunchedEffect(sim.isActive) { if (!sim.isActive && editing) vm.select(null) }

    val real = settings?.lastRealLocation
    val cameraState = rememberCameraState(
        CameraPosition(
            target = real?.let { Position(it.lon, it.lat) } ?: Position(0.0, 20.0),
            zoom = if (real != null) 15.0 else 1.5,
        ),
    )
    // Map style (Settings): dark by default; falls back along the chain if a style can't be loaded.
    // Dark = MockRoute's own style bundled in the APK (assets/map_dark.json, built by tools/make_map_style.py):
    // blue water, dark-green parks, buildings lighter than the streets and in 3-D. Online styles are the fallbacks.
    val appContext = androidx.compose.ui.platform.LocalContext.current.applicationContext
    val bundledDark = remember { runCatching { appContext.assets.open("map_dark.json").bufferedReader().use { it.readText() } }.getOrNull() }
    val styleChain: List<BaseStyle> = remember(settings?.mapStyle, bundledDark) {
        val mapStyle = settings?.mapStyle ?: "dark"
        (if (mapStyle != "light" && bundledDark != null) listOf<BaseStyle>(BaseStyle.Json(bundledDark)) else emptyList()) +
            TileStyle.chainFor(mapStyle).map { BaseStyle.Uri(it) }
    }
    var styleIndex by rememberSaveable(settings?.mapStyle) { mutableIntStateOf(0) }
    val ink = MapInk.of(settings?.mapStyle)
    val haptics = androidx.compose.ui.platform.LocalHapticFeedback.current
    val online by vm.online.collectAsStateWithLifecycle()
    LaunchedEffect(online) { if (online) styleIndex = 0 } // back online: try the preferred map again
    val resumable by vm.resumable.collectAsStateWithLifecycle()
    // The map always keeps at least half of the screen: everything at the bottom shares at most 45 % of it.
    val maxBottom = (androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp * 0.45f).dp

    fun flyTo(p: LatLon, zoom: Double = 16.0) = scope.launch {
        cameraState.animateTo(
            cameraState.position.copy(target = Position(p.lon, p.lat), zoom = maxOf(zoom, cameraState.position.zoom)),
            duration = com.mockroute.app.ui.theme.AppMotion.DURATION_MS.milliseconds, // app rule: ≤ 100 ms
        )
    }

    // Show the step that was just opened, or the whole trip, above the panels.
    LaunchedEffect(Unit) {
        vm.focus.collectLatest { places ->
            val ps = places.filter { it != LatLon(0.0, 0.0) }
            if (ps.isEmpty()) return@collectLatest
            val south = ps.minOf { it.lat }
            val north = ps.maxOf { it.lat }
            val west = ps.minOf { it.lon }
            val east = ps.maxOf { it.lon }
            if (GeoMath.haversineMeters(LatLon(south, west), LatLon(north, east)) < 60.0) flyTo(ps.first())
            else cameraState.animateTo(
                BoundingBox(west, south, east, north),
                padding = PaddingValues(start = 48.dp, top = 120.dp, end = 72.dp, bottom = maxBottom + 24.dp),
                duration = com.mockroute.app.ui.theme.AppMotion.DURATION_MS.milliseconds,
            )
        }
    }

    // First launch: grab the real location (no simulation can be running in a fresh process) and fly there.
    var initialFixDone by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (!initialFixDone && !sim.isActive) {
            initialFixDone = true
            vm.captureRealLocation { fix -> fix?.takeIf { vm.editingSegment.value == null && !vm.timelineOnMap.value }?.let { flyTo(LatLon(it.lat, it.lon)) } }
        }
    }

    // While dragging A/B we show the finger position; the editor is updated once on release.
    var dragPreview by remember { mutableStateOf<Pair<Endpoint, LatLon>?>(null) }
    val shownA = dragPreview?.takeIf { it.first == Endpoint.A }?.second ?: editor.a
    val shownB = dragPreview?.takeIf { it.first == Endpoint.B }?.second ?: editor.b

    // Markers pop when they are placed and grow while the finger holds them (see rememberPop).
    val popA = rememberPop(editor.a, held = dragPreview?.first == Endpoint.A)
    val popB = rememberPop(editor.b, held = dragPreview?.first == Endpoint.B)
    val popPoints = rememberPop(editor.waypoints.size.takeIf { it > 0 })
    val popCorners = rememberPop((zoneState.def.vertices.size to zoneState.def.closed).takeIf { it.first > 0 })
    val popPicked = rememberPop(selected)
    val mockShown = rememberGlide(sim.current?.position)

    LaunchedEffect(sim.finished) {
        if (sim.finished && sim.spec !is TrajectorySpec.Static) haptics.performHapticFeedback(HapticFeedbackType.Confirm)
    }

    LaunchedEffect(editor.result?.geometry) { inspect = null } // the point belonged to the previous route
    fun inspectAt(p: LatLon): PlanInspection? =
        (vm.planner.status.value as? PlanStatus.Ready)?.let { inspectPlan(it.generated, p, cameraState.metersPerDpAtTarget * 20) }

    val currentOnLoadFailed by rememberUpdatedState { _: String? ->
        if (styleIndex < styleChain.lastIndex) styleIndex++
    }
    fun tick() = haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
    val currentOnClick by rememberUpdatedState { pos: Position, _: DpOffset ->
        val tapped = LatLon(pos.latitude, pos.longitude)
        // While something runs, nothing can be edited: a tap shows the speed on the route, or picks a place.
        if (vm.simulation.value.isActive) {
            inspect = inspectAt(tapped)
            if (inspect == null) vm.select(if (vm.selected.value == null) tapped else null)
            return@rememberUpdatedState ClickResult.Consume
        }
        if (vm.editor.state.value.mode == EditMode.Indoor) {
            val before = vm.zone.state.value
            vm.zone.onMapTap(tapped)
            if (vm.zone.state.value != before) tick() // something was placed
            return@rememberUpdatedState ClickResult.Consume
        }
        // While tracing, a tap always adds a point (a path may cross itself); a long press shows the speed instead.
        // "Tap map for A" also always sets A.
        val st = vm.editor.state.value
        val placing = st.mode == EditMode.Streets || (st.mode == EditMode.PointToPoint && st.pickTarget == Endpoint.A)
        val hit = if (placing) null else inspectAt(tapped)
        if (hit != null) {
            inspect = hit
            ClickResult.Consume
        } else if (vm.editor.state.value.mode != EditMode.Explore) {
            inspect = null
            if (st.mode == EditMode.PointToPoint && st.lockA && st.lockB) vm.refuse("Start and end are fixed by the neighbouring steps")
            else {
                vm.editor.onMapTap(tapped)
                if (vm.editor.state.value != st) tick()
            }
            ClickResult.Consume
        } else {
            inspect = null
            // Nothing is being edited: a tap picks a place ("Be here" / "Walk here"); another one lets it go.
            if (!vm.timelineOnMap.value) vm.select(if (vm.selected.value == null) tapped else null)
            ClickResult.Consume
        }
    }
    val currentOnLongClick by rememberUpdatedState { pos: Position, _: DpOffset ->
        val p = LatLon(pos.latitude, pos.longitude)
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        if (vm.simulation.value.isActive) {
            vm.select(p)
            return@rememberUpdatedState ClickResult.Consume
        }
        if (vm.editor.state.value.mode == EditMode.Indoor) {
            vm.zone.onMapTap(p)
            return@rememberUpdatedState ClickResult.Consume
        }
        val hit = if (vm.editor.state.value.mode == EditMode.Streets) inspectAt(p) else null
        when {
            hit != null -> inspect = hit
            vm.editor.state.value.mode != EditMode.Explore -> vm.editor.onMapTap(p)
            else -> vm.select(p)
        }
        ClickResult.Consume
    }

    Box(Modifier.fillMaxSize()) {
        MaplibreMap(
            // Drag gestures live on the MAP (not the Box): the Box also holds the sheets, and a tap on a sheet
            // button near a projected corner must not be swallowed as a drag.
            modifier = Modifier
                .fillMaxSize()
                .endpointDrag(
                    enabled = editor.mode == EditMode.PointToPoint && !sim.isActive,
                    cameraState = cameraState,
                    // Fixed (shared) points can't be dragged.
                    a = editor.a.takeUnless { editor.lockA },
                    b = editor.b.takeUnless { editor.lockB },
                    onPreview = { dragPreview = it },
                    onMoved = { which, p -> vm.editor.setEndpoint(which, p) },
                )
                // Stage 8: drag a numbered timeline boundary (a point shared by two segments).
                .mapHandlesDrag(
                    enabled = showTimeline && !sim.isActive,
                    cameraState = cameraState,
                    // Only the first and the last point are movable; shared points are fixed.
                    handles = timeline.boundaries().mapIndexedNotNull { k, p -> if (timeline.isFixed(k)) null else "b$k" to p },
                    onDrag = { id, p -> id.drop(1).toIntOrNull()?.let { vm.timelines.moveFreePoint(it, p) } },
                    onTap = { id ->
                        val k = id.drop(1).toIntOrNull() ?: 0
                        vm.showMessage("Point ${pointLabel(k)}: drag it to move it")
                    },
                )
                .mapHandlesDrag(
                    enabled = indoor && !sim.isActive,
                    cameraState = cameraState,
                    handles = zoneHandles(zoneState, vm.zone.lockEntry, vm.zone.lockExit),
                    onDrag = vm.zone::drag,
                    onTap = { id -> vm.zone.onHandleTap(id)?.let(vm::showMessage) },
                ),
            baseStyle = styleChain[styleIndex.coerceIn(0, styleChain.lastIndex)],
            cameraState = cameraState,
            // MaplibreMap (0.14) remembers its callbacks from the FIRST composition and never updates them, so
            // these lambdas must not capture composition-time values (e.g. the current mode): they forward to
            // rememberUpdatedState holders that always point at the latest handler.
            onMapLoadFailed = { reason -> currentOnLoadFailed(reason) },
            onMapClick = { pos, offset -> currentOnClick(pos, offset) },
            onMapLongClick = { pos, offset -> currentOnLongClick(pos, offset) },
        ) {
            // Stage 8.1: while editing a timeline step, the other steps in grey (drawn below the editor's layers).
            editingSegment?.let { k -> TimelineContextLayers(timeline, (timelinePlan as? TimelinePlanState.Planned)?.plan, k, ink) }
            val pointLabels = remember(editingSegment) { vm.editingLabels() }
            if (indoor) ZoneLayers(zoneState, zoneStatus, remember(zoneStatus, zoneState.def.vertices.firstOrNull()) { vm.roads.lastGraph(zoneState.def) }, pointLabels, ink, popCorners)
            if (showTimeline) TimelineLayers(timeline, (timelinePlan as? TimelinePlanState.Planned)?.plan, ink)

            // Route being edited (simplified for display).
            val editedResult = editor.result
            val routeJson = remember(editedResult?.geometry) {
                lineJson(editedResult?.geometry?.simplify(1.0)?.points ?: emptyList())
            }
            val routeSource = rememberGeoJsonSource(GeoJsonData.JsonString(routeJson))
            LineLayer(
                id = "edited-route-casing",
                source = routeSource,
                color = const(Color.White),
                width = const(8.dp),
                cap = const(LineCap.Round),
                join = const(LineJoin.Round),
            )
            val ready = planStatus as? PlanStatus.Ready
            LineLayer(
                id = "edited-route",
                source = routeSource,
                visible = ready == null,
                color = const(if (editedResult?.isFallback == true) FallbackGrey else RouteBlue),
                width = const(5.dp),
                cap = const(LineCap.Round),
                join = const(LineJoin.Round),
            )
            // Stage 4: speed gradient (data-driven colour per ~30 m chunk) + midpoint duration pill.
            val gradientSource = rememberGeoJsonSource(GeoJsonData.JsonString(ready?.generated?.chunksJson ?: EMPTY_FC))
            LineLayer(
                id = "plan-gradient",
                source = gradientSource,
                color = feature["color"].convertToColor(),
                width = const(5.dp),
                cap = const(LineCap.Round),
                join = const(LineJoin.Round),
            )
            val midSource = rememberGeoJsonSource(GeoJsonData.JsonString(pointJson(ready?.generated?.midpoint)))
            SymbolLayer(
                id = "plan-label",
                source = midSource,
                textField = format(span(const(ready?.generated?.label ?: ""))),
                textFont = const(listOf("Noto Sans Bold")),
                textSize = const(1.0.em),
                textColor = const(Color(0xFF202124)),
                textHaloColor = const(Color.White),
                textHaloWidth = const(4.dp),
                textOffset = offset(0.em, (-1.6).em),
                textAllowOverlap = const(true),
                textIgnorePlacement = const(true),
            )
            // Stage 5: worst traffic points ("≈ 08:14, 14 km/h, +4 min").
            val worstJson = remember(trafficStatus, editor.result?.geometry) {
                val tr = trafficStatus as? TrafficStatus.Ready
                val g = editor.result?.geometry
                if (tr == null || g == null || tr.geometry != g) EMPTY_FC
                else worstPointsJson(tr.analysis, g)
            }
            val worstSource = rememberGeoJsonSource(GeoJsonData.JsonString(worstJson))
            CircleLayer(
                id = "traffic-worst",
                source = worstSource,
                color = const(Color(0xFFC5221F)),
                radius = const(9.dp),
                strokeColor = const(Color.White),
                strokeWidth = const(3.dp),
            )
            SymbolLayer(
                id = "traffic-worst-label",
                source = worstSource,
                textField = format(span(feature["label"].asString())),
                textFont = const(listOf("Noto Sans Bold")),
                textSize = const(0.9.em),
                textColor = const(Color(0xFFC5221F)),
                textHaloColor = const(Color.White),
                textHaloWidth = const(3.dp),
                textOffset = offset(0.em, 1.5.em),
                textAllowOverlap = const(true),
                textIgnorePlacement = const(true),
            )

            val inspectSource = rememberGeoJsonSource(GeoJsonData.JsonString(pointJson(inspect?.point)))
            CircleLayer(
                id = "plan-inspect",
                source = inspectSource,
                color = const(Color.White),
                radius = const(7.dp),
                strokeColor = const(Color(0xFF202124)),
                strokeWidth = const(3.dp),
            )

            val waypointSource = rememberGeoJsonSource(
                GeoJsonData.JsonString(pointsJson(if (editor.mode == EditMode.Streets) editor.waypoints else emptyList())),
            )
            CircleLayer(
                id = "street-waypoints",
                source = waypointSource,
                color = const(RouteBlue),
                radius = const(6.dp * popPoints.value),
                strokeColor = const(Color.White),
                strokeWidth = const(2.dp),
            )

            // Path of the running simulation.
            val playingJson = remember(sim.spec) {
                lineJson(
                    when (val spec = sim.spec) {
                        is TrajectorySpec.StraightLine -> listOf(spec.from, spec.to)
                        is TrajectorySpec.Polyline -> spec.geometry.simplify(1.0).points
                        else -> emptyList()
                    },
                )
            }
            val pathSource = rememberGeoJsonSource(GeoJsonData.JsonString(playingJson))
            LineLayer(
                id = "walk-path",
                source = pathSource,
                color = const(MockRed),
                width = const(3.dp),
                opacity = const(0.6f),
            )
            val realSource = rememberGeoJsonSource(GeoJsonData.JsonString(pointJson(real?.let { LatLon(it.lat, it.lon) })))
            CircleLayer(
                id = "real-location",
                source = realSource,
                color = const(RealBlue),
                radius = const(8.dp),
                strokeColor = const(Color.White),
                strokeWidth = const(2.dp),
                opacity = const(if (sim.isActive) 0.4f else 1f),
                strokeOpacity = const(if (sim.isActive) 0.4f else 1f),
            )
            val pickSource = rememberGeoJsonSource(GeoJsonData.JsonString(pointJson(selected)))
            CircleLayer(
                id = "picked-point",
                source = pickSource,
                color = const(PickOrange),
                radius = const(9.dp * popPicked.value),
                strokeColor = const(Color.White),
                strokeWidth = const(3.dp),
            )
            // A/B endpoints as real map layers: always pinned to their coordinates.
            val p2p = editor.mode == EditMode.PointToPoint
            EndpointLayers("a", if (p2p) shownA else null, pointLabels.first, HandleGreen, popA)
            EndpointLayers("b", if (p2p) shownB else null, pointLabels.second, MockRed, popB)

            // Stage 9 debug overlay: true path (thin line) vs injected points (purple; red during a jump).
            val noiseSamples by com.mockroute.app.sim.NoiseDebug.samples.collectAsStateWithLifecycle()
            val showNoise = settings?.noise?.debugOverlay == true && sim.isActive && noiseSamples.isNotEmpty()
            val truthJson = remember(noiseSamples, showNoise) { if (showNoise) lineJson(noiseSamples.map { it.truth }) else EMPTY_FC }
            val noisyJson = remember(noiseSamples, showNoise, ink) {
                if (!showNoise) EMPTY_FC
                else noiseSamples.joinToString(",", prefix = """{"type":"FeatureCollection","features":[""", postfix = "]}") { s ->
                    """{"type":"Feature","properties":{"color":"${if (s.multipath) "#D93025" else ink.reportedHex}"},"geometry":{"type":"Point","coordinates":[${s.reported.lon},${s.reported.lat}]}}"""
                }
            }
            // Accuracy circle (the reported 68 % radius) around the injected position.
            val circleJson = remember(sim.current, showNoise) {
                val c = sim.current
                if (!showNoise || c == null) EMPTY_FC
                else {
                    val ring = (0..36).joinToString(",") { k ->
                        val p = GeoMath.destination(c.position, k * 10.0, c.accuracyM)
                        "[${p.lon},${p.lat}]"
                    }
                    """{"type":"FeatureCollection","features":[{"type":"Feature","properties":{},"geometry":{"type":"Polygon","coordinates":[[$ring]]}}]}"""
                }
            }
            val circleSource = rememberGeoJsonSource(GeoJsonData.JsonString(circleJson))
            FillLayer(id = "noise-accuracy", source = circleSource, color = const(Color(0xFF1A73E8)), opacity = const(0.15f), outlineColor = const(Color(0xFF1A73E8)))
            val truthSource = rememberGeoJsonSource(GeoJsonData.JsonString(truthJson))
            LineLayer(id = "noise-truth", source = truthSource, color = const(ink.truth), width = const(2.dp))
            val noisySource = rememberGeoJsonSource(GeoJsonData.JsonString(noisyJson))
            CircleLayer(id = "noise-points", source = noisySource, color = feature["color"].convertToColor(), radius = const(3.dp), opacity = const(0.7f))

            val mockSource = rememberGeoJsonSource(GeoJsonData.JsonString(pointJson(mockShown.value)))
            CircleLayer(
                id = "mock-location",
                source = mockSource,
                color = const(MockRed),
                radius = const(8.dp),
                strokeColor = const(Color.White),
                strokeWidth = const(2.dp),
            )
        }

        Reveal((planStatus as? PlanStatus.Ready)?.generated?.scale, Modifier.align(Alignment.TopStart)) {
            SpeedLegend(it, Modifier.windowInsetsPadding(WindowInsets.safeDrawing).padding(start = 12.dp, top = if (sim.isActive) 12.dp else 76.dp))
        }

        // Top: mode toolbar, then the round buttons.
        Column(
            Modifier.align(Alignment.TopCenter).fillMaxWidth().windowInsetsPadding(WindowInsets.safeDrawing).padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            horizontalAlignment = Alignment.End,
        ) {
            // While a trip step is open: only the ways to edit that step (an area has just one). Nothing can be
            // edited while a simulation runs.
            Reveal(!sim.isActive && (editingSegment == null || !indoor)) {
                ModeToolbar(editor.mode, editor.snap, editingStep = editingSegment != null, onMode = vm::setEditMode, onTrace = vm::startTracing)
            }
            SmallFloatingActionButton(onClick = onOpenSettings) {
                Icon(painterResource(R.drawable.ic_settings), contentDescription = "Settings")
            }
            // Tilt the map to see the buildings in 3-D (and back to flat).
            SmallFloatingActionButton(
                onClick = {
                    scope.launch {
                        val tilted = cameraState.position.tilt > 5.0
                        cameraState.animateTo(
                            cameraState.position.copy(tilt = if (tilted) 0.0 else 55.0, zoom = if (tilted) cameraState.position.zoom else maxOf(cameraState.position.zoom, 16.0)),
                            duration = com.mockroute.app.ui.theme.AppMotion.DURATION_MS.milliseconds,
                        )
                    }
                },
                modifier = Modifier.semantics { contentDescription = "3D view" },
            ) { androidx.compose.material3.Text("3D", style = MaterialTheme.typography.labelLarge) }
            FloatingActionButton(
                onClick = ::finishStep, // like "Done", if a step is open
                modifier = Modifier.height(48.dp),
                containerColor = com.mockroute.app.ui.theme.AppColors.Green,
                contentColor = Color(0xFF00210F),
            ) {
                Row(Modifier.padding(horizontal = 14.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("⏱", style = MaterialTheme.typography.titleSmall)
                    Text("Trip", style = MaterialTheme.typography.titleSmall)
                }
            }
            SmallFloatingActionButton(onClick = {
                if (sim.isActive) {
                    // Don't read the location now: it would be our own mock. Show the stored real fix.
                    real?.let { flyTo(LatLon(it.lat, it.lon)) }
                } else {
                    vm.captureRealLocation { fix -> fix?.let { flyTo(LatLon(it.lat, it.lon)) } }
                }
            }) {
                if (capturing) {
                    CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                } else {
                    Icon(painterResource(R.drawable.ic_my_location), contentDescription = "My real location", tint = RealBlue)
                }
            }
            Reveal(sim.current != null) {
                SmallFloatingActionButton(onClick = { sim.current?.let { flyTo(it.position) } }) {
                    Icon(painterResource(R.drawable.ic_notification), contentDescription = "Mocked location", tint = MockRed)
                }
            }
        }

        // Bottom: attribution + sheets.
        Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().windowInsetsPadding(WindowInsets.navigationBars).heightIn(max = maxBottom),
        ) {
            // First, so that a long panel can never push it off the screen.
            Text(
                TileStyle.ATTRIBUTION,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .align(Alignment.End)
                    .background(MaterialTheme.colorScheme.background.copy(alpha = 0.7f))
                    .padding(horizontal = 4.dp)
                    .padding(end = 6.dp, bottom = 2.dp),
            )
            // The phone isn't ready yet: say so before anything is tried in vain.
            Reveal(needsSetup && !sim.isActive && editingSegment == null) {
                Banner("The phone isn't set up yet: nothing can start.", MaterialTheme.colorScheme.tertiaryContainer) { Button(onClick = onOpenSetup) { Text("Set up") } }
            }
            Reveal((timelinePlan as? TimelinePlanState.Planning)?.takeIf { !sim.isActive && editingSegment == null }) { p ->
                Banner("${I18n.tr("Preparing step")} ${p.segment + 1} / ${p.of}…", MaterialTheme.colorScheme.secondaryContainer) {
                    CircularProgressIndicator(Modifier.padding(6.dp).size(20.dp), strokeWidth = 2.dp)
                }
            }
            Reveal(starting && !editing && selected == null) {
                Banner("Starting: reading your real location first…", MaterialTheme.colorScheme.secondaryContainer) {
                    CircularProgressIndicator(Modifier.padding(6.dp).size(20.dp), strokeWidth = 2.dp)
                }
            }
            Reveal(!editing && !showTimeline && !sim.isActive && selected == null && !starting && !needsSetup) {
                Banner("Tap the map to be somewhere, or choose Route, Trace, Draw or Area above.", MaterialTheme.colorScheme.surface) {}
            }
            Reveal(!online) {
                Surface(Modifier.padding(horizontal = 12.dp, vertical = 2.dp), shape = MaterialTheme.shapes.small, color = MaterialTheme.colorScheme.tertiaryContainer) {
                    Text("Offline: showing saved map and routes only", Modifier.padding(horizontal = 12.dp, vertical = 6.dp), style = MaterialTheme.typography.labelMedium)
                }
            }
            Reveal(resumable?.takeIf { !sim.isActive && !starting }) { r ->
                Surface(Modifier.padding(horizontal = 12.dp, vertical = 4.dp), shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.secondaryContainer, shadowElevation = 4.dp) {
                    Row(Modifier.padding(horizontal = 14.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        androidx.compose.material3.Text(
                            "“${r.name}” ${I18n.tr("was interrupted at")} ${(100 * r.elapsedS / r.totalS.coerceAtLeast(1.0)).toInt()} %",
                            style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = vm::dismissResume) { Text("Dismiss") }
                        Button(onClick = vm::resumeTrip) { Text("Resume trip") }
                    }
                }
            }
            Reveal(editingSegment?.takeIf { !sim.isActive }) { k ->
                val missing = vm.stepMissing(editor, zoneState)
                Surface(
                    Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.tertiaryContainer,
                    shadowElevation = 4.dp,
                ) {
                    Row(Modifier.padding(horizontal = 14.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("${I18n.tr("Editing step")} ${pointLabel(k)} → ${pointLabel(k + 1)}", style = MaterialTheme.typography.bodyMedium)
                            // What's left to do before Done works.
                            Reveal(missing) { Text(it, style = MaterialTheme.typography.bodySmall) }
                        }
                        TextButton(onClick = { if (vm.stepChanged()) confirmCancel = true else cancelStep() }) { Text("Cancel") }
                        Button(onClick = ::finishStep, enabled = missing == null) { Text("Done") }
                    }
                }
            }
            Reveal(showTimeline && editingSegment == null && !sim.isActive) {
                Surface(Modifier.padding(horizontal = 12.dp, vertical = 4.dp), shape = MaterialTheme.shapes.large, shadowElevation = 4.dp) {
                    Row(Modifier.padding(horizontal = 14.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("“${timeline.name}”: ${I18n.tr("drag the first or last point to move it")}", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                        TextButton(onClick = { vm.showTimelineOnMap(false) }) { Text("Hide") }
                        TextButton(onClick = onOpenTimeline) { Text("Open") }
                    }
                }
            }
            Reveal(inspect) { ins ->
                Surface(
                    Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                    shape = MaterialTheme.shapes.large,
                    shadowElevation = 4.dp,
                ) {
                    Row(Modifier.padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(ins.text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                        TextButton(onClick = { inspect = null }) { Text("OK") }
                    }
                }
            }
            if (active) MessageBar(vm) // covered: the screen on top shows it
            Reveal(sim.takeIf { it.isActive }) { sim ->
                SimulationCard(
                    status = sim.status,
                    label = if (sim.finished && sim.spec !is TrajectorySpec.Static) "Arrived" else sim.spec?.label ?: "",
                    speedKmh = Units.msToKmh(sim.current?.speedMps ?: 0.0),
                    point = sim.current?.position,
                    progress = progressOf(sim),
                    moving = sim.spec !is TrajectorySpec.Static && !sim.finished,
                    remainingM = when (val spec = sim.spec) {
                        is TrajectorySpec.StraightLine -> sim.current?.let { GeoMath.haversineMeters(it.position, spec.to) }
                        is TrajectorySpec.Polyline -> (spec.geometry.lengthM - sim.elapsedSeconds * spec.speedMps).coerceAtLeast(0.0)
                        is TrajectorySpec.Plan -> (spec.plan.distanceM - spec.plan.stateAtTime(sim.elapsedSeconds).distanceM).coerceAtLeast(0.0)
                        is TrajectorySpec.Zone -> (spec.zone.plan.distanceM - spec.zone.plan.stateAtTime(sim.elapsedSeconds).distanceM).coerceAtLeast(0.0)
                        is TrajectorySpec.Timeline -> null
                        else -> null
                    },
                    onPause = vm::pause,
                    onResume = vm::resume,
                    onStop = vm::stop,
                    onSkip = if ((sim.spec as? TrajectorySpec.Timeline)?.trajectory?.nextStart(sim.elapsedSeconds) != null) vm::skipSegment else null,
                    timelineLabel = (sim.spec as? TrajectorySpec.Timeline)?.let { "${it.trajectory.labelAt(sim.elapsedSeconds)}" },
                )
            }
            Reveal(indoor && !sim.isActive) {
                ZoneSheet(vm, zoneState, zoneStatus, zoneLock, starting, inTrip = editingSegment != null, onOpenPlan = onOpenPlan)
            }
            Reveal(editor.takeIf { editing && !indoor && !sim.isActive }) { editor ->
                SegmentSheet(
                    state = editor,
                    onProfile = vm::setProfile,
                    onUndo = vm.editor::undo,
                    onClear = vm::clearRoute,
                    onPick = vm.editor::pickNext,
                    onUseRealA = { vm.editor.useRealLocationAsA(vm.realLatLon()) },
                    onStartAtReal = { vm.realLatLon()?.let(vm.editor::addWaypoint) },
                    onRetry = vm.editor::refresh,
                    plan = plan,
                    onOpenPlan = onOpenPlan,
                    planStatus = planStatus,
                    starting = starting,
                    inTrip = editingSegment != null,
                    lockTime = lockTime,
                    onReroll = vm.planner::reroll,
                    onLockTime = vm.planner::setLockTime,
                    onPlayPlan = vm::playPlan,
                    trafficStatus = trafficStatus,
                    departure = departure,
                    requestsToday = vm.traffic.requestsToday(settings),
                    onDeparture = vm.traffic::setDeparture,
                    onRefetch = vm.traffic::refetchNow,
                    trafficCacheInfo = vm.trafficCacheInfo(trafficStatus),
                )
            }
            Reveal(selected?.takeIf { !editing || sim.isActive }) { p ->
                PointSheet(
                    point = p,
                    distanceFromM = (sim.current?.position ?: real?.let { LatLon(it.lat, it.lon) })
                        ?.let { GeoMath.haversineMeters(it, p) },
                    onSimulate = { vm.simulateHere(p) },
                    onWalk = { vm.walkStraightTo(p) },
                    onClose = { vm.select(null) },
                    starting = starting,
                )
            }
        }
        if (confirmCancel) AlertDialog(
            onDismissRequest = { confirmCancel = false },
            title = { Text("Discard the changes to this step?") },
            text = { Text("What you changed since you opened it will be lost.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmCancel = false
                    cancelStep()
                }) { Text("Discard") }
            },
            dismissButton = { TextButton(onClick = { confirmCancel = false }) { Text("Keep editing") } },
        )
    }
}

private fun worstPointsJson(a: com.mockroute.core.traffic.TrafficAnalysis, g: com.mockroute.core.route.RouteGeometry): String {
    if (a.worst.isEmpty()) return EMPTY_FC
    return a.worst.joinToString(",", prefix = """{"type":"FeatureCollection","features":[""", postfix = "]}") { w ->
        val p = g.pointAtDistance(w.atM).position
        val label = String.format(
            Locale.US, "≈ %s, %.0f km/h, +%d min", clock(w.arrivalEpochS), w.speedMps * 3.6, Math.round(w.delayS / 60.0),
        )
        """{"type":"Feature","properties":{"label":"$label"},"geometry":{"type":"Point","coordinates":[${p.lon},${p.lat}]}}"""
    }
}

class PlanInspection(val point: LatLon, val text: String)

/** Nearest point of the plan to [tap] if within [thresholdM]: speed there and ETA from the start. */
private fun inspectPlan(g: GeneratedPlan, tap: LatLon, thresholdM: Double): PlanInspection? {
    val (along, off) = g.geometry.project(tap)
    if (off > thresholdM.coerceAtLeast(5.0)) return null
    val (t, v) = g.plan.timeAtDistance(along * g.plan.distanceM / g.geometry.lengthM)
    val text = String.format(
        Locale.US, "%s from start · %.1f km/h · ETA +%s",
        formatDistance(along), v * 3.6, fmtHmm(t),
    )
    return PlanInspection(g.geometry.pointAtDistance(along).position, text)
}

@Composable
internal fun EndpointLayers(id: String, point: LatLon?, label: String, color: Color, pop: State<Float>? = null) {
    val source = rememberGeoJsonSource(GeoJsonData.JsonString(pointJson(point)))
    CircleLayer(
        id = "endpoint-$id",
        source = source,
        color = const(color),
        radius = const(15.dp * (pop?.value ?: 1f)),
        strokeColor = const(Color.White),
        strokeWidth = const(3.dp),
    )
    SymbolLayer(
        id = "endpoint-$id-label",
        source = source,
        textField = format(span(const(label))),
        textFont = const(listOf("Noto Sans Bold")),
        textSize = const(1.1.em),
        textColor = const(Color.White),
        textAllowOverlap = const(true),
        textIgnorePlacement = const(true),
    )
}

@Composable
private fun PointSheet(
    point: LatLon,
    distanceFromM: Double?,
    onSimulate: () -> Unit,
    onWalk: () -> Unit,
    onClose: () -> Unit,
    starting: Boolean = false,
) {
    // Nobody walks for more than the 6 h a route may take.
    val tooFar = distanceFromM != null && distanceFromM / 1.4 > 6 * 3600
    Card(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 6.dp),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Selected point", style = MaterialTheme.typography.titleMedium)
                    Text(
                        String.format(Locale.US, "%.6f, %.6f", point.lat, point.lon),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    distanceFromM?.let {
                        val walk = it / 1.4
                        Text(
                            "${formatDistance(it)} ${I18n.tr("away")} · " + if (tooFar) I18n.tr("too far to walk") else "${I18n.tr("walk")} ≈ ${Units.formatDuration(walk)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                TextButton(onClick = onClose) { Text("Close") }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onSimulate, modifier = Modifier.weight(1f), busy = starting) { Text(if (starting) "Starting…" else "Be here") }
                FilledTonalButton(onClick = onWalk, modifier = Modifier.weight(1f), enabled = !starting && !tooFar) { Text("Walk here") }
            }
        }
    }
}

/** Share of the way done (0–1) and seconds left; null for staying in one place. */
private fun progressOf(sim: com.mockroute.app.sim.SimulationState): Pair<Float, Double>? {
    val total = when (val spec = sim.spec) {
        is TrajectorySpec.Timeline -> spec.trajectory.durationSeconds
        is TrajectorySpec.Plan -> spec.plan.totalTimeS
        is TrajectorySpec.Zone -> spec.zone.durationSeconds
        is TrajectorySpec.StraightLine -> GeoMath.haversineMeters(spec.from, spec.to) / 1.4
        else -> return null
    }
    if (total <= 0) return null
    return if (sim.finished) 1f to 0.0 else (sim.elapsedSeconds / total).toFloat().coerceIn(0f, 1f) to (total - sim.elapsedSeconds).coerceAtLeast(0.0)
}

/** Position that glides to each new value in 0.1 s instead of jumping (far away it does jump). Read it inside the map. */
@Composable
private fun rememberGlide(target: LatLon?): State<LatLon?> {
    val shown = remember { mutableStateOf(target) }
    LaunchedEffect(target) {
        val from = shown.value
        if (target == null || from == null || GeoMath.haversineMeters(from, target) > 200.0) shown.value = target
        else animate(0f, 1f, animationSpec = com.mockroute.app.ui.theme.AppMotion.spec()) { f, _ ->
            shown.value = LatLon(from.lat + (target.lat - from.lat) * f, from.lon + (target.lon - from.lon) * f)
        }
    }
    return shown
}

/** One line of information above the panels, with room for a button. */
@Composable
private fun Banner(text: String, color: Color, action: @Composable () -> Unit) {
    Surface(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp), shape = MaterialTheme.shapes.large, color = color, shadowElevation = 4.dp) {
        Row(Modifier.heightIn(min = 44.dp).padding(horizontal = 14.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(text, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
            action()
        }
    }
}

@Composable
internal fun SimulationCard(
    status: SimStatus,
    label: String,
    speedKmh: Double,
    point: LatLon?,
    /** False while standing in one place or after arriving: there's nothing to pause. */
    moving: Boolean,
    /** Share of the way done (0–1) and seconds left. */
    progress: Pair<Float, Double>?,
    remainingM: Double?,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onStop: () -> Unit,
    onSkip: (() -> Unit)? = null,
    timelineLabel: String? = null,
) {
    val paused = status == SimStatus.Paused
    val container by animateColorAsState(
        if (paused) MaterialTheme.colorScheme.tertiaryContainer else MaterialTheme.colorScheme.secondaryContainer,
        com.mockroute.app.ui.theme.AppMotion.spec(), label = "status",
    )
    Surface(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp), shape = MaterialTheme.shapes.large, color = container, shadowElevation = 6.dp) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text((if (paused) "⏸ ${I18n.tr("Paused")} · " else "") + I18n.tr(label), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                if (moving && !paused) Text(UiUnits.speed(speedKmh / 3.6), style = MaterialTheme.typography.titleMedium)
            }
            val left = progress?.second?.takeIf { it > 0 }?.let { "${Units.formatDuration(it)} ${I18n.tr("left")}" }
            val detail = when {
                !moving && progress != null -> I18n.tr("You stay here until you tap Stop.")
                !moving -> point?.let { String.format(Locale.US, "%.5f, %.5f", it.lat, it.lon) }
                else -> listOfNotNull(timelineLabel, left, remainingM?.let(::formatDistance)).joinToString(" · ")
            }
            detail?.takeIf { it.isNotEmpty() }?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
            progress?.let { (done, _) ->
                val shown by animateFloatAsState(done, com.mockroute.app.ui.theme.AppMotion.spec(), label = "progress")
                LinearProgressIndicator(
                    progress = { shown }, modifier = Modifier.fillMaxWidth(),
                    color = LocalContentColor.current, trackColor = LocalContentColor.current.copy(alpha = 0.2f),
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (moving) {
                    if (paused) Button(onClick = onResume, modifier = Modifier.weight(1f)) { Text("Resume") }
                    else OutlinedButton(onClick = onPause, modifier = Modifier.weight(1f)) { Text("Pause") }
                    onSkip?.let { OutlinedButton(onClick = it, modifier = Modifier.weight(1f)) { Text("Next step") } }
                }
                Button(onClick = onStop, modifier = Modifier.weight(1f), danger = true) { Text("Stop") }
            }
        }
    }
}

internal fun formatDistance(m: Double): String = UiUnits.distance(m)

private fun pointLabel(k: Int): String = com.mockroute.core.timeline.Timeline.pointLabel(k)

private fun pointJson(p: LatLon?): String =
    if (p == null) EMPTY_FC
    else """{"type":"FeatureCollection","features":[{"type":"Feature","properties":{},"geometry":{"type":"Point","coordinates":[${p.lon},${p.lat}]}}]}"""

private fun lineJson(points: List<LatLon>): String =
    if (points.size < 2) EMPTY_FC
    else """{"type":"FeatureCollection","features":[{"type":"Feature","properties":{},"geometry":{"type":"LineString","coordinates":[${
        points.joinToString(",") { "[${it.lon},${it.lat}]" }
    }]}}]}"""

private fun pointsJson(points: List<LatLon>): String =
    if (points.isEmpty()) EMPTY_FC
    else """{"type":"FeatureCollection","features":[${
        points.joinToString(",") { """{"type":"Feature","properties":{},"geometry":{"type":"Point","coordinates":[${it.lon},${it.lat}]}}""" }
    }]}"""

private const val EMPTY_FC = """{"type":"FeatureCollection","features":[]}"""
