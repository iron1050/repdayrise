package com.repdayrise.app.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp

/*
 * Shared motion vocabulary. Things move because something changed, never just because a screen opened.
 *  - Springs that settle without bouncing for anything that relocates (iOS feel).
 *  - One long, soft deceleration curve for things that appear.
 *  - Small physical cues (a roll, a ring, a line drawn) that point at what changed.
 */

/** Fast start, long gentle settle: the house curve for things that appear. */
val Settle = CubicBezierEasing(0.16f, 1f, 0.3f, 1f)

private val rollSpring = spring<IntOffset>(dampingRatio = 0.86f, stiffness = 420f)

/**
 * A number whose changed digits roll up when it grows and down when it shrinks, like iOS numeric text. Unchanged
 * digits stay put, because each one is keyed by its place from the right.
 */
@Composable
fun RollingText(text: String, style: TextStyle, color: Color, modifier: Modifier = Modifier) {
    val memo = remember { RollMemo(text) }
    if (memo.last != text) {
        memo.up = (text.filter(Char::isDigit).toIntOrNull() ?: 0) >= (memo.last.filter(Char::isDigit).toIntOrNull() ?: 0)
        memo.last = text
    }
    val tabular = style.copy(fontFeatureSettings = "tnum")
    Row(modifier, verticalAlignment = Alignment.Bottom) {
        text.forEachIndexed { i, ch ->
            key(text.length - i) {
                AnimatedContent(
                    targetState = ch,
                    transitionSpec = {
                        val d = if (memo.up) 1 else -1
                        (slideInVertically(rollSpring) { it * d } + fadeIn(tween(160))) togetherWith
                            (slideOutVertically(rollSpring) { -it * d } + fadeOut(tween(120))) using SizeTransform(clip = true)
                    },
                    label = "roll",
                ) { c -> Text(c.toString(), style = tabular, color = color) }
            }
        }
    }
}

private class RollMemo(var last: String) { var up = true }

/**
 * One soft ring that leaves the control when [active] turns on, in [color]. It's acknowledgement, not confetti: it
 * plays once on the change and never on first show.
 */
@Composable
fun Modifier.completionRing(active: Boolean, color: Color): Modifier {
    val p = remember { Animatable(1f) }
    val memo = remember { RingMemo(active) }
    LaunchedEffect(active) {
        if (active && !memo.was) {
            p.snapTo(0f)
            p.animateTo(1f, tween(560, easing = Settle))
        }
        memo.was = active
    }
    return drawBehind {
        val t = p.value
        if (t < 1f) {
            val r = size.minDimension / 2f
            drawCircle(
                color.copy(alpha = 0.55f * (1f - t)),
                radius = r * (1f + 0.42f * t),
                center = Offset(size.width / 2f, size.height / 2f),
                style = Stroke((3.dp.toPx() * (1f - t)).coerceAtLeast(0.5f)),
            )
        }
    }
}

private class RingMemo(var was: Boolean)
