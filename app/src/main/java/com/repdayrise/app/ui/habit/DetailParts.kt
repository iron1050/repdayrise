package com.repdayrise.app.ui.habit

import android.text.format.DateFormat
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.TrendingDown
import androidx.compose.material.icons.automirrored.rounded.TrendingFlat
import androidx.compose.material.icons.automirrored.rounded.TrendingUp
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.MonitorHeart
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.NotificationsNone
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.repdayrise.app.data.model.Habit
import com.repdayrise.app.ui.components.GlowCard
import com.repdayrise.app.ui.components.HabitIcons
import com.repdayrise.app.ui.components.IconBadge
import com.repdayrise.app.ui.theme.LocalIsDark
import com.repdayrise.app.ui.theme.Sunrise
import com.repdayrise.app.ui.theme.positiveDeltaColor
import kotlinx.coroutines.delay
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

/* ------------------------------------------------------------------------------------------
 * Motion. One easing and one spring for the whole screen, so everything moves as a family:
 * a long, soft deceleration (like iOS sheets) rather than Material's snappier defaults.
 * ---------------------------------------------------------------------------------------- */

/** Fast start, long gentle settle. */
val SettleEasing = CubicBezierEasing(0.16f, 1f, 0.3f, 1f)

/** Critically damped and unhurried: things arrive, they don't bounce. */
private fun <T> settleSpring() = spring<T>(dampingRatio = 0.9f, stiffness = 180f)

/** Digits that line up in columns, so numbers don't shuffle sideways as they count. */
fun TextStyle.tabular(): TextStyle = copy(fontFeatureSettings = "tnum")

/**
 * Cards rise and fade in one after another the first time the screen shows. [index] sets the order; the stagger is
 * short enough that the last card lands while your eye is still on the first.
 */
@Composable
fun Modifier.entrance(index: Int): Modifier {
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        delay(index * 45L)
        progress.animateTo(1f, settleSpring())
    }
    val rise = with(LocalDensity.current) { 22.dp.toPx() }
    return graphicsLayer {
        val p = progress.value
        alpha = p.coerceIn(0f, 1f)
        translationY = (1f - p) * rise
        val s = 0.975f + 0.025f * p
        scaleX = s; scaleY = s
    }
}

/** Shrinks a touch while pressed and springs back, so taps feel physical. */
@Composable
fun Modifier.pressScale(interaction: MutableInteractionSource, pressed: Float = 0.95f): Modifier {
    val isPressed by interaction.collectIsPressedAsState()
    val s by animateFloatAsState(if (isPressed) pressed else 1f, spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessMedium), label = "press")
    return scale(s)
}

/** A whole number that counts up to [target] when it first appears, and glides when it changes. */
@Composable
fun CountUpText(target: Int, style: TextStyle, color: Color, modifier: Modifier = Modifier) {
    val value = remember { Animatable(0f) }
    LaunchedEffect(target) { value.animateTo(target.toFloat(), tween(durationMillis = 900, easing = SettleEasing)) }
    Text(value.value.roundToInt().toString(), style = style.tabular(), color = color, modifier = modifier, maxLines = 1)
}

fun formatClock(time: LocalTime, use24h: Boolean): String =
    time.format(DateTimeFormatter.ofPattern(if (use24h) "H:mm" else "h:mm a"))

/* ------------------------------------------------------------------------------------------
 * Header
 * ---------------------------------------------------------------------------------------- */

/**
 * Centred icon, name and schedule over a soft bloom in the habit's colour. As you scroll it drifts up slower than
 * the content, shrinks a little and fades, while the top bar takes over the name.
 */
@Composable
fun HeroHeader(habit: Habit, color: Color, scroll: () -> Int, modifier: Modifier = Modifier) {
    val dark = LocalIsDark.current
    val use24h = DateFormat.is24HourFormat(LocalContext.current)
    val fadeDistance = with(LocalDensity.current) { 180.dp.toPx() }
    val subtitle = buildList {
        add(habit.scheduleLabel())
        if (habit.isMeasurable) add(if (habit.isSleep) "${ProgressSummaries.fmt(habit, habit.goal)} goal" else habit.goalLabel())
        habit.wakeMinutes?.let { add("up at ${formatClock(LocalTime.of(it / 60, it % 60), use24h)}") }
    }.joinToString(" · ")
    Column(
        modifier
            .fillMaxWidth()
            .graphicsLayer {
                val s = scroll().toFloat()
                val p = (s / fadeDistance).coerceIn(0f, 1f)
                alpha = 1f - p
                translationY = s * 0.35f
                val k = 1f - 0.06f * p
                scaleX = k; scaleY = k
            }
            .drawBehind {
                val r = size.width * 0.62f
                val c = Offset(size.width / 2, 36.dp.toPx())
                drawCircle(
                    Brush.radialGradient(
                        0f to color.copy(alpha = if (dark) 0.30f else 0.18f), 0.5f to color.copy(alpha = if (dark) 0.10f else 0.06f), 1f to Color.Transparent,
                        center = c, radius = r,
                    ),
                    radius = r, center = c,
                )
            }
            .padding(top = 8.dp, bottom = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        IconBadge(HabitIcons[habit.icon], color, size = 64.dp, iconSize = 30.dp, filled = true)
        Spacer(Modifier.height(12.dp))
        Text(
            habit.name,
            style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.5).sp),
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 24.dp),
        )
        Spacer(Modifier.height(4.dp))
        Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        if (habit.archived) {
            Spacer(Modifier.height(4.dp))
            Text("In the Hall of Fame", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.tertiary)
        }
    }
}

