package com.repdayrise.app.ui.settings

import android.content.Intent
import android.net.Uri
import android.text.format.DateUtils
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.repdayrise.app.data.hevy.HevyProblem
import com.repdayrise.app.data.hevy.MAX_WEEKLY_WORKOUTS
import com.repdayrise.app.data.hevy.HevyState
import com.repdayrise.app.data.model.countLabel
import kotlinx.coroutines.launch

/** Where Hevy shows a Pro member their key. */
private const val HEVY_KEY_PAGE = "https://developers.hevy.com/api-key"

/** This week's count, and the habit that tracks it once there is one. */
data class HevyWeek(val workouts: Int = 0, val habitName: String? = null, val done: Int = 0, val goal: Int = 0)

private enum class HevyStep { MAIN, KEY, CONFIRM_DISCONNECT }

/** One-line status for the Settings row. */
fun hevySubtitle(state: HevyState, syncing: Boolean, week: HevyWeek): String = when {
    !state.connected -> "Count your Hevy workouts each week. Needs Hevy Pro"
    state.problem != null -> state.problem.message
    state.lastSyncedAt == 0L -> if (syncing) "Getting your workouts…" else "Connected. Waiting for the first sync"
    week.habitName != null -> "Connected · ${week.done} of ${week.goal} this week"
    else -> "Connected · ${countLabel(week.workouts, "workouts")} this week"
}

@Composable
fun HevyDialog(state: HevyState, syncing: Boolean, week: HevyWeek, viewModel: SettingsViewModel, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var step by remember { mutableStateOf(HevyStep.MAIN) }
    val muted = MaterialTheme.colorScheme.onSurfaceVariant

    if (!state.connected || step == HevyStep.KEY) {
        // Plain remember, not rememberSaveable: a half-typed key must not end up in the saved instance state.
        var key by remember { mutableStateOf("") }
        var checking by remember { mutableStateOf(false) }
        var error by remember { mutableStateOf<String?>(null) }
        val back = { if (state.connected) step = HevyStep.MAIN else onDismiss() }
        AlertDialog(
            onDismissRequest = back,
            title = { Text("Connect Hevy") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text("Dayrise counts the workouts you log in Hevy towards a weekly goal. This needs Hevy Pro, because Hevy only gives API keys to Pro members.")
                    DialogAction("Get your key from Hevy", true) {
                        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(HEVY_KEY_PAGE))) }
                            .onFailure { toast(context, "Open developers.hevy.com/api-key in a browser") }
                    }
                    OutlinedTextField(
                        value = key,
                        onValueChange = { key = it; error = null },
                        label = { Text("API key") },
                        singleLine = true,
                        readOnly = checking, // not disabled, which would drop focus
                        isError = error != null,
                        supportingText = error?.let { { Text(it) } },
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(12.dp))
                    Text(
                        "Your key is encrypted on this phone and only ever sent to Hevy. It's left out of backups and exports.",
                        style = MaterialTheme.typography.bodySmall, color = muted,
                    )
                }
            },
            confirmButton = {
                TextButton(enabled = !checking && key.isNotBlank(), onClick = {
                    checking = true
                    scope.launch {
                        val problem = viewModel.hevy.connect(key)
                        checking = false
                        if (problem == null) { key = ""; step = HevyStep.MAIN }
                        else error = if (problem == HevyProblem.INVALID_KEY) "Hevy doesn't recognise this key. Check that you copied all of it." else problem.message
                    }
                }) { Text(if (checking) "Checking…" else "Connect") }
            },
            dismissButton = { TextButton(onClick = back) { Text("Cancel") } },
        )
        return
    }

    if (step == HevyStep.CONFIRM_DISCONNECT) {
        AlertDialog(
            onDismissRequest = { step = HevyStep.MAIN },
            title = { Text("Disconnect Hevy?") },
            text = { Text("Dayrise deletes your key from this phone and stops counting new workouts. Workouts already counted stay in your history.") },
            confirmButton = { TextButton(onClick = { scope.launch { viewModel.hevy.disconnect(); onDismiss() } }) { Text("Disconnect") } },
            dismissButton = { TextButton(onClick = { step = HevyStep.MAIN }) { Text("Cancel") } },
        )
        return
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Hevy") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(if (state.account.isBlank()) "Connected" else "Connected as ${state.account}")
                Text(
                    when {
                        syncing && state.cursor == null -> "Getting your workouts…"
                        syncing -> "Syncing…"
                        System.currentTimeMillis() - state.lastSyncedAt in 0 until DateUtils.MINUTE_IN_MILLIS -> "Synced just now"
                        state.lastSyncedAt > 0 -> "Synced ${DateUtils.getRelativeTimeSpanString(state.lastSyncedAt, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS)}"
                        else -> "Not synced yet"
                    },
                    style = MaterialTheme.typography.bodySmall, color = muted,
                )
                if (state.problem != null && !syncing) {
                    Spacer(Modifier.height(8.dp))
                    Text(state.problem.message, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
                }
                if (state.lastSyncedAt > 0) {
                    Spacer(Modifier.height(16.dp))
                    if (week.habitName != null) {
                        Text("${week.done} of ${week.goal} this week", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurface)
                        Text("Tracked by ${week.habitName}. Open that habit to change the goal.", style = MaterialTheme.typography.bodySmall, color = muted)
                    } else {
                        WeeklyGoal(week.workouts) { viewModel.addHevyHabit(it) }
                    }
                }
                Spacer(Modifier.height(8.dp))
                DialogAction("Sync now", !syncing) { scope.launch { viewModel.hevy.sync(force = true) } }
                DialogAction("Use a different key", !syncing) { step = HevyStep.KEY }
                DialogAction("Disconnect", true) { step = HevyStep.CONFIRM_DISCONNECT }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Done") } },
    )
}

/** Shown until a habit tracks Hevy: pick a goal and add one. */
@Composable
private fun WeeklyGoal(workouts: Int, onAdd: (Int) -> Unit) {
    var goal by remember { mutableStateOf(3) }
    Text("${countLabel(workouts, "workouts")} this week", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurface)
    Spacer(Modifier.height(8.dp))
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("Goal: $goal a week", modifier = Modifier.weight(1f))
        FilledTonalIconButton(enabled = goal > 1, onClick = { goal-- }) { Icon(Icons.Rounded.Remove, contentDescription = "Fewer") }
        Spacer(Modifier.width(8.dp))
        FilledTonalIconButton(enabled = goal < MAX_WEEKLY_WORKOUTS, onClick = { goal++ }) { Icon(Icons.Rounded.Add, contentDescription = "More") }
    }
    DialogAction("Add a Workouts habit", true) { onAdd(goal) }
}
