package com.mockroute.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mockroute.core.dist.BoundedGamma
import com.mockroute.core.plan.AccelerationPreset
import com.mockroute.core.plan.AutoSettings
import com.mockroute.core.plan.CoupledSliders
import com.mockroute.core.plan.Feasibility
import com.mockroute.core.plan.GammaSetting
import com.mockroute.core.plan.SegmentPlanSettings
import com.mockroute.core.route.RoutingProfile
import java.util.Locale
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.roundToInt

private const val KMH = 3.6

/** Durations for the UI, always spelled out: "2 min 30 s", "25 min", "1 h 05 min". */
internal fun fmtHmm(seconds: Double): String = if (seconds.isFinite()) com.mockroute.core.Units.formatDuration(seconds) else "∞"

/** Next round time from [s] in direction [dir]: 10 s steps below 5 min, 1 min below 1 h, then 5 min. */
internal fun stepTime(s: Double, dir: Int): Double {
    val step = if (s < 300 || (s <= 300 && dir < 0)) 10.0 else if (s < 3600 || (s <= 3600 && dir < 0)) 60.0 else 300.0
    val k = s / step
    return (if (dir > 0) kotlin.math.floor(k + 1e-6) + 1 else kotlin.math.ceil(k - 1e-6) - 1) * step
}

/** Speed & time of the route ([indoor] = false) or of the area. */
@Composable
fun PlanScreen(vm: MainViewModel, onBack: () -> Unit, indoor: Boolean = false) {
    Scaffold { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (indoor) AreaPlan(vm, onBack) else RoutePlan(vm, onBack)
        }
    }
}

@Composable
internal fun ScreenTitle(title: String, detail: String?, button: String, onBack: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.headlineSmall)
            detail?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        OutlinedButton(onClick = onBack, modifier = Modifier.coach(Spot.SpeedDone)) { Text(button) }
    }
}

@Composable
private fun ColumnScope.RoutePlan(vm: MainViewModel, onBack: () -> Unit) {
    val p by vm.plan.collectAsStateWithLifecycle()
    val editor by vm.editor.state.collectAsStateWithLifecycle()
    val custom by vm.customPlan.collectAsStateWithLifecycle()
    val automatic by vm.automatic.collectAsStateWithLifecycle()
    val status by vm.planner.status.collectAsStateWithLifecycle()
    val lockTime by vm.planner.lockTime.collectAsStateWithLifecycle()
    val profile = editor.profile
    val d = editor.result?.geometry?.lengthM ?: 0.0
    ScreenTitle("Speed & time", "${profile.icon} ${I18n.tr(profile.label)} · ${formatDistance(d)}", "Done", onBack)

    // One slider: speed and time are two sides of the same thing.
    val variation = AutoSettings.variationOf(profile, p)
    Section("How fast") {
        val range = remember(d, profile, p.aMaxMps2, variation) { AutoSettings.timeRangeS(profile, d, p.aMaxMps2, variation ?: AutoSettings.Variation.Natural) }
        if (d < 1 || range.isEmpty()) {
            Text(
                if (d < 1) "Make a route first." else "This route is too long for this way of moving: it would take more than 6 hours. Make it shorter, or go by car.",
                color = MaterialTheme.colorScheme.error,
            )
        } else {
            val t = p.time.typical()
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Hint("Takes")
                    Text(fmtHmm(t), style = MaterialTheme.typography.headlineSmall)
                }
                OutlinedButton(onClick = { vm.setRouteTime(stepTime(t, -1).coerceIn(range)) }, enabled = t > range.start + 1, modifier = Modifier.semantics { contentDescription = I18n.tr("Less time") }) { Text("−") }
                OutlinedButton(onClick = { vm.setRouteTime(stepTime(t, 1).coerceIn(range)) }, enabled = t < range.endInclusive - 1, modifier = Modifier.padding(start = 8.dp).semantics { contentDescription = I18n.tr("More time") }) { Text("+") }
            }
            Text(I18n.f("%s on average", UiUnits.speed(d / t)), style = MaterialTheme.typography.titleMedium)
            // Even steps in speed: slow on the left, fast on the right.
            val slow = d / range.endInclusive
            val fast = d / range.start
            Slider(
                value = (d / t).coerceIn(slow, fast).toFloat(),
                onValueChange = { v -> vm.setRouteTime((d / v).coerceIn(range)) },
                valueRange = slow.toFloat()..fast.toFloat(),
                modifier = Modifier.coach(Spot.SpeedSlider).semantics { contentDescription = I18n.tr("How fast") },
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Hint("Slower")
                Hint("Faster")
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Hint(
                when {
                    custom != null -> "Set by you, for this route."
                    automatic?.kind == AutoSettings.Source.Traffic -> "Automatic: the usual traffic at that hour."
                    automatic?.kind == AutoSettings.Source.Provider -> "Automatic: the time the map service gives."
                    else -> "Automatic: the usual speed at this hour."
                },
                Modifier.weight(1f),
            )
            if (custom != null) TextButton(onClick = vm::resetPlan) { Text("Back to automatic") }
        }
        if (custom == null && automatic?.limited == true) Hint("The original time isn't possible with the app's limits (100 km/h, 6 hours), so this route takes another one.")
    }

    if (d >= 1) {
        Section("How even") {
            Choices(AutoSettings.Variation.entries.map { it to it.label }, variation) { v -> vm.setRouteTime(p.time.typical(), v) }
            Hint(
                when (variation) {
                    AutoSettings.Variation.Steady -> "Almost the same speed all the way."
                    AutoSettings.Variation.Natural -> "Now a bit faster, now a bit slower, like most people."
                    AutoSettings.Variation.Irregular -> "Big changes of speed along the way."
                    null -> "Your own ranges (see Fine tuning)."
                },
            )
            (status as? PlanStatus.Ready)?.generated?.let { g ->
                SpeedOverTimeChart(g.plan, g.scale, Modifier.fillMaxWidth())
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedButton(onClick = vm.planner::reroll) { Text("Shuffle") }
                    Hint("Another way of doing it, with the same settings.", Modifier.weight(1f))
                }
            }
            SwitchRow("Shuffle keeps the time", lockTime, "Off: each shuffle takes a little more or less.", onChange = vm.planner::setLockTime)
        }
    }
    Expander("Fine tuning", "Exact limits, how values are drawn, and acceleration") {
        FineTuning(p, profile, onChange = vm::updatePlan, distanceM = d, feasibility = { it.feasibility(d) })
    }
}

