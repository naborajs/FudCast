package com.apoorvdarshan.calorietracker.ui.progress

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FitnessCenter
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apoorvdarshan.calorietracker.AppContainer
import com.apoorvdarshan.calorietracker.ui.components.AppCard
import com.apoorvdarshan.calorietracker.ui.components.AppLayout
import com.apoorvdarshan.calorietracker.ui.home.HomeStreakCalculator
import com.apoorvdarshan.calorietracker.ui.navigation.BottomNavScrollPadding
import com.apoorvdarshan.calorietracker.ui.theme.AppColors
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.roundToInt

/**
 * 100% local, privacy-first FudCast Weekly Focus dashboard.
 * Replaces the upstream remote leaderboard: zero account, zero external server calls.
 */
@Composable
internal fun WeeklyChallengeScreen(container: AppContainer, topInset: Dp = 0.dp) {
    val zoneId = remember { ZoneId.systemDefault() }
    val today = remember { LocalDate.now(zoneId) }
    val weekStart = remember(today) { today.minusDays(6) }

    val foodEntries by container.foodRepository.entries.collectAsState(initial = emptyList())
    val waterEntries by container.waterRepository.entries.collectAsState(initial = emptyList())
    val workoutState by container.workoutRepository.state.collectAsState(
        initial = com.apoorvdarshan.calorietracker.models.WorkoutPersistedState()
    )
    val profile by container.profileRepository.profile.collectAsState(initial = null)
    val waterGoalMl by container.prefs.waterDailyGoalMl.collectAsState(initial = 2000)

    val streak = remember(foodEntries, today, zoneId) {
        HomeStreakCalculator.computeStreak(foodEntries, today, zoneId)
    }

    val loggedDays = remember(foodEntries, weekStart, today, zoneId) {
        foodEntries.map { it.timestamp.atZone(zoneId).toLocalDate() }
            .filter { !it.isBefore(weekStart) && !it.isAfter(today) }
            .toSet().size
    }

    val proteinGoal = profile?.effectiveProtein ?: 100
    val proteinHitDays = remember(foodEntries, proteinGoal, weekStart, today, zoneId) {
        foodEntries.groupBy { it.timestamp.atZone(zoneId).toLocalDate() }
            .count { (date, items) ->
                !date.isBefore(weekStart) && !date.isAfter(today) &&
                    items.sumOf { it.protein } >= proteinGoal * 0.9
            }
    }

    val hydrationHitDays = remember(waterEntries, waterGoalMl, weekStart, today, zoneId) {
        val target = (waterGoalMl.takeIf { it > 0 } ?: 2000) * 0.8
        waterEntries.groupBy { it.date.atZone(zoneId).toLocalDate() }
            .count { (date, items) ->
                !date.isBefore(weekStart) && !date.isAfter(today) &&
                    items.sumOf { it.milliliters } >= target
            }
    }

    val workoutDays = remember(workoutState.completedSessions, weekStart, today, zoneId) {
        workoutState.completedSessions
            .map { it.completedAt.atZone(zoneId).toLocalDate() }
            .filter { !it.isBefore(weekStart) && !it.isAfter(today) }
            .toSet().size
    }

    val score = remember(loggedDays, proteinHitDays, hydrationHitDays, workoutDays) {
        val mealPts = (loggedDays / 7f) * 35f
        val proteinPts = (proteinHitDays / 5f).coerceAtMost(1f) * 30f
        val waterPts = (hydrationHitDays / 5f).coerceAtMost(1f) * 15f
        val workoutPts = (workoutDays / 4f).coerceAtMost(1f) * 20f
        (mealPts + proteinPts + waterPts + workoutPts).roundToInt().coerceIn(0, 100)
    }

    val scoreProgress by animateFloatAsState(
        targetValue = score / 100f,
        animationSpec = spring(dampingRatio = 0.78f, stiffness = 260f),
        label = "weekly-focus-score"
    )

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(
            start = AppLayout.SideMargin,
            end = AppLayout.SideMargin,
            top = topInset + 16.dp,
            bottom = BottomNavScrollPadding
        ),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "Weekly Focus",
                    fontSize = 30.sp,
                    lineHeight = 34.sp,
                    fontWeight = FontWeight(500),
                    letterSpacing = (-0.6).sp,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = "Your last 7 days — calculated privately on this device.",
                    fontSize = 14.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        item {
            AppCard(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "FOCUS SCORE",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = 0.8.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(
                            verticalAlignment = Alignment.Bottom,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = "$score",
                                fontSize = 44.sp,
                                lineHeight = 46.sp,
                                fontWeight = FontWeight(500),
                                letterSpacing = (-1.0).sp,
                                color = if (score >= 80) AppColors.AccentBlue else AppColors.AccentOrange
                            )
                            Text(
                                text = "/ 100",
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(bottom = 7.dp)
                            )
                        }
                    }

                    Column(
                        horizontalAlignment = Alignment.End,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        MiniFocusPill(
                            label = "${streak.currentDays}d streak",
                            accent = AppColors.AccentOrange
                        )
                        MiniFocusPill(
                            label = "Best ${streak.longestDays}d",
                            accent = AppColors.AccentBlue
                        )
                    }
                }

                FocusProgressTrack(
                    progress = scoreProgress,
                    accent = if (score >= 80) AppColors.AccentBlue else AppColors.AccentOrange,
                    height = 8.dp
                )
            }
        }

        item {
            FocusMilestoneCard(
                icon = Icons.Rounded.LocalFireDepartment,
                title = "Daily Logging",
                subtitle = "Keep your diary moving every day",
                valueLabel = "$loggedDays / 7 days",
                progress = (loggedDays / 7f).coerceIn(0f, 1f),
                accent = AppColors.AccentOrange
            )
        }

        item {
            FocusMilestoneCard(
                icon = Icons.Rounded.Verified,
                title = "Protein Target",
                subtitle = "Hit 90%+ of ${proteinGoal}g protein",
                valueLabel = "$proteinHitDays / 5 days",
                progress = (proteinHitDays / 5f).coerceIn(0f, 1f),
                accent = AppColors.AccentBlue
            )
        }

        item {
            FocusMilestoneCard(
                icon = Icons.Rounded.WaterDrop,
                title = "Hydration",
                subtitle = "Reach 80%+ of your daily water goal",
                valueLabel = "$hydrationHitDays / 5 days",
                progress = (hydrationHitDays / 5f).coerceIn(0f, 1f),
                accent = AppColors.AccentBlue
            )
        }

        item {
            FocusMilestoneCard(
                icon = Icons.Rounded.FitnessCenter,
                title = "Workouts",
                subtitle = "Stay consistent with home or gym training",
                valueLabel = "$workoutDays / 4 days",
                progress = (workoutDays / 4f).coerceIn(0f, 1f),
                accent = AppColors.AccentOrange
            )
        }

        item {
            AppCard {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Rounded.Lock,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "Private by default",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "No public leaderboards, no Supabase or external challenge server. Everything here stays on your phone.",
                            fontSize = 13.sp,
                            lineHeight = 18.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FocusMilestoneCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    valueLabel: String,
    progress: Float,
    accent: Color
) {
    val animated by animateFloatAsState(
        targetValue = progress.coerceIn(0f, 1f),
        animationSpec = spring(dampingRatio = 0.8f, stiffness = 280f),
        label = "focus-milestone-$title"
    )
    AppCard(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(accent.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(20.dp))
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = title,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = subtitle,
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Text(
                text = valueLabel,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (progress >= 1f) accent else MaterialTheme.colorScheme.onSurface
            )
        }
        FocusProgressTrack(progress = animated, accent = accent, height = 6.dp)
    }
}

