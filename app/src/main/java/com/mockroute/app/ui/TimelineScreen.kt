package com.mockroute.app.ui

import android.content.Context
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mockroute.app.net.PlaceSearch
import com.mockroute.app.ui.theme.AppMotion
import com.mockroute.core.geo.GeoMath
import com.mockroute.core.geo.LatLon
import com.mockroute.core.noise.Environment
import com.mockroute.core.timeline.Issue
import com.mockroute.core.timeline.IssueKind
import com.mockroute.core.timeline.Segment
import com.mockroute.core.timeline.SegmentKind
import com.mockroute.core.timeline.Timeline
import com.mockroute.core.timeline.TimelinePlan
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.roundToInt

/** The trip as a list of steps. Times appear by themselves; the only thing to press is Start. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TimelineScreen(vm: MainViewModel, onBack: () -> Unit, onEditOnMap: () -> Unit, onSearch: (SearchFor) -> Unit = {}) {
    val tc = vm.timelines
    val t by tc.timeline.collectAsStateWithLifecycle()
    val planState by tc.plan.collectAsStateWithLifecycle()
    val saved by tc.saved.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val chosenTime by vm.leaveAt.collectAsStateWithLifecycle()
    val leaveAt = chosenTime?.takeIf { it > System.currentTimeMillis() / 1000 }
    val sim by vm.simulation.collectAsStateWithLifecycle()
    val starting by vm.starting.collectAsStateWithLifecycle()
    val pending by vm.startPending.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var stayEditing by remember { mutableStateOf<Int?>(null) }
    /** A stay that was just added: Cancel in its dialog removes it again. */
    var newStay by remember { mutableStateOf(false) }
    var optionsOf by remember { mutableStateOf<Int?>(null) }
    var showSave by remember { mutableStateOf(false) }
    var showSaved by remember { mutableStateOf(false) }
    var question by remember { mutableStateOf<Question?>(null) }
    // While something runs the trip can't change: it would no longer be the one that plays (or can be resumed).
    val locked = sim.isActive || starting
    val startKnown = t.anchor != LatLon(0.0, 0.0)
    val plan = (planState as? TimelinePlanState.Planned)?.plan?.takeUnless { it.isStaleFor(t) }
    val planning = planState is TimelinePlanState.Planning
    val issues = remember(t) { t.issues() }

    // Times and distances are worked out by themselves, a moment after the last change.
    LaunchedEffect(t, leaveAt, locked) {
        if (locked) return@LaunchedEffect
        delay(600)
        if (tc.needsPlanning()) tc.planAll()
    }

    /** Adds a step and opens it: on the map, or its dialog if it's a stay. */
    fun addStep(kind: SegmentKind, atStart: Boolean = false) {
        val stay = vm.addStep(kind, atStart)
        if (stay != null) {
            newStay = true
            stayEditing = stay
        } else if (vm.editingSegment.value != null) onEditOnMap()
    }
    fun edit(i: Int) {
        if (t.segments.getOrNull(i) is Segment.Pause) stayEditing = i else {
            vm.editSegment(i)
            if (vm.editingSegment.value != null) onEditOnMap()
        }
    }
    fun showOnMap() {
        vm.showTimelineOnMap(true)
        onEditOnMap()
    }

    /** Opens [next] (null = a new, empty trip); asks first if the current trip isn't saved. */
    fun replaceTrip(next: Timeline?) = scope.launch {
        if (!tc.hasUnsavedChanges()) vm.openTrip(next)
        else question = Question("Replace the current trip?", I18n.f("The latest changes of “%s” aren't saved and will be lost.", t.name), "Replace") { vm.openTrip(next) }
    }

    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            val text = withContext(Dispatchers.IO) {
                runCatching { context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() } }.getOrNull()
            }
            if (text == null) vm.showMessage("Can't read that file") else vm.readTrip(text)?.let(::replaceTrip)
        }
    }

    Scaffold(
        // Always in sight: the main action, or what has to be done first.
        bottomBar = {
            Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh, shadowElevation = 8.dp) {
                Row(
                    Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    val unfinished = issues.firstOrNull()?.segment
                    when {
                        sim.isActive -> {
                            Text("Something is running. Stop it to change the trip.", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                            Button(onClick = vm::stop, modifier = Modifier.coach(Spot.Stop), danger = true) { Text("Stop") }
                        }
                        t.size == 0 -> Button(onClick = {}, enabled = false, modifier = Modifier.fillMaxWidth()) { Text("Add a step first") }
                        unfinished != null -> Button(onClick = { edit(unfinished) }, modifier = Modifier.fillMaxWidth()) {
                            Text(I18n.f("Finish step %s", stepName(unfinished)))
                        }
                        else -> Button(onClick = { vm.playTimeline(0) }, busy = starting || pending != null, modifier = Modifier.fillMaxWidth()) {
                            Text(if (pending != null) "Getting ready…" else if (starting) "Starting…" else startLabel(leaveAt))
                        }
                    }
                }
            }
        },
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp).animateContentSize(AppMotion.spec()),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(t.name, style = MaterialTheme.typography.headlineSmall)
                    Hint(
                        when {
                            t.size == 0 -> "Several steps, one after another"
                            plan?.playable == true -> "${fmtHmm(plan.totalS)} · ${clock(plan.startEpochS.toDouble())} → ${clock(plan.startEpochS + plan.totalS)}"
                            planning -> "Working out the times…"
                            else -> stepCount(t.size)
                        },
                    )
                }
                if (planning) CircularProgressIndicator(Modifier.padding(end = 12.dp).size(20.dp), strokeWidth = 2.dp)
                OutlinedButton(onClick = onBack, modifier = Modifier.coach(Spot.TripMap)) { Text("Map") }
            }
            if (t.size > 0) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                LeaveButton(vm, enabled = !locked)
                OutlinedButton(onClick = {
                    vm.previewTrip()
                    if (vm.preview.value != null) onEditOnMap()
                }, modifier = Modifier.coach(Spot.Preview), enabled = !locked && plan?.playable == true) { Text("Preview") }
                OutlinedButton(onClick = tc::rerollAll, enabled = !locked && issues.isEmpty()) { Text("Shuffle") }
                OutlinedButton(onClick = ::showOnMap) { Text("Show on map") }
            }

            // Where it starts.
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                    val real = settings?.lastRealLocation?.let { LatLon(it.lat, it.lon) }
                    val here = real == null || GeoMath.haversineMeters(t.anchor, real) <= 200
                    Text("Starts at A", style = MaterialTheme.typography.titleSmall)
                    Hint(
                        when {
                            !startKnown -> "Your location isn't known yet."
                            t.anchorIsRealLocation && here -> "Your location"
                            // A trip made earlier keeps its start, wherever the phone is now.
                            t.anchorIsRealLocation -> "Where you were when you made this trip"
                            else -> vm.places.savedAt(t.anchor, settings?.savedPlaces.orEmpty())?.name ?: PlaceSearch.coordinates(t.anchor)
                        },
                    )
                    // Fixed: nothing to change here.
                    if (!t.isFixed(0) && !locked) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (!(startKnown && t.anchorIsRealLocation && here)) TextButton(onClick = {
                            if (real != null) tc.anchorToRealLocation()?.let(vm::refuse)
                            else vm.captureRealLocation { fix -> if (fix != null) tc.anchorToRealLocation()?.let(vm::refuse) }
                        }, modifier = Modifier.coach(Spot.UseMyLocation)) { Text("Use my location") }
                        if (startKnown) TextButton(onClick = {
                            showOnMap()
                            vm.showMessage("Drag A to where the trip starts")
                        }) { Text("Move it on the map") }
                    }
                }
            }

            // Steps. Their order is fixed: each one starts where the one before ended.
            t.segments.forEachIndexed { i, seg ->
                key(seg.id) {
                    StepCard(
                        i, seg, t, plan, issues.filter { it.segment == i }, locked,
                        onEdit = { edit(i) },
                        onDelete = if (i == 0 || i == t.size - 1) ({ vm.deleteStep(i) }) else null,
                        onShuffle = { tc.reroll(i) },
                        onAutomatic = { tc.resetToAuto(i) },
                        onOptions = { optionsOf = i },
                        onPlayFrom = { vm.playTimeline(i) },
                        onRetry = tc::planAll,
                        onSnap = tc::fixSnap,
                        onConnector = tc::fixConnector,
                    )
                }
            }

            if (!locked) {
                Text(if (t.size == 0) "What do you do first?" else I18n.f("And then, from %s?", Timeline.pointLabel(t.size)), style = MaterialTheme.typography.titleMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    OutlinedButton(onClick = { onSearch(SearchFor.TripStep) }, enabled = startKnown) { Text("🔎 Go to a place") }
                    OutlinedButton(onClick = { addStep(SegmentKind.Route) }, modifier = Modifier.coach(Spot.TripRoute), enabled = startKnown) { Text("➜ Route on the map") }
                    OutlinedButton(onClick = { addStep(SegmentKind.Pause) }, modifier = Modifier.coach(Spot.TripStay), enabled = startKnown) { Text("⏸ Stay a while") }
                    OutlinedButton(onClick = { addStep(SegmentKind.Indoor) }, enabled = startKnown) { Text("🏠 Walk around a building") }
                    OutlinedButton(onClick = { addStep(SegmentKind.Street) }, enabled = startKnown) { Text("🏘 Go around some streets") }
                    if (t.size > 0 && issues.isEmpty() && GeoMath.haversineMeters(t.boundary(t.size), t.anchor) > 20) {
                        OutlinedButton(onClick = { vm.addTripRouteTo(t.anchor) }, modifier = Modifier.coach(Spot.TripBack)) { Text("↩ Back to the start") }
                    }
                }
                if (t.size > 0) Expander("Add something before A") {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { addStep(SegmentKind.Route, atStart = true) }) { Text("➜ Route to A") }
                        OutlinedButton(onClick = { addStep(SegmentKind.Pause, atStart = true) }) { Text("⏸ Stay at A") }
                    }
                }
                if (t.size > 1) Hint("Only the first and the last step can be deleted, because each step starts where the one before ends.")
            }

            Text("My trips", Modifier.padding(top = 8.dp), style = MaterialTheme.typography.titleMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                OutlinedButton(onClick = { showSave = true }, enabled = t.size > 0) { Text("Save") }
                OutlinedButton(onClick = {
                    tc.refreshSaved()
                    showSaved = true
                }, enabled = saved.isNotEmpty() && !locked) { Text(I18n.f("Saved trips (%s)", saved.size)) }
                OutlinedButton(onClick = { replaceTrip(null) }, modifier = Modifier.coach(Spot.NewTrip), enabled = t.size > 0 && !locked) { Text("New trip") }
            }
            Expander("Share and open files") {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    OutlinedButton(onClick = { scope.launch { share(context, vm.exportTimelineJson(), "application/json") } }, enabled = t.size > 0) { Text("Share the trip") }
                    OutlinedButton(onClick = { scope.launch { vm.exportTimelineGpx()?.let { share(context, it, "application/gpx+xml") } } }, enabled = plan?.playable == true) { Text("Share as GPX") }
                    OutlinedButton(onClick = { importer.launch(arrayOf("*/*")) }, enabled = !locked) { Text("Open a file") }
                }
                Hint("“Share the trip” is for MockRoute on another phone. GPX is for other map apps. “Open a file” takes both: a GPX track becomes a trip.")
            }
        }
    }

    stayEditing?.let { i ->
        val p = t.segments.getOrNull(i) as? Segment.Pause
        if (p == null) stayEditing = null else StayDialog(
            if (newStay) p.copy(duration = NEW_STAY) else p,
            onDismiss = {
                stayEditing = null
                if (newStay) if (i == t.size - 1) tc.removeLast() else tc.removeFirst()
                newStay = false
            },
        ) {
            tc.replace(i, it)
            stayEditing = null
            newStay = false
        }
    }
    optionsOf?.let { i ->
        val seg = t.segments.getOrNull(i)
        if (seg == null) optionsOf = null else StepOptionsDialog(seg, i, onDismiss = { optionsOf = null }) { reception, altitude ->
            tc.setOptions(i, reception, altitude)
            optionsOf = null
        }
    }
    if (showSave) {
        var name by remember { mutableStateOf(t.name) }
        AlertDialog(
            onDismissRequest = { showSave = false },
            title = { Text("Save trip") },
            text = { OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Name") }, singleLine = true) },
            confirmButton = {
                TextButton(onClick = {
                    showSave = false
                    val save = { scope.launch { vm.showMessage(I18n.f("Saved “%s”", tc.saveAs(name))) } }
                    scope.launch {
                        // Saving the trip under its own name again is what one expects; over another trip, ask.
                        if (name.trim() == t.name || !tc.store.exists(name)) save()
                        else question = Question("Replace the saved trip?", I18n.f("There's already a trip called “%s”.", name.trim()), "Replace") { save() }
                    }
                }, enabled = name.isNotBlank()) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { showSave = false }) { Text("Cancel") } },
        )
    }
    if (showSaved) {
        AlertDialog(
            onDismissRequest = { showSaved = false },
            title = { Text("Saved trips") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    if (saved.isEmpty()) Text("None yet.")
                    saved.forEach { e ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            TextButton(onClick = {
                                showSaved = false
                                scope.launch { runCatching { tc.store.load(e.name) }.onSuccess(::replaceTrip).onFailure { vm.showMessage("Can't open that trip") } }
                            }, modifier = Modifier.weight(1f)) { androidx.compose.material3.Text(e.name) }
                            TextButton(onClick = {
                                question = Question("Delete the saved trip?", "“${e.name}”", "Delete") { scope.launch { tc.deleteSaved(e.name) } }
                            }) { Text("Delete") }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showSaved = false }) { Text("Close") } },
        )
    }
    question?.let { q ->
        AlertDialog(
            onDismissRequest = { question = null },
            title = { Text(q.title) },
            text = { Text(q.text) },
            confirmButton = {
                TextButton(onClick = {
                    question = null
                    q.onYes()
                }) { Text(q.action) }
            },
            dismissButton = { TextButton(onClick = { question = null }) { Text("Cancel") } },
        )
    }
}

