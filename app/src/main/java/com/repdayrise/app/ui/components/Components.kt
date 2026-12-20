package com.repdayrise.app.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.draw.drawBehind
import com.repdayrise.app.ui.theme.LocalIsDark
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.repdayrise.app.data.model.HabitType
import com.repdayrise.app.ui.theme.HabitColors
import com.repdayrise.app.ui.theme.onAccent
import kotlin.math.max

/** Rounded icon tile in the habit's colour. */
@Composable
fun IconBadge(icon: ImageVector, color: Color, modifier: Modifier = Modifier, size: Dp = 44.dp, iconSize: Dp = 22.dp, filled: Boolean = false) {
    Box(
        modifier
            .size(size)
            .clip(CircleShape)
            .then(if (filled) Modifier.background(accentGradient(color)) else Modifier.background(color.copy(alpha = 0.16f)))
            .drawBehind {
                if (filled) {
                    // Specular highlight so filled badges look like little glass beads.
                    val w = this.size.width
                    val h = this.size.height
                    val c = Offset(w * 0.32f, h * 0.28f)
                    drawCircle(
                        Brush.radialGradient(0f to Color.White.copy(alpha = 0.35f), 1f to Color.Transparent, center = c, radius = w * 0.5f),
                        radius = w * 0.5f, center = c,
                    )
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = if (filled) onAccent(color) else color, modifier = Modifier.size(iconSize))
    }
}

@Composable
fun ProgressRing(
    progress: Float,
    color: Color,
    modifier: Modifier = Modifier,
    stroke: Dp = 4.dp,
    track: Color = color.copy(alpha = 0.18f),
    animate: Boolean = true,
) {
    val value by animateFloatAsState(progress.coerceIn(0f, 1f), if (animate) spring(stiffness = Spring.StiffnessLow) else tween(0), label = "ring")
    Canvas(modifier) {
        val s = stroke.toPx()
        val inset = s / 2
        val arcSize = Size(size.width - s, size.height - s)
        drawArc(track, 0f, 360f, false, Offset(inset, inset), arcSize, style = Stroke(s, cap = StrokeCap.Round))
        if (value > 0f) {
            drawArc(color, -90f, 360f * value, false, Offset(inset, inset), arcSize, style = Stroke(s, cap = StrokeCap.Round))
        }
    }
}

/**
 * The trailing control on a habit row. Tap completes / increments / starts timer; long-press opens custom value.
 */
@Composable
fun HabitControl(
    type: HabitType,
    completed: Boolean,
    fraction: Float,
    colorIndex: Int,
    timerRunning: Boolean = false,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 46.dp,
) {
    val color = HabitColors.of(colorIndex)
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scaleAnim = animateFloatAsState(if (pressed) 0.88f else 1f, spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium), label = "press")
    val fillAnim = animateFloatAsState(if (completed) 1f else 0f, spring(dampingRatio = 0.6f, stiffness = Spring.StiffnessMediumLow), label = "fill")

    Box(
        modifier
            .size(size)
            .completionRing(completed, color)
            // Read in the draw phase: the press spring shouldn't recompose the control on every frame.
            .graphicsLayer { scaleX = scaleAnim.value; scaleY = scaleAnim.value }
            .clip(CircleShape)
            .combinedClickable(
                interactionSource = interaction,
                indication = ripple(bounded = true, color = color),
                onClick = onClick,
                onLongClick = onLongClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        // Base ring / track
        ProgressRing(
            progress = if (completed) 1f else fraction,
            color = color,
            modifier = Modifier.fillMaxSize().padding(2.dp),
            stroke = if (type == HabitType.CHECK) 2.5.dp else 4.dp,
            track = if (type == HabitType.CHECK) color.copy(alpha = 0.35f) else color.copy(alpha = 0.18f),
        )
        // Filled disc when complete
        Box(
            Modifier
                .size(size - 4.dp)
                .graphicsLayer { scaleX = fillAnim.value; scaleY = fillAnim.value }
                .clip(CircleShape)
                .background(accentGradient(color)),
        )
        AnimatedVisibility(visible = completed, enter = scaleIn(spring(dampingRatio = 0.5f)) + fadeIn(), exit = scaleOut() + fadeOut()) {
            Icon(Icons.Rounded.Check, contentDescription = "Completed", tint = onAccent(color), modifier = Modifier.size(size * 0.5f))
        }
        AnimatedVisibility(visible = !completed, enter = fadeIn(), exit = fadeOut()) {
            val icon = when (type) {
                HabitType.CHECK -> null
                HabitType.COUNT -> Icons.Rounded.Add
                HabitType.TIMER -> if (timerRunning) Icons.Rounded.Pause else Icons.Rounded.PlayArrow
            }
            if (icon != null) Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(size * 0.46f))
        }
    }
}

