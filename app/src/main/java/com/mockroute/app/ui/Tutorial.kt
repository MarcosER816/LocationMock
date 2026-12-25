package com.mockroute.app.ui

import androidx.compose.ui.graphics.Color
import com.mockroute.app.sim.TrajectorySpec
import com.mockroute.app.ui.theme.AppColors
import com.mockroute.core.geo.GeoMath
import com.mockroute.core.geo.LatLon
import com.mockroute.core.timeline.Segment
import com.mockroute.core.zone.ZoneKind
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.launch

/*
 * The tutorial: short lessons done on the real map. A card says the next thing to do and the button for it is outlined.
 * It only watches: each step ends by itself once the user has done it, and nothing is ever done for them.
 */

/** Something on the screen that the tutorial can point at (see [coach]). */
enum class Spot {
    PlaceTab, RouteTab, AreaTab, TripTab, Search, SetUp, BeHere, Star, ByHand, Pad, Stop, BestWay, Preview, ClosePreview, SpeedTime, SpeedSlider,
    SpeedDone, Start, Building, FinishShape, StepDone, NewTrip, UseMyLocation, TripRoute, TripStay, TripBack, TripMap,
}

/** Where the user is. */
enum class TutorialView { Place, Route, Area, TripMap, TripStep, Trip, Speed, Search, Other }

/** Everything the tutorial looks at to know what has been done. */
data class Scene(
    val view: TutorialView = TutorialView.Place,
    val needsSetup: Boolean = false,
    val starting: Boolean = false,
    val running: Boolean = false,
    /** Simulating one place (not a route). */
    val standing: Boolean = false,
    val byHand: Boolean = false,
    val at: LatLon? = null,
    val picked: LatLon? = null,
    val pickedIsSaved: Boolean = false,
    val bestWay: Boolean = true,
    val knowsA: Boolean = true,
    val destination: LatLon? = null,
    val tooFar: Boolean = false,
    val preview: Boolean = false,
    val building: Boolean = true,
    val corners: Int = 0,
    val closed: Boolean = false,
    val areaReady: Boolean = false,
    val tripStartKnown: Boolean = true,
    val steps: Int = 0,
    val stays: Int = 0,
    /** Every step of the trip is finished. */
    val complete: Boolean = false,
    /** The trip ends where it started. */
    val backAtStart: Boolean = false,
)

/** What to do first when the step itself isn't possible yet. */
class Detour(val text: String, val spot: Spot? = null)

/** A button of the card that does something for the user, when they ask for it. */
class StepAction(val label: String, val run: (MainViewModel) -> Unit)

class TutorialStep(
    /** Where it is done; the user is guided to the first one. */
    val views: Set<TutorialView>,
    val text: String,
    val spot: Spot? = null,
    /** Only there to clear the way (e.g. an area drawn before); not counted. */
    val extra: Boolean = false,
    val action: StepAction? = null,
    /** While something is simulated most things are locked. */
    val allowed: (Scene) -> Boolean = { !it.running },
    /** What the step needs; without it the step before comes back. */
    val possible: (Scene) -> Boolean = { true },
    val detour: (Scene) -> Detour? = { null },
    /** Whether it has been done; the first scene is the one in which the step began. */
    val done: (Scene, Scene) -> Boolean,
)

class Lesson(
    val id: String,
    val icon: String,
    val color: Color,
    val title: String,
    val about: String,
    val steps: List<TutorialStep>,
    val end: String,
    val endSpot: Spot? = null,
) {
    /** As many as the user sees. */
    val size get() = steps.count { !it.extra }
}

private fun moved(a: LatLon?, b: LatLon?) = a != null && b != null && GeoMath.haversineMeters(a, b) > 1

