package com.mockroute.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mockroute.app.BuildConfig
import com.mockroute.app.data.AppSettings
import com.mockroute.app.data.Arrival
import com.mockroute.app.map.TileStyle
import com.mockroute.app.net.RoutingChoice
import com.mockroute.app.setup.SetupIntents
import com.mockroute.core.noise.Environment
import com.mockroute.core.noise.NoisePreset
import java.text.DateFormat
import java.util.Date
import java.util.Locale

/** What one may want to change is above; what almost nobody needs is under Advanced. */
@Composable
fun SettingsScreen(vm: MainViewModel, onBack: () -> Unit, onCheckSetup: () -> Unit, onHelp: () -> Unit = {}) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val s = settings ?: return
    Scaffold { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            ScreenTitle("Settings", null, "Done", onBack)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onHelp, modifier = Modifier.weight(1f)) { Text("How it works") }
                OutlinedButton(onClick = onCheckSetup, modifier = Modifier.weight(1f)) { Text("Check setup") }
            }

            Section("General") {
                Question("Language")
                Choices(listOf("system" to "Like the phone", "en" to "English", "es" to "Español"), s.language) { vm.setLanguage(it) }
                Question("Units")
                Choices(listOf(false to "km/h, metres", true to "mph, feet"), s.imperialUnits) { vm.setImperial(it) }
                Question("Map")
                Choices(listOf("dark" to "Dark", "light" to "Light"), s.mapStyle) { vm.setMapStyle(it) }
            }

            Section("While it runs") {
                Question("At the end of a route, area or trip")
                Choices(Arrival.entries.map { it to it.label }, s.arrival) { vm.setArrival(it) }
                Hint(arrivalHint(s.arrival))
                SwitchRow("Keep the screen on", s.keepScreenOn, "Only while the app is open and something runs.", onChange = { vm.setKeepScreenOn(it) })
                SwitchRow("Vibrate on taps and arrivals", s.vibration, onChange = { vm.setVibration(it) })
            }

            Section("GPS signal", "No phone knows its place exactly. This makes the simulated one look just as real.") {
                Choices(listOf(NoisePreset.Off, NoisePreset.Light, NoisePreset.Realistic, NoisePreset.Heavy).map { it to noiseLabel(it) }, s.noise.preset) { p -> vm.setNoise { it.copy(preset = p) } }
                Hint(
                    when (s.noise.preset) {
                        NoisePreset.Off -> "The exact point, always. No real phone does that."
                        NoisePreset.Light -> "Drifts slowly, within half a metre."
                        NoisePreset.Realistic -> "Drifts slowly, within a metre, as Google Maps shows a real phone."
                        NoisePreset.Heavy -> "Bad signal: several metres off, with jumps and gaps."
                    },
                )
                Hint("Changes apply from the next start.")
            }

            Section("Routes and traffic", "Free keys let the app follow real streets and know the traffic. They're saved as you type, only on this phone.") {
                KeyField("OpenRouteService key", s.orsApiKey, "Routes along the streets. Get it at openrouteservice.org", vm::setOrsKey)
                KeyField("TomTom key", s.tomTomApiKey, "Usual traffic, for cars and buses. Get it at developer.tomtom.com", vm::setTomTomKey)
                val test by vm.routingTest.collectAsStateWithLifecycle()
                OutlinedButton(onClick = { vm.testRouting() }, enabled = test != "Testing…") { Text("Test the routes") }
                test?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
            }

            Section("Running in the background") { BackgroundSection(vm) }

            Expander("Advanced", "For special cases. Everything works without touching this.") { AdvancedSettings(vm, s) }

            Section("About") {
                Text("MockRoute ${BuildConfig.VERSION_NAME} (build ${BuildConfig.CI_RUN}, ${BuildConfig.GIT_SHA})", style = MaterialTheme.typography.bodyMedium)
                Hint("Map: ${TileStyle.ATTRIBUTION}")
                Hint(DISCLAIMER_TEXT)
            }
        }
    }
}

@Composable
private fun Question(text: String) = Text(text, style = MaterialTheme.typography.titleSmall)

internal fun arrivalHint(a: Arrival): String = when (a) {
    Arrival.Stay -> "The phone stays at the last point until you tap Stop."
    Arrival.Repeat -> "It goes back the same way and starts again, over and over. A round trip just goes round."
    Arrival.Stop -> "The phone gets its real location back by itself."
}

internal fun noiseLabel(p: NoisePreset): String = when (p) {
    NoisePreset.Off -> "Perfect"
    NoisePreset.Light -> "Very good"
    NoisePreset.Realistic -> "Normal"
    NoisePreset.Heavy -> "Bad"
}

