package com.mockroute.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** Car and bus: what the traffic of that hour does to the route. */
@Composable
fun TrafficRow(status: TrafficStatus, departureEpochS: Long, onRetry: () -> Unit) {
    when (status) {
        TrafficStatus.Off -> Unit
        TrafficStatus.Loading -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
            Hint("Checking the usual traffic…")
        }
        is TrafficStatus.NoKey -> Hint("Without traffic. Add a free TomTom key in Settings to take it into account.")
        is TrafficStatus.Error -> Row(verticalAlignment = Alignment.CenterVertically) {
            Text(status.message, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            TextButton(onClick = onRetry) { Text("Try again") }
        }
        is TrafficStatus.Ready -> Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            val a = status.analysis
            val slow = when (a.worst.size) {
                0 -> I18n.tr("no traffic jams")
                1 -> I18n.tr("1 slow spot (red dot on the map)")
                else -> I18n.f("%s slow spots (red dots on the map)", a.worst.size)
            }
            Hint(I18n.f("Usual traffic at %s", leaveLabel(departureEpochS)) + ": " + slow)
            Hint(I18n.f("Leaving 30 min earlier: %s", fmtHmm(a.totalMinus30S)) + " · " + I18n.f("30 min later: %s", fmtHmm(a.totalPlus30S)))
            if (a.match != com.mockroute.core.traffic.PathMatch.Exact) Hint("TomTom couldn't follow your exact path, so its speeds are approximate.")
        }
    }
}