val LESSONS = listOf(
    Lesson(
        "place", "📍", AppColors.Text, "Be somewhere else",
        "Put your phone in another place, move it by hand and come back. This lesson really changes the location, until you tap Stop.",
        listOf(
            TutorialStep(
                setOf(TutorialView.Place), "Move the map with your finger, and tap the place where you want to be.",
                allowed = { !it.running || it.standing }, done = { _, s -> s.picked != null || s.standing },
            ),
            TutorialStep(
                setOf(TutorialView.Place), "Tap Be here. From then on your phone says it is there, in every app.", Spot.BeHere,
                allowed = { !it.running || it.standing }, possible = { it.picked != null || it.standing || it.starting },
                detour = { if (it.needsSetup) Detour("One thing is missing before your phone can do this. Tap Set up.", Spot.SetUp) else null },
                done = { _, s -> s.standing },
            ),
            TutorialStep(
                setOf(TutorialView.Place), "Your phone is there now. To move around yourself, tap Move by hand.", Spot.ByHand,
                allowed = { true }, possible = { it.standing }, done = { _, s -> s.byHand },
            ),
            TutorialStep(
                setOf(TutorialView.Place), "Push the round pad where you want to go: the further from the middle, the faster.", Spot.Pad,
                allowed = { true }, possible = { it.byHand }, done = { before, s -> moved(before.at, s.at) },
            ),
            TutorialStep(
                setOf(TutorialView.Place), "Tap Stop: your phone goes back to its real location at once.", Spot.Stop,
                allowed = { true }, done = { _, s -> !s.running },
            ),
        ),
        "That's all. On the card of a place there's also “Go there now”: it takes you there along the streets, on foot, by bike or by car.",
    ),
    Lesson(
        "search", "🔎", AppColors.Amber, "Find and save places",
        "Look for a place by its name and keep it for another day. It needs internet.",
        listOf(
            TutorialStep(setOf(TutorialView.Place), "Tap Search a place, at the top.", Spot.Search, done = { _, s -> s.view == TutorialView.Search }),
            TutorialStep(
                setOf(TutorialView.Search), "Write a name or an address, tap Search, and choose one of the results.",
                possible = { it.view == TutorialView.Search }, done = { _, s -> s.view == TutorialView.Place && s.picked != null },
            ),
            TutorialStep(
                setOf(TutorialView.Place), "Here it is. Tap the star to keep this place, and give it a name.", Spot.Star,
                possible = { it.picked != null }, done = { _, s -> s.pickedIsSaved },
            ),
        ),
        "Saved. Your places are waiting in the search, even without internet. You can also share a place from Google Maps to MockRoute.",
    ),
    Lesson(
        "route", "➜", AppColors.Blue, "Make a route",
        "From one place to another, as fast as you like. Your phone isn't told until you tap Start.",
        listOf(
            TutorialStep(
                setOf(TutorialView.Route), "Tap the map where you want to go. A is where you start.",
                detour = {
                    if (!it.bestWay) Detour("Tap Best way: the app finds the way by itself.", Spot.BestWay)
                    else if (!it.knowsA) Detour("Your location isn't known yet: tap the map where you want to start.") else null
                },
                done = { before, s -> s.destination != null && s.destination != before.destination },
            ),
            TutorialStep(
                setOf(TutorialView.Route), "This is your way, with its time. Tap Preview to watch it here on the map, without telling the phone.", Spot.Preview,
                possible = { it.destination != null },
                detour = { if (it.tooFar) Detour("That's too far for one route: 6 hours at most. Tap a nearer place, or choose a faster way to go.") else null },
                done = { _, s -> s.preview },
            ),
            TutorialStep(
                setOf(TutorialView.Route), "Do you want to go faster or slower? Tap Speed & time.", Spot.SpeedTime,
                possible = { it.destination != null }, done = { _, s -> s.view == TutorialView.Speed },
            ),
            TutorialStep(
                setOf(TutorialView.Speed), "Move the slider and see how the time changes. Tap Done when you like it.", Spot.SpeedSlider,
                possible = { it.view == TutorialView.Speed }, done = { _, s -> s.view != TutorialView.Speed },
            ),
        ),
        "Your route is ready. Start makes your phone travel it for real; Stop, in the app or in the notification, brings it back.", Spot.Start,
    ),
    Lesson(
        "area", "⬠", AppColors.Purple, "Walk around an area",
        "Draw a building and wander inside it. Your phone isn't told until you tap Start.",
        listOf(
            TutorialStep(
                setOf(TutorialView.Area), "There's already an area on the map. Clear it to draw a new one, or skip this to go on with it.", extra = true,
                action = StepAction("Clear") { it.clearArea() }, done = { _, s -> !s.closed },
            ),
            TutorialStep(
                setOf(TutorialView.Area), "Move the map to a building and tap at least 3 of its corners, one after another.",
                detour = { if (!it.building) Detour("Tap Building: it's the easiest one to begin with.", Spot.Building) else null },
                done = { _, s -> s.corners >= 3 },
            ),
            TutorialStep(
                setOf(TutorialView.Area), "Tap the corners that are left, and then the first one again to finish the shape.", Spot.FinishShape,
                possible = { it.corners >= 3 }, done = { _, s -> s.closed },
            ),
            TutorialStep(
                setOf(TutorialView.Area), "Tap the wall where you come in, and then the wall where you go out.",
                possible = { it.closed }, done = { _, s -> s.areaReady },
            ),
            TutorialStep(
                setOf(TutorialView.Area), "Tap Preview to watch how you would walk around inside.", Spot.Preview,
                possible = { it.closed }, done = { _, s -> s.preview },
            ),
        ),
        "Well done. “Streets” does the same, but only along the streets of the area. With “Favourite spots” you choose where you spend more time.",
    ),
    Lesson(
        "trip", "⏱", AppColors.Green, "Plan a trip",
        "Go somewhere, stay a while and come back. Your phone isn't told until you tap Start.",
        listOf(
            TutorialStep(
                setOf(TutorialView.Trip), "There's already a trip here. Tap New trip for an empty one, or skip this to add to it.", Spot.NewTrip, extra = true,
                done = { _, s -> s.steps == 0 },
            ),
            TutorialStep(
                setOf(TutorialView.Trip, TutorialView.Search), "First, go somewhere: tap Route on the map.", Spot.TripRoute,
                detour = { if (!it.tripStartKnown) Detour("The app has to know where you are first. Tap Use my location.", Spot.UseMyLocation) else null },
                done = { before, s -> s.view == TutorialView.TripStep || (s.steps > before.steps && s.complete) },
            ),
            TutorialStep(
                setOf(TutorialView.TripStep), "Tap the map where you want to go. When the way appears, tap Done.", Spot.StepDone,
                possible = { it.view == TutorialView.TripStep },
                done = { before, s -> s.view != TutorialView.TripStep && s.complete && s.steps >= before.steps },
            ),
            TutorialStep(
                setOf(TutorialView.Trip), "Now stop there for a time: tap Stay a while.", Spot.TripStay,
                possible = { it.steps > 0 && it.complete }, done = { before, s -> s.stays > before.stays },
            ),
            TutorialStep(
                setOf(TutorialView.Trip), "And come home: tap Back to the start.", Spot.TripBack,
                possible = { it.steps > 0 }, done = { _, s -> s.backAtStart },
            ),
            TutorialStep(
                setOf(TutorialView.Trip), "The times appear by themselves. Tap Preview to watch the whole trip.", Spot.Preview,
                possible = { it.steps > 0 }, done = { _, s -> s.preview },
            ),
        ),
        "That's a trip. Start makes your phone do all of it, one step after another. Save keeps it for another day.",
    ),
)

