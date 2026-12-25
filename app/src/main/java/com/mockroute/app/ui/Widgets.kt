package com.mockroute.app.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SliderDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.mockroute.app.ui.theme.AppMotion
import com.mockroute.app.ui.theme.AppShapes

/*
 * App-wide widgets. They shadow the Material 3 ones inside this package (files here don't import
 * material3.Button/Text…), so every button is a smooth square that gives way under the finger, and every static
 * label goes through [I18n].
 */

/** Every button shrinks a little while pressed (drawn only: nothing is laid out again). */
@Composable
private fun Modifier.pressFeedback(source: MutableInteractionSource): Modifier {
    val pressed = source.collectIsPressedAsState()
    val scale = animateFloatAsState(if (pressed.value) 0.94f else 1f, AppMotion.spec(), label = "press")
    return graphicsLayer {
        scaleX = scale.value
        scaleY = scale.value
    }
}

/**
 * The main action of a screen; a light tick confirms the tap. [busy] = working on it: shows a spinner and can't be
 * tapped again. [danger] = the pink of stopping and deleting.
 */
@Composable
fun Button(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    busy: Boolean = false,
    danger: Boolean = false,
    content: @Composable RowScope.() -> Unit,
) {
    val source = remember { MutableInteractionSource() }
    val haptics = LocalHapticFeedback.current
    androidx.compose.material3.Button(
        onClick = {
            haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
            onClick()
        },
        modifier = modifier.pressFeedback(source),
        enabled = enabled && !busy,
        shape = AppShapes.Button,
        colors = if (danger) ButtonDefaults.buttonColors(MaterialTheme.colorScheme.error, MaterialTheme.colorScheme.onError) else ButtonDefaults.buttonColors(),
        interactionSource = source,
    ) {
        if (busy) CircularProgressIndicator(Modifier.padding(end = 8.dp).size(18.dp), color = LocalContentColor.current, strokeWidth = 2.dp)
        content()
    }
}

@Composable
fun OutlinedButton(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, content: @Composable RowScope.() -> Unit) {
    val source = remember { MutableInteractionSource() }
    androidx.compose.material3.OutlinedButton(
        onClick = onClick, modifier = modifier.pressFeedback(source), enabled = enabled, shape = AppShapes.Button, interactionSource = source, content = content,
        // Material's grey text looks switched off; only what really is off should.
        colors = ButtonDefaults.outlinedButtonColors(contentColor = LocalContentColor.current),
        border = BorderStroke(1.dp, LocalContentColor.current.copy(alpha = if (enabled) 0.45f else 0.12f)),
    )
}

@Composable
fun FilledTonalButton(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, content: @Composable RowScope.() -> Unit) {
    val source = remember { MutableInteractionSource() }
    androidx.compose.material3.FilledTonalButton(
        onClick = onClick, modifier = modifier.pressFeedback(source), enabled = enabled, shape = AppShapes.Button, interactionSource = source, content = content,
    )
}

@Composable
fun TextButton(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, content: @Composable RowScope.() -> Unit) {
    val source = remember { MutableInteractionSource() }
    androidx.compose.material3.TextButton(
        onClick = onClick, modifier = modifier.pressFeedback(source), enabled = enabled, shape = AppShapes.Button, interactionSource = source, content = content,
    )
}

/** Text that is translated when the app language is Spanish and the exact English text is in the dictionary. */
@Composable
fun Text(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    style: TextStyle = LocalTextStyle.current,
    fontWeight: FontWeight? = null,
    textAlign: TextAlign? = null,
    maxLines: Int = Int.MAX_VALUE,
) = androidx.compose.material3.Text(
    text = I18n.tr(text), modifier = modifier, color = color, style = style, fontWeight = fontWeight, textAlign = textAlign, maxLines = maxLines,
)

/** Keeps the last value for the moment a panel needs to slide away after its value is gone. */
private class Last<T>(var value: T?)

/** A panel that slides in when [value] appears and out when it becomes null (≤ 0.1 s, ease-out). */
@Composable
fun <T : Any> Reveal(value: T?, modifier: Modifier = Modifier, content: @Composable (T) -> Unit) {
    val last = remember { Last(value) }
    if (value != null) last.value = value
    AnimatedVisibility(value != null, modifier, enter = AppMotion.enter, exit = AppMotion.exit) {
        (value ?: last.value)?.let { content(it) }
    }
}

@Composable
fun Reveal(visible: Boolean, modifier: Modifier = Modifier, content: @Composable () -> Unit) =
    AnimatedVisibility(visible, modifier, enter = AppMotion.enter, exit = AppMotion.exit) { content() }

/**
 * Size factor of a map marker: it pops when [placed] changes (a point was just put there) and stays larger while
 * [held] by the finger. Create it OUTSIDE the map's content and read it inside.
 */
@Composable
fun rememberPop(placed: Any?, held: Boolean = false): State<Float> {
    val size = remember { Animatable(1f) }
    LaunchedEffect(held, placed.takeUnless { held }) {
        when {
            held -> size.animateTo(1.35f, AppMotion.spec())
            placed != null -> {
                if (size.value < 1.2f) size.snapTo(1.5f)
                size.animateTo(1f, AppMotion.spec())
            }
        }
    }
    return size.asState()
}

/** Material's sliders with a neutral track, so that only the chosen part has a colour. */
@Composable
private fun sliderColors() = SliderDefaults.colors(inactiveTrackColor = LocalContentColor.current.copy(alpha = 0.18f))

@Composable
fun Slider(
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    steps: Int = 0,
    onValueChangeFinished: (() -> Unit)? = null,
) = androidx.compose.material3.Slider(value, onValueChange, modifier, enabled, valueRange, steps, onValueChangeFinished, sliderColors())

@Composable
fun RangeSlider(
    value: ClosedFloatingPointRange<Float>,
    onValueChange: (ClosedFloatingPointRange<Float>) -> Unit,
    modifier: Modifier = Modifier,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    onValueChangeFinished: (() -> Unit)? = null,
) = androidx.compose.material3.RangeSlider(value, onValueChange, modifier, true, valueRange, 0, onValueChangeFinished, sliderColors())