/** Keeps running with the screen off? A 10-minute test, and what Xiaomi phones need. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ColumnScope.BackgroundSection(vm: MainViewModel) {
    val context = LocalContext.current
    val result by vm.backgroundTest.collectAsStateWithLifecycle()
    val stats by vm.tickStats.collectAsStateWithLifecycle()
    val sim by vm.simulation.collectAsStateWithLifecycle()
    Hint("Some phones stop apps when the screen is off. This test stays at your real location for 10 minutes and checks that it never stops.")
    OutlinedButton(onClick = vm::runBackgroundTest, enabled = !sim.isActive) { Text("Run the 10-minute test") }
    result?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = if (it.startsWith("PASS")) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.tertiary) }
    if (stats.ticks > 0) Hint(
        if (stats.lateTicks == 0) I18n.f("Last run: %s updates, none late.", stats.ticks)
        else I18n.f("Last run: %s updates, %s late; the longest gap was %s s.", stats.ticks, stats.lateTicks, String.format(Locale.US, "%.1f", stats.maxGapMs / 1000.0)),
    )
    if (SetupIntents.isXiaomi()) {
        Text("On Xiaomi phones", style = MaterialTheme.typography.titleSmall)
        Hint("1. Autostart: on.")
        Hint("2. Battery saver: No restrictions.")
        Hint("3. In the recent apps, hold MockRoute and tap the padlock.")
        Hint("System updates can switch these off again.")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { SetupIntents.openAutostart(context) }) { Text("Open Autostart") }
            OutlinedButton(onClick = { SetupIntents.openAppDetails(context) }) { Text("Open battery settings") }
        }
    }
}

@Composable
private fun ColumnScope.AdvancedSettings(vm: MainViewModel, s: AppSettings) {
    val sim by vm.simulation.collectAsStateWithLifecycle()
    Section("Google apps") {
        SwitchRow(
            "Also tell Google's location service", vm.gmsAvailable && (s.gmsMockLayer ?: true),
            if (vm.gmsAvailable) "Google Maps and most apps ask it. Leave this on. Applies from the next start." else "This phone has no Google Play services.",
            enabled = vm.gmsAvailable && !sim.isActive, onChange = { vm.setGmsLayer(it) },
        )
    }
    val n = s.noise
    if (n.enabled) Section("GPS signal in each place") {
        Environment.entries.forEach { env ->
            val scale = when (env) {
                Environment.OpenSky -> n.openSkyScale
                Environment.Urban -> n.urbanScale
                Environment.Indoor -> n.indoorScale
            }
            Text(environmentLabel(env), style = MaterialTheme.typography.titleSmall)
            Hint(I18n.f("At most %s off", String.format(Locale.US, "%.1f m", n.params(env).maxErrorM)))
            Slider(
                value = scale.toFloat(),
                onValueChange = { v ->
                    val x = Math.round(v * 20) / 20.0
                    vm.setNoise {
                        when (env) {
                            Environment.OpenSky -> it.copy(openSkyScale = x)
                            Environment.Urban -> it.copy(urbanScale = x)
                            Environment.Indoor -> it.copy(indoorScale = x)
                        }
                    }
                },
                valueRange = 0.25f..3f,
                modifier = Modifier.semantics { contentDescription = I18n.tr(environmentLabel(env)) },
            )
        }
        SwitchRow(
            "Show the reported points on the map", n.debugOverlay, "Thin line: the true path. Purple: what the phone reports. Red: jumps.",
            onChange = { on -> vm.setNoise { it.copy(debugOverlay = on) } },
        )
    }
    Section("Route service") {
        val choice = RoutingChoice.fromId(s.routingProvider)
        Choices(RoutingChoice.entries.map { it to it.label }, choice) { vm.setRoutingProvider(it.id) }
        KeyField("GraphHopper key", s.graphHopperApiKey, "Only if you choose GraphHopper. Get it at graphhopper.com", vm::setGraphHopperKey)
        Hint("Free limits a day: OpenRouteService about 2,000 routes, GraphHopper 500, TomTom 2,500 questions. Routes are kept for 30 days and traffic for 7, so the same one isn't asked twice.")
        Hint(I18n.f("Today: %s traffic questions", vm.traffic.requestsToday(s)) + " · " + I18n.f("%s street downloads", vm.overpassRequestsToday(s)))
        OutlinedButton(onClick = { vm.clearRouteCache() }) { Text(I18n.f("Forget the saved routes (%s)", vm.routeCache.entryCount())) }
    }
    Section("Last real location") {
        val real = s.lastRealLocation
        Text(
            if (real == null) "Not known yet." else String.format(Locale.US, "%.6f, %.6f (±%.0f m)", real.lat, real.lon, real.accuracyM),
            style = MaterialTheme.typography.bodyMedium,
        )
        real?.let { Hint(DateFormat.getDateTimeInstance().format(Date(it.timeMillis))) }
    }
}

internal fun environmentLabel(e: Environment): String = when (e) {
    Environment.OpenSky -> "Outdoors"
    Environment.Urban -> "City"
    Environment.Indoor -> "Indoors"
}

/** Saved on the phone as you type (no Save button to forget). Keys never leave the device except to the provider. */
@Composable
private fun KeyField(label: String, initial: String, use: String, onChange: (String) -> Unit) {
    var text by rememberSaveable { mutableStateOf(initial) }
    var visible by rememberSaveable { mutableStateOf(false) }
    OutlinedTextField(
        value = text,
        onValueChange = {
            text = it
            onChange(it)
        },
        label = { Text(label) },
        singleLine = true,
        visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
        supportingText = { Text(if (text.isBlank()) use else "✓ Saved on this phone") },
        trailingIcon = { TextButton(onClick = { visible = !visible }) { Text(if (visible) "Hide" else "Show") } },
        modifier = Modifier.fillMaxWidth(),
    )
}
