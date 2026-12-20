package com.repdayrise.app.ui.history

import androidx.compose.foundation.background
import androidx.activity.compose.BackHandler
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.ui.util.lerp
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.ui.draw.drawWithContent
import com.repdayrise.app.ui.components.SunriseShaders
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.Animatable
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import com.repdayrise.app.ui.components.RollingText
import com.repdayrise.app.ui.components.Settle
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.LaunchedEffect
import com.repdayrise.app.ui.components.SkyTile
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.NorthEast
import androidx.compose.material.icons.rounded.SouthEast
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.repdayrise.app.AppContainer
import com.repdayrise.app.data.model.Habit
import com.repdayrise.app.data.model.HabitType
import com.repdayrise.app.data.model.amountLabel
import com.repdayrise.app.data.model.countLabel
import com.repdayrise.app.data.model.formatDuration
import com.repdayrise.app.data.model.formatValue
import com.repdayrise.app.domain.HabitLogic
import com.repdayrise.app.ui.components.ContributionGraph
import com.repdayrise.app.ui.components.DashDay
import com.repdayrise.app.ui.components.DashTile
import com.repdayrise.app.ui.components.DayTileStrip
import com.repdayrise.app.ui.components.DayTitle
import com.repdayrise.app.ui.components.FlameBarChart
import com.repdayrise.app.ui.components.GlassCircleButton
import com.repdayrise.app.ui.components.GlowCard
import com.repdayrise.app.ui.components.HabitIcons
import com.repdayrise.app.ui.components.IconBadge
import com.repdayrise.app.ui.components.MiniSunrise
import com.repdayrise.app.ui.components.MonthCalendar
import com.repdayrise.app.ui.components.MonthLineChart
import com.repdayrise.app.ui.components.ProgressPill
import com.repdayrise.app.ui.components.SectionTitle
import com.repdayrise.app.ui.components.SkyScene
import com.repdayrise.app.ui.components.SystemBars
import com.repdayrise.app.ui.components.TickGauge
import com.repdayrise.app.ui.components.backdropSource
import com.repdayrise.app.ui.components.completionLevel
import com.repdayrise.app.ui.components.dayriseBackground
import com.repdayrise.app.ui.components.frosted
import com.repdayrise.app.ui.components.glassBorder
import com.repdayrise.app.ui.components.liquidGlass
import com.repdayrise.app.ui.components.glassTint
import com.repdayrise.app.ui.components.levelColor
import com.repdayrise.app.ui.components.rememberBackdrop
import com.repdayrise.app.ui.components.rememberSkyState
import com.repdayrise.app.ui.theme.HabitColors
import com.repdayrise.app.ui.theme.LocalIsDark
import com.repdayrise.app.ui.theme.positiveDeltaColor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.Month
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.roundToInt

enum class LeaderboardMode(val label: String) { STREAK("Best streak"), TOTAL("Total days") }
enum class DashSheet { MONTH, TOP }

data class HistoryDay(val date: LocalDate, val progress: Float, val done: Int, val total: Int)
data class LeaderEntry(val habit: Habit, val bestStreak: Int, val bestStreakDays: Int, val currentStreak: Int, val totalDays: Int, val unit: String)
data class HabitMonthRow(val habit: Habit, val percent: Int, val delta: Int?)
data class TopRow(val habit: Habit, val days: Int)

/** One month of the sky calendar: a tile per day, tinted by how much of that day got done. */
data class SkyMonth(val month: YearMonth, val days: List<DashDay>, val firstActive: LocalDate?)

/** A habit's line in the day sheet: "8 glasses", "Completed", "3 of 8 glasses". */
data class DayRow(val habit: Habit, val status: String, val completed: Boolean, val fraction: Float)

data class DayDetail(val date: LocalDate, val progress: Float, val done: Int, val total: Int, val rows: List<DayRow>)

/** Everything the "Progress" dashboard at the top of the screen shows. */
data class DashboardState(
    val selectedDate: LocalDate = LocalDate.now(),
    val week: List<DashDay> = emptyList(),
    val progress: Float = 0f,
    val done: Int = 0,
    val total: Int = 0,
    val monthProgress: Float? = null,
    val topHabit: Pair<Habit, Int>? = null,
    val bestStreak: Int = 0,
    val bestStreakUnit: String = "days",
    val totalDays: Int = 0,
    val sheet: DashSheet? = null,
    val sheetYear: Int = LocalDate.now().year,
    val sheetMonth: Int = LocalDate.now().monthValue,
    val canGoNextYear: Boolean = false,
    val yearMonthly: List<Float?> = List(12) { null },
    val monthRows: List<HabitMonthRow> = emptyList(),
    val topByMonth: List<Pair<Habit, Int>?> = List(12) { null },
    val topRows: List<TopRow> = emptyList(),
    val calendarOpen: Boolean = false,
    val calendarMonths: List<SkyMonth> = emptyList(),
    val dayDetail: DayDetail? = null,
)

data class HistoryUiState(
    val month: YearMonth = YearMonth.now(),
    val days: Map<LocalDate, HistoryDay> = emptyMap(),
    val leaderboard: List<LeaderEntry> = emptyList(),
    val mode: LeaderboardMode = LeaderboardMode.STREAK,
    val weekStart: DayOfWeek = DayOfWeek.MONDAY,
    val today: LocalDate = LocalDate.now(),
    val heatmap: Map<Long, Float> = emptyMap(),
    val yearPerfect: Int = 0,
    val dash: DashboardState = DashboardState(),
)

private data class DashControl(
    val selectedDate: LocalDate = LocalDate.now(),
    val sheet: DashSheet? = null,
    val year: Int = LocalDate.now().year,
    val month: Int = LocalDate.now().monthValue,
    val calendarOpen: Boolean = false,
    val detailDate: LocalDate? = null,
)

