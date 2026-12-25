package com.mockroute.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

private val HM = DateTimeFormatter.ofPattern("HH:mm", Locale.US)

internal fun clock(epochS: Double): String = HM.format(Instant.ofEpochSecond(epochS.toLong()).atZone(ZoneId.systemDefault()))

/** "08:30", "tomorrow 08:30" or "2026-12-31 08:30". */
internal fun leaveLabel(epochS: Long): String {
    val zone = ZoneId.systemDefault()
    val d = Instant.ofEpochSecond(epochS).atZone(zone).toLocalDate()
    val today = LocalDate.now(zone)
    val time = clock(epochS.toDouble())
    return when (d) {
        today -> time
        today.plusDays(1) -> "${I18n.tr("tomorrow")} $time"
        else -> "$d $time"
    }
}

/** What the start button says: at once, or at the chosen time. */
internal fun startLabel(leaveAt: Long?): String = if (leaveAt == null) I18n.tr("Start") else I18n.f("Start at %s", leaveLabel(leaveAt))

/** "Leave: now": tap to choose another time, for the traffic of that hour and to start by itself then. */
@Composable
internal fun LeaveButton(vm: MainViewModel, enabled: Boolean = true) {
    val chosen by vm.leaveAt.collectAsStateWithLifecycle()
    val at = chosen?.takeIf { it > System.currentTimeMillis() / 1000 }
    var picking by remember { mutableStateOf(false) }
    OutlinedButton(onClick = { picking = true }, enabled = enabled) {
        Text(if (at == null) "Leave: now" else I18n.f("Leave: %s", leaveLabel(at)))
    }
    if (picking) LeavePicker(at, onDismiss = { picking = false }) {
        picking = false
        vm.setLeaveAt(it)
        if (it != null && vm.leaveAtOrNull() == null) vm.showMessage("That time has already passed: it leaves now")
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LeavePicker(current: Long?, onDismiss: () -> Unit, onPick: (Long?) -> Unit) {
    val zone = ZoneId.systemDefault()
    val cur = current?.let { Instant.ofEpochSecond(it).atZone(zone) } ?: ZonedDateTime.now(zone).plusMinutes(15)
    val state = rememberTimePickerState(initialHour = cur.hour, initialMinute = cur.minute, is24Hour = true)
    val today = LocalDate.now(zone)
    var day by remember { mutableIntStateOf((cur.toLocalDate().toEpochDay() - today.toEpochDay()).toInt().coerceIn(0, 2)) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("When do you leave?") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Choices(listOf(0 to "Today", 1 to "Tomorrow", 2 to "In 2 days"), day) { day = it }
                TimePicker(state = state)
                Text(
                    "After you tap Start, the phone waits at the starting point and sets off by itself at that time. Cars and buses use the usual traffic of that hour.",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onPick(ZonedDateTime.of(today.plusDays(day.toLong()), LocalTime.of(state.hour, state.minute), zone).toEpochSecond()) }) { Text("OK") }
        },
        dismissButton = { TextButton(onClick = { onPick(null) }) { Text("Leave now") } },
    )
}