/* ------------------------------------------------------------------------------------------
 * Stat strip
 * ---------------------------------------------------------------------------------------- */

/**
 * Streak, best and total in one card. One-word labels and the unit under the number keep all three columns level
 * whatever the text is. Only the streak is coloured: it's the one that can still change today.
 */
@Composable
fun StatStrip(current: Int, best: Int, total: Int, streakUnit: String, color: Color, modifier: Modifier = Modifier) {
    val divider = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
    GlowCard(modifier.fillMaxWidth(), glow = color) {
        Row(Modifier.height(IntrinsicSize.Min).padding(vertical = 16.dp)) {
            StatCell("Streak", current, unitFor(current, streakUnit), color, Modifier.weight(1f), flame = true)
            VerticalDivider(Modifier.fillMaxHeight().padding(vertical = 6.dp), color = divider)
            StatCell("Best", best, unitFor(best, streakUnit), MaterialTheme.colorScheme.onSurface, Modifier.weight(1f))
            VerticalDivider(Modifier.fillMaxHeight().padding(vertical = 6.dp), color = divider)
            StatCell("Total", total, unitFor(total, "days"), MaterialTheme.colorScheme.onSurface, Modifier.weight(1f))
        }
    }
}

private fun unitFor(n: Int, plural: String) = if (n == 1) plural.removeSuffix("s") else plural

@Composable
private fun StatCell(label: String, value: Int, unit: String, valueColor: Color, modifier: Modifier, flame: Boolean = false) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (flame) {
                // The flame pops when the streak grows.
                val pop = remember { Animatable(1f) }
                LaunchedEffect(value) {
                    if (value > 0) {
                        pop.snapTo(0.6f)
                        pop.animateTo(1f, spring(dampingRatio = 0.4f, stiffness = 300f))
                    }
                }
                Icon(
                    Icons.Rounded.LocalFireDepartment, null,
                    tint = if (value > 0) Sunrise else muted.copy(alpha = 0.6f),
                    modifier = Modifier.size(14.dp).scale(pop.value),
                )
                Spacer(Modifier.width(3.dp))
            }
            Text(label, style = MaterialTheme.typography.labelMedium, color = muted, maxLines = 1)
        }
        CountUpText(
            value,
            MaterialTheme.typography.displaySmall.copy(fontWeight = FontWeight.ExtraBold, fontSize = MaterialTheme.typography.headlineLarge.fontSize, lineHeight = MaterialTheme.typography.headlineLarge.lineHeight),
            valueColor,
        )
        Text(unit, style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium), color = muted, maxLines = 1)
    }
}

/* ------------------------------------------------------------------------------------------
 * Progress card
 * ---------------------------------------------------------------------------------------- */

