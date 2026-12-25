package com.mockroute.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import com.mockroute.app.ui.AppRoot
import com.mockroute.app.ui.MainViewModel
import com.mockroute.app.ui.theme.MockRouteTheme
import com.mockroute.core.geo.PlaceParser

class MainActivity : ComponentActivity() {
    private val vm: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // The app is always dark: light system-bar icons.
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        setContent {
            MockRouteTheme { AppRoot(vm) }
        }
        if (savedInstanceState == null) handle(intent)
    }

    override fun onResume() {
        super.onResume()
        // E.g. back from Developer options after MockRoute had been deselected in the middle of a trip.
        vm.checkResumable()
        vm.refreshSetup()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    /**
     * Launcher shortcut / Quick Settings tile: "start my last trip" (the app is visible, so this is a UI action).
     * Or a place sent from another app: only shown on the map, nothing starts by itself.
     */
    private fun handle(intent: Intent?) {
        // Reopened from Recents, Android repeats the old intent: that isn't a new request.
        if (intent == null || intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return
        when (intent.action) {
            ACTION_PLAY_LAST -> vm.playLastTrip()
            Intent.ACTION_VIEW -> intent.dataString?.let { vm.receive(PlaceParser.parseGeo(it)) }
            Intent.ACTION_SEND -> intent.getStringExtra(Intent.EXTRA_TEXT)?.let { vm.receive(PlaceParser.parseShared(it)) }
        }
    }

    companion object {
        const val ACTION_PLAY_LAST = "com.mockroute.app.PLAY_LAST"
    }
}
