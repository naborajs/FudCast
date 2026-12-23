package com.apoorvdarshan.calorietracker.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apoorvdarshan.calorietracker.ui.theme.AppColors
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.util.Locale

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

        // Build Sunday-top / Saturday-bottom columns like GitHub's contribution graph.
        val leadingEmpty = jan1.dayOfWeek.value % 7 // Sunday=0, Monday=1, ..., Saturday=6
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

        val weeks = flat.chunked(7)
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
            weeks = weeks
        )
    }
}

/**
 * Frosted monochrome glass card showing the year progress bar and a GitHub-style
 * contribution grid of every day in the current year.
 */
@Composable
fun HomeYearProgressCard(
    loggedDates: Set<LocalDate>,
    modifier: Modifier = Modifier,
    today: LocalDate = remember { LocalDate.now() }
) {
    val snapshot = remember(loggedDates, today) {
        YearProgressCalculator.compute(loggedDates, today)
    }
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val cardShape = RoundedCornerShape(20.dp)
    val cardBg = if (isDark) Color(0xFF0E0E10).copy(alpha = 0.88f) else Color(0xFFF3F6F2).copy(alpha = 0.92f)
    val borderColor = if (isDark) Color.White.copy(alpha = 0.12f) else Color.Black.copy(alpha = 0.08f)
    val ink = MaterialTheme.colorScheme.onBackground
    val muted = ink.copy(alpha = 0.58f)

    val loggedColor = AppColors.AccentBlue
    val missedColor = Color(0xFFDC2626).copy(alpha = if (isDark) 0.42f else 0.30f)
    val beforeColor = if (isDark) Color.White.copy(alpha = 0.12f) else Color.Black.copy(alpha = 0.10f)
    val futureColor = if (isDark) Color.White.copy(alpha = 0.04f) else Color.Black.copy(alpha = 0.03f)
    val futureStroke = if (isDark) Color.White.copy(alpha = 0.10f) else Color.Black.copy(alpha = 0.08f)
    val todayPendingColor = AppColors.AccentOrange

    val scrollState = rememberScrollState()
    LaunchedEffect(snapshot.weeks.size) {
        // Auto-focus toward the current week on first display.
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
            .padding(16.dp)
    ) {
        // Header: Year + Days Left + % elapsed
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
                    text = "Day ${snapshot.dayOfYear} of ${snapshot.totalDays} · make every day count",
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

        // Sleek full-width annual progress bar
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
                    .background(
                        Brush.horizontalGradient(
                            colors = listOf(ink, AppColors.AccentOrange)
                        )
                    )
            )
        }

        Spacer(Modifier.height(14.dp))

        // GitHub-style 53-week x 7-day heatmap grid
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

        // Footer stats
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