/** Where the user is in a lesson. [index] = the step; after the last one the lesson is finished. */
data class TutorialState(val lesson: Lesson, val index: Int, val before: Scene, val now: Scene) {
    val finished get() = index >= lesson.steps.size
    val step get() = lesson.steps.getOrNull(index)

    /** Steps done, of [Lesson.size]. */
    val stepsDone get() = lesson.steps.take(index).count { !it.extra }

    private val detour: Detour? = step?.let { detour(it, now) }
    val text: String get() = detour?.text ?: step?.text ?: lesson.end
    val spot: Spot? get() = if (detour != null) detour.spot else if (finished) lesson.endSpot else step?.spot
    val action: StepAction? get() = step?.action.takeIf { detour == null }

    /** The same lesson after something happened: on to the next step, or back if what this one needs is gone. */
    fun after(scene: Scene): TutorialState {
        var i = index
        var from = before
        while (i < lesson.steps.size && lesson.steps[i].done(from, scene)) {
            i++
            from = scene
        }
        if (i == index) while (i in 1 until lesson.steps.size && !lesson.steps[i].possible(scene)) {
            i--
            from = scene
        }
        return copy(index = i, before = from, now = scene)
    }

    /** On to the next step that makes sense without having done this one. */
    fun skipped(): TutorialState {
        var i = index + 1
        while (i < lesson.steps.size && !lesson.steps[i].possible(now)) i++
        return copy(index = i, before = now).after(now)
    }