@Composable
fun StatTile(value: String, label: String, modifier: Modifier = Modifier, accent: Color = MaterialTheme.colorScheme.primary, unit: String? = null) {
    DashTile(label, modifier, glow = accent) {
        Text(value, style = MaterialTheme.typography.headlineMedium, color = accent, textAlign = TextAlign.Center)
        if (unit != null) Text(unit, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier, trailing: @Composable (() -> Unit)? = null) {
    Row(modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
        Spacer(Modifier.weight(1f))
        trailing?.invoke()
    }
}

/** Arc gauge showing a fraction with a label in the middle. */
@Composable
fun Gauge(fraction: Float, color: Color, modifier: Modifier = Modifier, label: String, sublabel: String) {
    val value by animateFloatAsState(fraction.coerceIn(0f, 1f), spring(stiffness = Spring.StiffnessLow), label = "gauge")
    val track = MaterialTheme.colorScheme.surfaceContainerHighest
    val light = androidx.compose.ui.graphics.lerp(color, Color.White, 0.45f)
    Box(modifier, contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val s = 14.dp.toPx()
            val d = size.minDimension - s
            val topLeft = Offset((size.width - d) / 2, (size.height - d) / 2 + s * 0.4f)
            drawArc(track, 135f, 270f, false, topLeft, Size(d, d), style = Stroke(s, cap = StrokeCap.Round))
            if (value > 0f) {
                val c = Offset(topLeft.x + d / 2, topLeft.y + d / 2)
                // Rotate so the sweep gradient starts where the arc starts.
                rotate(135f, pivot = c) {
                    drawArc(
                        Brush.sweepGradient(0f to light, 0.75f to color, 1f to light, center = c),
                        0f, 270f * value, false, topLeft, Size(d, d), style = Stroke(s, cap = StrokeCap.Round),
                    )
                }
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(label, style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.onSurface)
            Text(sublabel, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Simple rounded bar chart. */
@Composable
fun BarChart(
    values: List<Float>,
    labels: List<String>,
    color: Color,
    modifier: Modifier = Modifier,
    highlight: Int = -1,
    maxValue: Float? = null,
    average: Float? = null,
) {
    val progress = remember { Animatable(0f) }
    LaunchedEffect(values) {
        progress.snapTo(0f)
        progress.animateTo(1f, spring(stiffness = Spring.StiffnessLow))
    }
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val track = MaterialTheme.colorScheme.surfaceContainerHighest
    val avgLineColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
    val labelStyle = MaterialTheme.typography.labelSmall
    val measurer = rememberTextMeasurer()
    Column(modifier) {
        val maxV = max(maxValue ?: (values.maxOrNull() ?: 1f), 0.0001f)
        val n = values.size
        Canvas(Modifier.fillMaxWidth().weight(1f)) {
            if (n == 0) return@Canvas
            val gap = if (n > 16) 2.dp.toPx() else 6.dp.toPx()
            val barW = (size.width - gap * (n - 1)) / n
            val radius = androidx.compose.ui.geometry.CornerRadius(barW / 2.5f)
            val anim = progress.value
            values.forEachIndexed { i, v ->
                val x = i * (barW + gap)
                drawRoundRect(track, Offset(x, 0f), Size(barW, size.height), radius)
                val hgt = (v / maxV).coerceIn(0f, 1f) * size.height * anim
                if (hgt > 0f) {
                    val a = if (highlight == i) 1f else 0.78f
                    val top = androidx.compose.ui.graphics.lerp(color, Color.White, 0.3f).copy(alpha = a)
                    drawRoundRect(
                        Brush.verticalGradient(0f to top, 1f to color.copy(alpha = a), startY = size.height - hgt, endY = size.height),
                        Offset(x, size.height - hgt), Size(barW, hgt), radius,
                    )
                }
            }
            if (average != null && average > 0f) {
                val y = size.height - (average / maxV).coerceIn(0f, 1f) * size.height
                drawLine(
                    avgLineColor, Offset(0f, y), Offset(size.width, y), strokeWidth = 1.2.dp.toPx(),
                    pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 5.dp.toPx())),
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        if (n > 0 && n <= 16) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                labels.forEach { l ->
                    Text(l, style = labelStyle, color = muted, modifier = Modifier.weight(1f), textAlign = TextAlign.Center)
                }
            }
        } else if (n > 16) {
            // Draw dense x-axis labels directly beneath their exact bar centres.
            Canvas(Modifier.fillMaxWidth().height(16.dp)) {
                val gap = 2.dp.toPx()
                val barW = (size.width - gap * (n - 1)) / n
                val step = max(1, n / 6)
                var lastRight = -1f
                for (i in 0 until n) {
                    val isTick = i % step == 0 || i == n - 1
                    if (!isTick) continue
                    val text = labels.getOrNull(i).orEmpty()
                    if (text.isEmpty()) continue
                    val layout = measurer.measure(text, labelStyle)
                    val cx = i * (barW + gap) + barW / 2f
                    val x = (cx - layout.size.width / 2f).coerceIn(0f, (size.width - layout.size.width).coerceAtLeast(0f))
                    if (x > lastRight + 4.dp.toPx()) {
                        drawText(layout, muted, Offset(x, 0f))
                        lastRight = x + layout.size.width
                    }
                }
            }
        }
    }
}
