package com.mockroute.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mockroute.app.R
import com.mockroute.app.ui.theme.AppColors
import com.mockroute.core.geo.GeoMath
import com.mockroute.core.geo.SavedPlace

/** Finds a place by name, address or position; shows the saved and the recent ones until something is searched. */
@Composable
fun SearchScreen(vm: MainViewModel, onBack: () -> Unit, onChosen: () -> Unit) {
    val places = vm.places
    val purpose by places.purpose.collectAsStateWithLifecycle()
    val state by places.state.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    var text by remember { mutableStateOf(places.firstQuery) }
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { if (places.firstQuery.isBlank()) runCatching { focus.requestFocus() } }

    fun choose(p: SavedPlace, remember: Boolean) {
        keyboard?.hide()
        if (remember) places.remember(p)
        vm.onPlaceChosen(p)
        onChosen()
    }
    fun search() {
        keyboard?.hide()
        places.find(text)
    }

    Scaffold { padding ->
        Column(Modifier.fillMaxSize().padding(padding).imePadding().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.padding(top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(purpose.title, Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall)
                OutlinedButton(onClick = onBack) { Text("Cancel") }
            }
            OutlinedTextField(
                value = text,
                onValueChange = {
                    text = it
                    if (it.isBlank()) places.find("")
                },
                placeholder = { Text("Name, address or coordinates") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { search() }),
                trailingIcon = {
                    if (text.isNotEmpty()) PictureButton(R.drawable.ic_close, "Clear") {
                        text = ""
                        places.find("")
                    }
                },
                modifier = Modifier.fillMaxWidth().focusRequester(focus),
            )
            Button(onClick = ::search, busy = state is SearchState.Searching, enabled = text.isNotBlank(), modifier = Modifier.fillMaxWidth()) { Text("Search") }
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(bottom = 16.dp)) {
                val here = vm.realLatLon()
                @Composable
                fun row(p: SavedPlace, icon: Int, saved: Boolean, remember: Boolean) = PlaceRow(
                    p, icon, listOfNotNull(p.detail.ifEmpty { null }, here?.let { I18n.f("%s away", formatDistance(GeoMath.haversineMeters(it, p.point))) }).joinToString(" · "),
                    onDelete = if (saved) ({ vm.deletePlace(p) }) else null,
                ) { choose(p, remember) }
                when (val s = state) {
                    is SearchState.Found -> {
                        if (s.places.isEmpty()) Hint("Nothing found. Try the name with the town, for example “Museo del Prado, Madrid”.", Modifier.padding(vertical = 12.dp))
                        s.places.forEach { row(it, R.drawable.ic_search, saved = false, remember = true) }
                        if (s.places.isNotEmpty()) Hint("Results from the phone's own search or OpenStreetMap contributors.", Modifier.padding(top = 12.dp))
                    }
                    SearchState.Offline -> Text("Can't search now: check the internet connection. Coordinates like 40.4168, -3.7038 always work.", Modifier.padding(vertical = 12.dp), color = MaterialTheme.colorScheme.error)
                    SearchState.Searching -> CircularProgressIndicator(Modifier.padding(24.dp).size(28.dp).align(Alignment.CenterHorizontally), strokeWidth = 3.dp)
                    SearchState.Idle -> {
                        if (purpose == SearchFor.TripStep && here != null) TextButton(onClick = { choose(SavedPlace("", here.lat, here.lon), false) }) { Text("Your real location") }
                        val saved = settings?.savedPlaces.orEmpty()
                        val recent = settings?.recentPlaces.orEmpty()
                        if (saved.isNotEmpty()) Text("Saved places", Modifier.padding(top = 8.dp), style = MaterialTheme.typography.titleSmall)
                        saved.sortedBy { it.name.lowercase() }.forEach { row(it, R.drawable.ic_star, saved = true, remember = false) }
                        if (recent.isNotEmpty()) Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("Recent", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                            TextButton(onClick = { places.clearRecent() }) { Text("Clear") }
                        }
                        recent.forEach { row(it, R.drawable.ic_search, saved = false, remember = true) }
                        if (saved.isEmpty() && recent.isEmpty()) Hint("Places you save with the star, and your last searches, will be here. You can also share a place from Google Maps to MockRoute.", Modifier.padding(vertical = 12.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun PlaceRow(p: SavedPlace, icon: Int, detail: String, onDelete: (() -> Unit)?, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).heightIn(min = 56.dp).padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        androidx.compose.material3.Icon(
            androidx.compose.ui.res.painterResource(icon), contentDescription = null,
            tint = if (icon == R.drawable.ic_star) AppColors.Amber else MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Column(Modifier.weight(1f)) {
            androidx.compose.material3.Text(p.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1)
            if (detail.isNotEmpty()) Hint(detail)
        }
        onDelete?.let { PictureButton(R.drawable.ic_close, "Delete", onClick = it) }
    }
}
