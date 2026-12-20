package com.repdayrise.app.ui.settings

import android.Manifest
import android.app.NotificationManager
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FitnessCenter
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.Sync
import android.widget.Toast
import com.repdayrise.app.data.BackupException
import com.repdayrise.app.data.BackupSummary
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.health.connect.client.PermissionController
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.repdayrise.app.AppContainer
import com.repdayrise.app.data.Settings as AppSettings
import com.repdayrise.app.data.model.AppIcon
import com.repdayrise.app.data.hevy.HevyCounting
import com.repdayrise.app.data.model.Habit
import com.repdayrise.app.data.model.HabitType
import com.repdayrise.app.data.model.HealthSource
import com.repdayrise.app.data.model.ScheduleType
import com.repdayrise.app.data.model.countLabel
import com.repdayrise.app.data.model.ThemeMode
import com.repdayrise.app.domain.HabitLogic
import com.repdayrise.app.ui.components.HabitIcons
import com.repdayrise.app.ui.components.GlowCard
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material.icons.rounded.WbTwilight
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Palette
import com.repdayrise.app.ui.components.SkyPage
import com.repdayrise.app.ui.components.GroupLabel
import com.repdayrise.app.ui.components.BeadToggleRow
import com.repdayrise.app.ui.components.BeadRow
import com.repdayrise.app.ui.components.IconBadge
import com.repdayrise.app.ui.theme.HabitColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId

class SettingsViewModel(private val container: AppContainer) : ViewModel() {
    val settings: StateFlow<AppSettings> = container.settings.settings.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AppSettings())

    val cloud = container.cloud
    val cloudState = container.cloud.state
    val sync = container.sync
    val accountState = container.sync.state

    val hevy = container.hevy
    val hevyState = container.hevy.state
    val hevySyncing = container.hevy.syncing
    val hevyWeek: StateFlow<HevyWeek> = combine(
        container.hevy.workouts, container.repository.activeHabits, container.repository.entries, container.settings.settings,
    ) { workouts, habits, entries, settings ->
        val logic = HabitLogic(if (settings.weekStartsMonday) DayOfWeek.MONDAY else DayOfWeek.SUNDAY)
        val today = LocalDate.now()
        val habit = habits.firstOrNull { it.healthSource == HealthSource.HEVY && it.scheduleType == ScheduleType.WEEKLY }
        HevyWeek(
            workouts = HevyCounting.inWeekOf(today, workouts, ZoneId.systemDefault(), logic),
            habitName = habit?.name,
            done = habit?.let { logic.completedCountInPeriod(it, entries, today) } ?: 0,
            goal = habit?.timesPerPeriod ?: 0,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HevyWeek())

    /** A weekly habit that Hevy fills in. It starts with this week, so workouts already done this week count. */
    fun addHevyHabit(goal: Int) = viewModelScope.launch {
        val start = container.logicFromSettings().weekStartOf(LocalDate.now())
        container.repository.saveHabit(
            Habit(
                name = "Workouts", icon = "gym", colorIndex = 4, type = HabitType.COUNT, goal = 1.0, unit = HealthSource.HEVY.unit,
                scheduleType = ScheduleType.WEEKLY, timesPerPeriod = goal, startDate = start, healthSource = HealthSource.HEVY,
            ),
        )
    }

    val healthAvailable: Boolean get() = container.health.isAvailable
    val allHealthPermissions: Set<String> get() = container.health.allPermissions
    suspend fun healthGranted(): Int = container.health.grantedPermissions().size
    fun canScheduleExact(): Boolean = container.reminderScheduler.canScheduleExact()
    fun canPostLiveUpdates(): Boolean = Build.VERSION.SDK_INT < 36 || container.context.getSystemService(NotificationManager::class.java).canPostPromotedNotifications()

    fun setTheme(mode: ThemeMode) = viewModelScope.launch { container.settings.setThemeMode(mode) }
    fun setDynamic(enabled: Boolean) = viewModelScope.launch { container.settings.setDynamicColor(enabled) }
    fun setWeekStartsMonday(monday: Boolean) = viewModelScope.launch { container.settings.setWeekStartsMonday(monday) }
    fun setCompletedToBottom(enabled: Boolean) = viewModelScope.launch { container.settings.setCompletedToBottom(enabled) }
    fun setHaptics(enabled: Boolean) = viewModelScope.launch { container.settings.setHaptics(enabled) }
    /** Writes every habit, entry, group and reminder to [uri] as JSON. Returns a message for the user. */
    suspend fun exportTo(uri: Uri): String = runCatching {
        val json = container.backup.export()
        withContext(Dispatchers.IO) {
            container.context.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(json.toByteArray()) }
        }
        "Backup saved"
    }.getOrElse { "Couldn't save the backup: ${it.message}" }

    /** Reads a backup and checks it without changing anything, so the user can confirm first. */
    suspend fun readBackup(uri: Uri): Result<Pair<String, BackupSummary>> = runCatching {
        val json = withContext(Dispatchers.IO) {
            val maxBytes = 10 * 1024 * 1024
            container.context.contentResolver.openInputStream(uri)!!.use { input ->
                val out = java.io.ByteArrayOutputStream()
                val buf = ByteArray(16 * 1024)
                var total = 0
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    total += n
                    if (total > maxBytes) throw BackupException("That file is too large to be a Dayrise backup.")
                    out.write(buf, 0, n)
                }
                out.toString(Charsets.UTF_8.name())
            }
        }
        json to container.backup.inspect(json)
    }

    suspend fun importBackup(json: String): String = try {
        val s = container.backup.import(json)
        "Restored ${countLabel(s.habits, "habits")} and ${countLabel(s.entries, "entries")}"
    } catch (e: BackupException) {
        e.message ?: "Couldn't restore that backup"
    } catch (e: Exception) {
        "Couldn't restore that backup: ${e.message}"
    }

    fun setAppIcon(icon: AppIcon) = viewModelScope.launch {
        container.settings.setAppIcon(icon)
        container.applyAppIcon(icon)
    }
}