@Composable
private fun ColumnScope.AreaPlan(vm: MainViewModel, onBack: () -> Unit) {
    val p by vm.zonePlanSettings.collectAsStateWithLifecycle()
    val zoneState by vm.zone.state.collectAsStateWithLifecycle()
    val custom by vm.zoneCustomPlan.collectAsStateWithLifecycle()
    val lockTime by vm.zonePlanner.lockTime.collectAsStateWithLifecycle()
    val streets = zoneState.def.kind == com.mockroute.core.zone.ZoneKind.Streets
    val profile = if (streets) zoneState.def.profile else RoutingProfile.Walk
    // The shortest way from start to end has to fit in; moving around makes it longer.
    val d = remember(zoneState.def) { vm.zoneShortestPath() } ?: 0.0
    val feasibility: (SegmentPlanSettings) -> Feasibility.Result = { com.mockroute.core.zone.ZonePlanner.feasibility(d, it) }
    ScreenTitle("Speed & time", if (streets) "${I18n.tr("Streets")} · ${profile.icon} ${I18n.tr(profile.label)}" else "Building", "Done", onBack)

    Section("How long to stay") {
        val t = p.time.typical()
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(fmtHmm(t), style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f))
            OutlinedButton(onClick = { vm.setZoneTime(stepTime(t, -1).coerceAtLeast(60.0)) }, enabled = t > 61, modifier = Modifier.semantics { contentDescription = I18n.tr("Less time") }) { Text("−") }
            OutlinedButton(onClick = { vm.setZoneTime(stepTime(t, 1).coerceAtMost(CoupledSliders.T_CAP)) }, enabled = t < CoupledSliders.T_CAP - 60, modifier = Modifier.padding(start = 8.dp).semantics { contentDescription = I18n.tr("More time") }) { Text("+") }
        }
        TimeSlider(t, 60.0, CoupledSliders.T_CAP, "How long to stay") { vm.setZoneTime(it) }
        SwitchRow("Shuffle keeps the time", lockTime, "Off: each shuffle takes a little more or less.", onChange = vm.zonePlanner::setLockTime)
    }
    Section("How fast") {
        val v = p.speed.typical()
        Text(I18n.f("%s on average", UiUnits.speed(v)), style = MaterialTheme.typography.titleMedium)
        val kmh = AutoSettings.paceRangeKmh(profile)
        Slider(
            value = (v * KMH).coerceIn(kmh.start, kmh.endInclusive).toFloat(),
            onValueChange = { vm.setZoneSpeed(it / KMH) },
            valueRange = kmh.start.toFloat()..kmh.endInclusive.toFloat(),
            modifier = Modifier.semantics { contentDescription = I18n.tr("How fast") },
        )
        Hint("While moving; stops aren't counted.")
    }
    if (d > 0 && !remember(d, p) { feasibility(p) }.feasible) Text(
        "There isn't enough time to get from the start to the end. Stay longer or go faster.",
        color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium,
    )
    if (custom != null) TextButton(onClick = vm::resetZonePlan) { Text("Back to the usual values") }
    Expander("Fine tuning", "Exact limits, how values are drawn, and acceleration") {
        FineTuning(p, profile, onChange = vm::updateZonePlan, distanceM = d, feasibility = feasibility)
    }
}

