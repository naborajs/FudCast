package com.apoorvdarshan.calorietracker.ui.home

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apoorvdarshan.calorietracker.models.BodyFatEntry
import com.apoorvdarshan.calorietracker.models.FoodEntry
import com.apoorvdarshan.calorietracker.models.WeightEntry
import com.apoorvdarshan.calorietracker.models.WorkoutSession
import com.apoorvdarshan.calorietracker.ui.components.energyText
import com.apoorvdarshan.calorietracker.ui.theme.AppColors
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.time.temporal.WeekFields
import java.util.Locale
import kotlin.math.roundToInt

enum class YearCellKind {
    PADDING,
    BEFORE_START,
    LOGGED,
    MISSED_AFTER_START,
    TODAY_PENDING,
    FUTURE
}

data class YearCell(val date: LocalDate?, val kind: YearCellKind)

data class YearProgressSnapshot(
    val year: Int,
    val dayOfYear: Int,
    val totalDays: Int,
    val daysLeft: Int,
    val yearPercent: Float,
    val startDate: LocalDate,
    val daysSinceStart: Int,
    val loggedThisYear: Int,
    val missedSinceStart: Int,
    val totalLoggedAllTime: Int,
    val weeks: List<List<YearCell>>
)

/**
 * Pure JVM calculator for the GitHub-style annual progress & consistency grid.
 * Handles leap years (365/366), year rollovers, and honest logged-vs-missed tracking
 * starting from the user's very first recorded day.
 */
object YearProgressCalculator {

    fun compute(
        loggedDates: Set<LocalDate>,
        today: LocalDate = LocalDate.now()
    ): YearProgressSnapshot {
        val year = today.year
        val totalDays = today.lengthOfYear()
        val dayOfYear = today.dayOfYear
        val daysLeft = (totalDays - dayOfYear).coerceAtLeast(0)
        val yearPercent = (dayOfYear.toFloat() / totalDays.toFloat()).coerceIn(0f, 1f)

        val validLogged = loggedDates.filter { !it.isAfter(today) }.toSet()
        val startDate = validLogged.minOrNull() ?: today
        val daysSinceStart = (ChronoUnit.DAYS.between(startDate, today).toInt() + 1).coerceAtLeast(1)

        val jan1 = LocalDate.of(year, 1, 1)
        val dec31 = LocalDate.of(year, 12, 31)

        val loggedThisYear = validLogged.count { it.year == year }
        var missedSinceStart = 0
        var cursor = startDate
        while (cursor.isBefore(today)) {
            if (cursor !in validLogged) missedSinceStart++
            cursor = cursor.plusDays(1)
        }

        val leadingEmpty = jan1.dayOfWeek.value % 7
        val flat = mutableListOf<YearCell>()
        repeat(leadingEmpty) { flat.add(YearCell(null, YearCellKind.PADDING)) }

        var d = jan1
        while (!d.isAfter(dec31)) {
            val kind = when {
                d.isAfter(today) -> YearCellKind.FUTURE
                d in validLogged -> YearCellKind.LOGGED
                d == today -> YearCellKind.TODAY_PENDING
                d.isBefore(startDate) -> YearCellKind.BEFORE_START
                else -> YearCellKind.MISSED_AFTER_START
            }
            flat.add(YearCell(d, kind))
            d = d.plusDays(1)
        }
        while (flat.size % 7 != 0) {
            flat.add(YearCell(null, YearCellKind.PADDING))
        }

        return YearProgressSnapshot(
            year = year,
            dayOfYear = dayOfYear,
            totalDays = totalDays,
            daysLeft = daysLeft,
            yearPercent = yearPercent,
            startDate = startDate,
            daysSinceStart = daysSinceStart,
            loggedThisYear = loggedThisYear,
            missedSinceStart = missedSinceStart,
            totalLoggedAllTime = validLogged.size,
            weeks = flat.chunked(7)
        )
    }
}

