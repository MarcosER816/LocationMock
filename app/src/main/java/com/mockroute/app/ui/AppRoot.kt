package com.mockroute.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Snackbar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.mockroute.app.setup.SetupIntents
import com.mockroute.app.ui.theme.AppMotion
import kotlinx.coroutines.delay

private enum class Screen(
    /** Where the tutorial thinks one is; null = the map, which has several places. */
    val tutorial: TutorialView? = TutorialView.Other,
) { Onboarding, Map(null), Wizard, Settings, Plan(TutorialView.Speed), Timeline(TutorialView.Trip), Search(TutorialView.Search), Help, Tutorial }

/** For those who don't want the phone to vibrate. */
private object NoHaptics : androidx.compose.ui.hapticfeedback.HapticFeedback {
    override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) = Unit
}

@Composable
fun AppRoot(vm: MainViewModel = viewModel()) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val lesson by vm.tutorial.state.collectAsStateWithLifecycle()
    androidx.compose.runtime.CompositionLocalProvider(
        LocalCoach provides lesson?.spot,
        LocalHapticFeedback provides if (settings?.vibration == false) NoHaptics else LocalHapticFeedback.current,
    ) { Screens(vm) }
}

@Composable
private fun Screens(vm: MainViewModel) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val editorState by vm.editor.state.collectAsStateWithLifecycle()
    var screen by rememberSaveable { mutableStateOf<Screen?>(null) }

    val loaded = settings
    if (loaded == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        return
    }
    LaunchedEffect(Unit) {
        if (screen == null) screen = when {
            !loaded.onboardingDone -> Screen.Onboarding
            loaded.wizardCompleted -> Screen.Map
            else -> Screen.Wizard
        }
    }

    LaunchedEffect(screen) { vm.tutorial.screen.value = screen?.let { it.tutorial } }

    /** Where the search was opened, to go back there. */
    var searchFrom by rememberSaveable { mutableStateOf(Screen.Map) }
    var helpFrom by rememberSaveable { mutableStateOf(Screen.Map) }
    var tutorialFrom by rememberSaveable { mutableStateOf(Screen.Map) }
    fun openTutorial(from: Screen) {
        vm.tutorialOffered()
        tutorialFrom = from
        screen = Screen.Tutorial
    }
    fun openSearch(from: Screen) {
        searchFrom = from
        screen = Screen.Search
    }

    // A location sent from another app (once the app is set up): show it, or look it up.
    val incoming by vm.incoming.collectAsStateWithLifecycle()
    LaunchedEffect(incoming, screen) {
        if (incoming == null || screen == null || screen == Screen.Onboarding || screen == Screen.Wizard) return@LaunchedEffect
        if (vm.takeIncoming()) openSearch(Screen.Map) else screen = Screen.Map
    }

    // Only while the app is open: Android ignores this for covered windows.
    val sim by vm.simulation.collectAsStateWithLifecycle()
    val view = androidx.compose.ui.platform.LocalView.current
    val stayOn = loaded.keepScreenOn && sim.isActive
    androidx.compose.runtime.DisposableEffect(view, stayOn) {
        view.keepScreenOn = stayOn
        onDispose { view.keepScreenOn = false }
    }

    // Something started to play from the trip screen: show it on the map.
    LaunchedEffect(Unit) {
        vm.started.collect { if (screen == Screen.Timeline) screen = Screen.Map }
    }

    val haptics = LocalHapticFeedback.current
    LaunchedEffect(Unit) { vm.started.collect { haptics.performHapticFeedback(HapticFeedbackType.Confirm) } }

    // The map is created once and stays behind the other screens: coming back to it is instant and it keeps its place.
    var mapOpened by rememberSaveable { mutableStateOf(false) }
    if (screen == Screen.Map) mapOpened = true
    val onMap = screen == Screen.Map
    if (mapOpened) {
        Box(if (onMap) Modifier else Modifier.clearAndSetSemantics {}) {
            MapScreen(
                vm,
                onOpenSettings = { screen = Screen.Settings },
                onOpenPlan = { screen = Screen.Plan },
                onOpenTimeline = { screen = Screen.Timeline },
                onOpenSetup = { screen = Screen.Wizard },
                onOpenSearch = { openSearch(Screen.Map) },
                onOpenHelp = {
                    helpFrom = Screen.Map
                    screen = Screen.Help
                },
                onOpenTutorial = { openTutorial(Screen.Map) },
                active = onMap,
            )
        }
    }
    val kept = rememberSaveableStateHolder() // each screen keeps its scroll position
    val lesson by vm.tutorial.state.collectAsStateWithLifecycle()
    // The map has the tutorial's card among its own panels; the other screens get it on top of them.
    val card = lesson.takeIf { screen == Screen.Plan || screen == Screen.Timeline || screen == Screen.Search }
    Column(Modifier.fillMaxSize()) {
        Reveal(card) {
            Box(Modifier.background(MaterialTheme.colorScheme.background).statusBarsPadding().padding(top = 4.dp)) {
                TutorialCard(it, onSkip = vm.tutorial::skip, onAction = { a -> a.run(vm) }, onMore = {
                    vm.tutorial.end()
                    openTutorial(Screen.Map)
                }, onClose = vm.tutorial::end)
            }
        }
        AnimatedContent(
            targetState = screen,
            modifier = Modifier.weight(1f).then(if (card != null) Modifier.consumeWindowInsets(WindowInsets.statusBars) else Modifier),
            transitionSpec = { (AppMotion.enter togetherWith AppMotion.exit).using(null) },
            label = "screen",
        ) { shown ->
            if (shown != null) kept.SaveableStateProvider(shown.name) {
                when (shown) {
                    Screen.Onboarding -> OnboardingScreen(onDone = {
                        // Seen again from the help: back to where it was opened.
                        screen = if (loaded.onboardingDone && loaded.wizardCompleted) Screen.Help else if (loaded.wizardCompleted) Screen.Map else Screen.Wizard
                        vm.finishOnboarding()
                    })
                    Screen.Wizard -> {
                        BackHandler(enabled = loaded.wizardCompleted) { screen = Screen.Map }
                        SetupWizardScreen(vm, onDone = {
                            vm.completeWizard()
                            screen = Screen.Map
                        })
                    }
                    Screen.Settings -> {
                        BackHandler { screen = Screen.Map }
                        SettingsScreen(vm, onBack = { screen = Screen.Map }, onCheckSetup = { screen = Screen.Wizard }, onHelp = {
                            helpFrom = Screen.Settings
                            screen = Screen.Help
                        })
                    }
                    Screen.Help -> {
                        BackHandler { screen = helpFrom }
                        HelpScreen(onBack = { screen = helpFrom }, onTutorial = { openTutorial(Screen.Help) }, onIntro = { screen = Screen.Onboarding })
                    }
                    Screen.Tutorial -> {
                        BackHandler { screen = tutorialFrom }
                        TutorialScreen(vm, onBack = { screen = tutorialFrom }, onLesson = {
                            vm.tutorial.begin(it)
                            screen = Screen.Map
                        })
                    }
                    Screen.Search -> {
                        BackHandler { screen = searchFrom }
                        SearchScreen(vm, onBack = { screen = searchFrom }, onChosen = { screen = searchFrom })
                    }
                    Screen.Plan -> {
                        BackHandler { screen = Screen.Map }
                        PlanScreen(vm, onBack = { screen = Screen.Map }, indoor = editorState.mode == EditMode.Indoor)
                    }
                    Screen.Timeline -> {
                        BackHandler { screen = Screen.Map }
                        TimelineScreen(vm, onBack = { screen = Screen.Map }, onEditOnMap = { screen = Screen.Map }, onSearch = {
                            vm.places.prepare(it)
                            openSearch(Screen.Timeline)
                        })
                    }
                    Screen.Map -> Box(Modifier.fillMaxSize()) // see-through: the map is behind
                }
            }
        }
    }
    // The map shows messages above its own panels; every other screen shows them at the bottom (above the trip's bar).
    if (!onMap) {
        Box(Modifier.fillMaxSize().navigationBarsPadding().padding(bottom = if (screen == Screen.Timeline) 96.dp else 0.dp), contentAlignment = Alignment.BottomCenter) { MessageBar(vm) }
    }

    CommonDialogs(vm)
}