/** A time slider with room for minutes on the left and hours on the right. */
@Composable
internal fun TimeSlider(value: Double, min: Double, max: Double, label: String, onChange: (Double) -> Unit) {
    val x = ((value.coerceIn(min, max) - min) / (max - min)).pow(1 / 2.5)
    Slider(
        value = x.toFloat(),
        onValueChange = { v ->
            val s = min + (max - min) * v.toDouble().pow(2.5)
            val step = if (s < 600) 30.0 else if (s < 3600) 60.0 else 300.0
            onChange(((s / step).roundToInt() * step).coerceIn(min, max))
        },
        modifier = Modifier.semantics { contentDescription = I18n.tr(label) },
    )
}

/** Every value one by one, for those who want it. */
@Composable
private fun FineTuning(
    p: SegmentPlanSettings,
    profile: RoutingProfile,
    onChange: ((SegmentPlanSettings) -> SegmentPlanSettings) -> Unit,
    distanceM: Double,
    feasibility: (SegmentPlanSettings) -> Feasibility.Result,
) {
    val result = remember(distanceM, p) { feasibility(p) }
    if (distanceM > 0 && !result.feasible) Section("These values don't fit together") {
        result.issues.forEach { Text("• " + issueText(it, distanceM, p, result), style = MaterialTheme.typography.bodyMedium) }
        if (Feasibility.Issue.TooSlow in result.issues || Feasibility.Issue.NoSpeed in result.issues) CoupledPanel(distanceM, p) { c -> onChange { it.applyCoupled(c) } }
    }
    DistributionCard("Speed", p.speed, CoupledSliders.V_CAP, 1 / KMH, UiUnits::speed) { s -> onChange { it.copy(speed = s) } }
    DistributionCard("Time", p.time, CoupledSliders.T_CAP, 60.0, ::fmtHmm) { s -> onChange { it.copy(time = s) } }
    AccelerationCard(p, profile) { a, preset -> onChange { it.copy(aMaxMps2 = a, accelPreset = preset) } }
}

private fun issueText(i: Feasibility.Issue, d: Double, p: SegmentPlanSettings, r: Feasibility.Result): String = when (i) {
    Feasibility.Issue.TooSlow -> I18n.f("At %s at most, it takes at least %s, but you allow only %s.", UiUnits.speed(p.vMax), fmtHmm(r.tMinPhysS), fmtHmm(p.tMax))
    Feasibility.Issue.TooShort -> I18n.f("The way is only %s: at %s or more it's over before %s have passed.", formatDistance(d), UiUnits.speed(p.vMin), fmtHmm(p.tMin))
    Feasibility.Issue.TimeRangeInverted -> I18n.tr("The shortest time is above the longest.")
    Feasibility.Issue.SpeedRangeInverted -> I18n.tr("The slowest speed is above the fastest.")
    Feasibility.Issue.NoSpeed -> I18n.tr("The top speed is 0.")
}