@Composable
private fun FocusProgressTrack(progress: Float, accent: Color, height: Dp) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(height)
            .clip(RoundedCornerShape(999.dp))
            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f))
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(progress.coerceIn(0f, 1f))
                .fillMaxHeight()
                .clip(RoundedCornerShape(999.dp))
                .background(accent)
        )
    }
}

@Composable
private fun MiniFocusPill(label: String, accent: Color) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(accent.copy(alpha = 0.12f))
            .padding(horizontal = 10.dp, vertical = 5.dp)
    ) {
        Text(
            text = label,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = accent
        )
    }
}

/**
 * Compatibility shims retained for existing helper/preview files after replacing the remote
 * Weekly Challenge leaderboard with the local-only Weekly Focus dashboard.
 */
internal data class WeeklyChallengeActions(
    val refresh: () -> Unit = {},
    val dismissError: () -> Unit = {},
    val showLastWeek: (Boolean) -> Unit = {},
    val selectCategory: (com.apoorvdarshan.calorietracker.models.WeeklyChallengeCategory) -> Unit = {},
    val selectPage: (Int) -> Unit = {},
    val retryPage: () -> Unit = {},
    val togglePoints: () -> Unit = {},
    val countHealthWorkouts: (Boolean) -> Unit = {},
    val turnOnWater: () -> Unit = {},
    val join: () -> Unit = {},
    val edit: () -> Unit = {},
    val leave: () -> Unit = {},
    val manageBlocked: () -> Unit = {},
    val report: (com.apoorvdarshan.calorietracker.models.WeeklyChallengeLeaderboardRow) -> Unit = {},
    val block: (com.apoorvdarshan.calorietracker.models.WeeklyChallengeLeaderboardRow) -> Unit = {},
    val retryDeletion: () -> Unit = {}
)

@Composable
internal fun WeeklyChallengePage(
    ui: WeeklyChallengeUiState,
    actions: WeeklyChallengeActions,
    topInset: Dp = 0.dp
) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(
            start = AppLayout.SideMargin,
            end = AppLayout.SideMargin,
            top = topInset + 16.dp,
            bottom = BottomNavScrollPadding
        )
    ) {
        item {
            AppCard(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Weekly Focus",
                    fontSize = 22.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "All weekly milestones run locally on device.",
                    fontSize = 14.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