/**
 * The app's short messages: they slide in, and go away by themselves (long ones stay longer) or with their button.
 * "Not possible" ones are pink and buzz; ones about something that was removed offer Undo.
 */
@Composable
internal fun MessageBar(vm: MainViewModel) {
    val message by vm.message.collectAsStateWithLifecycle()
    val extra by vm.messageExtra.collectAsStateWithLifecycle()
    val haptics = LocalHapticFeedback.current
    LaunchedEffect(message, extra) {
        val msg = message ?: return@LaunchedEffect
        if (extra.refused) haptics.performHapticFeedback(HapticFeedbackType.Reject)
        delay(3000L + 50L * msg.length + if (extra.action != null) 3000L else 0L)
        vm.consumeMessage()
    }
    Reveal(message) { msg ->
        Snackbar(
            modifier = Modifier.padding(12.dp).semantics { liveRegion = LiveRegionMode.Polite },
            containerColor = if (extra.refused) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.inverseSurface,
            contentColor = if (extra.refused) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.inverseOnSurface,
            action = {
                if (extra.action != null) FilledTonalButton(onClick = vm::messageAction) { Text(extra.action!!) }
                else TextButton(onClick = vm::consumeMessage) { Text("OK", color = if (extra.refused) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.primaryContainer) }
            },
        ) { Text(msg) }
    }
}

@Composable
private fun CommonDialogs(vm: MainViewModel) {
    val context = LocalContext.current
    val notMockApp by vm.notMockAppDialog.collectAsStateWithLifecycle()
    val disclaimer by vm.disclaimerDialog.collectAsStateWithLifecycle()

    if (notMockApp) {
        AlertDialog(
            onDismissRequest = vm::dismissNotMockAppDialog,
            title = { Text("One more step") },
            text = {
                Text(
                    "Android only lets one app change the location, and it has to be chosen by you.\n\n" +
                        "In Developer options, tap “Select mock location app” and choose MockRoute.",
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    vm.dismissNotMockAppDialog()
                    SetupIntents.openDeveloperOptions(context)
                }) { Text("Open Developer options") }
            },
            dismissButton = { TextButton(onClick = vm::dismissNotMockAppDialog) { Text("Later") } },
        )
    }
    if (disclaimer) {
        DisclaimerDialog(onAccept = { vm.acceptDisclaimer() }, onDismiss = vm::dismissDisclaimerDialog)
    }
}

@Composable
fun DisclaimerDialog(onAccept: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Before you simulate") },
        text = { Text(DISCLAIMER_TEXT) },
        confirmButton = { TextButton(onClick = onAccept) { Text("I understand") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

const val DISCLAIMER_TEXT =
    "Other apps can see that the location is simulated (Android tells them). Some then refuse to work, or block your " +
        "account. Use MockRoute only for testing and for your privacy."