data class HallEntry(val habit: Habit, val bestStreak: Int, val totalDays: Int, val unit: String)

class HallOfFameViewModel(container: AppContainer) : ViewModel() {
    private val repo = container.repository
    val entries: StateFlow<List<HallEntry>> = combine(repo.archivedHabits, repo.entries, container.settings.settings) { habits, entries, settings ->
        val logic = HabitLogic(if (settings.weekStartsMonday) DayOfWeek.MONDAY else DayOfWeek.SUNDAY)
        habits.sortedByDescending { it.archivedAt ?: 0L }.map { h ->
            val s = logic.stats(h, entries, LocalDate.now())
            HallEntry(h, s.bestStreak, s.totalDays, s.streakUnit)
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun restore(id: Long) = viewModelScope.launch { repo.setArchived(id, false) }
    fun delete(id: Long) = viewModelScope.launch { repo.deleteHabit(id) }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(viewModel: SettingsViewModel, onBack: () -> Unit, onOpenHallOfFame: () -> Unit, onOpenPartners: () -> Unit) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var notifGranted by remember { mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) }
    var liveUpdates by remember { mutableStateOf(viewModel.canPostLiveUpdates()) }
    var exactAlarms by remember { mutableStateOf(viewModel.canScheduleExact()) }
    var healthCount by remember { mutableStateOf(-1) }
    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { notifGranted = it }
    val healthLauncher = rememberLauncherForActivityResult(PermissionController.createRequestPermissionResultContract()) { healthCount = it.size }

    LifecycleResumeEffect(Unit) {
        notifGranted = ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        exactAlarms = viewModel.canScheduleExact()
        liveUpdates = viewModel.canPostLiveUpdates()
        onPauseOrDispose { }
    }
    LaunchedEffect(Unit) { if (viewModel.healthAvailable) healthCount = viewModel.healthGranted() }
    val scope = rememberCoroutineScope()
    var pendingImport by remember { mutableStateOf<Pair<String, BackupSummary>?>(null) }
    val cloudState by viewModel.cloudState.collectAsStateWithLifecycle()
    var showCloud by remember { mutableStateOf(false) }
    if (showCloud) CloudBackupDialog(cloudState, viewModel.cloud) { showCloud = false }
    val accountState by viewModel.accountState.collectAsStateWithLifecycle()
    var showAccount by remember { mutableStateOf(false) }
    if (showAccount) AccountDialog(accountState, viewModel.sync) { showAccount = false }
    val hevyState by viewModel.hevyState.collectAsStateWithLifecycle()
    val hevySyncing by viewModel.hevySyncing.collectAsStateWithLifecycle()
    val hevyWeek by viewModel.hevyWeek.collectAsStateWithLifecycle()
    var showHevy by remember { mutableStateOf(false) }
    if (showHevy) HevyDialog(hevyState, hevySyncing, hevyWeek, viewModel) { showHevy = false }
    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) scope.launch { Toast.makeText(context, viewModel.exportTo(uri), Toast.LENGTH_SHORT).show() }
    }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            viewModel.readBackup(uri)
                .onSuccess { pendingImport = it }
                .onFailure { Toast.makeText(context, (it as? BackupException)?.message ?: "Couldn't read that file", Toast.LENGTH_LONG).show() }
        }
    }
    pendingImport?.let { (json, summary) ->
        AlertDialog(
            onDismissRequest = { pendingImport = null },
            title = { Text("Replace everything?") },
            text = {
                Text("This backup has ${countLabel(summary.habits, "habits")}, ${countLabel(summary.entries, "entries")} and ${countLabel(summary.groups, "groups")}. " +
                    "Restoring deletes all the habits and history on this device first.")
            },
            confirmButton = {
                TextButton(onClick = {
                    pendingImport = null
                    scope.launch { Toast.makeText(context, viewModel.importBackup(json), Toast.LENGTH_LONG).show() }
                }) { Text("Replace") }
            },
            dismissButton = { TextButton(onClick = { pendingImport = null }) { Text("Cancel") } },
        )
    }

    SkyPage(title = "Settings", subtitle = "Make it yours", onBack = onBack) {
        Group("Appearance") {
            Column(Modifier.padding(16.dp)) {
                Text("Theme", style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(8.dp))
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    val modes = listOf(ThemeMode.SYSTEM to "System", ThemeMode.LIGHT to "Light", ThemeMode.DARK to "Dark")
                    modes.forEachIndexed { i, (m, label) ->
                        SegmentedButton(selected = settings.themeMode == m, onClick = { viewModel.setTheme(m) }, shape = SegmentedButtonDefaults.itemShape(i, modes.size), icon = {}) { Text(label) }
                    }
                }
            }
            BeadToggleRow("Material You colours", "Tint the app with your wallpaper palette", Icons.Rounded.Palette, Color(0xFFB07CF0), settings.dynamicColor) { viewModel.setDynamic(it) }
        }

        Group("App icon") {
            Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                AppIcon.entries.forEach { icon ->
                    val selected = settings.appIcon == icon
                    Column(
                        Modifier.weight(1f).clip(MaterialTheme.shapes.medium).clickable { viewModel.setAppIcon(icon) }.padding(6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        IconPreview(icon, selected)
                        Spacer(Modifier.height(6.dp))
                        Text(icon.label, style = MaterialTheme.typography.labelMedium, color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }

        Group("Habits") {
            BeadToggleRow("Week starts on Monday", "Affects weekly goals, streaks and calendars", Icons.Rounded.CalendarMonth, Color(0xFF4FA3E3), settings.weekStartsMonday) { viewModel.setWeekStartsMonday(it) }
            BeadToggleRow("Move completed to the bottom", "Keep what's left front and centre", Icons.Rounded.CheckCircle, Color(0xFF4CC28E), settings.completedToBottom) { viewModel.setCompletedToBottom(it) }
            BeadToggleRow("Haptics", "A gentle tap when you complete a habit", Icons.Rounded.Vibration, Color(0xFFFFB020), settings.haptics) { viewModel.setHaptics(it) }
            BeadRow("Hall of Fame", "Habits you've completed and retired", Icons.Rounded.EmojiEvents, Color(0xFFFFC14D), onClick = onOpenHallOfFame)
        }

        Group("Account") {
            if (accountState.signedIn) {
                BeadRow(accountState.name.ifBlank { accountState.email }, accountSubtitle(accountState), Icons.Rounded.Sync, Color(0xFF5B8DEF),
                    onClick = { showAccount = true })
            } else {
                BeadRow("Sign in with Google", accountSubtitle(accountState), Icons.Rounded.AccountCircle, Color(0xFF5B8DEF),
                    onClick = { showAccount = true })
            }
        }

        Group("Partners") {
            BeadRow("Accountability partners", "Share your list, or follow someone else's", Icons.Rounded.Group, Color(0xFFF06AA8), onClick = onOpenPartners)
        }

        Group("Reminders") {
            NavRow(
                "Notifications",
                if (notifGranted) "Allowed" else "Tap to allow reminders",
                Icons.Rounded.Notifications,
                Color(0xFFFF8A3D),
            ) {
                if (!notifGranted) notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                else context.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
            }
            NavRow(
                "Exact timing",
                if (exactAlarms) "Reminders fire on the minute" else "Allow exact alarms so reminders are punctual",
                Icons.Rounded.Restore,
                Color(0xFF7C6CF0),
            ) {
                context.startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:${context.packageName}")))
            }
            if (Build.VERSION.SDK_INT >= 36) {
                NavRow(
                    "Live updates",
                    if (liveUpdates) "Timers show on your status bar and lock screen" else "Off. Tap to let timers appear as Live Updates",
                    Icons.Rounded.WbTwilight,
                    Color(0xFF3DD6C6),
                ) { context.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_PROMOTION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)) }
            }
        }

        Group("Health Connect") {
            if (viewModel.healthAvailable) {
                NavRow(
                    "Sync with Health Connect",
                    when {
                        healthCount < 0 -> "Checking…"
                        healthCount == 0 -> "Auto-track steps, water, sleep, exercise and more"
                        else -> "$healthCount data types connected"
                    },
                    Icons.Rounded.Favorite,
                    Color(0xFFFF5A7A),
                ) { healthLauncher.launch(viewModel.allHealthPermissions) }
            } else {
                Text(
                    "Health Connect isn't available on this device.",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(16.dp),
                )
            }
        }

        Group("Workouts") {
            BeadRow("Hevy", hevySubtitle(hevyState, hevySyncing, hevyWeek), Icons.Rounded.FitnessCenter, Color(0xFF3D8BFF), onClick = { showHevy = true })
        }

        Group("Data") {
            BeadRow("Cloud backup", cloudBackupSubtitle(cloudState), Icons.Rounded.CloudUpload, Color(0xFF7C6CF0),
                onClick = { showCloud = true })
            BeadRow("Export backup", "Save your habits and history to a file", Icons.Rounded.FileUpload, Color(0xFF4FA3E3),
                onClick = { exportLauncher.launch("dayrise-${LocalDate.now()}.json") })
            BeadRow("Import backup", "Replace what's here with a saved file", Icons.Rounded.FileDownload, Color(0xFF4CC28E),
                onClick = { importLauncher.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) })
        }

        Group("About") {
            Column(Modifier.padding(16.dp)) {
                Text("Dayrise for Android", style = MaterialTheme.typography.titleSmall)
                Text("Version ${runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull() ?: "1.0"} · Android ${Build.VERSION.RELEASE}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(6.dp))
                Text("Complete your habits and watch the sun rise. Everything stays on your device unless you sign in to sync, turn on cloud backup or share your list with a partner. If you connect Hevy, Dayrise reads your workouts and sends nothing but your key.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun IconPreview(icon: AppIcon, selected: Boolean) {
    val brush = when (icon) {
        AppIcon.SUNRISE -> Brush.verticalGradient(listOf(Color(0xFF0B1026), Color(0xFF3A2F6B), Color(0xFFC2587A), Color(0xFFF79B5E)))
        AppIcon.NIGHT -> Brush.verticalGradient(listOf(Color(0xFF05060F), Color(0xFF1B2450)))
        AppIcon.MONO -> Brush.verticalGradient(listOf(Color(0xFFF7F4EE), Color(0xFFF7F4EE)))
    }
    Box(
        Modifier
            .size(64.dp)
            .border(if (selected) 3.dp else 1.dp, if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(20.dp))
            .padding(4.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(brush),
        contentAlignment = Alignment.Center,
    ) {
        when (icon) {
            AppIcon.SUNRISE -> Box(Modifier.size(24.dp).clip(RoundedCornerShape(50)).background(Brush.verticalGradient(listOf(Color(0xFFFFF1B8), Color(0xFFFF8A3D)))))
            AppIcon.NIGHT -> Box(Modifier.size(22.dp).clip(RoundedCornerShape(50)).background(Color(0xFFF5F0D8)))
            AppIcon.MONO -> Icon(HabitIcons["sunrise"], contentDescription = null, tint = Color(0xFF1B2350), modifier = Modifier.size(28.dp))
        }
    }
}

@Composable
private fun Group(title: String, content: @Composable () -> Unit) {
    GroupLabel(title)
    GlowCard {
        Column { content() }
    }
    Spacer(Modifier.height(12.dp))
}

@Composable
private fun NavRow(title: String, subtitle: String, icon: androidx.compose.ui.graphics.vector.ImageVector, accent: Color, onClick: () -> Unit) {
    BeadRow(title, subtitle, icon, accent, onClick = onClick)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HallOfFameScreen(viewModel: HallOfFameViewModel, onBack: () -> Unit, onOpenHabit: (Long) -> Unit) {
    val entries by viewModel.entries.collectAsStateWithLifecycle()
    var confirmDelete by remember { mutableStateOf<Habit?>(null) }
    SkyPage(title = "Hall of Fame", subtitle = "Habits you've retired", onBack = onBack) {
        if (entries.isEmpty()) {
            Column(Modifier.fillMaxWidth().padding(top = 60.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(Icons.Rounded.EmojiEvents, contentDescription = null, tint = MaterialTheme.colorScheme.tertiary, modifier = Modifier.size(56.dp))
                Spacer(Modifier.height(12.dp))
                Text("Nothing retired yet", style = MaterialTheme.typography.titleLarge)
                Text("When a habit becomes second nature, move it here to keep its record.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 24.dp, vertical = 6.dp))
            }
        }
        entries.forEach { e ->
            GlowCard(glow = HabitColors.of(e.habit.colorIndex), modifier = Modifier.padding(vertical = 5.dp), onClick = { onOpenHabit(e.habit.id) }) {
                Row(Modifier.padding(start = 14.dp, end = 4.dp, top = 12.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconBadge(HabitIcons[e.habit.icon], HabitColors.of(e.habit.colorIndex), filled = true)
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(e.habit.name, style = MaterialTheme.typography.titleMedium)
                        Text("Best ${countLabel(e.bestStreak, e.unit)} · ${countLabel(e.totalDays, "days")} total", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    IconButton(onClick = { viewModel.restore(e.habit.id) }) { Icon(Icons.Rounded.Restore, contentDescription = "Restore") }
                    IconButton(onClick = { confirmDelete = e.habit }) { Icon(Icons.Rounded.Delete, contentDescription = "Delete", tint = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
            }
        }
    }
    confirmDelete?.let { h ->
        AlertDialog(
            onDismissRequest = { confirmDelete = null },
            title = { Text("Delete ${h.name}?") },
            text = { Text("Its record will be gone for good.") },
            confirmButton = { TextButton(onClick = { viewModel.delete(h.id); confirmDelete = null }) { Text("Delete", color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton(onClick = { confirmDelete = null }) { Text("Cancel") } },
        )
    }
}
