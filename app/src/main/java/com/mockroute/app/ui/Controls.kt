package com.mockroute.app.ui

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.mockroute.app.ui.theme.AppMotion
import com.mockroute.app.ui.theme.AppShapes
import com.mockroute.core.route.RoutingProfile

/*
 * Building blocks that every screen shares, so that the same thing always looks and works the same way.
 */

internal val RoutingProfile.icon: String
    get() = when (this) {
        RoutingProfile.Walk -> "🚶"
        RoutingProfile.Run -> "🏃"
        RoutingProfile.Bike -> "🚲"
        RoutingProfile.Car -> "🚗"
        RoutingProfile.Bus -> "🚌"
    }

/** A chip of a group of which exactly one is chosen; [color] = the colour of what it stands for. */
@Composable
internal fun Choice(selected: Boolean, label: String, color: Color? = null, enabled: Boolean = true, modifier: Modifier = Modifier, onClick: () -> Unit) = FilterChip(
    selected = selected, onClick = onClick, modifier = modifier, enabled = enabled, label = { Text(label) },
    colors = if (color == null) FilterChipDefaults.filterChipColors(
        selectedContainerColor = MaterialTheme.colorScheme.primary, selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
        labelColor = LocalContentColor.current,
    )
    else FilterChipDefaults.filterChipColors(selectedContainerColor = color, selectedLabelColor = Color(0xFF0D1117), labelColor = color),
)

/** A question with its possible answers as chips. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun <T> Choices(options: List<Pair<T, String>>, current: T, enabled: Boolean = true, onPick: (T) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { (value, label) -> Choice(value == current, label, enabled = enabled) { onPick(value) } }
    }
}

/** Walk, run, bike, car, bus. */
@Composable
internal fun ProfileChoices(current: RoutingProfile, onPick: (RoutingProfile) -> Unit) {
    Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        RoutingProfile.entries.forEach { p ->
            val on = p == current
            Surface(
                Modifier.weight(1f).selectable(on, role = Role.RadioButton) { onPick(p) }, shape = AppShapes.Button,
                color = if (on) MaterialTheme.colorScheme.primary else Color.Transparent,
                contentColor = if (on) MaterialTheme.colorScheme.onPrimary else LocalContentColor.current,
                border = if (on) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            ) {
                Column(Modifier.heightIn(min = 48.dp).padding(vertical = 4.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                    Text(p.icon, style = MaterialTheme.typography.titleMedium)
                    Text(p.label, style = MaterialTheme.typography.labelMedium, maxLines = 1)
                }
            }
        }
    }
}

/** One group of settings, with its title. */
@Composable
internal fun Section(title: String, detail: String? = null, content: @Composable ColumnScope.() -> Unit) {
    Card(Modifier.fillMaxWidth().animateContentSize(AppMotion.spec()), colors = CardDefaults.cardColors()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            detail?.let { Hint(it) }
            content()
        }
    }
}

/** A quiet explanation. */
@Composable
internal fun Hint(text: String, modifier: Modifier = Modifier) =
    Text(text, modifier, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

/** On or off; the whole row can be tapped. */
@Composable
internal fun SwitchRow(title: String, checked: Boolean, detail: String? = null, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(checked, enabled = enabled, role = Role.Switch, onValueChange = onChange),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            detail?.let { Hint(it) }
        }
        Switch(checked = checked, onCheckedChange = null, enabled = enabled)
    }
}

/** Things most people never need, out of the way until asked for. */
@Composable
internal fun Expander(title: String, detail: String? = null, content: @Composable ColumnScope.() -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(
            Modifier.fillMaxWidth().clickable(role = Role.Button) { open = !open }.heightIn(min = 48.dp).padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                detail?.let { Hint(it) }
            }
            Text(if (open) "▴" else "▾", style = MaterialTheme.typography.titleMedium)
        }
        Reveal(open) { Column(verticalArrangement = Arrangement.spacedBy(12.dp)) { content() } }
    }
}

/** A small round action with a picture. [label] is read aloud. */
@Composable
internal fun PictureButton(
    icon: Int, label: String, modifier: Modifier = Modifier, enabled: Boolean = true, tint: Color = LocalContentColor.current, onClick: () -> Unit,
) = IconButton(onClick = onClick, modifier = modifier, enabled = enabled) {
    Icon(painterResource(icon), contentDescription = I18n.tr(label), tint = if (enabled) tint else tint.copy(alpha = 0.35f))
}