/** Something that can't be undone, to confirm before doing it. */
private class Question(val title: String, val text: String, val action: String, val onYes: () -> Unit)

internal fun stepName(i: Int): String = "${Timeline.pointLabel(i)} → ${Timeline.pointLabel(i + 1)}"

private fun stepCount(n: Int): String = if (n == 1) I18n.tr("1 step") else I18n.f("%s steps", n)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StepCard(
    i: Int,
    seg: Segment,
    t: Timeline,
    /** Null while it is out of date. */
    plan: TimelinePlan?,
    issues: List<Issue>,
    /** Something is running: the trip can't change now. */
    locked: Boolean,
    onEdit: () -> Unit,
    onDelete: (() -> Unit)?,
    onShuffle: () -> Unit,
    onAutomatic: () -> Unit,
    onOptions: () -> Unit,
    onPlayFrom: () -> Unit,
    onRetry: () -> Unit,
    onSnap: (Issue) -> Unit,
    onConnector: (Issue) -> Unit,
) {
    val p = plan?.segments?.getOrNull(i)
    val title = when (seg) {
        is Segment.Route -> "${seg.profile.icon} ${stepName(i)} · ${I18n.tr(seg.profile.label)}"
        is Segment.IndoorZone -> "🏠 ${stepName(i)} · ${I18n.tr("Building")}"
        is Segment.StreetZone -> "🏘 ${stepName(i)} · ${I18n.tr("Streets")}"
        is Segment.Pause -> "⏸ ${stepName(i)} · ${I18n.tr("Stay")}"
    }
    var more by rememberSaveable { mutableStateOf(false) }
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors()) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            if (p != null && p.error == null) {
                val start = plan.startEpochS + p.startOffsetS
                Hint(listOfNotNull(if (p.distanceM > 0) formatDistance(p.distanceM) else null, fmtHmm(p.durationS), "${clock(start)} → ${clock(start + p.durationS)}").joinToString(" · "))
            }
            p?.error?.let {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(it, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    TextButton(onClick = onRetry, enabled = !locked) { Text("Try again") }
                }
            }
            p?.warning?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.tertiary) }
            for (issue in issues) {
                Text(issueText(issue, i), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                if (issue.kind == IssueKind.NotOnEdge || issue.kind == IssueKind.NotInside) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (t.canSnap(issue)) OutlinedButton(onClick = { onSnap(issue) }, enabled = !locked) { Text("Move it to the edge") }
                    if (t.canInsertConnector(issue)) OutlinedButton(onClick = { onConnector(issue) }, enabled = !locked) { Text("Add a short way there") }
                }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                OutlinedButton(onClick = onEdit, enabled = !locked) { Text("Edit") }
                if (onDelete != null) TextButton(onClick = onDelete, enabled = !locked) { Text("Delete") }
                TextButton(onClick = { more = !more }) { Text(if (more) "Less ▴" else "More ▾") }
            }
            Reveal(more) {
                Column {
                    val custom = when (seg) {
                        is Segment.Route -> seg.settings != null
                        is Segment.IndoorZone -> seg.settings != null
                        is Segment.StreetZone -> seg.settings != null
                        is Segment.Pause -> false
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        if (i > 0) TextButton(onClick = onPlayFrom, enabled = plan?.playable == true && !locked) { Text("Start from here") }
                        TextButton(onClick = onShuffle, enabled = !locked) { Text("Shuffle") }
                        if (custom) TextButton(onClick = onAutomatic, enabled = !locked) { Text("Automatic speed & time") }
                        TextButton(onClick = onOptions, enabled = !locked) { Text("Signal and altitude") }
                    }
                    val special = listOfNotNull(seg.environment?.let { I18n.tr(environmentLabel(it)) }, seg.altitudeM?.let { "${it.roundToInt()} m" })
                    if (special.isNotEmpty()) Hint(special.joinToString(" · "))
                }
            }
        }
    }
}