/** The linked (v_max, t_max) sliders. Default proposal: keep v_max, raise t_max (rounded up to the minute). */
@Composable
private fun CoupledPanel(d: Double, p: SegmentPlanSettings, onApply: (CoupledSliders) -> Unit) {
    var c by remember(d, p.aMaxMps2, p.vMax, p.tMax) {
        mutableStateOf(CoupledSliders.propose(d, p.aMaxMps2, p.vMax.coerceAtLeast(0.1), p.tMax))
    }
    if (c.tooLongForCaps) {
        Text("Too long: even 100 km/h for 6 h isn't enough. Make the route shorter.")
        return
    }
    Hint("Lowering one raises the other just enough:")
    Text("${I18n.tr("Top speed")}: ${UiUnits.speed(c.vMax)}")
    Slider(value = (c.vMax * KMH).toFloat(), onValueChange = { c = c.withVMax(it.roundToInt() / KMH) }, valueRange = 0f..100f)
    Text("${I18n.tr("Longest time")}: ${fmtHmm(c.tMax)}")
    Slider(value = (c.tMax / 60.0).toFloat(), onValueChange = { c = c.withTMax(it.roundToInt() * 60.0) }, valueRange = 0f..if (maxOf(c.tMax, c.tFloor) > 3600.0) 360f else 60f)
    Button(onClick = { onApply(c) }) { Text("Use these") }
}

/** Limits, usual value and how close to it the drawn values stay (a bounded gamma distribution). */
@Composable
private fun DistributionCard(title: String, setting: GammaSetting, max: Double, step: Double, format: (Double) -> String, onChange: (GammaSetting) -> Unit) {
    val dist: BoundedGamma = remember(setting) { setting.distribution() }
    // Times get an hour's scale unless they need more.
    val sliderMax = if (title == "Time" && setting.hi <= 3600.0) 3600.0 else max
    Section(title) {
        Text(I18n.f("Never below %s or above %s", format(setting.lo), format(setting.hi)), style = MaterialTheme.typography.bodyMedium)
        RangeSlider(
            value = (setting.lo / step).toFloat()..(setting.hi / step).toFloat(),
            onValueChange = { r -> onChange(setting.withRange(r.start.roundToInt() * step, r.endInclusive.roundToInt() * step)) },
            valueRange = 0f..(sliderMax / step).toFloat(),
        )
        if (title == "Time" && sliderMax < max) TextButton(onClick = { onChange(setting.withRange(setting.lo, 3660.0)) }) { Text("Allow more than 1 hour") }
        if (setting.hi > setting.lo) {
            Text(I18n.f("Usually %s", format(setting.center)), style = MaterialTheme.typography.bodyMedium)
            Slider(
                value = setting.center.toFloat(), onValueChange = { onChange(setting.copy(center = it.toDouble(), centerKind = com.mockroute.core.plan.CenterKind.Mean)) },
                valueRange = setting.lo.toFloat()..setting.hi.toFloat(),
            )
            Text("How close it stays to that", style = MaterialTheme.typography.bodyMedium)
            Slider(
                value = setting.shape.toFloat(), onValueChange = { onChange(setting.copy(shape = (it * 2).roundToInt() / 2.0)) },
                valueRange = BoundedGamma.MIN_SHAPE.toFloat()..BoundedGamma.MAX_SHAPE.toFloat(),
            )
            if (abs(dist.mean - setting.center) > 1e-3 * (setting.hi - setting.lo) && setting.centerKind == com.mockroute.core.plan.CenterKind.Mean) Hint(I18n.f("With these limits it can't get above %s on average.", format(dist.mean)))
        }
        GammaChart(dist, format, Modifier.fillMaxWidth().padding(top = 8.dp))
        Hint("The higher the curve, the more often that value comes up.")
    }
}

@Composable
private fun AccelerationCard(p: SegmentPlanSettings, profile: RoutingProfile, onChange: (Double, AccelerationPreset?) -> Unit) {
    var text by rememberSaveable { mutableStateOf(String.format(Locale.US, "%.1f", p.aMaxMps2)) }
    // Follow outside changes (chips, another way of moving) without fighting the user's typing.
    LaunchedEffect(p.aMaxMps2) {
        if (text.replace(',', '.').toDoubleOrNull() != p.aMaxMps2) text = String.format(Locale.US, "%.1f", p.aMaxMps2)
    }
    Section("How hard it speeds up and brakes") {
        val presets = AccelerationPreset.forProfile(profile)
        Choices(presets.map { it to it.label }, presets.firstOrNull { it.aMps2 == p.aMaxMps2 }) { onChange(it!!.aMps2, it) }
        OutlinedTextField(
            value = text,
            onValueChange = { t ->
                text = t
                t.replace(',', '.').toDoubleOrNull()?.takeIf { it > 0 && it.isFinite() }?.let { onChange(it, null) }
            },
            label = { Text("Acceleration in m/s²") },
            supportingText = { Text("Walking is about 1, a normal car 1.3, full throttle 3.5. There's no upper limit.") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
