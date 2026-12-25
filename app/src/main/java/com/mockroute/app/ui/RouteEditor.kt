package com.mockroute.app.ui

import com.mockroute.app.data.AppSettings
import com.mockroute.app.net.RoutingService
import com.mockroute.core.geo.GeoMath
import com.mockroute.core.geo.LatLon
import com.mockroute.core.route.RouteResult
import com.mockroute.core.route.RoutingProfile
import com.mockroute.core.timeline.TraceEdits
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class EditMode { Explore, PointToPoint, Streets, Indoor }

enum class Endpoint { A, B }

/** One street-by-street leg: waypoints[i] → waypoints[i+1]. [result] is null while routing. */
data class Leg(val from: LatLon, val to: LatLon, val snap: Boolean, val result: RouteResult? = null)

data class RouteEditorState(
    val mode: EditMode = EditMode.Explore,
    val profile: RoutingProfile = RoutingProfile.Walk,
    /** Street-by-street: snap new legs to roads (false = free draw). */
    val snap: Boolean = true,
    // Point-to-point
    val a: LatLon? = null,
    val b: LatLon? = null,
    val aIsRealLocation: Boolean = true,
    val pickTarget: Endpoint = Endpoint.B,
    val p2pResult: RouteResult? = null,
    val p2pLoading: Boolean = false,
    // Street-by-street / free draw
    val waypoints: List<LatLon> = emptyList(),
    val legs: List<Leg> = emptyList(),
    /** Bumped to force point-to-point re-routing (settings changed / Retry). */
    val revision: Int = 0,
    /** Timeline: A / B shared with a neighbouring step → fixed (taps and drags can't move them). */
    val lockA: Boolean = false,
    val lockB: Boolean = false,
    /** True while a trip step is open: switching Route ↔ Trace/Draw then carries its points over. */
    val inTrip: Boolean = false,
) {
    /** Whether Undo / Clear would remove anything (fixed points always stay). */
    val canUndo: Boolean get() = TraceEdits.undo(waypoints, lockA, lockB) != waypoints
    val canClear: Boolean get() = TraceEdits.clear(waypoints, lockA, lockB) != waypoints

    /** Also right after changing the way of moving, while the route shown is still the other one's. */
    val loading: Boolean
        get() = if (mode == EditMode.PointToPoint) p2pLoading || (p2pResult != null && p2pResult.profile != profile) else legs.any { it.result == null }

    /** The current segment's route (for streets: all finished legs joined). */
    val result: RouteResult? get() = when (mode) {
        EditMode.PointToPoint -> p2pResult
        EditMode.Streets -> RouteResult.concat(legs.mapNotNull { it.result }, profile)
        EditMode.Explore, EditMode.Indoor -> null
    }
}

/**
 * Holds the route being edited and runs routing requests: point-to-point requests are debounced
 * (dragging A/B fires many updates), street legs are routed one request per tap, newest-wins per leg.
 */
