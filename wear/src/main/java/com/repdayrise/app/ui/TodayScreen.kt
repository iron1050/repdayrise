package com.repdayrise.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.Hyphens
import androidx.wear.compose.material3.LocalTextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.CheckboxButton
import androidx.wear.compose.material3.CheckboxButtonDefaults
import androidx.wear.compose.material3.CircularProgressIndicator
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.lazy.rememberTransformationSpec
import androidx.wear.compose.material3.lazy.transformedHeight
import com.repdayrise.app.wear.WearHabit
import com.repdayrise.app.wear.WearSnapshot

@Composable
fun TodayScreen(snapshot: WearSnapshot?, onLog: (WearHabit) -> Unit) {
    val listState = rememberTransformingLazyColumnState()
    val spec = rememberTransformationSpec()
    val haptics = LocalHapticFeedback.current
    ScreenScaffold(scrollState = listState) { contentPadding ->
        TransformingLazyColumn(state = listState, contentPadding = contentPadding) {
            item {
                Header(snapshot, Modifier.transformedHeight(this, spec))
            }
            when {
                snapshot == null -> item {
                    Message("Open Dayrise on your phone to bring your habits over.", Modifier.transformedHeight(this, spec))
                }
                snapshot.habits.isEmpty() -> item {
                    Message("Nothing due today.", Modifier.transformedHeight(this, spec))
                }
                else -> items(snapshot.habits, key = { it.id }) { habit ->
                    HabitRow(
                        habit = habit,
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                            onLog(habit)
                        },
                        modifier = Modifier.fillMaxWidth().transformedHeight(this, spec),
                        transformation = SurfaceTransformation(spec),
                    )
                }
            }
        }
    }
}

@Composable
private fun Header(snapshot: WearSnapshot?, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.fillMaxWidth().padding(bottom = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Box(Modifier.size(64.dp), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(
                progress = { snapshot?.progress ?: 0f },
                modifier = Modifier.size(64.dp),
                strokeWidth = 6.dp,
            )
            Text(
                text = if (snapshot == null) "–" else "${snapshot.done}/${snapshot.total}",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
        }
        val streak = snapshot?.perfectStreak ?: 0
        ListHeader {
            Text(
                text = if (streak > 0) "$streak-day perfect streak" else "Today",
                textAlign = TextAlign.Center,
                color = if (streak > 0) Gold else MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

@Composable
private fun HabitRow(habit: WearHabit, onClick: () -> Unit, modifier: Modifier, transformation: SurfaceTransformation) {
    val accent = Color(habit.color)
    CheckboxButton(
        checked = habit.done,
        onCheckedChange = { onClick() },
        modifier = modifier,
        transformation = transformation,
        icon = { Icon(HabitIcons[habit.icon], contentDescription = null, tint = accent) },
        // Hyphenate so a long single word ("Programming") breaks cleanly instead of mid-word.
        label = { Text(habit.name, maxLines = 2, overflow = TextOverflow.Ellipsis, style = LocalTextStyle.current.copy(hyphens = Hyphens.Auto)) },
        secondaryLabel = when {
            habit.amount.isNotEmpty() -> { { Text(habit.amount, maxLines = 1, overflow = TextOverflow.Ellipsis) } }
            habit.streak > 0 -> { { Text(streakLabel(habit.streak, habit.streakUnit), maxLines = 1) } }
            else -> null
        },
        colors = CheckboxButtonDefaults.checkboxButtonColors(checkedBoxColor = accent, checkedCheckmarkColor = Color.Black),
    )
}

/** "1 day" / "6 days": units arrive in their plural form from the phone. */
private fun streakLabel(n: Int, pluralUnit: String): String =
    "$n ${if (n == 1 && pluralUnit.endsWith("s")) pluralUnit.dropLast(1) else pluralUnit}"

@Composable
private fun Message(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        modifier = modifier.fillMaxWidth().padding(horizontal = 12.dp),
        textAlign = TextAlign.Center,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}