class HistoryViewModel(container: AppContainer) : ViewModel() {
    private val repo = container.repository
    private val month = MutableStateFlow(YearMonth.now())
    private val mode = MutableStateFlow(LeaderboardMode.STREAK)
    private val control = MutableStateFlow(DashControl())
    val uiState: StateFlow<HistoryUiState> = combine(repo.habits, repo.entries, container.settings.settings, month, mode) { habits, entries, settings, month, mode ->
        val logic = HabitLogic(if (settings.weekStartsMonday) DayOfWeek.MONDAY else DayOfWeek.SUNDAY)
        val today = LocalDate.now()
        val active = habits.filter { !it.archived }
        val days = (1..month.lengthOfMonth()).map { month.atDay(it) }.associateWith { d ->
            val (done, total) = logic.dayCounts(active, entries, d)
            HistoryDay(d, logic.dayProgress(active, entries, d), done, total)
        }
        val leaders = habits.map { h ->
            val s = logic.stats(h, entries, today)
            LeaderEntry(h, s.bestStreak, s.bestStreakDays, s.currentStreak, s.totalDays, s.streakUnit)
        }
        val ranked = leaders.sortedByDescending { if (mode == LeaderboardMode.STREAK) it.bestStreakDays else it.totalDays }.take(10)
        val heatmap = logic.overallHeatmap(active, entries, logic.graphStart(today), today)
        Partial(
            HistoryUiState(month, days, ranked, mode, logic.weekDays(today).first().dayOfWeek, today, heatmap, heatmap.values.count { it >= 0.999f }),
            logic, active, entries, leaders,
        )
    }.combine(control) { p, c -> p.ui.copy(dash = buildDash(p, c)) }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HistoryUiState())

    private data class Partial(
        val ui: HistoryUiState,
        val logic: HabitLogic,
        val active: List<Habit>,
        val entries: com.repdayrise.app.domain.EntryMap,
        val leaders: List<LeaderEntry>,
    )

    private fun buildDash(p: Partial, c: DashControl): DashboardState {
        val logic = p.logic
        val today = LocalDate.now()
        val date = c.selectedDate
        val week = logic.weekDays(date).map { DashDay(it, logic.dayProgress(p.active, p.entries, it), it == today, it.isAfter(today)) }
        val (done, total) = logic.dayCounts(p.active, p.entries, date)
        val dashMonth = YearMonth.from(date)
        val topHabit = p.active
            .map { it to logic.completedInRange(it, p.entries, dashMonth.atDay(1), dashMonth.atEndOfMonth()) }
            .filter { it.second > 0 }.maxByOrNull { it.second }
        val best = p.leaders.maxByOrNull { it.bestStreakDays }
        val activeDays = HashSet<Long>()
        p.active.forEach { h -> p.entries[h.id].orEmpty().forEach { (epoch, v) -> if (v > 0.0) activeDays.add(epoch) } }

        var yearMonthly = List<Float?>(12) { null }
        var monthRows = emptyList<HabitMonthRow>()
        var topByMonth = List<Pair<Habit, Int>?>(12) { null }
        var topRows = emptyList<TopRow>()
        if (c.sheet != null) {
            yearMonthly = (1..12).map { logic.monthProgress(p.active, p.entries, YearMonth.of(c.year, it), today) }
            val sheetMonth = YearMonth.of(c.year, c.month)
            val prev = sheetMonth.minusMonths(1)
            monthRows = p.active
                .filter { !sheetMonth.atDay(1).isAfter(today) && !it.startDate.isAfter(sheetMonth.atEndOfMonth()) }
                .map { h ->
                    val pct = (logic.monthCompletion(h, p.entries, sheetMonth, today) * 100).roundToInt()
                    val delta = if (!h.startDate.isAfter(prev.atEndOfMonth())) pct - (logic.monthCompletion(h, p.entries, prev, today) * 100).roundToInt() else null
                    HabitMonthRow(h, pct, delta)
                }.sortedByDescending { it.percent }
            topByMonth = (1..12).map { m ->
                val ym = YearMonth.of(c.year, m)
                if (ym.atDay(1).isAfter(today)) null
                else p.active.map { it to logic.completedInRange(it, p.entries, ym.atDay(1), ym.atEndOfMonth()) }.filter { it.second > 0 }.maxByOrNull { it.second }
            }
            topRows = p.active
                .map { TopRow(it, logic.completedInRange(it, p.entries, sheetMonth.atDay(1), sheetMonth.atEndOfMonth())) }
                .filter { it.days > 0 }.sortedByDescending { it.days }
        }
        val calendarMonths = if (c.calendarOpen) skyMonths(p, today) else emptyList()
        val dayDetail = c.detailDate?.let { dayDetail(p, it) }
        return DashboardState(
            calendarOpen = c.calendarOpen, calendarMonths = calendarMonths, dayDetail = dayDetail,
            selectedDate = date, week = week, progress = logic.dayProgress(p.active, p.entries, date), done = done, total = total,
            monthProgress = logic.monthProgress(p.active, p.entries, dashMonth, today), topHabit = topHabit,
            bestStreak = best?.bestStreak ?: 0, bestStreakUnit = best?.unit ?: "days", totalDays = activeDays.size,
            sheet = c.sheet, sheetYear = c.year, sheetMonth = c.month, canGoNextYear = c.year < today.year,
            yearMonthly = yearMonthly, monthRows = monthRows, topByMonth = topByMonth, topRows = topRows,
        )
    }

    /** Every month from the first habit's start (at most two years back) to now. */
    private fun skyMonths(p: Partial, today: LocalDate): List<SkyMonth> {
        val first = p.active.minOfOrNull { it.startDate }
        val end = YearMonth.from(today)
        var m = first?.let { maxOf(YearMonth.from(it), end.minusMonths(23)) } ?: end
        val out = mutableListOf<SkyMonth>()
        while (!m.isAfter(end)) {
            val days = (1..m.lengthOfMonth()).map { d ->
                val date = m.atDay(d)
                DashDay(date, if (date.isAfter(today)) 0f else p.logic.dayProgress(p.active, p.entries, date), date == today, date.isAfter(today))
            }
            out.add(SkyMonth(m, days, first))
            m = m.plusMonths(1)
        }
        return out
    }

    private fun dayDetail(p: Partial, date: LocalDate): DayDetail {
        val logic = p.logic
        val due = p.active.filter { logic.isDue(it, p.entries, date) }
        val rows = due.map { h ->
            val v = logic.value(p.entries, h.id, date)
            val done = logic.isCompleted(h, v)
            fun amount(x: Double) = when (h.type) {
                HabitType.TIMER -> formatDuration(x)
                else -> amountLabel(x, h.unit.ifBlank { "times" })
            }
            val status = when {
                h.type == HabitType.CHECK -> if (done) "Completed" else "Not done"
                done -> amount(v)
                v > 0.0 -> "${if (h.type == HabitType.TIMER) amount(v) else formatValue(v)} of ${amount(h.effectiveGoal)}"
                else -> "Not done"
            }
            DayRow(h, status, done, logic.fraction(h, v))
        }.sortedWith(compareByDescending<DayRow> { it.completed }.thenByDescending { it.fraction })
        val (done, total) = logic.dayCounts(p.active, p.entries, date)
        return DayDetail(date, logic.dayProgress(p.active, p.entries, date), done, total, rows)
    }

    fun openCalendar() = control.update { it.copy(calendarOpen = true) }
    fun closeCalendar() = control.update { it.copy(calendarOpen = false, detailDate = null) }
    fun openDay(date: LocalDate) { if (!date.isAfter(LocalDate.now())) control.update { it.copy(detailDate = date) } }
    fun closeDay() = control.update { it.copy(detailDate = null) }

    fun previousMonth() { month.value = month.value.minusMonths(1) }
    fun nextMonth() { if (month.value.isBefore(YearMonth.now())) month.value = month.value.plusMonths(1) }
    fun setMode(m: LeaderboardMode) { mode.value = m }

    fun selectDashDate(date: LocalDate) {
        control.update { it.copy(selectedDate = date) }
        val ym = YearMonth.from(date)
        if (!ym.isAfter(YearMonth.now()) && month.value != ym) month.value = ym
    }
    fun openSheet(sheet: DashSheet) = control.update { it.copy(sheet = sheet, year = it.selectedDate.year, month = it.selectedDate.monthValue) }
    fun closeSheet() = control.update { it.copy(sheet = null) }
    fun shiftSheetYear(delta: Int) = control.update {
        val y = (it.year + delta).coerceAtMost(LocalDate.now().year)
        val m = if (y == LocalDate.now().year) it.month.coerceAtMost(LocalDate.now().monthValue) else it.month
        it.copy(year = y, month = m)
    }
    fun setSheetMonth(m: Int) = control.update { it.copy(month = m) }
}

