package com.mockroute.app.ui

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.mockroute.app.R
import com.mockroute.app.net.PlaceSearch
import com.mockroute.app.ui.theme.AppColors
import com.mockroute.core.geo.LatLon
import com.mockroute.core.geo.SavedPlace
import com.mockroute.core.route.RoutingProfile

/** Usual speeds in m/s, only to say roughly how long it takes to get there and whether it fits in 6 hours. */
private val ROUGH_MPS = mapOf(RoutingProfile.Walk to 1.2, RoutingProfile.Run to 2.3, RoutingProfile.Bike to 3.8, RoutingProfile.Car to 11.0)

/** The place that was tapped or found, and everything one can do there. */
@Composable
internal fun PlaceCard(
    point: LatLon,
    /** What it's called, if it was searched for. */
    name: String?,
    saved: SavedPlace?,
    distanceM: Double?,
    starting: Boolean,
    /** Something is running: the route and the trip can't change. */
    running: Boolean,
    onBeHere: () -> Unit,
    onGoThere: (RoutingProfile) -> Unit,
    onRoute: () -> Unit,
    onTrip: () -> Unit,
    onSave: (String) -> Unit,
    onUnsave: (SavedPlace) -> Unit,
    onMessage: (String) -> Unit,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    var naming by remember { mutableStateOf(false) }
    Card(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp), elevation = CardDefaults.cardElevation(defaultElevation = 6.dp)) {
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                val title = saved?.name ?: name
                Column(Modifier.weight(1f)) {
                    if (title != null) androidx.compose.material3.Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 2)
                    else Text("Selected place", style = MaterialTheme.typography.titleMedium)
                    Hint(listOfNotNull(PlaceSearch.coordinates(point), distanceM?.let { I18n.f("%s away", formatDistance(it)) }).joinToString(" · "))
                }
                if (saved != null) PictureButton(R.drawable.ic_star, "Remove from the saved places", tint = AppColors.Amber) { onUnsave(saved) }
                else PictureButton(R.drawable.ic_star_outline, "Save this place", Modifier.coach(Spot.Star)) { naming = true }
                PictureButton(R.drawable.ic_close, "Close", onClick = onClose)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onBeHere, modifier = Modifier.weight(1f).coach(Spot.BeHere), busy = starting) { Text(if (starting) "Starting…" else "Be here") }
                if (!running) OutlinedButton(onClick = onRoute, enabled = !starting, modifier = Modifier.weight(1f)) { Text("Plan a route") }
            }
            if (distanceM != null && distanceM > 5) {
                // Straight line; the streets are usually about a third longer.
                val ways = ROUGH_MPS.mapValues { distanceM * 1.3 / it.value }.filterValues { it < 6 * 3600 }
                if (ways.isEmpty()) Hint("Too far to go there in one go (6 hours at most). “Be here” takes you at once.")
                else {
                    Text("Go there now, along the streets", style = MaterialTheme.typography.titleSmall)
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        ways.forEach { (p, s) -> OutlinedButton(onClick = { onGoThere(p) }, enabled = !starting) { Text("${p.icon} ${I18n.tr(p.label)} ~${fmtHmm(roughly(s))}") } }
                    }
                }
            }
            Row(Modifier.horizontalScroll(rememberScrollState())) {
                if (!running) TextButton(onClick = onTrip, enabled = !starting) { Text("Add to the trip") }
                TextButton(onClick = {
                    copy(context, PlaceSearch.coordinates(point))
                    onMessage("Coordinates copied")
                }) { Text("Copy") }
                TextButton(onClick = { if (!openInGoogleMaps(context, point, pin = true)) onMessage("Google Maps isn't on this phone") }) { Text("Google Maps") }
            }
        }
    }
    if (naming) SavePlaceDialog(name.orEmpty(), onDismiss = { naming = false }) {
        naming = false
        onSave(it)
    }
}

/** Whole minutes; from an hour on, steps of 5. */
private fun roughly(s: Double): Double {
    val step = if (s < 3600) 60.0 else 300.0
    return maxOf(step, Math.round(s / step) * step)
}

@Composable
private fun SavePlaceDialog(suggestion: String, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var name by remember { mutableStateOf(suggestion) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Save this place") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = name, onValueChange = { name = it.take(60) }, label = { Text("Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Choices(listOf("Home", "Work", "Gym", "School").map { I18n.tr(it) to it }, name) { name = it }
            }
        },
        confirmButton = { TextButton(onClick = { onSave(name) }, enabled = name.isNotBlank()) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

private fun copy(context: Context, text: String) {
    context.getSystemService(android.content.ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText("location", text))
}

/** Opens Google Maps at [p] ([pin] = with a marker), e.g. to see that it believes the simulated location. False if it isn't installed. */
internal fun openInGoogleMaps(context: Context, p: LatLon, pin: Boolean): Boolean = try {
    val at = PlaceSearch.coordinates(p).replace(" ", "")
    context.startActivity(
        Intent(Intent.ACTION_VIEW, Uri.parse(if (pin) "geo:$at?q=$at" else "geo:$at?z=17")).setPackage("com.google.android.apps.maps").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
    )
    true
} catch (e: ActivityNotFoundException) {
    false
}
