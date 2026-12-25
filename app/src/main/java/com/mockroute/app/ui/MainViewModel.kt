package com.mockroute.app.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.mockroute.app.MockRouteApp
import com.mockroute.app.data.AppSettings
import com.mockroute.app.data.RealFix
import com.mockroute.app.location.RealLocationReader
import com.mockroute.app.mock.GmsSupport
import com.mockroute.app.mock.MockAppCheck
import com.mockroute.app.mock.MockLocationService
import com.mockroute.app.net.RouteCache
import com.mockroute.app.net.RoutingService
import com.mockroute.app.setup.SetupChecks
import com.mockroute.app.setup.SetupStatus
import com.mockroute.app.sim.SimError
import com.mockroute.app.sim.SimulationRepository
import com.mockroute.app.sim.SimulationState
import com.mockroute.app.sim.TrajectorySpec
import com.mockroute.core.geo.GeoMath
import com.mockroute.core.geo.LatLon
import com.mockroute.core.plan.AutoSettings
import com.mockroute.core.plan.SegmentPlanSettings
import com.mockroute.core.route.RoutingProfile
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@OptIn(kotlinx.coroutines.FlowPreview::class)
class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val repo = (app as MockRouteApp).settings
    private val reader = RealLocationReader(app)

    /** null until DataStore has been read once. */
    val settings: StateFlow<AppSettings?> = repo.settings.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val simulation: StateFlow<SimulationState> = SimulationRepository.state

    private val _selected = MutableStateFlow<LatLon?>(null)
    val selected: StateFlow<LatLon?> = _selected.asStateFlow()

    /** Name of the selected point, if it came from a search or another app. */
    private val _selectedName = MutableStateFlow<String?>(null)
    val selectedName: StateFlow<String?> = _selectedName.asStateFlow()

    private val _setup = MutableStateFlow(SetupStatus())
    val setup: StateFlow<SetupStatus> = _setup.asStateFlow()

    private val _capturing = MutableStateFlow(false)
    val capturing: StateFlow<Boolean> = _capturing.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    /** What comes with [message]: a button ("Undo"), and whether it explains something that isn't possible. */
    class MessageExtra(val refused: Boolean = false, val action: String? = null, val onAction: () -> Unit = {})
    private val _messageExtra = MutableStateFlow(MessageExtra())
    val messageExtra: StateFlow<MessageExtra> = _messageExtra.asStateFlow()

    /** From the tap on Start until the simulation runs (reading the real location can take 10 s). */
    private val _starting = MutableStateFlow(false)
    val starting: StateFlow<Boolean> = _starting.asStateFlow()

    /** Something the phone needs before anything can be simulated is missing. */
    private val _needsSetup = MutableStateFlow(false)
    val needsSetup: StateFlow<Boolean> = _needsSetup.asStateFlow()

    /** Places the map should show (all of them), e.g. the step that was just opened. */
    private val _focus = kotlinx.coroutines.flow.MutableSharedFlow<List<LatLon>>(extraBufferCapacity = 1)
    val focus = _focus.asSharedFlow()

    /** Shown when the user tries to simulate without being the selected mock app. */
    private val _notMockAppDialog = MutableStateFlow(false)
    val notMockAppDialog: StateFlow<Boolean> = _notMockAppDialog.asStateFlow()

    private val _disclaimerDialog = MutableStateFlow(false)
    val disclaimerDialog: StateFlow<Boolean> = _disclaimerDialog.asStateFlow()

    val gmsAvailable: Boolean = GmsSupport.isAvailable(app)

    val routeCache = RouteCache(app)
    val routing = RoutingService(routeCache)
    val editor = RouteEditor(viewModelScope, routing) { settings.value }

    fun realLatLon(): LatLon? = settings.value?.lastRealLocation?.let { LatLon(it.lat, it.lon) }

    fun setEditMode(mode: EditMode) {
        select(null)
        stopPreview()
        editor.setMode(mode, realLatLon())
    }

    /** Trace ([snap] to the streets) or free drawing. */
    fun startTracing(snap: Boolean) {
        select(null)
        stopPreview()
        editor.startTracing(snap)
    }

    fun setRoutingProvider(id: String) = viewModelScope.launch { repo.setRoutingProvider(id) }
    fun setOrsKey(key: String) = viewModelScope.launch { repo.setOrsApiKey(key) }
    fun setGraphHopperKey(key: String) = viewModelScope.launch { repo.setGraphHopperApiKey(key) }

    private val routeForPlan: StateFlow<RouteToPlan> =
        editor.state.map { st -> st.result.takeUnless { st.loading }.let { RouteToPlan(it?.geometry, st.profile, it?.durationS) } }
            .distinctUntilChanged()
            .stateIn(viewModelScope, SharingStarted.Eagerly, RouteToPlan(null, RoutingProfile.Walk, null))

    // ---- Stage 5: traffic --------------------------------------------------------------------------
    val trafficCache = com.mockroute.app.net.TrafficDiskCache(app)
    val traffic = TrafficController(viewModelScope, repo, trafficCache, routeForPlan, settings)

    // ---- Stage 3: speed / time / acceleration of the route being edited ------------------------------

    /** Values set by hand; null = automatic (the provider's values for this route). */
    private val _custom = MutableStateFlow<SegmentPlanSettings?>(null)
    val customPlan: StateFlow<SegmentPlanSettings?> = _custom.asStateFlow()

    /** The route [_custom] was set for: another route starts with its own automatic values. */
    private var customRoute: RouteId? = null

    private data class RouteId(val points: List<LatLon>, val profile: RoutingProfile) {
        /** Same route, also when a point (or the phone's real location) moved just a few metres. */
        fun sameAs(o: RouteId) = profile == o.profile && points.size == o.points.size &&
            points.indices.all { GeoMath.haversineMeters(points[it], o.points[it]) < 30.0 }
    }

    /** Null while no route is being edited (looking at the map, or an area). */
    private fun routeId(st: RouteEditorState): RouteId? = when (st.mode) {
        EditMode.PointToPoint -> RouteId(listOfNotNull(st.a, st.b), st.profile)
        EditMode.Streets -> RouteId(st.waypoints, st.profile)
        EditMode.Explore, EditMode.Indoor -> null
    }

    /** What the route uses now: the hand-set values or the automatic ones. */
    val plan: StateFlow<SegmentPlanSettings> = combine(_custom, routeForPlan, traffic.status) { custom, _, _ -> custom ?: automaticPlan() }
        .stateIn(viewModelScope, SharingStarted.Eagerly, SegmentPlanSettings.defaults(RoutingProfile.Walk, 1000.0))

    fun updatePlan(transform: (SegmentPlanSettings) -> SegmentPlanSettings) {
        customRoute = routeId(editor.state.value)
        _custom.value = transform(_custom.value ?: automaticPlan()).copy(autoFromTraffic = false)
    }

    /** The one slider: the whole route in [totalS]; the speed follows. [variation] null = as it was. */
    fun setRouteTime(totalS: Double, variation: AutoSettings.Variation? = null) {
        val profile = routeForPlan.value.profile
        val g = routeForPlan.value.geometry ?: return
        updatePlan { p ->
            val v = variation ?: AutoSettings.variationOf(profile, p) ?: AutoSettings.Variation.Natural
            AutoSettings.forTime(profile, g.lengthM, totalS, v, p.aMaxMps2, p.accelPreset)
        }
    }

    /** Back to the provider's values. */
    fun resetPlan() {
        _custom.value = null
    }

    fun setProfile(p: RoutingProfile) {
        if (p == editor.state.value.profile) return
        resetPlan() // walking values make no sense by car
        editor.setProfile(p)
    }

    /** Where the automatic values of the current route come from (null without a route). */
    val automatic: StateFlow<AutoSettings.Result?> = combine(routeForPlan, traffic.status) { _, _ -> automaticResult() }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private fun automaticPlan(): SegmentPlanSettings =
        automaticResult()?.settings ?: SegmentPlanSettings.defaults(editor.state.value.profile, 1000.0)

    /** Data-driven values for the current route (see AutoSettings): traffic → the router's own time → standard speed. */
    private fun automaticResult(): AutoSettings.Result? {
        val st = editor.state.value
        val g = st.result?.geometry?.takeIf { it.size >= 2 && it.lengthM >= 1.0 } ?: return null
        val analysis = (traffic.status.value as? TrafficStatus.Ready)?.takeIf { it.geometry == g }?.analysis
        return AutoSettings.forRoute(
            st.profile, g.lengthM, st.result?.takeUnless { st.loading }?.durationS, System.currentTimeMillis() / 1000 + 60, java.time.ZoneId.systemDefault(), analysis,
        )
    }

    private fun initPlan() {
        // Hand-set values belong to the route they were set for. Trip steps keep theirs until "Reset to automatic".
        viewModelScope.launch {
            editor.state.map(::routeId).distinctUntilChanged().collect { id ->
                val mine = customRoute
                if (id != null && _editingSegment.value == null && _custom.value != null && (mine == null || !id.sameAs(mine))) resetPlan()
            }
        }
    }

    // ---- Stage 4: generated speed plan ------------------------------------------------------------
    val planner = PlanController(viewModelScope, routeForPlan, _custom, traffic.status)

    // ---- Stage 6: INDOOR zone --------------------------------------------------------------------------
    val zone = ZoneEditor()
    private val zoneDef: StateFlow<com.mockroute.core.zone.ZoneDefinition> =
        zone.state.map { it.def }.distinctUntilChanged().stateIn(viewModelScope, SharingStarted.Eagerly, com.mockroute.core.zone.ZoneDefinition())
    /** Speed & time of the area set by hand; null = the standard ones for its kind and profile. */
    private val _zoneCustom = MutableStateFlow<SegmentPlanSettings?>(null)
    val zoneCustomPlan: StateFlow<SegmentPlanSettings?> = _zoneCustom.asStateFlow()
    val zonePlanSettings: StateFlow<SegmentPlanSettings> = combine(_zoneCustom, zoneDef) { custom, d -> custom ?: standardZonePlan(d) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, SegmentPlanSettings.zoneDefaults())

    private fun standardZonePlan(d: com.mockroute.core.zone.ZoneDefinition): SegmentPlanSettings =
        if (d.kind == com.mockroute.core.zone.ZoneKind.Indoor) SegmentPlanSettings.zoneDefaults() else SegmentPlanSettings.streetDefaults(d.profile)

    // Stage 7: street-zone roads (Overpass, cached 30 days).
    val overpass = com.mockroute.app.net.OverpassClient(app)
    val roads = RoadController(viewModelScope, repo, overpass) { polygon -> zone.setRoadsPolygon(polygon) }
    val zonePlanner = ZonePlanController(viewModelScope, zoneDef, zonePlanSettings, roads)

    fun overpassRequestsToday(s: com.mockroute.app.data.AppSettings?): Int =
        if (s != null && s.overpassRequestDay == java.time.LocalDate.now().toString()) s.overpassRequestCount else 0

    /** Manual "Update streets": exactly one Overpass query for the current shape. */
    fun refreshRoads() = roads.load(zone.state.value.def, force = true, requestsToday = overpassRequestsToday(settings.value))

    fun setZoneKind(kind: com.mockroute.core.zone.ZoneKind) {
        if (kind == zone.state.value.def.kind) return
        _zoneCustom.value = null
        zone.setKind(kind)
    }

    fun setZoneProfile(p: RoutingProfile) {
        if (p == zone.state.value.def.profile) return
        _zoneCustom.value = null
        zone.setProfile(p)
    }

    fun updateZonePlan(transform: (SegmentPlanSettings) -> SegmentPlanSettings) {
        _zoneCustom.value = transform(_zoneCustom.value ?: standardZonePlan(zone.state.value.def))
    }

    /** How long to stay, and the usual speed: the ranges around them grow and shrink with them. */
    fun setZoneTime(typicalS: Double) = updateZonePlan { it.copy(time = it.time.scaledTo(typicalS, com.mockroute.core.plan.CoupledSliders.T_CAP)) }
    fun setZoneSpeed(typicalMps: Double) = updateZonePlan { it.copy(speed = it.speed.scaledTo(typicalMps, 100 / 3.6)) }

    fun resetZonePlan() {
        _zoneCustom.value = null
    }

    /** Feasibility distance for the zone: the shortest inside path A→B. */
    fun zoneShortestPath(): Double? = zonePlanner.shortestPath(zone.state.value.def)

    fun playZone() {
        val ready = zonePlanner.status.value as? ZoneStatus.Ready
        if (ready == null) {
            refuse("Finish the area first (its shape, start and end points)")
            return
        }
        startWith(leave = leaveAtOrNull()) { alt, _ -> TrajectorySpec.Zone(ready.generated.zone, alt) }
    }

    private fun initZone() {
        zone.onRefused = { refuse(it) }
        // Street zone: load roads (cache first — 0 requests if cached) whenever a closed street zone is shown,
        // and snap A/B to the nearest road once the graph exists.
        viewModelScope.launch {
            zoneDef.map { Triple(it.kind, it.closed, it.roadsPolygon) }.distinctUntilChanged().collect { (kind, closed, _) ->
                if (kind == com.mockroute.core.zone.ZoneKind.Streets && closed) {
                    roads.load(zone.state.value.def, force = false, requestsToday = overpassRequestsToday(settings.value))
                }
            }
        }
        viewModelScope.launch {
            zonePlanner.status.collect {
                val g = roads.lastGraph(zone.state.value.def)
                val f = zone.state.value.frame
                val hadSnapper = zone.roadSnapper != null
                zone.roadSnapper = if (g != null && f != null && g.nodeCount > 0) { p ->
                    f.toLatLon(g.snap(f.toLocal(p)).point)
                } else null
                // First time roads are available: show A/B where they really start/end (on the road).
                if (!hadSnapper && zone.roadSnapper != null) zone.resnapEndpoints()
            }
        }
        viewModelScope.launch {
            repo.zoneDefinition()?.let(zone::load)
            // Older versions also stored the standard values: only different ones are the user's own.
            _zoneCustom.value = repo.zonePlan()?.takeIf { p ->
                p != SegmentPlanSettings.zoneDefaults() && RoutingProfile.entries.none { p == SegmentPlanSettings.streetDefaults(it) }
            }
            // While a trip step is open the editor holds the step's area, not this one.
            launch { zoneDef.drop(1).debounce(500).collect { if (_editingSegment.value == null) repo.setZoneDefinition(it) } }
            launch { _zoneCustom.drop(1).debounce(500).collect { if (_editingSegment.value == null) repo.setZonePlan(it) } }
        }
    }

    // ---- Stage 8: timeline -------------------------------------------------------------------------
    val timelineStore = com.mockroute.app.data.TimelineStore(app)
    val timelines = TimelineController(
        viewModelScope, repo, timelineStore, routing, overpass, trafficCache,
        settings = { settings.value }, realLocation = { realLatLon() },
    )

    /** Index of the timeline segment currently open in the map editors, or null. */
    private val _editingSegment = MutableStateFlow<Int?>(null)
    val editingSegment: StateFlow<Int?> = _editingSegment.asStateFlow()
    private var savedRouteEditor: RouteEditorState? = null
    private var savedZone: com.mockroute.core.zone.ZoneDefinition? = null
    private var savedCustom: SegmentPlanSettings? = null
    private var savedCustomRoute: RouteId? = null
    private var savedZoneCustom: SegmentPlanSettings? = null

    private val _timelineOnMap = MutableStateFlow(false)
    val timelineOnMap: StateFlow<Boolean> = _timelineOnMap.asStateFlow()
    fun showTimelineOnMap(on: Boolean) {
        if (on) finishEditingSegment(apply = true) // the map can only show one of the two
        _timelineOnMap.value = on
        if (on) {
            setEditMode(EditMode.Explore)
            val t = timelines.timeline.value
            _focus.tryEmit(t.segments.flatMap(::placesOf) + t.anchor)
        }
    }

    private fun placesOf(seg: com.mockroute.core.timeline.Segment): List<LatLon> = when (seg) {
        is com.mockroute.core.timeline.Segment.Route -> listOf(seg.start, seg.end) + seg.waypoints
        is com.mockroute.core.timeline.Segment.IndoorZone -> listOf(seg.start, seg.end) + seg.zone.vertices
        is com.mockroute.core.timeline.Segment.StreetZone -> listOf(seg.start, seg.end) + seg.zone.vertices
        is com.mockroute.core.timeline.Segment.Pause -> listOf(seg.start)
    }

    /** A finished route step from the end of the trip to [p]. */
    fun addTripRouteTo(p: LatLon) {
        finishEditingSegment(apply = true)
        when {
            simulation.value.isActive -> refuse("Stop the current simulation first")
            !timelines.startKnown -> refuse("Your location isn't known yet: tap the location button on the map first")
            !timelines.addRouteTo(p) -> refuse("The trip already ends there")
        }
    }

    /** The step that was just added and never finished: Cancel removes it again. */
    private var newStepId: String? = null

    /** Adds a step and opens it at once. Returns its index if it is a pause (edited in a dialog), else null. */
    fun addStep(kind: com.mockroute.core.timeline.SegmentKind, atStart: Boolean = false): Int? {
        if (!timelines.startKnown) {
            refuse("Your location isn't known yet: tap the location button on the map first")
            return null
        }
        consumeMessage() // an Undo or Continue on screen was about the trip as it was
        if (atStart) timelines.addAtStart(kind) else timelines.add(kind)
        val t = timelines.timeline.value
        val i = if (atStart) 0 else t.size - 1
        if (kind == com.mockroute.core.timeline.SegmentKind.Pause) return i
        editSegment(i)
        newStepId = t.segments[i].id
        return null
    }

    /** Deletes the first or last step (the only ones that can go), with Undo. */
    fun deleteStep(i: Int) {
        val before = timelines.timeline.value
        if (i == before.size - 1) timelines.removeLast() else if (i == 0) timelines.removeFirst() else return
        val after = timelines.timeline.value
        showUndo("Step deleted") { if (!timelines.undoTo(before, after)) refuse("Can't undo: the trip has changed since") }
    }

    /** What's still missing in the step that is open, or null if it can be finished. */
    fun stepMissing(route: RouteEditorState, area: ZoneEditorState): String? = when (route.mode) {
        EditMode.PointToPoint -> if (route.a != null && route.b != null && GeoMath.haversineMeters(route.a, route.b) >= 1.0) null else if (route.lockB) "Tap the map to set where this step starts" else "Tap the map to set where this step ends"
        EditMode.Streets -> if (route.waypoints.size >= 2) null else "Tap the map to add points"
        EditMode.Indoor -> if (area.def.closed) null else "Draw the shape and close it"
        EditMode.Explore -> null
    }

    /** True if the open step isn't as it was when it was opened (so Cancel would lose something). */
    fun stepChanged(): Boolean {
        val i = _editingSegment.value ?: return false
        val seg = timelines.timeline.value.segments.getOrNull(i) ?: return false
        return editedSegment(i, seg)?.let(::comparable) != comparable(seg)
    }

    /** Without what the editors fill in by themselves. */
    private fun comparable(s: com.mockroute.core.timeline.Segment): com.mockroute.core.timeline.Segment {
        fun plain(d: com.mockroute.core.zone.ZoneDefinition, a: LatLon) = d.copy(
            roadsPolygon = emptyList(), entry = null, exit = null, vertices = if (d.vertices == listOf(a)) emptyList() else d.vertices,
        )
        return when (s) {
            is com.mockroute.core.timeline.Segment.Route -> s.copy(geometry = emptyList(), geometryFor = emptyList())
            is com.mockroute.core.timeline.Segment.IndoorZone -> s.copy(zone = plain(s.zone, s.start))
            is com.mockroute.core.timeline.Segment.StreetZone -> s.copy(zone = plain(s.zone, s.start))
            is com.mockroute.core.timeline.Segment.Pause -> s
        }
    }

    /** Removes every point that isn't fixed, with Undo. */
    fun clearRoute() {
        val before = editor.state.value
        val step = _editingSegment.value
        editor.clear()
        if (before.mode == EditMode.Streets) showUndo("Points cleared") { if (_editingSegment.value == step) editor.restore(before) }
    }

    /** Removes the area's shape, with Undo. */
    fun clearArea() {
        val before = zone.state.value.def
        val step = _editingSegment.value
        if (before.vertices.isEmpty()) return
        zone.clear()
        showUndo("Shape cleared") { if (_editingSegment.value == step) zone.load(before) }
    }

    /** Opens segment [i] in the Route or Zone editor on the map (pauses are edited in a dialog). */
    fun editSegment(i: Int) {
        finishEditingSegment(apply = true) // keep the changes of a step that was still open
        val seg = timelines.timeline.value.segments.getOrNull(i) ?: return
        if (seg is com.mockroute.core.timeline.Segment.Pause) return
        if (simulation.value.isActive) return refuse("Stop the current simulation first")
        consumeMessage() // an "Undo" on screen belongs to what was open before
        _focus.tryEmit(placesOf(seg))
        pendingStart = null // a trip still being prepared shouldn't start while a step is open
        _editingSegment.value = i // first: from here on, the editors hold the step
        savedRouteEditor = editor.state.value
        savedZone = zone.state.value.def
        savedCustom = _custom.value
        savedCustomRoute = customRoute
        savedZoneCustom = _zoneCustom.value
        _timelineOnMap.value = false
        val tl = timelines.timeline.value
        val lockStart = tl.startFixed(i)
        val lockEnd = tl.endFixed(i)
        when (seg) {
            is com.mockroute.core.timeline.Segment.Route -> {
                val mode = if (seg.mode == com.mockroute.core.timeline.RouteMode.PointToPoint) EditMode.PointToPoint else EditMode.Streets
                _custom.value = seg.settings
                editor.loadSegment(mode, seg.mode != com.mockroute.core.timeline.RouteMode.FreeDraw, seg.start, seg.end, seg.waypoints, seg.profile, lockStart, lockEnd)
            }
            is com.mockroute.core.timeline.Segment.IndoorZone -> {
                zone.lockEntry = lockStart
                zone.lockExit = lockEnd
                zone.load(seedFirstCorner(seg.zone, seg.start, lockStart).copy(entry = seg.start, exit = seg.end, kind = com.mockroute.core.zone.ZoneKind.Indoor))
                _zoneCustom.value = seg.settings
                editor.setMode(EditMode.Indoor, null)
            }
            is com.mockroute.core.timeline.Segment.StreetZone -> {
                zone.lockEntry = lockStart
                zone.lockExit = lockEnd
                // Street zones: corners are free; the fixed entry only has to end up inside the closed shape.
                zone.load(seg.zone.copy(entry = seg.start, exit = seg.end, kind = com.mockroute.core.zone.ZoneKind.Streets))
                _zoneCustom.value = seg.settings
                editor.setMode(EditMode.Indoor, null)
            }
            is com.mockroute.core.timeline.Segment.Pause -> Unit
        }
    }

    /** A fixed entry becomes the shape's first corner when there's no shape yet (so it's on the edge by construction). */
    private fun seedFirstCorner(d: com.mockroute.core.zone.ZoneDefinition, entry: com.mockroute.core.geo.LatLon, locked: Boolean) =
        if (locked && d.vertices.isEmpty() && d.kind == com.mockroute.core.zone.ZoneKind.Indoor) d.copy(vertices = listOf(entry)) else d

    /** Letters of the step being edited ("C" → "D"), for the editors' markers; ("A", "B") otherwise. */
    fun editingLabels(): Pair<String, String> {
        val i = _editingSegment.value ?: return "A" to "B"
        return com.mockroute.core.timeline.Timeline.pointLabel(i) to com.mockroute.core.timeline.Timeline.pointLabel(i + 1)
    }

    /** Writes the editor back into the timeline; fixed (shared) points always stay where they are. */
    fun finishEditingSegment(apply: Boolean) {
        val i = _editingSegment.value ?: return
        val seg = timelines.timeline.value.segments.getOrNull(i)
        val isNew = seg != null && seg.id == newStepId
        newStepId = null
        consumeMessage()
        if (apply && seg != null) editedSegment(i, seg)?.let { timelines.replaceKeepingFixed(i, it) }
        else if (isNew) if (i == timelines.timeline.value.size - 1) timelines.removeLast() else timelines.removeFirst()
        zone.lockEntry = false
        zone.lockExit = false
        _custom.value = savedCustom
        customRoute = savedCustomRoute
        savedRouteEditor?.let(editor::restore)
        savedZone?.let(zone::load)
        _zoneCustom.value = savedZoneCustom
        savedRouteEditor = null
        savedZone = null
        _editingSegment.value = null // last: until here the editors held the step
    }

    /** Step [i] ([seg] in the trip) as it is in the editors now. */
    private fun editedSegment(i: Int, seg: com.mockroute.core.timeline.Segment): com.mockroute.core.timeline.Segment? = when (seg) {
        is com.mockroute.core.timeline.Segment.Route -> {
            val st = editor.state.value
            val traced = st.mode == EditMode.Streets
            val pts = if (traced) st.waypoints else listOfNotNull(st.a, st.b)
            val a = pts.firstOrNull() ?: seg.start
            val edited = seg.copy(
                start = a, end = pts.lastOrNull() ?: a, waypoints = pts.drop(1).dropLast(1),
                mode = when {
                    !traced -> com.mockroute.core.timeline.RouteMode.PointToPoint
                    st.snap -> com.mockroute.core.timeline.RouteMode.Streets
                    else -> com.mockroute.core.timeline.RouteMode.FreeDraw
                },
                profile = st.profile, settings = _custom.value, // null = automatic
            )
            // Keep the route the editor actually computed (streets), so other steps can show it in grey.
            val routed = st.result?.takeUnless { st.loading }?.geometry?.simplify(1.0)?.points.orEmpty()
            val fixedStart = if (timelines.timeline.value.startFixed(i)) seg.start else edited.start
            val fixedEnd = if (timelines.timeline.value.endFixed(i)) seg.end else edited.end
            val final = edited.copy(start = fixedStart, end = fixedEnd)
            if (routed.size >= 2) final.copy(geometry = routed, geometryFor = final.inputs) else final.copy(geometry = emptyList(), geometryFor = emptyList())
        }
        is com.mockroute.core.timeline.Segment.IndoorZone, is com.mockroute.core.timeline.Segment.StreetZone -> {
            val d = zone.state.value.def
            val a = d.entry ?: seg.start
            val b = d.exit ?: seg.end
            val st = _zoneCustom.value
            // The kind chip may have been switched while editing: the segment type follows it.
            if (d.kind == com.mockroute.core.zone.ZoneKind.Indoor) com.mockroute.core.timeline.Segment.IndoorZone(seg.id, a, b, d, st, seg.seedOffset, seg.environment, seg.altitudeM)
            else com.mockroute.core.timeline.Segment.StreetZone(seg.id, a, b, d, st, seg.seedOffset, seg.environment, seg.altitudeM)
        }
        is com.mockroute.core.timeline.Segment.Pause -> null
    }

    /** What to start once the trip has been prepared: (from step, or an exact offset in seconds). */
    private val _pendingStart = MutableStateFlow<Pair<Int, Double?>?>(null)
    /** Start was tapped and the trip is still being prepared: it starts by itself as soon as it's ready. */
    val startPending: StateFlow<Pair<Int, Double?>?> = _pendingStart.asStateFlow()
    private var pendingStart by _pendingStart::value

    /**
     * Starts the trip from step [fromSegment] (or at [offsetS] seconds when resuming). If the trip isn't prepared
     * yet — or changed since — it is prepared first and then starts by itself: one tap is enough.
     */
    fun playTimeline(fromSegment: Int = 0, offsetS: Double? = null) {
        finishEditingSegment(apply = true)
        if (simulation.value.isActive) return refuse("Stop the current simulation first")
        if (_starting.value) return
        val st = timelines.plan.value as? TimelinePlanState.Planned
        val t = timelines.timeline.value
        val plan = st?.plan
        when {
            t.size == 0 -> refuse("Add at least one step to the trip first")
            // A trip prepared long ago would play with the traffic of that hour.
            plan == null || plan.isStaleFor(t) || (offsetS == null && (timelines.needsPlanning() || plan.startEpochS + 30 * 60 < System.currentTimeMillis() / 1000)) -> {
                pendingStart = fromSegment to offsetS
                timelines.planAll()
            }
            !plan.playable -> refuse(cantPlay(plan))
            else -> {
                showTimelineOnMap(true) // see the trip while it plays
                // Base altitude = the real location's (captured before mocking); steps may override it.
                startWith(leave = leaveAtOrNull().takeIf { offsetS == null }) { alt, _ ->
                    val traj = plan.trajectory(alt)!!
                    TrajectorySpec.Timeline(traj, (offsetS ?: traj.startOf(fromSegment)).coerceIn(0.0, traj.durationSeconds), t.name)
                }
            }
        }
    }

    private fun cantPlay(plan: com.mockroute.core.timeline.TimelinePlan): String {
        val k = plan.segments.indexOfFirst { it.error != null }
        val step = "${com.mockroute.core.timeline.Timeline.pointLabel(k)} → ${com.mockroute.core.timeline.Timeline.pointLabel(k + 1)}"
        return "${I18n.f("Step %s isn't possible yet", step)}: ${I18n.tr(plan.segments[k].error.orEmpty())}"
    }

    /** Launcher shortcut / Quick Settings tile. */
    fun playLastTrip() = viewModelScope.launch {
        timelines.loaded.await()
        if (!simulation.value.isActive) playTimeline(0)
    }

    /** Replaces the current trip (the screen has asked first if that loses anything). */
    fun openTrip(t: com.mockroute.core.timeline.Timeline?) {
        finishEditingSegment(apply = false)
        pendingStart = null
        if (!simulation.value.isActive) dismissResume() // it belonged to the previous trip
        if (t == null) timelines.newTimeline() else timelines.load(t)
    }

    // ---- Stage 10: resume after the process was killed, offline state, background test ---------------
    private val playbackStore = com.mockroute.app.data.PlaybackStore(app)
    private val _resumable = MutableStateFlow<com.mockroute.app.data.PlaybackStore.Saved?>(null)
    val resumable: StateFlow<com.mockroute.app.data.PlaybackStore.Saved?> = _resumable.asStateFlow()

    /** Offers "Resume trip" if a trip was interrupted (saved < 12 h ago, not finished). Checked on every return to the app. */
    fun checkResumable() {
        if (simulation.value.isActive) return
        val s = playbackStore.load()
        val usable = s != null && System.currentTimeMillis() - s.savedAtMs < 12 * 3600_000L && s.elapsedS < s.totalS - 5
        _resumable.value = s.takeIf { usable }
        if (s != null && !usable) playbackStore.clear()
    }

    fun resumeTrip() {
        val r = _resumable.value ?: return
        _resumable.value = null
        playTimeline(0, r.elapsedS)
    }

    fun dismissResume() {
        _resumable.value = null
        playbackStore.clear()
    }

    private val _online = MutableStateFlow(true)
    val online: StateFlow<Boolean> = _online.asStateFlow()

    private val _backgroundTest = MutableStateFlow<String?>(null)
    val backgroundTest: StateFlow<String?> = _backgroundTest.asStateFlow()
    val tickStats: StateFlow<com.mockroute.app.sim.TickStats> = com.mockroute.app.sim.TickMonitor.stats

    /**
     * 10-minute check of background behaviour: simulates standing at the real location (harmless) and measures the
     * gaps between the 1 Hz ticks. Put the app in the background / turn the screen off while it runs.
     */
    fun runBackgroundTest() {
        val real = realLatLon()
        if (real == null) {
            showMessage("Your location isn't known yet: tap the location button on the map first")
            return
        }
        if (simulation.value.isActive) {
            refuse("Stop the current simulation first")
            return
        }
        _backgroundTest.value = "Starting…"
        val start = simulateHere(real)
        viewModelScope.launch {
            // Reading the real location can take 10 s, and the service a moment more: only count from there.
            start.join()
            fun running() = simulation.value.isActive && simulation.value.spec is TrajectorySpec.Static
            if (kotlinx.coroutines.withTimeoutOrNull(5_000) { simulation.first { running() } } == null) {
                _backgroundTest.value = "The test couldn't start."
                return@launch
            }
            _backgroundTest.value = "Running… lock the screen for 10 minutes."
            val started = android.os.SystemClock.elapsedRealtime()
            while (android.os.SystemClock.elapsedRealtime() - started < 600_000 && running()) kotlinx.coroutines.delay(2_000)
            val s = tickStats.value
            val ran = (android.os.SystemClock.elapsedRealtime() - started) / 1000
            if (running()) stop()
            _backgroundTest.value = when {
                ran < 590 -> "STOPPED after ${com.mockroute.core.Units.formatDuration(ran.toDouble())}. Check Autostart and the battery settings."
                s.lateTicks == 0 && s.ticks >= ran * 0.97 -> "PASS: it kept running all the time."
                else -> "SLOWED DOWN: the phone held it back. Check Autostart and the battery settings."
            }
        }
    }

    fun setLanguage(l: String) = viewModelScope.launch { repo.setLanguage(l) }
    fun setImperial(on: Boolean) = viewModelScope.launch { repo.setImperial(on) }
    fun setMapStyle(s: String) = viewModelScope.launch { repo.setMapStyle(s) }
    fun finishOnboarding() = viewModelScope.launch { repo.setOnboardingDone() }

    private fun initStage10() {
        // Start automatically once a requested trip has been prepared.
        viewModelScope.launch {
            timelines.plan.collect { st ->
                val pending = pendingStart
                if (pending != null && st is TimelinePlanState.Planned) {
                    pendingStart = null
                    if (st.plan.playable) playTimeline(pending.first, pending.second)
                    else refuse(cantPlay(st.plan))
                }
            }
        }
        // Language and units follow the settings.
        viewModelScope.launch {
            settings.filterNotNull().collect {
                I18n.apply(it.language)
                UiUnits.imperial = it.imperialUnits
            }
        }
        // Online / offline.
        runCatching {
            _online.value = connectivity.activeNetwork != null
            connectivity.registerDefaultNetworkCallback(networkCallback)
        }
    }

    private val connectivity by lazy { getApplication<Application>().getSystemService(android.net.ConnectivityManager::class.java) }
    private val networkCallback by lazy {
        object : android.net.ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: android.net.Network) {
                _online.value = true
            }
            override fun onLost(network: android.net.Network) {
                _online.value = connectivity.activeNetwork != null
            }
        }
    }

    override fun onCleared() {
        runCatching { connectivity.unregisterNetworkCallback(networkCallback) }
        super.onCleared()
    }

    fun skipSegment() = com.mockroute.app.mock.MockLocationService.skip(getApplication())

    suspend fun exportTimelineJson(): java.io.File = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        val t = timelines.timeline.value
        timelineStore.exportFile(t.name, "json", com.mockroute.core.timeline.TimelineCodec.encode(t))
    }

    suspend fun exportTimelineGpx(): java.io.File? = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
        val plan = (timelines.plan.value as? TimelinePlanState.Planned)?.plan?.takeUnless { it.isStaleFor(timelines.timeline.value) }
        val traj = plan?.trajectory(settings.value?.lastRealLocation?.altitudeM ?: 0.0)
        if (traj == null) {
            refuse("The trip isn't ready yet")
            return@withContext null
        }
        timelineStore.exportFile(timelines.timeline.value.name, "gpx", com.mockroute.core.timeline.Gpx.write(timelines.timeline.value.name, traj, plan.startEpochS))
    }

    /** A trip from a shared trip file or a GPX track, or null (with a message) if it can't be read. */
    fun readTrip(text: String): com.mockroute.core.timeline.Timeline? = try {
        if (text.trimStart('\uFEFF', ' ', '\n', '\r', '\t').startsWith("<")) com.mockroute.core.timeline.Gpx.toTimeline(com.mockroute.core.timeline.Gpx.read(text), "gpx")
        else com.mockroute.core.timeline.TimelineCodec.decode(text)
    } catch (e: com.mockroute.core.timeline.TimelineFormatException) {
        refuse(e.message ?: "Can't read that file")
        null
    }

    fun setNoise(transform: (com.mockroute.core.noise.NoiseSettings) -> com.mockroute.core.noise.NoiseSettings) = viewModelScope.launch {
        repo.setNoise(transform(settings.value?.noise ?: com.mockroute.core.noise.NoiseSettings()))
    }

    fun setTomTomKey(key: String) = viewModelScope.launch { repo.setTomTomApiKey(key) }

    fun playPlan() {
        val ready = planner.status.value as? PlanStatus.Ready
        if (ready == null) {
            refuse("The route isn't ready yet")
            return
        }
        startWith(leave = leaveAtOrNull()) { alt, _ -> TrajectorySpec.Plan(ready.generated.geometry, ready.generated.plan, alt) }
    }

    private val _routingTest = MutableStateFlow<String?>(null)
    val routingTest: StateFlow<String?> = _routingTest.asStateFlow()

    /** Settings → Test routing: one short request with the current provider/key, showing the exact outcome. */
    fun testRouting() = viewModelScope.launch {
        if (_routingTest.value == "Testing…") return@launch
        val s = settings.value ?: return@launch
        val start = realLatLon() ?: LatLon(49.41461, 8.681495)
        val end = GeoMath.destination(start, 45.0, 400.0)
        _routingTest.value = "Testing…"
        _routingTest.value = try {
            val r = routing.test(listOf(start, end), RoutingProfile.Walk, s)
            if (r.isFallback) r.notice ?: "Straight lines for now." else "OK: it follows the streets."
        } catch (e: com.mockroute.core.route.RoutingException) {
            e.userMessage
        } catch (e: Exception) {
            "It failed (${e.javaClass.simpleName})."
        }
    }

    fun clearRouteCache() = viewModelScope.launch {
        routeCache.clear()
        showMessage("Saved routes forgotten")
    }

    fun refreshSetup() {
        val accepted = settings.value?.disclaimerAccepted ?: false
        val s = SetupChecks.evaluate(getApplication(), accepted)
        _setup.value = s
        _needsSetup.value = !s.mockAppSelected || !s.locationPermission // the disclaimer asks by itself on Start
    }

    fun select(point: LatLon?, name: String? = null) {
        _selectedName.value = name
        _selected.value = point
    }

    fun showMessage(text: String) = say(text, MessageExtra())

    /** Something the user tried isn't possible: says why (the phone also buzzes "no"). */
    fun refuse(text: String) {
        if (_message.value != text) say(text, MessageExtra(refused = true)) // e.g. a drag asks many times
    }

    /** Something was removed or stopped: one tap brings it back. */
    private fun showUndo(text: String, action: String = "Undo", onAction: () -> Unit) = say(text, MessageExtra(action = action, onAction = onAction))

    private fun say(text: String, extra: MessageExtra) {
        _messageExtra.value = extra
        _message.value = text
    }

    fun messageAction() {
        val extra = _messageExtra.value
        consumeMessage()
        extra.onAction()
    }

    fun consumeMessage() {
        _message.value = null
    }

    fun dismissNotMockAppDialog() {
        _notMockAppDialog.value = false
    }

    fun dismissDisclaimerDialog() {
        _disclaimerDialog.value = false
    }

    fun acceptDisclaimer() = viewModelScope.launch {
        repo.setDisclaimerAccepted(true)
        _disclaimerDialog.value = false
        _setup.value = _setup.value.copy(disclaimerAccepted = true)
    }

    fun completeWizard() = viewModelScope.launch { repo.setWizardCompleted(true) }

    fun setGmsLayer(on: Boolean) = viewModelScope.launch { repo.setGmsMockLayer(on) }

    /** Reads the real location (only when no simulation runs) and stores it. */
    fun captureRealLocation(onResult: (RealFix?) -> Unit = {}) = viewModelScope.launch {
        onResult(captureNow())
    }

    private suspend fun captureNow(): RealFix? {
        if (simulation.value.isActive) return settings.value?.lastRealLocation
        if (!reader.hasPermission()) {
            showMessage("MockRoute may not read your location yet. Allow it in Settings, Check setup.")
            return settings.value?.lastRealLocation
        }
        _capturing.value = true
        try {
            val fix = reader.capture()
            if (fix != null) {
                repo.setLastRealLocation(fix)
                LatLon(fix.lat, fix.lon).let {
                    editor.onRealLocationKnown(it)
                    timelines.onRealLocationKnown(it)
                }
            } else {
                showMessage("Couldn't find your real location. Is Location switched on?")
            }
            return fix ?: settings.value?.lastRealLocation
        } finally {
            _capturing.value = false
        }
    }

    fun simulateHere(point: LatLon) = startWith { alt, _ -> TrajectorySpec.Static(point, alt) }

    /** From where the phone is now (really, or simulated) to [point] along the streets, at the usual speed. Starts at once. */
    fun goThere(point: LatLon, profile: RoutingProfile) = startWith { alt, from ->
        if (from == null) return@startWith null
        val routed = routing.route(listOf(from, point), profile, snap = true, settings = settings.value ?: repo.current())
        // Exactly from here (never a jump) and exactly to the point.
        val pts = routed.geometry.points.toMutableList()
        if (pts.isEmpty() || GeoMath.haversineMeters(pts.first(), from) > 0.05) pts.add(0, from)
        if (GeoMath.haversineMeters(pts.last(), point) > 0.05) pts.add(point)
        val g = com.mockroute.core.route.RouteGeometry.of(pts)
        if (g.lengthM < 2) return@startWith TrajectorySpec.Static(point, alt)
        val st = AutoSettings.forRoute(profile, g.lengthM, routed.durationS, System.currentTimeMillis() / 1000, java.time.ZoneId.systemDefault()).settings
        if (!st.feasibility(g.lengthM).feasible) {
            refuse("That's too far: a route can take 6 hours at most")
            throw kotlinx.coroutines.CancellationException()
        }
        if (routed.isFallback) routed.notice?.let(::showMessage)
        val plan = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            com.mockroute.core.plan.SpeedProfileGenerator.generate(
                com.mockroute.core.plan.SpeedProfileGenerator.Request(g, st, profile, System.nanoTime(), lockTime = true, flexible = true),
            )
        }
        TrajectorySpec.Plan(g, plan, alt)
    }

    // ---- 1.2.0: places, moving by hand, leaving later, preview -----------------------------------------

    val places = PlacesController(viewModelScope, repo, com.mockroute.app.net.PlaceSearch(app)) { settings.value }

    /** The place chosen in the search screen goes where it was asked for. */
    fun onPlaceChosen(p: com.mockroute.core.geo.SavedPlace) {
        when (places.purpose.value) {
            SearchFor.Show -> showPlace(p.point, p.name)
            SearchFor.RouteStart -> editor.setEndpoint(Endpoint.A, p.point)
            SearchFor.RouteEnd -> editor.setEndpoint(Endpoint.B, p.point)
            SearchFor.RoutePoint -> editor.addWaypoint(p.point)
            SearchFor.TripStep -> return addTripRouteTo(p.point)
        }
        val st = editor.state.value
        _focus.tryEmit(if (places.purpose.value == SearchFor.Show) listOf(p.point) else listOfNotNull(st.a, st.b).ifEmpty { st.waypoints } + p.point)
    }

    /** Shows a place on the map with everything one can do there. */
    private fun showPlace(p: LatLon, name: String?) {
        if (_editingSegment.value != null) finishEditingSegment(apply = true)
        showTimelineOnMap(false)
        if (!simulation.value.isActive) setEditMode(EditMode.Explore)
        select(p, name)
        _focus.tryEmit(listOf(p))
    }

    /** "Plan a route here": the route starts at the real location and ends at [p]. */
    fun routeTo(p: LatLon) {
        setEditMode(EditMode.PointToPoint)
        editor.setEndpoint(Endpoint.B, p)
        _focus.tryEmit(listOfNotNull(editor.state.value.a, p))
    }

    fun savePlace(name: String, p: LatLon) {
        places.save(name, p)
        showMessage(I18n.f("Saved “%s”", name.trim()))
    }

    fun deletePlace(p: com.mockroute.core.geo.SavedPlace) {
        val before = settings.value?.savedPlaces.orEmpty()
        places.delete(p)
        showUndo(I18n.f("“%s” deleted", p.name)) { places.restore(before) }
    }

    /** A location (or a name to look for) sent from another app, until the screens have taken it. */
    private val _incoming = MutableStateFlow<com.mockroute.core.geo.SharedPlace?>(null)
    val incoming: StateFlow<com.mockroute.core.geo.SharedPlace?> = _incoming.asStateFlow()

    fun receive(p: com.mockroute.core.geo.SharedPlace) {
        if (p.point == null && p.name == null) showMessage("There's no place in what was shared") else _incoming.value = p
    }

    /** Shows what another app sent. True if it has to be searched for first. */
    fun takeIncoming(): Boolean {
        val p = _incoming.value ?: return false
        _incoming.value = null
        val point = p.point
        if (point != null) showPlace(point, p.name) else places.prepare(SearchFor.Show, p.name.orEmpty())
        return point == null
    }

    /** The pad to move by hand is on the map. */
    private val _byHand = MutableStateFlow(false)
    val byHand: StateFlow<Boolean> = _byHand.asStateFlow()

    /** Move by hand from where the simulation is now (or from [at]). */
    fun moveByHand(at: LatLon? = null) {
        val s = simulation.value
        if (s.isActive && s.spec is TrajectorySpec.Static) {
            _byHand.value = true
            return
        }
        val here = at ?: s.exact?.position ?: return
        viewModelScope.launch {
            simulateHere(here).join()
            if (kotlinx.coroutines.withTimeoutOrNull(3_000) { simulation.first { it.isActive && it.spec is TrajectorySpec.Static } } != null) _byHand.value = true
        }
    }

    fun stopMovingByHand() {
        com.mockroute.app.sim.handControl.release()
        _byHand.value = false
    }

    /** When routes, areas and trips leave (epoch s); null = at once. A time that has passed also means now. */
    private val _leaveAt = MutableStateFlow<Long?>(null)
    val leaveAt: StateFlow<Long?> = _leaveAt.asStateFlow()

    fun leaveAtOrNull(): Long? = _leaveAt.value?.takeIf { it > System.currentTimeMillis() / 1000 + 5 }

    fun setLeaveAt(epochS: Long?) {
        _leaveAt.value = epochS
        traffic.setDeparture(leaveAtOrNull())
    }

    fun goNow() = MockLocationService.goNow(getApplication())

    fun setArrival(a: com.mockroute.app.data.Arrival) = viewModelScope.launch { repo.setArrival(a) }
    fun setKeepScreenOn(on: Boolean) = viewModelScope.launch { repo.setKeepScreenOn(on) }
    fun setVibration(on: Boolean) = viewModelScope.launch { repo.setVibration(on) }

    /** Something to watch on the map without telling the phone: a route, an area or the trip. */
    class Preview(val trajectory: com.mockroute.core.trajectory.Trajectory, val totalS: Double, val startEpochS: Long)

    private val _preview = MutableStateFlow<Preview?>(null)
    val preview: StateFlow<Preview?> = _preview.asStateFlow()

    fun stopPreview() {
        _preview.value = null
    }

    fun previewRoute() {
        val g = (planner.status.value as? PlanStatus.Ready)?.generated ?: return refuse("The route isn't ready yet")
        preview(com.mockroute.core.trajectory.PlanTrajectory(g.geometry, g.plan), g.geometry.points)
    }

    fun previewArea() {
        val g = (zonePlanner.status.value as? ZoneStatus.Ready)?.generated ?: return refuse("Finish the area first (its shape, start and end points)")
        preview(g.zone, g.zone.geometry.points)
    }

    fun previewTrip() {
        val plan = (timelines.plan.value as? TimelinePlanState.Planned)?.plan?.takeUnless { it.isStaleFor(timelines.timeline.value) }
        val t = plan?.trajectory() ?: return refuse("The trip isn't ready yet")
        showTimelineOnMap(true)
        preview(t, plan.segments.flatMap { it.path }, plan.startEpochS)
    }

    private fun preview(t: com.mockroute.core.trajectory.Trajectory, places: List<LatLon>, startEpochS: Long = leaveAtOrNull() ?: (System.currentTimeMillis() / 1000)) {
        if (simulation.value.isActive) return refuse("Stop the current simulation first")
        select(null)
        _preview.value = Preview(t, t.durationSeconds ?: return, startEpochS)
        _focus.tryEmit(places)
    }

    /** Emitted each time something starts to play (the trip screen then shows the map). */
    private val _started = kotlinx.coroutines.flow.MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val started = _started.asSharedFlow()

    /** Common pre-flight: disclaimer, mock-app check, capture real location BEFORE mocking, then start. */
    private fun startWith(leave: Long? = null, build: suspend (altitudeM: Double, from: LatLon?) -> TrajectorySpec?) = viewModelScope.launch {
        if (_starting.value) return@launch // a second tap while the first one is still starting
        _starting.value = true
        try {
            startNow(leave, build)
        } finally {
            _starting.value = false
        }
    }

    private suspend fun startNow(leave: Long?, build: suspend (altitudeM: Double, from: LatLon?) -> TrajectorySpec?) {
        val ctx = getApplication<Application>()
        val s = settings.value ?: repo.current()
        if (!s.disclaimerAccepted) {
            _disclaimerDialog.value = true
            return
        }
        if (!MockAppCheck.isSelected(ctx)) {
            _notMockAppDialog.value = true
            return
        }
        if (!reader.hasPermission()) {
            refuse("MockRoute may not read your location yet. Allow it in Settings, Check setup.")
            return
        }
        val exact = simulation.value.takeIf { it.isActive }?.exact
        val (from, alt) = if (exact != null) {
            // Continue from the simulated position itself, not from its last noisy reading.
            exact.position to (s.lastRealLocation?.altitudeM ?: exact.altitudeM)
        } else {
            val real = captureNow()
            real?.let { LatLon(it.lat, it.lon) } to (real?.altitudeM ?: 0.0)
        }
        val spec = build(alt, from)
        if (spec == null) {
            refuse("Your location isn't known yet: tap the location button on the map first")
            return
        }
        val wasActive = simulation.value.isActive
        val useGms = (s.gmsMockLayer ?: gmsAvailable) && gmsAvailable
        MockLocationService.start(ctx, spec, useGms, startAtMs = (leave ?: 0) * 1000)
        _byHand.value = false
        stopPreview()
        _resumable.value = null
        _started.tryEmit(Unit)
        select(null)
        // Keep the button busy until the service answers (or fails).
        if (!wasActive) kotlinx.coroutines.withTimeoutOrNull(3_000) { simulation.first { it.isActive } }
    }

    fun pause() = MockLocationService.pause(getApplication())
    fun resume() = MockLocationService.resume(getApplication())

    fun stop() {
        val s = simulation.value
        MockLocationService.stop(getApplication())
        // Stopped a trip half-way, maybe by accident: one tap goes on from there.
        val trip = s.spec as? TrajectorySpec.Timeline
        if (trip != null && !s.finished && s.lap == 0 && s.elapsedSeconds > 5) {
            val percent = (100 * s.elapsedSeconds / trip.trajectory.durationSeconds).toInt().coerceIn(0, 100)
            showUndo(I18n.f("Trip stopped at %s %", percent), "Continue") { playTimeline(0, s.elapsedSeconds) }
        }
    }

    // ---- 1.3.0: tutorial ------------------------------------------------------------------------------

    val tutorial = TutorialController(this, viewModelScope) { lesson -> viewModelScope.launch { repo.addTutorialDone(lesson.id) } }

    fun tutorialOffered() = viewModelScope.launch { repo.setTutorialOffered() }

    // Last, so that everything above exists when the first values arrive.
    init {
        initStage10()
        timelines.leaveAt = ::leaveAtOrNull
        initPlan()
        initZone()
        // Re-route fallback routes as soon as the provider or an API key changes (no need to re-open screens).
        viewModelScope.launch {
            settings.filterNotNull()
                .map { routing.configSignature(it) }
                .distinctUntilChanged()
                .drop(1)
                .debounce(800) // typing a key changes it on every keystroke
                .collect { editor.refresh() }
        }
        viewModelScope.launch {
            SimulationRepository.state.collect { s ->
                if (!s.isActive || s.spec !is TrajectorySpec.Static) _byHand.value = false
                if (s.error != null) {
                    when (s.error) {
                        SimError.NotMockApp -> _notMockAppDialog.value = true
                        is SimError.Other -> refuse(I18n.f("It stopped: %s", I18n.tr(s.error.message)))
                    }
                    checkResumable()
                    SimulationRepository.clearError()
                }
            }
        }
    }
}