/**
 * The Sky view of home: the living sky with today's status and the glass progress pill, and a dark panel of
 * dashboard tiles sliding up over it. Home owns the selected day; [onSelectDate] hands picks back to it.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProgressView(
    viewModel: HistoryViewModel,
    onOpenHabit: (Long) -> Unit,
    onOpenSettings: () -> Unit,
    onOpenPartners: () -> Unit,
    onSelectDate: (LocalDate) -> Unit,
    bottomInset: Dp,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val dash = state.dash
    val sky = rememberSkyState(dash.progress, dash.selectedDate)
    val backdrop = rememberBackdrop()
    SystemBars(lightStatusIcons = true)
    val scroll = rememberScrollState()
    val scope = rememberCoroutineScope()

    val statusPadding = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val heroHeight = statusPadding + 440.dp
    val overlap = 32.dp

    Box(Modifier.fillMaxSize().dayriseBackground()) {
        Column(Modifier.fillMaxSize().verticalScroll(scroll)) {
            Box(Modifier.fillMaxWidth()) {
                // Hero: living sky, title, today's status and the glass progress pill.
                Box(Modifier.fillMaxWidth().height(heroHeight)) {
                    Box(Modifier.fillMaxSize().backdropSource(backdrop)) {
                        SkyScene(state = sky, hillFraction = 0.16f, modifier = Modifier.fillMaxSize(), hills = false)
                    }
                    Column(Modifier.fillMaxSize().padding(top = statusPadding)) {
                        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            GlassCircleButton(Icons.Rounded.Tune, "Settings", onOpenSettings)
                            DayTitle(dash.selectedDate, state.today, Modifier.weight(1f))
                            GlassCircleButton(Icons.Rounded.Group, "Partners", onOpenPartners)
                        }
                        Spacer(Modifier.weight(1f))
                        SkyStatus(dash.done, dash.total, Modifier.align(Alignment.CenterHorizontally).padding(bottom = 14.dp))
                        ProgressPill(
                            done = dash.done,
                            percent = (dash.progress * 100).roundToInt(),
                            left = (dash.total - dash.done).coerceAtLeast(0),
                            // The glass stays clear; on a bright day sky the figures go blue so they stay readable.
                            ink = if (dash.progress >= 0.75f) Color(0xFF2F64B4) else Color.White,
                            modifier = Modifier
                                .padding(horizontal = 24.dp)
                                .padding(bottom = overlap + 26.dp)
                                .fillMaxWidth()
                                .frosted(backdrop, Color.White.copy(alpha = 0.16f), CircleShape)
                                .liquidGlass(CircleShape),
                        )
                    }
                }

                // Panel over the bottom of the sky (solid like SkyPage so the 32dp sky overlap never shows a hard band).
                val panelShape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp)
                Column(
                    Modifier
                        .padding(top = heroHeight - overlap)
                        .fillMaxWidth()
                        .clip(panelShape)
                        .background(MaterialTheme.colorScheme.background)
                        .glassBorder(panelShape, alpha = 0.10f)
                        .padding(horizontal = 16.dp)
                        .padding(top = 16.dp, bottom = 24.dp + bottomInset),
                ) {
                    GlowCard(shape = MaterialTheme.shapes.large) {
                        DayTileStrip(
                            days = dash.week, selected = dash.selectedDate, onOpen = { viewModel.openCalendar() },
                            modifier = Modifier.padding(14.dp),
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    val dark = LocalIsDark.current
                    Row(Modifier.height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        val monthFraction = dash.monthProgress ?: 0f
                        DashTile("Month Progress", Modifier.weight(1f).fillMaxHeight(), onClick = { viewModel.openSheet(DashSheet.MONTH) }) {
                            TickGauge(monthFraction, Modifier.size(118.dp))
                            Spacer(Modifier.height(4.dp))
                            Text(
                                if (dash.monthProgress == null) "No data yet" else completionLevel(monthFraction),
                                style = MaterialTheme.typography.titleSmall,
                                color = if (dash.monthProgress == null) MaterialTheme.colorScheme.onSurfaceVariant else levelColor(monthFraction, dark),
                            )
                        }
                        val top = dash.topHabit
                        DashTile("Top Habit", Modifier.weight(1f).fillMaxHeight(), glow = top?.let { HabitColors.of(it.first.colorIndex) }, onClick = { viewModel.openSheet(DashSheet.TOP) }) {
                            if (top == null) {
                                Spacer(Modifier.weight(1f, fill = false).height(40.dp))
                                Text("Complete a habit to crown one", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
                            } else {
                                val c = HabitColors.of(top.first.colorIndex)
                                Spacer(Modifier.height(14.dp))
                                Icon(HabitIcons[top.first.icon], null, tint = c, modifier = Modifier.size(54.dp))
                                Spacer(Modifier.height(14.dp))
                                Text(top.first.name, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center, maxLines = 2)
                                Text("${top.second} ${if (top.second == 1) "day" else "days"}", style = MaterialTheme.typography.labelMedium, color = c)
                            }
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    Row(Modifier.height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        DashTile("Best Streak", Modifier.weight(1f).fillMaxHeight(), glow = MaterialTheme.colorScheme.primary) {
                            Text("${dash.bestStreak}", style = MaterialTheme.typography.displaySmall)
                            Text(if (dash.bestStreak == 1) dash.bestStreakUnit.removeSuffix("s") else dash.bestStreakUnit, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        DashTile("Active Days", Modifier.weight(1f).fillMaxHeight(), glow = MaterialTheme.colorScheme.secondary) {
                            Text("${dash.totalDays}", style = MaterialTheme.typography.displaySmall)
                            Text(if (dash.totalDays == 1) "day" else "days", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }

                    Spacer(Modifier.height(24.dp))
                    GlowCard(glow = MaterialTheme.colorScheme.primary) {
                        Column(Modifier.padding(16.dp)) {
                            SectionTitle("The past year")
                            Spacer(Modifier.height(12.dp))
                            ContributionGraph(
                                values = state.heatmap,
                                today = state.today,
                                weekStart = state.weekStart,
                                color = MaterialTheme.colorScheme.primary,
                                summary = "${state.yearPerfect} perfect ${if (state.yearPerfect == 1) "day" else "days"}",
                                describe = { date ->
                                    val pct = ((state.heatmap[date.toEpochDay()] ?: 0f) * 100).roundToInt()
                                    date.format(DateTimeFormatter.ofPattern("EEE, MMM d")) + " · " + if (pct == 0) "Nothing logged" else "$pct% of the day's habits"
                                },
                            )
                        }
                    }
                    Spacer(Modifier.height(20.dp))
                    Leaderboard(state, viewModel, onOpenHabit)
                }
            }
        }
    }

    if (dash.sheet != null) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { viewModel.closeSheet() },
            sheetState = sheetState,
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ) {
            when (dash.sheet) {
                DashSheet.MONTH -> MonthProgressSheet(dash, viewModel)
                DashSheet.TOP -> TopHabitSheet(dash, viewModel)
            }
        }
    }

    if (dash.calendarOpen) {
        var dayTile by remember { mutableStateOf(Rect.Zero) }
        val sheetSpot = remember { TileSpot() }
        // Compile the next day's sky off the main thread whenever the grid is showing, so opening a day never waits on it.
        LaunchedEffect(dash.dayDetail == null) { if (dash.dayDetail == null) SunriseShaders.warm() }
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { viewModel.closeCalendar() },
            sheetState = sheetState,
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ) {
            // The day opens in place over the grid and Back returns to the grid, so there is only ever one sheet.
            BackHandler(enabled = dash.dayDetail != null) { viewModel.closeDay() }
            // A day grows out of the tile you tapped and shrinks back into it, like opening a photo on iOS. The grid
            // stays composed underneath the whole time, so neither direction has to rebuild 24 months of tiles, and
            // it recedes with a scale and a veil (cheap) rather than a fade (an offscreen pass over the whole sheet).
            val dayOpen = dash.dayDetail != null
            val gridScale by animateFloatAsState(if (dayOpen) 0.92f else 1f, tween(if (dayOpen) 500 else 440, easing = Settle), label = "grid-scale")
            val veil by animateFloatAsState(if (dayOpen) 0.55f else 0f, tween(if (dayOpen) 420 else 360, easing = Settle), label = "grid-veil")
            Box(Modifier.onGloballyPositioned { sheetSpot.coords = it }) {
                Box(
                    Modifier
                        // Cached as one texture, so shrinking it back moves a picture instead of redrawing every tile.
                        .graphicsLayer { scaleX = gridScale; scaleY = gridScale; compositingStrategy = CompositingStrategy.Offscreen }
                        .drawWithContent { drawContent(); if (veil > 0f) drawRect(Color.Black.copy(alpha = veil)) },
                ) {
                    SkyCalendarSheet(dash, state.weekStart, state.today, onClose = { viewModel.closeCalendar() }, onOpenDay = { date, tile -> dayTile = tile; viewModel.openDay(date) })
                }
                // The day morphs out of its tile and back into it, the way an iOS app turns back into its icon: one
                // progress value drives the shape (scale, position, clip height, corners), and partway through, the
                // tile's own face fades in inside that same shape while the day fades out. So it reaches the tile
                // already looking like the tile, and nothing has to disappear. Opening plays the same thing forward.
                val zoom = remember { Animatable(0f) }
                var shown by remember { mutableStateOf<DayDetail?>(null) }
                var closing by remember { mutableStateOf(false) }
                LaunchedEffect(dash.dayDetail) {
                    val next = dash.dayDetail
                    if (next != null) {
                        shown = next
                        closing = false
                        zoom.animateTo(1f, spring(dampingRatio = 0.86f, stiffness = 300f))
                    } else if (shown != null) {
                        closing = true
                        zoom.animateTo(0f, spring(dampingRatio = 0.9f, stiffness = 290f, visibilityThreshold = 0.002f))
                        shown = null
                    }
                }
                // Open: the tile grows, then hands over to the day. Close is its own curve, because there the hand-over
                // must be invisible: the day softens and thins out across the whole shrink while the tile's sky builds up
                // underneath, and only near the end do its ring and date sharpen in. There's no single frame where it
                // "becomes" the tile.
                val dayAlpha = { t: Float -> if (closing) smoothstep(0.1f, 0.75f, t) else smoothstep(0.28f, 0.72f, t) }
                val skyAlpha = { t: Float -> if (closing) 1f - smoothstep(0.2f, 0.9f, t) else 1f - smoothstep(0.18f, 0.58f, t) }
                val markAlpha = { t: Float -> if (closing) 1f - smoothstep(0.06f, 0.42f, t) else 1f - smoothstep(0.18f, 0.58f, t) }
                val detail = shown
                if (detail != null) {
                    val density = LocalDensity.current
                    val sheetCorner = with(density) { 28.dp.toPx() }
                    val tileCorner = with(density) { 10.dp.toPx() }
                    fun morph(w: Float, h: Float): Morph? {
                        val tile = dayTile
                        if (tile.isEmpty || w == 0f) return null
                        val t = zoom.value
                        val box = sheetSpot.bounds()
                        val sTile = tile.width / w
                        val s = lerp(sTile, 1f, t)
                        val clipH = lerp(tile.height / sTile, h, t)
                        return Morph(
                            scale = s, clipH = clipH, corner = lerp(tileCorner / sTile, sheetCorner, t),
                            dx = lerp(tile.left - box.left, 0f, t), dy = lerp(tile.top - box.top, 0f, t),
                            visW = s * w, visH = s * clipH,
                        )
                    }
                    Box(
                        Modifier
                            .matchParentSize()
                            .graphicsLayer {
                                val m = morph(size.width, size.height)
                                if (m == null) { alpha = zoom.value.coerceIn(0f, 1f); return@graphicsLayer }
                                transformOrigin = TransformOrigin(0f, 0f)
                                scaleX = m.scale; scaleY = m.scale
                                translationX = m.dx; translationY = m.dy
                                clip = true
                                shape = GenericShape { sz, _ -> addRoundRect(RoundRect(0f, 0f, sz.width, m.clipH, CornerRadius(m.corner))) }
                                alpha = dayAlpha(zoom.value)
                                // On the way back the day loses focus as it shrinks, so it dissolves instead of being swapped.
                                val soften = if (closing) (1f - zoom.value).coerceIn(0f, 1f) * 26.dp.toPx() else 0f
                                renderEffect = if (soften > 0.5f) BlurEffect(soften, soften, TileMode.Decal) else null
                                compositingStrategy = CompositingStrategy.Offscreen
                            }
                            .background(MaterialTheme.colorScheme.surfaceContainerLow),
                    ) {
                        DaySheet(
                            detail = detail, today = state.today, onOpenHabit = onOpenHabit,
                            onClose = { viewModel.closeDay() },
                            onGoToDay = { onSelectDate(detail.date); viewModel.closeCalendar(); scope.launch { scroll.animateScrollTo(0) } },
                        )
                    }
                    // The tile's face, riding the same shape: laid out at the tile's size and stretched to wherever the
                    // morph is, so on its last frame it is pixel-for-pixel the tile underneath.
                    val tile = dayTile
                    if (!tile.isEmpty) {
                        val face = with(density) { DpSize(tile.width.toDp(), tile.height.toDp()) }
                        var areaSize by remember { mutableStateOf(IntSize.Zero) }
                        Box(Modifier.matchParentSize().onSizeChanged { areaSize = it }) {
                            Box(
                                Modifier
                                    .size(face)
                                    .align(Alignment.TopStart)
                                    .graphicsLayer {
                                        val a = maxOf(skyAlpha(zoom.value), markAlpha(zoom.value))
                                        val m = morph(areaSize.width.toFloat(), areaSize.height.toFloat())
                                        if (m == null || a <= 0f) { alpha = 0f; return@graphicsLayer }
                                        transformOrigin = TransformOrigin(0f, 0f)
                                        translationX = m.dx
                                        translationY = m.dy
                                        scaleX = m.visW / tile.width
                                        scaleY = m.visH / tile.height
                                        alpha = a
                                    },
                            ) {
                                DayTileFace(detail, today = state.today, selected = dash.selectedDate, skyAlpha = { skyAlpha(zoom.value) }, markAlpha = { markAlpha(zoom.value) })
                            }
                        }
                    }
                }
            }
        }
    }
}

private class Morph(val scale: Float, val clipH: Float, val corner: Float, val dx: Float, val dy: Float, val visW: Float, val visH: Float)

private fun smoothstep(from: Float, to: Float, x: Float): Float {
    val t = ((x - from) / (to - from)).coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

/** A day tile's face (sky, ring, date) on its own, for the morph to land on. Kept in step with [SkyMonthGrid]. */
@Composable
private fun DayTileFace(detail: DayDetail, today: LocalDate, selected: LocalDate, skyAlpha: () -> Float, markAlpha: () -> Float) {
    val shape = RoundedCornerShape(10.dp)
    val isToday = detail.date == today
    // The parent layer fades as a whole by the larger of the two; these split it so the ring and date can lag the sky.
    val total = { maxOf(skyAlpha(), markAlpha()).coerceAtLeast(0.001f) }
    Box(Modifier.fillMaxSize()) {
        SkyTile(
            progress = detail.progress, future = false, shape = shape,
            modifier = Modifier.fillMaxSize().graphicsLayer { alpha = (skyAlpha() / total()).coerceIn(0f, 1f) }.clip(shape),
        )
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = (markAlpha() / total()).coerceIn(0f, 1f) }
                .then(
                    if (detail.date == selected) Modifier.border(2.dp, if (LocalIsDark.current) Color.White else MaterialTheme.colorScheme.primary, shape)
                    else if (isToday) Modifier.border(1.5.dp, Color.White.copy(alpha = 0.55f), shape) else Modifier,
                ),
        )
        Text(
            detail.date.dayOfMonth.toString(),
            style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
            fontWeight = if (isToday) FontWeight.ExtraBold else FontWeight.SemiBold,
            color = Color.White,
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 5.dp).graphicsLayer { alpha = (markAlpha() / total()).coerceIn(0f, 1f) },
        )
    }
}