@Composable
fun ProgressCard(summary: ProgressSummary, color: Color, modifier: Modifier = Modifier) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val dark = LocalIsDark.current
    GlowCard(modifier.fillMaxWidth(), glow = color) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                SweepRing(summary.ring, color, summary.ringLabel.ifEmpty { "–" }, summary.ringCaption, Modifier.size(80.dp))
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) {
                    if (summary.empty) {
                        Text("Nothing logged yet", style = MaterialTheme.typography.titleLarge)
                        Text("Your average shows up after the first day", style = MaterialTheme.typography.bodyMedium, color = muted)
                    } else {
                        AnimatedContent(summary.headline, transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(160)) }, label = "headline") {
                            Text(it, style = MaterialTheme.typography.titleLarge.tabular())
                        }
                        Text(summary.detail, style = MaterialTheme.typography.bodyMedium.tabular(), color = muted)
                        summary.trend?.let { trend ->
                            Spacer(Modifier.height(5.dp))
                            val flat = trend.startsWith("Same")
                            val tint = if (flat || !summary.trendPositive) muted else positiveDeltaColor(dark)
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    when { flat -> Icons.AutoMirrored.Rounded.TrendingFlat; summary.trendPositive -> Icons.AutoMirrored.Rounded.TrendingUp; else -> Icons.AutoMirrored.Rounded.TrendingDown },
                                    null, tint = tint, modifier = Modifier.size(15.dp),
                                )
                                Spacer(Modifier.width(4.dp))
                                Text(trend, style = MaterialTheme.typography.labelMedium.tabular(), color = tint)
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
            DayBars(summary.bars, color, Modifier.fillMaxWidth().height(26.dp))
            if (summary.foot.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    summary.foot.forEach { f ->
                        Text(
                            buildAnnotatedString {
                                withStyle(SpanStyle(color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold)) { append(f.value) }
                                append(" ")
                                append(f.label)
                            },
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium).tabular(),
                            color = muted,
                        )
                    }
                }
            }
        }
    }
}

/** A full circle that sweeps round from the top on first show, with the value in the middle. */
@Composable
private fun SweepRing(fraction: Float, color: Color, label: String, caption: String, modifier: Modifier) {
    val sweep = remember { Animatable(0f) }
    LaunchedEffect(fraction) { sweep.animateTo(fraction.coerceIn(0f, 1f), tween(1100, easing = SettleEasing)) }
    val track = MaterialTheme.colorScheme.surfaceContainerHighest
    val light = lerp(color, Color.White, 0.4f)
    Box(modifier, contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val s = 7.dp.toPx()
            val d = size.minDimension - s
            val tl = Offset((size.width - d) / 2, (size.height - d) / 2)
            drawArc(track, 0f, 360f, false, tl, Size(d, d), style = Stroke(s))
            val v = sweep.value
            if (v > 0f) {
                rotate(-90f) {
                    drawArc(
                        Brush.sweepGradient(0f to light, v.coerceAtLeast(0.01f) to color, 1f to color, center = center),
                        0f, 360f * v, false, tl, Size(d, d), style = Stroke(s, cap = StrokeCap.Round),
                    )
                }
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            AnimatedContent(label, transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(160)) }, label = "ring") {
                Text(it, style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.ExtraBold).tabular())
            }
            if (caption.isNotEmpty()) Text(caption, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** One bar per day of the month; full height in the habit colour when the goal was met. Bars rise left to right. */
@Composable
private fun DayBars(bars: List<DayBar>, color: Color, modifier: Modifier) {
    val reveal = remember { Animatable(0f) }
    LaunchedEffect(bars.size) {
        reveal.snapTo(0f)
        reveal.animateTo(1f, tween(900, easing = SettleEasing))
    }
    val track = MaterialTheme.colorScheme.onSurface
    Canvas(modifier) {
        val n = bars.size.coerceAtLeast(1)
        val gap = 2.dp.toPx()
        val w = ((size.width - gap * (n - 1)) / n).coerceAtLeast(1f)
        val minH = 3.dp.toPx()
        val window = 8f
        bars.forEachIndexed { i, bar ->
            val local = ((reveal.value * (n + window) - i) / window).coerceIn(0f, 1f)
            val eased = SettleEasing.transform(local)
            val (target, col) = when (bar) {
                is DayBar.Counted -> when {
                    bar.done -> size.height to color
                    bar.fraction > 0f -> (minH + (size.height - minH) * bar.fraction) to color.copy(alpha = 0.45f)
                    else -> minH to color.copy(alpha = 0.22f)
                }
                DayBar.Off -> minH to track.copy(alpha = 0.10f)
                DayBar.Upcoming -> minH to track.copy(alpha = 0.06f)
            }
            val h = minH + (target - minH) * eased
            drawRoundRect(col, Offset(i * (w + gap), size.height - h), Size(w, h), CornerRadius(w / 2))
        }
    }
}

/* ------------------------------------------------------------------------------------------
 * Bedtime card (sleep habits)
 * ---------------------------------------------------------------------------------------- */

private val BedtimeViolet = Color(0xFF7C6FF0)

/**
 * Tonight's suggested bedtime, worked out from the wake-up time and the goal, with last night's synced sleep and a
 * wind-down reminder. Before a wake-up time is set it asks for one instead.
 */
@Composable
fun BedtimeCard(habit: Habit, plan: BedtimePlan, onToggleReminder: () -> Unit, onSetWake: () -> Unit, modifier: Modifier = Modifier) {
    val dark = LocalIsDark.current
    val use24h = DateFormat.is24HourFormat(LocalContext.current)
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val shape = MaterialTheme.shapes.large
    val accent = if (dark) lerp(BedtimeViolet, Color.White, 0.35f) else lerp(BedtimeViolet, Color.Black, 0.15f)
    Box(
        modifier
            .fillMaxWidth()
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .drawBehind {
                drawRect(BedtimeViolet.copy(alpha = if (dark) 0.14f else 0.08f))
                // Moonlight from the top right.
                val r = size.maxDimension * 0.8f
                val c = Offset(size.width, 0f)
                drawCircle(Brush.radialGradient(0f to BedtimeViolet.copy(alpha = if (dark) 0.22f else 0.12f), 1f to Color.Transparent, center = c, radius = r), r, c)
            }
            .border(1.dp, BedtimeViolet.copy(alpha = if (dark) 0.30f else 0.22f), shape),
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).background(BedtimeViolet.copy(alpha = if (dark) 0.24f else 0.14f)),
                    contentAlignment = Alignment.Center,
                ) { Icon(Icons.Rounded.Bedtime, null, tint = accent, modifier = Modifier.size(22.dp)) }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("Tonight", style = MaterialTheme.typography.labelMedium, color = muted)
                    Text(
                        plan.bedtime?.let { "Aim for bed by ${formatClock(it, use24h)}" } ?: "When do you get up?",
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.ExtraBold).tabular(),
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            Text(
                if (plan.wake != null) {
                    "${ProgressSummaries.fmt(habit, habit.goal)} of sleep plus 15 min to drift off, before your ${formatClock(plan.wake, use24h)} alarm."
                } else "Set a wake-up time and Dayrise will work out when to head to bed.",
                style = MaterialTheme.typography.bodySmall.tabular(),
                color = muted,
            )
            Spacer(Modifier.height(12.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Last night", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium), color = muted)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            plan.lastNight ?: "Not logged yet",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold).tabular(),
                            color = if (plan.lastNight == null) muted else MaterialTheme.colorScheme.onSurface,
                        )
                        if (plan.fromHealth) {
                            Spacer(Modifier.width(6.dp))
                            Icon(Icons.Rounded.MonitorHeart, null, tint = muted, modifier = Modifier.size(13.dp))
                            Spacer(Modifier.width(3.dp))
                            Text("Health Connect", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium), color = muted)
                        }
                    }
                }
                if (plan.remindAt != null) {
                    ReminderPill(on = plan.reminderOn, label = formatClock(plan.remindAt, use24h), accent = accent, onClick = onToggleReminder)
                } else {
                    PillButton(text = "Set wake-up", icon = { Icon(Icons.Rounded.Alarm, null, tint = accent, modifier = Modifier.size(16.dp)) }, accent = accent, filled = false, onClick = onSetWake)
                }
            }
        }
    }
}