    private companion object {
        fun detour(step: TutorialStep, s: Scene): Detour? = when {
            !step.allowed(s) -> Detour("Something is running. Tap Stop first.", Spot.Stop)
            s.view == TutorialView.TripStep && s.view !in step.views -> Detour("A step of the trip is open. Tap Done or Cancel first.", Spot.StepDone)
            s.preview -> Detour("Watch it as long as you like. Then close the preview to go on.", Spot.ClosePreview)
            s.view !in step.views -> wayTo(step.views.first(), s.view)
            else -> step.detour(s)
        }

        /** How to get from one screen to another. */
        fun wayTo(target: TutorialView, from: TutorialView): Detour = when (from) {
            TutorialView.Speed -> Detour("Tap Done to go back to the map.", Spot.SpeedDone)
            TutorialView.Trip -> Detour("Tap Map to go back to the map.", Spot.TripMap)
            TutorialView.Search, TutorialView.Other -> Detour("Go back to the map to go on.")
            else -> when (target) {
                TutorialView.Route -> Detour("Tap Route, at the top.", Spot.RouteTab)
                TutorialView.Area -> Detour("Tap Area, at the top.", Spot.AreaTab)
                TutorialView.Trip -> Detour("Tap Trip, at the top.", Spot.TripTab)
                else -> Detour("Tap Place, at the top.", Spot.PlaceTab)
            }
        }
    }
}

/** Runs a lesson: looks at what the user does while there is one. */
class TutorialController(private val vm: MainViewModel, private val scope: CoroutineScope, private val onFinished: (Lesson) -> Unit) {
    private val _state = MutableStateFlow<TutorialState?>(null)
    val state: StateFlow<TutorialState?> = _state.asStateFlow()

    /** The screen on top of the map; null = the map itself. */
    val screen = MutableStateFlow<TutorialView?>(null)
    private var watching: Job? = null

    fun begin(lesson: Lesson) {
        watching?.cancel()
        screen.value = null // lessons begin on the map
        val now = scene()
        show(TutorialState(lesson, 0, now, now))
        val changes: List<Flow<Any?>> = listOf(
            screen, vm.settings, vm.simulation, vm.starting, vm.selected, vm.needsSetup, vm.byHand, vm.preview, vm.editor.state, vm.planner.status,
            vm.zone.state, vm.zonePlanner.status, vm.editingSegment, vm.timelineOnMap, vm.timelines.timeline,
        )
        watching = scope.launch {
            // One action changes several things: look once they have all settled.
            merge(*changes.toTypedArray()).collectLatest {
                delay(50)
                _state.value?.let { show(it.after(scene())) }
            }
        }
    }

    fun skip() {
        _state.value?.takeIf { !it.finished }?.let { show(it.skipped()) }
    }

    fun end() {
        watching?.cancel()
        _state.value = null
    }

    private fun show(s: TutorialState) {
        val before = _state.value
        _state.value = s
        if (s.finished && before?.finished != true) onFinished(s.lesson)
    }

    private fun scene(): Scene {
        val sim = vm.simulation.value
        val route = vm.editor.state.value
        val zone = vm.zone.state.value
        val trip = vm.timelines.timeline.value
        val picked = vm.selected.value
        return Scene(
            view = screen.value ?: when {
                vm.editingSegment.value != null -> TutorialView.TripStep
                route.mode == EditMode.Indoor -> TutorialView.Area
                route.mode != EditMode.Explore -> TutorialView.Route
                vm.timelineOnMap.value -> TutorialView.TripMap
                else -> TutorialView.Place
            },
            needsSetup = vm.needsSetup.value, starting = vm.starting.value,
            running = sim.isActive, standing = sim.isActive && sim.spec is TrajectorySpec.Static, byHand = vm.byHand.value, at = sim.exact?.position,
            picked = picked, pickedIsSaved = picked != null && vm.places.savedAt(picked, vm.settings.value?.savedPlaces.orEmpty()) != null,
            bestWay = route.mode == EditMode.PointToPoint, knowsA = route.a != null, destination = route.b,
            tooFar = !route.loading && route.result != null && vm.planner.status.value is PlanStatus.Infeasible,
            preview = vm.preview.value != null,
            building = zone.def.kind == ZoneKind.Indoor, corners = zone.def.vertices.size, closed = zone.def.closed,
            areaReady = zone.def.closed && !vm.zone.exitNotPlaced(zone.def) && vm.zonePlanner.status.value is ZoneStatus.Ready,
            tripStartKnown = vm.timelines.startKnown, steps = trip.size, stays = trip.segments.count { it is Segment.Pause },
            complete = trip.issues().isEmpty(),
            backAtStart = trip.size > 0 && GeoMath.haversineMeters(trip.boundary(trip.size), trip.anchor) <= 20,
        )
    }
}
