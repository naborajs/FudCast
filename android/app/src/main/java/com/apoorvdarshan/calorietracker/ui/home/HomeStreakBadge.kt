package com.apoorvdarshan.calorietracker.ui.home

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.models.FoodEntry
import java.time.LocalDate
import java.time.ZoneId

data class StreakSummary(
    val currentDays: Int,
    val longestDays: Int,
    val loggedToday: Boolean
)

/**
 * Pure, JVM-testable logging streak calculator.
 *
 * A streak stays alive on the morning of a new day (when today has no logs yet) as long as
 * yesterday was logged. Future-dated planned entries are excluded.
 */
object HomeStreakCalculator {
    fun computeStreak(
        entries: List<FoodEntry>,
        today: LocalDate = LocalDate.now(),
        zoneId: ZoneId = ZoneId.systemDefault()
    ): StreakSummary {
        if (entries.isEmpty()) {
            return StreakSummary(currentDays = 0, longestDays = 0, loggedToday = false)
        }

        val loggedDates = entries
            .asSequence()
            .map { it.timestamp.atZone(zoneId).toLocalDate() }
            .filter { !it.isAfter(today) }
            .toSortedSet()

        if (loggedDates.isEmpty()) {
            return StreakSummary(currentDays = 0, longestDays = 0, loggedToday = false)
        }

        val loggedToday = today in loggedDates
        val anchor = if (loggedToday) today else today.minusDays(1)

        var currentDays = 0
        var cursor = anchor
        while (cursor in loggedDates) {
            currentDays++
            cursor = cursor.minusDays(1)
        }

        var longestDays = 0
        var run = 0
        var previousDate: LocalDate? = null
        for (date in loggedDates) {
            run = if (previousDate != null && previousDate.plusDays(1) == date) {
                run + 1
            } else {
                1
            }
            if (run > longestDays) longestDays = run
            previousDate = date
        }

        return StreakSummary(
            currentDays = currentDays,
            longestDays = longestDays,
            loggedToday = loggedToday
        )
    }
}

private val StreakAccentOrange = Color(0xFFFF6400)
private val StreakPillLight = Color(0xFFEFEFED)
private val StreakInkLight = Color(0xFF1C1C1C)
private val StreakPillDark = Color(0xFF232325)
private val StreakInkDark = Color(0xFFF5F5F4)

/**
 * Minimalist Sana-styled streak pill for the Home header.
 */
@Composable
fun HomeStreakBadge(
    streak: StreakSummary,
    modifier: Modifier = Modifier
) {
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val isActive = streak.currentDays > 0
    val containerColor = if (isDark) StreakPillDark else StreakPillLight
    val textColor = when {
        isActive && isDark -> StreakInkDark
        isActive -> StreakInkLight
        isDark -> StreakInkDark.copy(alpha = 0.6f)
        else -> StreakInkLight.copy(alpha = 0.58f)
    }
    val borderColor = if (isActive) {
        StreakAccentOrange.copy(alpha = if (isDark) 0.34f else 0.24f)
    } else {
        textColor.copy(alpha = 0.14f)
    }
    val dotColor = when {
        isActive && streak.loggedToday -> StreakAccentOrange
        isActive -> StreakAccentOrange.copy(alpha = 0.72f)
        else -> textColor.copy(alpha = 0.35f)
    }
    val label = if (isActive) {
        stringResource(R.string.home_streak_days, streak.currentDays)
    } else {
        stringResource(R.string.home_streak_start)
    }

    Row(
        modifier = modifier
            .clip(RoundedCornerShape(32.dp))
            .background(containerColor)
            .border(1.dp, borderColor, RoundedCornerShape(32.dp))
            .padding(horizontal = 12.dp, vertical = 6.dp)
            .semantics(mergeDescendants = true) {
                contentDescription = label
            },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        Box(
            modifier = Modifier
                .size(if (isActive) 8.dp else 7.dp)
                .clip(CircleShape)
                .background(dotColor)
        )
        AnimatedContent(
            targetState = streak.currentDays,
            transitionSpec = {
                (slideInVertically { height -> height / 2 } + fadeIn()) togetherWith
                    (slideOutVertically { height -> -height / 2 } + fadeOut())
            },
            label = "home_streak_count"
        ) { days ->
            val animatedLabel = if (days > 0) {
                stringResource(R.string.home_streak_days, days)
            } else {
                stringResource(R.string.home_streak_start)
            }
            Text(
                text = animatedLabel,
                fontSize = 13.sp,
                lineHeight = 16.sp,
                fontWeight = if (days > 0) FontWeight.SemiBold else FontWeight.Medium,
                color = textColor,
                maxLines = 1,
                style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum")
            )
        }
    }
}