@Composable
private fun ReminderPill(on: Boolean, label: String, accent: Color, onClick: () -> Unit) {
    val haptic = LocalHapticFeedback.current
    PillButton(
        text = if (on) "On at $label" else "Remind $label",
        icon = {
            AnimatedContent(on, transitionSpec = { scaleIn(spring(dampingRatio = 0.5f)) + fadeIn() togetherWith scaleOut() + fadeOut() }, label = "bell") { active ->
                Icon(if (active) Icons.Rounded.NotificationsActive else Icons.Rounded.NotificationsNone, null, tint = if (active) Color.White else accent, modifier = Modifier.size(16.dp))
            }
        },
        accent = accent,
        filled = on,
        onClick = { haptic.performHapticFeedback(if (on) HapticFeedbackType.ToggleOff else HapticFeedbackType.ToggleOn); onClick() },
    )
}

@Composable
private fun PillButton(text: String, icon: @Composable () -> Unit, accent: Color, filled: Boolean, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val bg by animateColorAsState(if (filled) BedtimeViolet else BedtimeViolet.copy(alpha = 0.16f), spring(stiffness = 400f), label = "pillBg")
    val border by animateColorAsState(if (filled) Color.Transparent else BedtimeViolet.copy(alpha = 0.45f), spring(stiffness = 400f), label = "pillBorder")
    val fg by animateColorAsState(if (filled) Color.White else accent, spring(stiffness = 400f), label = "pillFg")
    Row(
        Modifier
            .pressScale(interaction)
            .clip(CircleShape)
            .background(bg)
            .border(1.dp, border, CircleShape)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        icon()
        Spacer(Modifier.width(6.dp))
        AnimatedContent(text, transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(120)) }, label = "pillText") {
            Text(it, style = MaterialTheme.typography.labelLarge.tabular(), color = fg)
        }
    }
}