/** `✓ Completed`, `2 to go` or `Rest day`, large on the sky above the progress pill. */
@Composable
private fun SkyStatus(done: Int, total: Int, modifier: Modifier = Modifier) {
    val complete = total > 0 && done >= total
    val kind = when { total == 0 -> 0; complete -> 2; else -> 1 }
    // The count rolls as habits get done; switching to "Completed" rises in, with the check, once.
    AnimatedContent(
        targetState = kind,
        transitionSpec = {
            (fadeIn(tween(260, delayMillis = 60)) + scaleIn(tween(420, easing = CubicBezierEasing(0.16f, 1f, 0.3f, 1f)), initialScale = 0.92f)) togetherWith
                fadeOut(tween(140))
        },
        modifier = modifier,
        label = "skyStatus",
    ) { k ->
        Row(verticalAlignment = Alignment.CenterVertically) {
            val style = MaterialTheme.typography.headlineMedium
            when (k) {
                0 -> Text("Rest day", style = style, color = Color.White)
                2 -> {
                    Icon(Icons.Rounded.CheckCircle, null, tint = Color.White.copy(alpha = 0.85f), modifier = Modifier.size(28.dp))
                    Spacer(Modifier.width(10.dp))
                    Text("Completed", style = style, color = Color.White)
                }
                else -> {
                    RollingText("${(total - done).coerceAtLeast(0)}", style = style, color = Color.White)
                    Text(" to go", style = style, color = Color.White)
                }
            }
        }
    }
}