private fun issueText(issue: Issue, i: Int): String {
    val point = Timeline.pointLabel(if (issue.which == Issue.End.Start) i else i + 1)
    return when (issue.kind) {
        IssueKind.RouteIncomplete -> I18n.tr("Tap Edit and choose where it goes.")
        IssueKind.ZoneIncomplete -> I18n.tr("Tap Edit and draw its shape.")
        IssueKind.NotOnEdge -> I18n.f("%s isn't on the edge of the building.", point)
        IssueKind.NotInside -> I18n.f("%s is outside the area.", point)
    }
}

/** How long to stay: one time, and how much more or less it may be. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StayDialog(p: Segment.Pause, onDismiss: () -> Unit, onSave: (Segment.Pause) -> Unit) {
    var time by remember { mutableDoubleStateOf(p.duration.typical()) }
    var margin by remember { mutableDoubleStateOf((p.duration.hi - p.duration.lo) / 2 / p.duration.typical().coerceAtLeast(1.0)) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("How long do you stay?") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(fmtHmm(time), style = MaterialTheme.typography.headlineSmall)
                TimeSlider(time, 60.0, MAX_STAY_S, "How long do you stay?") { time = it }
                Choices(listOf(5, 15, 30, 60, 120, 480).map { it * 60.0 to fmtHmm(it * 60.0) }, time) { time = it }
                Text("Each time you start it", style = MaterialTheme.typography.titleSmall)
                Choices(MARGINS, MARGINS.minBy { kotlin.math.abs(it.first - margin) }.first) { margin = it }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                onSave(p.copy(duration = p.duration.copy(lo = time * (1 - margin), hi = time * (1 + margin), center = time, centerKind = com.mockroute.core.plan.CenterKind.Mean)))
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

private val NEW_STAY = com.mockroute.core.plan.GammaSetting(540.0, 660.0, 600.0, 4.0)
private const val MAX_STAY_S = 12 * 3600.0
private val MARGINS = listOf(0.0 to "Exactly this", 0.1 to "A little more or less", 0.4 to "Quite different")

/** GPS reception and altitude of one step. */
@Composable
private fun StepOptionsDialog(seg: Segment, i: Int, onDismiss: () -> Unit, onSave: (Environment?, Double?) -> Unit) {
    var reception by remember { mutableStateOf(seg.environment) }
    var altitude by remember { mutableStateOf(seg.altitudeM?.roundToInt()?.toString() ?: "") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(I18n.f("Step %s", stepName(i))) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("GPS signal", style = MaterialTheme.typography.titleSmall)
                Choices(listOf<Pair<Environment?, String>>(null to "Automatic") + Environment.entries.map { it to environmentLabel(it) }, reception) { reception = it }
                Hint("Automatic: indoors in buildings, city elsewhere.")
                OutlinedTextField(
                    value = altitude,
                    onValueChange = { v -> altitude = v.filter { it.isDigit() || it == '-' }.take(5) },
                    label = { Text("Altitude in metres") },
                    supportingText = { Text("Empty: the same as at your real location.") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
                )
            }
        },
        confirmButton = { TextButton(onClick = { onSave(reception, altitude.toDoubleOrNull()?.coerceIn(-500.0, 9000.0)) }) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

private fun share(context: Context, file: File, mime: String) {
    val uri = FileProvider.getUriForFile(context, context.packageName + ".files", file)
    val send = Intent(Intent.ACTION_SEND).setType(mime).putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    context.startActivity(Intent.createChooser(send, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}