@OptIn(FlowPreview::class)
class RouteEditor(
    private val scope: CoroutineScope,
    private val routing: RoutingService,
    private val settings: () -> AppSettings?,
) {
    private val _state = MutableStateFlow(RouteEditorState())
    val state: StateFlow<RouteEditorState> = _state.asStateFlow()

    /** What a leg needs from the router; running requests are kept per key, so editing one leg never repeats another. */
    private data class LegKey(val from: LatLon, val to: LatLon, val snap: Boolean, val profile: RoutingProfile)

    private val legJobs = mutableMapOf<LegKey, Job>()

    init {
        // Debounced point-to-point routing.
        scope.launch {
            _state.map { listOf(it.a, it.b, it.profile, it.revision) to (it.mode == EditMode.PointToPoint) }
                .distinctUntilChanged()
                .debounce(DEBOUNCE_MS)
                .collectLatest { (_, active) ->
                    val snapshot = _state.value
                    val a = snapshot.a
                    val b = snapshot.b
                    val profile = snapshot.profile
                    // A new step starts with its end on its start: nothing to route yet.
                    if (!active || a == null || b == null || GeoMath.haversineMeters(a, b) < 1.0) {
                        _state.update { it.copy(p2pResult = null, p2pLoading = false) }
                        return@collectLatest
                    }
                    _state.update { it.copy(p2pLoading = true) }
                    val r = routing.route(listOf(a, b), profile, snap = true, settings = currentSettings())
                    _state.update { s ->
                        if (s.a == a && s.b == b && s.profile == profile) s.copy(p2pResult = r, p2pLoading = false) else s
                    }
                }
        }
    }

    private fun currentSettings() = settings() ?: AppSettings()

    /** The point the next tap sets: B, unless there's no A yet, or B is fixed and A isn't. */
    private fun nextPick(s: RouteEditorState) = if (!s.lockA && (s.a == null || s.lockB)) Endpoint.A else Endpoint.B

    fun setMode(mode: EditMode, realLocation: LatLon?) {
        val s = _state.value
        if (s.inTrip) {
            if (mode == EditMode.PointToPoint && s.mode == EditMode.Streets) traceToRoute()
            else if (mode == EditMode.Streets && s.mode == EditMode.PointToPoint) routeToTrace(s.snap)
            return
        }
        _state.update {
            when (mode) {
                EditMode.PointToPoint -> it.copy(
                    mode = mode,
                    a = if (it.aIsRealLocation || it.a == null) realLocation ?: it.a else it.a,
                ).let { n -> n.copy(pickTarget = nextPick(n)) }
                else -> it.copy(mode = mode)
            }
        }
    }

    /** Trip step, Route → Trace/Draw: the trace starts with the step's own start (and end, if it has one). */
    private fun routeToTrace(snap: Boolean) {
        val s = _state.value
        _state.update { it.copy(mode = EditMode.Streets, snap = snap) }
        val a = s.a ?: return
        setPoints(TraceEdits.load(a, s.b ?: a, emptyList(), s.lockB))
    }

    /** Trip step, Trace/Draw → Route: from the first traced point to the last one. */
    private fun traceToRoute() {
        val s = _state.value
        val pts = s.waypoints
        val a = if (pts.size >= 2 || !s.lockB) pts.firstOrNull() ?: s.a else s.a
        val b = pts.lastOrNull()?.takeIf { s.lockB || (pts.size >= 2 && it != a) }
        setPoints(emptyList())
        _state.update { it.copy(mode = EditMode.PointToPoint, a = a, b = b, p2pResult = null, pickTarget = nextPick(it)) }
    }

    /** Trace ([snap] to the streets) or free drawing. New legs use [snap]; the ones already drawn stay as they are. */
    fun startTracing(snap: Boolean) {
        val s = _state.value
        if (s.inTrip && s.mode == EditMode.PointToPoint) routeToTrace(snap)
        else _state.update { it.copy(snap = snap, mode = EditMode.Streets) }
    }

    fun setProfile(profile: RoutingProfile) {
        if (_state.value.profile == profile) return
        // Snapped legs are routed again for the new profile.
        _state.update { s -> s.copy(profile = profile, legs = s.legs.map { if (it.snap) it.copy(result = null) else it }) }
        routeMissingLegs()
    }

    /** Map tap / long-press while editing. */
    fun onMapTap(p: LatLon) {
        when (_state.value.mode) {
            EditMode.PointToPoint -> setEndpoint(_state.value.pickTarget, p)
            EditMode.Streets -> addWaypoint(p)
            EditMode.Explore, EditMode.Indoor -> Unit
        }
    }

    // ---- point-to-point ----------------------------------------------------------------------

    fun setEndpoint(which: Endpoint, p: LatLon) = _state.update {
        if ((which == Endpoint.A && it.lockA) || (which == Endpoint.B && it.lockB)) return@update it
        when (which) {
            Endpoint.A -> it.copy(a = p, aIsRealLocation = false).let { n -> n.copy(pickTarget = nextPick(n)) }
            Endpoint.B -> it.copy(b = p, pickTarget = nextPick(it))
        }
    }

    fun pickNext(which: Endpoint) = _state.update { if (which == Endpoint.A && it.lockA) it else it.copy(pickTarget = which) }

    fun useRealLocationAsA(real: LatLon?) {
        if (real != null) _state.update { if (it.lockA) it else it.copy(a = real, aIsRealLocation = true).let { n -> n.copy(pickTarget = nextPick(n)) } }
    }

    /** The real location arrived after the user had already opened Route: it becomes A if A is still empty. */
    fun onRealLocationKnown(real: LatLon) {
        val s = _state.value
        if (!s.inTrip && s.mode == EditMode.PointToPoint && s.a == null) useRealLocationAsA(real)
    }

    // ---- street-by-street ----------------------------------------------------------------------

    fun addWaypoint(p: LatLon) = _state.value.let { setPoints(TraceEdits.add(it.waypoints, p, it.lockA, it.lockB)) }

    /** Replaces the traced points. Legs that didn't change keep their route; only new ones are requested. */
    private fun setPoints(points: List<LatLon>) {
        _state.update { s ->
            s.copy(
                waypoints = points,
                legs = points.zipWithNext().map { (from, to) -> s.legs.firstOrNull { it.from == from && it.to == to } ?: Leg(from, to, s.snap) },
            )
        }
        routeMissingLegs()
    }

    private fun routeMissingLegs() {
        val s = _state.value
        val wanted = s.legs.filter { it.result == null }.map { LegKey(it.from, it.to, it.snap, s.profile) }.toSet()
        legJobs.keys.filter { it !in wanted }.forEach { legJobs.remove(it)?.cancel() }
        for (k in wanted) {
            if (legJobs[k]?.isActive == true) continue
            legJobs[k] = scope.launch {
                val r = routing.route(listOf(k.from, k.to), k.profile, k.snap, currentSettings())
                _state.update { st ->
                    if (st.profile != k.profile) st
                    else st.copy(legs = st.legs.map { if (it.result == null && it.from == k.from && it.to == k.to && it.snap == k.snap) it.copy(result = r) else it })
                }
            }
        }
    }

    /**
     * Re-routes whatever currently fell back to a straight line (after a key/provider change, or Retry).
     * Successful routes are kept (and are cached anyway).
     */
    fun refresh() {
        _state.update { s ->
            s.copy(revision = s.revision + 1, legs = s.legs.map { if (it.snap && it.result?.isFallback == true) it.copy(result = null) else it })
        }
        routeMissingLegs()
    }

    /** Stage 8: load a trip's route step into the editor (legs re-routed from the cache). */
    fun loadSegment(
        mode: EditMode,
        snap: Boolean,
        a: LatLon,
        b: LatLon,
        waypoints: List<LatLon>,
        profile: RoutingProfile,
        lockA: Boolean = false,
        lockB: Boolean = false,
    ) {
        val fresh = RouteEditorState(
            mode = mode, profile = profile, snap = snap, a = a, b = b.takeIf { it != a || lockB }, aIsRealLocation = false,
            lockA = lockA, lockB = lockB, inTrip = true,
        )
        _state.value = fresh.copy(pickTarget = nextPick(fresh))
        setPoints(if (mode == EditMode.Streets) TraceEdits.load(a, b, waypoints, lockB) else emptyList())
    }

    /** Stage 8: restore the editor exactly as it was before editing a trip step. */
    fun restore(st: RouteEditorState) {
        _state.value = st
        routeMissingLegs()
    }

    fun undo() = _state.value.let { setPoints(TraceEdits.undo(it.waypoints, it.lockA, it.lockB)) }

    fun clear() {
        val s = _state.value
        if (s.mode == EditMode.PointToPoint) {
            if (!s.lockB) _state.update { it.copy(b = null, p2pResult = null) }
        } else {
            setPoints(TraceEdits.clear(s.waypoints, s.lockA, s.lockB))
        }
    }

    companion object {
        private const val DEBOUNCE_MS = 400L
    }
}