@Composable
private fun SheetHeader(title: String, dash: DashboardState, viewModel: HistoryViewModel) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
        Spacer(Modifier.width(40.dp))
        Text(title, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
        IconButton(
            onClick = { viewModel.closeSheet() },
            colors = IconButtonDefaults.iconButtonColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
            modifier = Modifier.size(40.dp),
        ) { Icon(Icons.Rounded.Close, contentDescription = "Close", modifier = Modifier.size(20.dp)) }
    }
    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = { viewModel.shiftSheetYear(-1) }) { Icon(Icons.Rounded.ChevronLeft, contentDescription = "Previous year") }
        Text("${dash.sheetYear}", style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
        IconButton(onClick = { viewModel.shiftSheetYear(1) }, enabled = dash.canGoNextYear) { Icon(Icons.Rounded.ChevronRight, contentDescription = "Next year") }
    }
}

@Composable
private fun MonthProgressSheet(dash: DashboardState, viewModel: HistoryViewModel) {
    val dark = LocalIsDark.current
    val positiveColor = positiveDeltaColor(dark)
    val monthName = Month.of(dash.sheetMonth).getDisplayName(TextStyle.FULL, Locale.getDefault())
    val value = dash.yearMonthly.getOrNull(dash.sheetMonth - 1)
    Column(Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = 32.dp)) {
        SheetHeader("Month Progress", dash, viewModel)
        MonthLineChart(
            values = dash.yearMonthly, selected = dash.sheetMonth - 1, onSelect = { viewModel.setSheetMonth(it + 1) },
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
        )
        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(monthName, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            if (value != null) {
                val lvlColor = levelColor(value, dark)
                Text("${(value * 100).roundToInt()}%", style = MaterialTheme.typography.titleMedium, color = lvlColor)
                Spacer(Modifier.width(6.dp))
                Text(completionLevel(value), style = MaterialTheme.typography.bodyMedium, color = lvlColor)
            } else {
                Text("No data", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(top = 8.dp, bottom = 4.dp)) {
            Text("HABIT", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
            Text("PROGRESS", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.fillMaxWidth().height(1.dp).padding(horizontal = 20.dp).border(0.5.dp, MaterialTheme.colorScheme.outlineVariant))
        if (dash.monthRows.isEmpty()) {
            Text("Nothing to show for this month.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(20.dp))
        }
        dash.monthRows.forEach { row ->
            Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
                IconBadge(HabitIcons[row.habit.icon], HabitColors.of(row.habit.colorIndex), size = 34.dp, iconSize = 18.dp)
                Spacer(Modifier.width(14.dp))
                Text(row.habit.name, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f), maxLines = 1)
                Column(horizontalAlignment = Alignment.End) {
                    Text("${row.percent}%", style = MaterialTheme.typography.titleMedium)
                    row.delta?.let { d ->
                        val up = d >= 0
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                if (d == 0) "—" else "${if (up) "+" else ""}$d%",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (d == 0) MaterialTheme.colorScheme.onSurfaceVariant else if (up) positiveColor else MaterialTheme.colorScheme.error,
                            )
                            if (d != 0) Icon(if (up) Icons.Rounded.NorthEast else Icons.Rounded.SouthEast, null, tint = if (up) positiveColor else MaterialTheme.colorScheme.error, modifier = Modifier.size(11.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TopHabitSheet(dash: DashboardState, viewModel: HistoryViewModel) {
    val monthName = Month.of(dash.sheetMonth).getDisplayName(TextStyle.FULL, Locale.getDefault())
    Column(Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = 32.dp)) {
        SheetHeader("Top Habit", dash, viewModel)
        Spacer(Modifier.height(12.dp))
        FlameBarChart(
            days = dash.topByMonth, selected = dash.sheetMonth - 1, onSelect = { viewModel.setSheetMonth(it + 1) },
            modifier = Modifier.padding(horizontal = 20.dp),
        )
        Text(monthName, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp))
        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 4.dp)) {
            Text("#", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(30.dp))
            Text("HABIT", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
            Text("DAYS", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.fillMaxWidth().height(1.dp).padding(horizontal = 20.dp).border(0.5.dp, MaterialTheme.colorScheme.outlineVariant))
        if (dash.topRows.isEmpty()) {
            Text("No completed days this month.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(20.dp))
        }
        dash.topRows.forEachIndexed { i, row ->
            Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("${i + 1}", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(30.dp))
                IconBadge(HabitIcons[row.habit.icon], HabitColors.of(row.habit.colorIndex), size = 34.dp, iconSize = 18.dp)
                Spacer(Modifier.width(14.dp))
                Text(row.habit.name, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f), maxLines = 1)
                Text("${row.days}", style = MaterialTheme.typography.titleMedium)
            }
        }
    }
}

/**
 * Every month as a grid of tiny skies, newest at the bottom like a photo library, scrolled to this month on open.
 * Tap a past day to see its sky.
 */
@Composable
private fun SkyCalendarSheet(dash: DashboardState, weekStart: DayOfWeek, today: LocalDate, onClose: () -> Unit, onOpenDay: (LocalDate, Rect) -> Unit) {
    val listState = rememberLazyListState()
    val months = dash.calendarMonths
    LaunchedEffect(months.size) { if (months.isNotEmpty()) listState.scrollToItem(months.lastIndex) }
    Column(Modifier.fillMaxHeight(0.92f)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
            Spacer(Modifier.width(40.dp))
            Text("Your skies", style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
            IconButton(
                onClick = onClose,
                colors = IconButtonDefaults.iconButtonColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                modifier = Modifier.size(40.dp),
            ) { Icon(Icons.Rounded.Close, contentDescription = "Close", modifier = Modifier.size(20.dp)) }
        }
        // Weekday initials stay pinned while the months scroll under them.
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(top = 14.dp, bottom = 6.dp)) {
            (0 until 7).forEach { i ->
                Text(
                    weekStart.plus(i.toLong()).getDisplayName(TextStyle.NARROW, Locale.getDefault()),
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center, modifier = Modifier.weight(1f),
                )
            }
        }
        LazyColumn(state = listState, contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 32.dp), modifier = Modifier.navigationBarsPadding()) {
            items(months, key = { it.month.toString() }) { m -> SkyMonthGrid(m, weekStart, today, dash.selectedDate, onOpenDay) }
        }
    }
}

/** Where a tile or sheet sits on screen, kept outside state so layout passes don't recompose anything. */
/** About how big a day tile is next to the open day sheet. */ const val TileScale = 0.13f

private class TileSpot {
    var coords: LayoutCoordinates? = null
    fun bounds(): Rect = coords?.takeIf { it.isAttached }?.let { Rect(it.positionInRoot(), Size(it.size.width.toFloat(), it.size.height.toFloat())) } ?: Rect.Zero
}

@Composable
private fun SkyMonthGrid(m: SkyMonth, weekStart: DayOfWeek, today: LocalDate, selected: LocalDate, onOpenDay: (LocalDate, Rect) -> Unit) {
    val counted = m.days.filter { !it.isFuture && (m.firstActive == null || !it.date.isBefore(m.firstActive)) }
    val avg = if (counted.isEmpty()) null else counted.map { it.progress }.average().toFloat()
    Column(Modifier.padding(top = 18.dp)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 8.dp), verticalAlignment = Alignment.Bottom) {
            Text(
                m.month.month.getDisplayName(TextStyle.FULL, Locale.getDefault()) + if (m.month.year != today.year) " ${m.month.year}" else "",
                style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f),
            )
            if (avg != null) Text(
                "${(avg * 100).roundToInt()}% avg",
                style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        val lead = ((m.month.atDay(1).dayOfWeek.value - weekStart.value) + 7) % 7
        val cells: List<DashDay?> = List(lead) { null } + m.days
        cells.chunked(7).forEach { week ->
            Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                (0 until 7).forEach { i ->
                    val d = week.getOrNull(i)
                    Box(Modifier.weight(1f).aspectRatio(0.82f), contentAlignment = Alignment.Center) {
                        if (d != null) {
                            val beforeStart = m.firstActive != null && d.date.isBefore(m.firstActive)
                            val shape = RoundedCornerShape(10.dp)
                            val where = remember { TileSpot() }
                            SkyTile(
                                progress = d.progress, future = d.isFuture || beforeStart, shape = shape,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .then(
                                        if (d.date == selected) Modifier.border(2.dp, if (LocalIsDark.current) Color.White else MaterialTheme.colorScheme.primary, shape)
                                        else if (d.isToday) Modifier.border(1.5.dp, Color.White.copy(alpha = 0.55f), shape) else Modifier,
                                    )
                                    .onGloballyPositioned { where.coords = it }
                                    .clip(shape)
                                    .clickable(enabled = !d.isFuture) { onOpenDay(d.date, where.bounds()) },
                            )
                            Text(
                                d.date.dayOfMonth.toString(),
                                style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                                fontWeight = if (d.isToday) FontWeight.ExtraBold else FontWeight.SemiBold,
                                color = if (d.isFuture || beforeStart) MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f) else Color.White,
                                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 5.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

/** One day: its sky with the sun where it got to, Completed / Progress / Incomplete on the glass, then each habit. */
@Composable
private fun DaySheet(detail: DayDetail, today: LocalDate, onOpenHabit: (Long) -> Unit, onClose: () -> Unit, onGoToDay: () -> Unit) {
    // The sky holds still until the zoom has landed, so the zoom moves a finished picture instead of redrawing it.
    val sky = rememberSkyState(detail.progress, detail.date, riseFromZero = true, startDelayMs = 420)
    val backdrop = rememberBackdrop()
    val bright = detail.progress >= 0.75f
    val ink = if (bright) Color(0xFF2F64B4) else Color.White
    val title = when (detail.date) {
        today -> "Today"
        today.minusDays(1) -> "Yesterday"
        else -> detail.date.format(DateTimeFormatter.ofPattern("EEEE"))
    }
    // Follow-through: once the day has landed, the glass figures and the habits settle up into place together.
    val reveal = remember { Animatable(0f) }
    LaunchedEffect(Unit) { reveal.animateTo(1f, tween(560, delayMillis = 170, easing = Settle)) }
    val rise = with(LocalDensity.current) { 26.dp.toPx() }
    Column(Modifier.fillMaxHeight(0.92f)) { // same height as the grid, so the zoom's origin lines up both ways
        Box(Modifier.fillMaxWidth().height(330.dp).clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))) {
            Box(Modifier.fillMaxSize().backdropSource(backdrop)) {
                SkyScene(state = sky, hillFraction = 0.16f, modifier = Modifier.fillMaxSize(), hills = false)
            }
            Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).padding(start = 4.dp)) {
                    Text(title, style = MaterialTheme.typography.titleLarge, color = Color.White)
                    Text(detail.date.format(DateTimeFormatter.ofPattern("d MMMM yyyy")), style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.8f))
                }
                GlassCircleButton(Icons.Rounded.Close, "Close", onClose)
            }
            Row(
                Modifier
                    .align(Alignment.BottomCenter)
                    .padding(16.dp)
                    .fillMaxWidth()
                    .graphicsLayer { val r = reveal.value; alpha = r; translationY = (1f - r) * rise }
                    .frosted(backdrop, Color.White.copy(alpha = 0.16f), RoundedCornerShape(22.dp))
                    .liquidGlass(RoundedCornerShape(22.dp))
                    .padding(vertical = 14.dp),
            ) {
                DayFigure("Completed", "${detail.done}", ink, Modifier.weight(1f))
                DayFigure("Progress", "${(detail.progress * 100).roundToInt()}%", ink, Modifier.weight(1f))
                DayFigure("Incomplete", "${(detail.total - detail.done).coerceAtLeast(0)}", ink, Modifier.weight(1f))
            }
        }
        Column(Modifier.weight(1f).graphicsLayer { val r = reveal.value; alpha = r; translationY = (1f - r) * rise * 1.4f }.verticalScroll(rememberScrollState()).navigationBarsPadding().padding(16.dp)) {
            if (detail.rows.isEmpty()) {
                Text("Nothing was due this day.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(8.dp))
            }
            detail.rows.forEachIndexed { i, row ->
                val c = HabitColors.of(row.habit.colorIndex)
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(MaterialTheme.shapes.medium)
                        .clickable { onOpenHabit(row.habit.id) }
                        .padding(horizontal = 8.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconBadge(HabitIcons[row.habit.icon], c, size = 38.dp, iconSize = 20.dp)
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(row.habit.name, style = MaterialTheme.typography.titleSmall, maxLines = 1)
                        Text(row.status, style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"), color = if (row.completed) c else MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (row.completed) Icon(Icons.Rounded.CheckCircle, "Completed", tint = c, modifier = Modifier.size(24.dp))
                    else Box(
                        Modifier.size(22.dp).border(2.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape),
                    )
                }
            }
            if (detail.date != today) {
                Spacer(Modifier.height(12.dp))
                Text(
                    "Go to this day",
                    style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().clip(CircleShape).clickable(onClick = onGoToDay).padding(vertical = 12.dp),
                )
            }
        }
    }
}

@Composable
private fun DayFigure(label: String, value: String, ink: Color, modifier: Modifier = Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, style = MaterialTheme.typography.headlineSmall.copy(fontFeatureSettings = "tnum"), color = ink)
        Text(label, style = MaterialTheme.typography.labelMedium, color = ink.copy(alpha = 0.85f))
    }
}

@Composable
private fun Leaderboard(state: HistoryUiState, viewModel: HistoryViewModel, onOpenHabit: (Long) -> Unit) {
    SectionTitle("Leaderboard")
    Spacer(Modifier.height(10.dp))
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        LeaderboardMode.entries.forEachIndexed { i, m ->
            SegmentedButton(selected = state.mode == m, onClick = { viewModel.setMode(m) }, shape = SegmentedButtonDefaults.itemShape(i, LeaderboardMode.entries.size), icon = {}) { Text(m.label) }
        }
    }
    Spacer(Modifier.height(10.dp))
    GlowCard {
        Column {
            if (state.leaderboard.isEmpty()) {
                Text("Your habits will rank here.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(16.dp))
            }
            state.leaderboard.forEachIndexed { i, e ->
                Row(
                    Modifier.fillMaxWidth().clickable { onOpenHabit(e.habit.id) }.padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.width(28.dp), contentAlignment = Alignment.Center) {
                        if (i < 3) Icon(Icons.Rounded.EmojiEvents, contentDescription = null, tint = listOf(Color(0xFFFFC14D), Color(0xFFB8BCC8), Color(0xFFCD8A55))[i], modifier = Modifier.size(20.dp))
                        else Text("${i + 1}", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Spacer(Modifier.width(8.dp))
                    IconBadge(HabitIcons[e.habit.icon], HabitColors.of(e.habit.colorIndex), size = 36.dp, iconSize = 18.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(e.habit.name, style = MaterialTheme.typography.titleSmall)
                        if (e.habit.archived) Text("Hall of Fame", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.tertiary)
                    }
                    val value = if (state.mode == LeaderboardMode.STREAK) countLabel(e.bestStreak, e.unit) else countLabel(e.totalDays, "days")
                    Text(value, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                }
            }
        }
    }
}