/**
 * Interactive frosted monochrome glass card showing the annual progress bar and
 * GitHub-style heatmap. Tapping opens a detailed summary sheet with calories eaten,
 * protein eaten, workouts burned, weight/body-fat changes, and a weekly feel check-in.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeYearProgressCard(
    loggedDates: Set<LocalDate>,
    allEntries: List<FoodEntry> = emptyList(),
    workoutSessions: List<WorkoutSession> = emptyList(),
    weights: List<WeightEntry> = emptyList(),
    bodyFats: List<BodyFatEntry> = emptyList(),
    weightMetric: Boolean = true,
    modifier: Modifier = Modifier,
    today: LocalDate = remember { LocalDate.now() }
) {
    val snapshot = remember(loggedDates, today) {
        YearProgressCalculator.compute(loggedDates, today)
    }
    var showDetailSheet by remember { mutableStateOf(false) }

    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val cardShape = RoundedCornerShape(20.dp)
    val cardBg = MaterialTheme.colorScheme.surface.copy(alpha = if (isDark) 0.88f else 0.92f)
    val borderColor = if (isDark) MaterialTheme.colorScheme.outline else MaterialTheme.colorScheme.outlineVariant
    val ink = MaterialTheme.colorScheme.onBackground
    val muted = ink.copy(alpha = 0.58f)

    val loggedColor = if (AppColors.HasPrimaryOverride) MaterialTheme.colorScheme.primary else AppColors.AccentBlue
    val missedColor = Color(0xFFDC2626).copy(alpha = if (isDark) 0.42f else 0.30f)
    val beforeColor = if (isDark) Color.White.copy(alpha = 0.12f) else Color.Black.copy(alpha = 0.10f)
    val futureColor = if (isDark) Color.White.copy(alpha = 0.04f) else Color.Black.copy(alpha = 0.03f)
    val futureStroke = if (isDark) Color.White.copy(alpha = 0.10f) else Color.Black.copy(alpha = 0.08f)
    val todayPendingColor = AppColors.AccentOrange

    val scrollState = rememberScrollState()
    LaunchedEffect(snapshot.weeks.size) {
        if (scrollState.maxValue > 0) {
            val frac = (snapshot.dayOfYear.toFloat() / snapshot.totalDays.toFloat()).coerceIn(0f, 1f)
            scrollState.scrollTo((scrollState.maxValue * frac).toInt())
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(cardShape)
            .background(cardBg)
            .border(1.dp, borderColor, cardShape)
            .clickable(role = Role.Button) { showDetailSheet = true }
            .padding(16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Bottom
        ) {
            Column {
                Text(
                    text = "${snapshot.year} · ${snapshot.daysLeft} ${if (snapshot.daysLeft == 1) "day" else "days"} left",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = ink,
                    style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum")
                )
                Text(
                    text = "Day ${snapshot.dayOfYear} of ${snapshot.totalDays} · tap for full stats",
                    fontSize = 12.sp,
                    color = muted,
                    style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum")
                )
            }
            Text(
                text = String.format(Locale.US, "%.1f%%", snapshot.yearPercent * 100f),
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                color = AppColors.AccentOrange,
                style = MaterialTheme.typography.titleLarge.copy(fontFeatureSettings = "tnum")
            )
        }

        Spacer(Modifier.height(10.dp))

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(CircleShape)
                .background(if (isDark) Color.White.copy(alpha = 0.10f) else Color.Black.copy(alpha = 0.08f))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(snapshot.yearPercent.coerceAtLeast(0.01f))
                    .height(6.dp)
                    .clip(CircleShape)
                    .background(Brush.horizontalGradient(colors = listOf(ink, AppColors.AccentOrange)))
            )
        }

        Spacer(Modifier.height(14.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(scrollState),
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            snapshot.weeks.forEach { week ->
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    week.forEach { cell ->
                        when (cell.kind) {
                            YearCellKind.PADDING -> Spacer(Modifier.size(9.dp))
                            YearCellKind.LOGGED -> Box(
                                Modifier.size(9.dp).clip(RoundedCornerShape(2.dp)).background(loggedColor)
                            )
                            YearCellKind.TODAY_PENDING -> Box(
                                Modifier.size(9.dp).clip(RoundedCornerShape(2.dp)).background(todayPendingColor)
                            )
                            YearCellKind.MISSED_AFTER_START -> Box(
                                Modifier.size(9.dp).clip(RoundedCornerShape(2.dp)).background(missedColor)
                            )
                            YearCellKind.BEFORE_START -> Box(
                                Modifier.size(9.dp).clip(RoundedCornerShape(2.dp)).background(beforeColor)
                            )
                            YearCellKind.FUTURE -> Box(
                                Modifier
                                    .size(9.dp)
                                    .clip(RoundedCornerShape(2.dp))
                                    .background(futureColor)
                                    .border(0.5.dp, futureStroke, RoundedCornerShape(2.dp))
                            )
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(12.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            MiniLegendStat(dot = loggedColor, label = "${snapshot.loggedThisYear} logged", ink = ink)
            MiniLegendStat(dot = missedColor, label = "${snapshot.missedSinceStart} missed", ink = muted)
            MiniLegendStat(dot = todayPendingColor, label = "${snapshot.daysLeft} left", ink = ink)
        }
    }

    if (showDetailSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showDetailSheet = false },
            sheetState = sheetState,
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
            containerColor = MaterialTheme.colorScheme.background
        ) {
            YearStatsDetailContent(
                snapshot = snapshot,
                allEntries = allEntries,
                workoutSessions = workoutSessions,
                weights = weights,
                bodyFats = bodyFats,
                weightMetric = weightMetric,
                today = today,
                onClose = { showDetailSheet = false }
            )
        }
    }
}

@Composable
private fun YearStatsDetailContent(
    snapshot: YearProgressSnapshot,
    allEntries: List<FoodEntry>,
    workoutSessions: List<WorkoutSession>,
    weights: List<WeightEntry>,
    bodyFats: List<BodyFatEntry>,
    weightMetric: Boolean,
    today: LocalDate,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val locale = LocalConfiguration.current.locales[0] ?: Locale.getDefault()
    val accentColor = MaterialTheme.colorScheme.primary
    val zone = remember { ZoneId.systemDefault() }
    val yearEntries = remember(allEntries, snapshot.year) {
        allEntries.filter { it.timestamp.atZone(zone).toLocalDate().year == snapshot.year }
    }
    val totalCalories = remember(yearEntries) { yearEntries.sumOf { it.calories } }
    val totalProtein = remember(yearEntries) { yearEntries.sumOf { it.protein }.roundToInt() }
    val totalWorkoutDays = remember(workoutSessions) {
        workoutSessions.map { it.diaryDateKey }.distinct().size
    }
    val totalBurned = remember(workoutSessions) {
        workoutSessions.sumOf { it.caloriesBurned ?: 0 }
    }
    val sortedWeights = remember(weights) { weights.sortedBy { it.date } }
    val weightDeltaText = remember(sortedWeights, weightMetric) {
        if (sortedWeights.size < 2) "Log 2+ weigh-ins"
        else {
            val diffKg = sortedWeights.last().weightKg - sortedWeights.first().weightKg
            val shown = if (weightMetric) diffKg else diffKg * 2.20462
            val unit = if (weightMetric) "kg" else "lbs"
            val sign = if (shown > 0) "+" else ""
            String.format(Locale.US, "%s%.1f %s", sign, shown, unit)
        }
    }
    val sortedBf = remember(bodyFats) { bodyFats.sortedBy { it.date } }
    val bfDeltaText = remember(sortedBf) {
        if (sortedBf.size < 2) "Log 2+ checks"
        else {
            val diffPct = (sortedBf.last().bodyFatFraction - sortedBf.first().bodyFatFraction) * 100.0
            val sign = if (diffPct > 0) "+" else ""
            String.format(Locale.US, "%s%.1f%%", sign, diffPct)
        }
    }

    // Weekly reflection stored 100% locally per ISO week.
    val weekKey = remember(today) {
        val wf = WeekFields.ISO
        "${today.get(wf.weekBasedYear())}-W${today.get(wf.weekOfWeekBasedYear())}"
    }
    val prefs = remember(context) {
        context.getSharedPreferences("fudcast_weekly_checkin", Context.MODE_PRIVATE)
    }
    var reflection by remember(weekKey) {
        mutableStateOf(prefs.getString(weekKey, "").orEmpty())
    }
    var savedBanner by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
            .padding(bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text("${snapshot.year} Summary", fontSize = 22.sp, fontWeight = FontWeight.Bold)
                Text(
                    "${snapshot.daysSinceStart} days tracked since ${snapshot.startDate} · ${snapshot.daysLeft} left",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.6f)
                )
            }
            IconButton(onClick = onClose) {
                Icon(Icons.Outlined.Close, contentDescription = "Close")
            }
        }

        StatsRow("Days logged (${snapshot.year})", "${snapshot.loggedThisYear} days", accentColor)
        StatsRow("Missed since start", "${snapshot.missedSinceStart} days", MaterialTheme.colorScheme.onBackground.copy(alpha = 0.7f))
        StatsRow("Total energy logged", energyText(totalCalories), AppColors.AccentOrange)
        StatsRow("Total protein logged", String.format(locale, "%,d g", totalProtein), accentColor)
        StatsRow("Workout days recorded", "$totalWorkoutDays days", MaterialTheme.colorScheme.onBackground)
        StatsRow("Workout energy burned", energyText(totalBurned), AppColors.AccentOrange)
        StatsRow("Weight change (logged)", weightDeltaText, MaterialTheme.colorScheme.onBackground)
        StatsRow("Body fat change (logged)", bfDeltaText, MaterialTheme.colorScheme.onBackground)

        HorizontalDivider(color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.08f))

        Text("Weekly Check-In ($weekKey)", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        Text(
            "What change do you feel this week? (Energy, strength, clothes fit, mood — saved locally only.)",
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.6f)
        )
        OutlinedTextField(
            value = reflection,
            onValueChange = {
                reflection = it
                savedBanner = false
            },
            minLines = 3,
            maxLines = 5,
            placeholder = { Text("e.g. Sleeping better, pull-ups feel easier, staying consistent with protein…") },
            shape = RoundedCornerShape(14.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = accentColor,
                cursorColor = accentColor
            ),
            modifier = Modifier.fillMaxWidth()
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                if (savedBanner) "Saved privately on device" else "",
                fontSize = 12.sp,
                color = accentColor,
                fontWeight = FontWeight.Medium
            )
            TextButton(onClick = {
                prefs.edit().putString(weekKey, reflection.trim()).apply()
                savedBanner = true
            }) {
                Text("Save check-in", color = accentColor, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun StatsRow(label: String, value: String, valueColor: Color) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.onBackground.copy(alpha = 0.04f))
            .padding(horizontal = 14.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, fontSize = 14.sp, color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.8f))
        Text(
            value,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            color = valueColor,
            style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum")
        )
    }
}

@Composable
private fun MiniLegendStat(dot: Color, label: String, ink: Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(7.dp).clip(RoundedCornerShape(2.dp)).background(dot))
        Spacer(Modifier.width(5.dp))
        Text(
            text = label,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            color = ink,
            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum")
        )
    }
}
