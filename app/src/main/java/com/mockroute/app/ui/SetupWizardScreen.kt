package com.mockroute.app.ui

import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.ui.graphics.graphicsLayer
import com.mockroute.app.ui.theme.AppMotion
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mockroute.app.setup.SetupChecks
import com.mockroute.app.setup.SetupIntents

private enum class Check { Ok, Missing, Info }

@Composable
fun SetupWizardScreen(vm: MainViewModel, onDone: () -> Unit) {
    val context = LocalContext.current
    val status by vm.setup.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    var permissionAsked by remember { mutableStateOf(false) }

    // Live checks: re-evaluate every time the user comes back from a Settings screen.
    LifecycleResumeEffect(settings?.disclaimerAccepted) {
        vm.refreshSetup()
        onPauseOrDispose { }
    }

    val locationLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        permissionAsked = true
        vm.refreshSetup()
        if (it.values.any { granted -> granted }) vm.captureRealLocation()
    }
    val notificationLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        vm.refreshSetup()
    }
    val locationPermanentlyDenied = permissionAsked && !status.locationPermission &&
        (context as? Activity)?.let {
            !ActivityCompat.shouldShowRequestPermissionRationale(it, SetupChecks.locationPermissions[0])
        } == true

    Scaffold { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Get the phone ready", style = MaterialTheme.typography.headlineMedium)
            Text(
                if (status.requiredOk) "Ready: everything needed is done."
                else "Do the ones marked “!”, from top to bottom. Each one turns green by itself when you come back.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            StepCard(
                number = 1,
                title = "Switch on Developer options",
                state = if (status.developerOptions) Check.Ok else Check.Missing,
                body = "Open About phone and tap “OS version” 7 times, until it says you are a developer.",
            ) {
                if (!status.developerOptions) {
                    Button(onClick = { SetupIntents.openAboutPhone(context) }) { Text("Open About phone") }
                }
                OutlinedButton(onClick = { SetupIntents.openDeveloperOptions(context) }) { Text("Open Developer options") }
            }

            StepCard(
                number = 2,
                title = "Choose MockRoute",
                state = if (status.mockAppSelected) Check.Ok else Check.Missing,
                body = "In Developer options, tap “Select mock location app” and choose MockRoute.",
            ) {
                // Pointless until the developer options exist (step 1).
                if (!status.mockAppSelected) Button(onClick = { SetupIntents.openDeveloperOptions(context) }, enabled = status.developerOptions) { Text("Open Developer options") }
            }

            StepCard(
                number = 3,
                title = "Allow location and notifications",
                state = if (status.locationPermission && status.notificationPermission) Check.Ok else Check.Missing,
                body = "Location: so that routes start where you really are. Choose “Precise” and “While using the app”.\n" +
                    "Notifications: to pause and stop without opening the app.",
            ) {
                if (!status.locationPermission) {
                    if (locationPermanentlyDenied) {
                        Button(onClick = { SetupIntents.openAppDetails(context) }) { Text("Open app permissions") }
                    } else {
                        Button(onClick = { locationLauncher.launch(SetupChecks.locationPermissions) }) { Text("Allow location") }
                    }
                }
                val notif = SetupChecks.notificationPermission
                if (!status.notificationPermission && notif != null) {
                    OutlinedButton(onClick = { notificationLauncher.launch(notif) }) { Text("Allow notifications") }
                }
            }

            StepCard(
                number = 4,
                title = "Let it run with the screen off",
                state = if (status.batteryUnrestricted) Check.Ok else Check.Missing,
                body = "1. Tap “Don't save battery here” and accept.\n" +
                    "2. In the app info: Autostart on, and Battery saver on “No restrictions”.\n" +
                    "3. In the recent apps, hold MockRoute and tap the padlock.",
            ) {
                if (!status.batteryUnrestricted) {
                    Button(onClick = { SetupIntents.requestIgnoreBatteryOptimizations(context) }) {
                        Text("Don't save battery here")
                    }
                }
                OutlinedButton(onClick = { SetupIntents.openAppDetails(context) }) { Text("Open app info") }
            }

            StepCard(
                number = 5,
                title = "Only if the location jumps back to the real one",
                state = Check.Info,
                body = "In Location, Location services: switch off Wi-Fi scanning, Bluetooth scanning and Google Location Accuracy.",
            ) {
                OutlinedButton(onClick = { SetupIntents.openLocationSettings(context) }) { Text("Open Location settings") }
            }

            StepCard(
                number = 6,
                title = "Other apps can notice",
                state = if (status.disclaimerAccepted) Check.Ok else Check.Missing,
                body = DISCLAIMER_TEXT,
            ) {
                if (!status.disclaimerAccepted) {
                    Button(onClick = { vm.acceptDisclaimer() }) { Text("I understand") }
                }
            }

            Spacer(Modifier.height(4.dp))
            Button(onClick = onDone, enabled = status.requiredOk, modifier = Modifier.fillMaxWidth()) {
                Text(if (status.allOk) "All set: open the map" else "Continue to map")
            }
            if (!status.requiredOk) {
                TextButton(onClick = onDone, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                    Text("Skip for now")
                }
            }
        }
    }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun StepCard(
    number: Int,
    title: String,
    state: Check,
    body: String,
    actions: @Composable () -> Unit,
) {
    val (badgeColor, badgeText) = when (state) {
        Check.Ok -> Color(0xFF1E8E3E) to "✓"
        Check.Missing -> Color(0xFFD93025) to "!"
        Check.Info -> Color(0xFF5F6368) to "i"
    }
    val badge by animateColorAsState(badgeColor, AppMotion.spec(), label = "badge")
    val pop = rememberPop(state.takeIf { it == Check.Ok })
    Card(
        Modifier.fillMaxWidth().animateContentSize(AppMotion.spec()),
        colors = CardDefaults.cardColors(
            containerColor = if (state == Check.Ok) MaterialTheme.colorScheme.surfaceContainerLow
            else MaterialTheme.colorScheme.surfaceContainerHigh,
            contentColor = MaterialTheme.colorScheme.onSurface,
        ),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(shape = CircleShape, color = badge, modifier = Modifier.graphicsLayer { scaleX = pop.value; scaleY = pop.value }.size(28.dp)) {
                    Text(
                        badgeText,
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(top = 3.dp),
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    )
                }
                Text(
                    "$number. ${I18n.tr(title)}",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(start = 12.dp),
                )
            }
            Text(body, style = MaterialTheme.typography.bodyMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                actions()
            }
        }
    }
}
