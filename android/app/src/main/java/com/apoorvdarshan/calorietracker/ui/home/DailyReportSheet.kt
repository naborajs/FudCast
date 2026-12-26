package com.apoorvdarshan.calorietracker.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.outlined.FitnessCenter
import androidx.compose.material.icons.outlined.LocalFireDepartment
import androidx.compose.material.icons.outlined.WaterDrop
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.models.FoodEntry
import com.apoorvdarshan.calorietracker.models.UserProfile
import com.apoorvdarshan.calorietracker.models.WaterEntry
import com.apoorvdarshan.calorietracker.models.WaterUnit
import com.apoorvdarshan.calorietracker.models.WeightEntry
import com.apoorvdarshan.calorietracker.models.WorkoutSession
import com.apoorvdarshan.calorietracker.ui.components.AppCard
import com.apoorvdarshan.calorietracker.ui.components.AppLayout
import com.apoorvdarshan.calorietracker.ui.components.OnCalorie
import com.apoorvdarshan.calorietracker.ui.components.energyText
import com.apoorvdarshan.calorietracker.ui.theme.AppColors
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Detailed Daily & Weekly Report modal sheet opened from Daily Summary notifications
 * or from the Home header report button.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DailyReportSheet(
    initialDate: LocalDate,
    initialTab: String = "daily",
    allFoods: List<FoodEntry>,
    allWaters: List<WaterEntry>,
    allWorkouts: List<WorkoutSession>,
    allWeights: List<WeightEntry>,
    profile: UserProfile?,
    waterGoalMl: Int,
    waterUnit: WaterUnit,
    weightMetric: Boolean,
    today: LocalDate = LocalDate.now(),
    onAskCoach: ((String) -> Unit)? = null,
    onDismiss: () -> Unit
) {
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var activeDate by rememberSaveable(initialDate) { mutableStateOf(initialDate) }
    var tab by rememberSaveable(initialTab) { mutableStateOf(if (initialTab == "weekly") "weekly" else "daily") }
    val zone = remember { ZoneId.systemDefault() }
    val dayFmt = remember { DateTimeFormatter.ofPattern("EEE, MMM d", Locale.getDefault()) }
    val shortFmt = remember { DateTimeFormatter.ofPattern("E", Locale.getDefault()) }

    val calorieGoal = profile?.effectiveCalories ?: 0
    val proteinGoal = profile?.effectiveProtein ?: 0
    val carbsGoal = profile?.effectiveCarbs ?: 0
    val fatGoal = profile?.effectiveFat ?: 0

    val daily = remember(activeDate, allFoods, allWaters, allWorkouts, calorieGoal, proteinGoal, carbsGoal, fatGoal, waterGoalMl) {
        DailyReportCalculator.computeDaily(
            date = activeDate,
            allFoods = allFoods,
            allWaters = allWaters,
            allWorkouts = allWorkouts,
            calorieGoal = calorieGoal,
            proteinGoal = proteinGoal,
            carbsGoal = carbsGoal,
            fatGoal = fatGoal,
            waterGoalMl = waterGoalMl,
            zone = zone
        )
    }

    val weekly = remember(activeDate, allFoods, allWaters, allWorkouts, allWeights, calorieGoal, proteinGoal) {
        DailyReportCalculator.computeWeekly(
            endDate = activeDate,
            allFoods = allFoods,
            allWaters = allWaters,
            allWorkouts = allWorkouts,
            allWeights = allWeights,
            calorieGoal = calorieGoal,
            proteinGoal = proteinGoal,
            zone = zone
        )
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = state,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = MaterialTheme.colorScheme.background
    ) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding()) {
            // Top bar: title + Daily/Weekly pill switcher + date arrows
            Column(
                Modifier.fillMaxWidth().padding(horizontal = AppLayout.SideMargin),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        if (tab == "weekly") "Weekly Report" else "Daily Report",
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Row(
                        Modifier
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f))
                            .padding(3.dp),
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        listOf("daily" to "Daily", "weekly" to "7 Days").forEach { (id, label) ->
                            val selected = tab == id
                            Text(
                                text = label,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (selected) AppColors.OnCalorie else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.72f),
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(if (selected) AppColors.Calorie else Color.Transparent)
                                    .clickable { tab = id }
                                    .padding(horizontal = 14.dp, vertical = 6.dp)
                            )
                        }
                    }
                }

                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    IconButton(onClick = { activeDate = activeDate.minusDays(if (tab == "weekly") 7 else 1) }) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "Previous")
                    }
                    Text(
                        text = if (tab == "weekly") {
                            "${weekly.startDate.format(dayFmt)} – ${weekly.endDate.format(dayFmt)}"
                        } else {
                            if (activeDate == today) "Today · ${activeDate.format(dayFmt)}"
                            else activeDate.format(dayFmt)
                        },
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    IconButton(
                        enabled = activeDate.isBefore(today),
                        onClick = {
                            val next = activeDate.plusDays(if (tab == "weekly") 7 else 1)
                            activeDate = if (next.isAfter(today)) today else next
                        }
                    ) {
                        Icon(
                            Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = "Next",
                            tint = if (activeDate.isBefore(today)) MaterialTheme.colorScheme.onSurface
                            else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.28f)
                        )
                    }
                }
            }

            LazyColumn(
                modifier = Modifier.weight(1f, fill = false).fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = AppLayout.SideMargin, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (tab == "daily") {
                    item {
                        AppCard(padding = PaddingValues(16.dp)) {
                            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                Row(
                                    Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.Bottom
                                ) {
                                    Column {
                                        Text(
                                            "Calories Logged",
                                            fontSize = 12.sp,
                                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.62f)
                                        )
                                        Text(
                                            energyText(daily.totalCalories),
                                            fontSize = 30.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            style = TextStyle(fontFeatureSettings = "tnum")
                                        )
                                    }
                                    if (daily.calorieGoal > 0) {
                                        val deltaLabel = when {
                                            daily.isCalorieOnTarget -> "On target"
                                            daily.caloriesRemaining > 0 -> "${energyText(daily.caloriesRemaining)} left"
                                            else -> "${energyText(abs(daily.caloriesRemaining))} over"
                                        }
                                        Text(
                                            deltaLabel,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = when {
                                                daily.isCalorieOnTarget -> AppColors.AccentBlue
                                                daily.caloriesRemaining > 0 -> AppColors.AccentOrange
                                                else -> MaterialTheme.colorScheme.error
                                            },
                                            modifier = Modifier
                                                .clip(CircleShape)
                                                .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f))
                                                .padding(horizontal = 10.dp, vertical = 5.dp)
                                        )
                                    }
                                }

                                ReportMacroBar("Protein", daily.totalProtein, daily.proteinGoal.toDouble(), "g", AppColors.AccentBlue)
                                ReportMacroBar("Carbs", daily.totalCarbs, daily.carbsGoal.toDouble(), "g", MaterialTheme.colorScheme.onSurface.copy(alpha = 0.72f))
                                ReportMacroBar("Fat", daily.totalFat, daily.fatGoal.toDouble(), "g", AppColors.AccentOrange)
                                if (daily.totalFiber > 0.0) {
                                    Text(
                                        "Fiber: ${daily.totalFiber.roundToInt()} g · Streak: ${daily.activeStreakDays} day${if (daily.activeStreakDays == 1) "" else "s"}",
                                        fontSize = 12.sp,
                                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f),
                                        style = TextStyle(fontFeatureSettings = "tnum")
                                    )
                                }
                            }
                        }
                    }

                    item {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            AppCard(modifier = Modifier.weight(1f), padding = PaddingValues(14.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Icon(Icons.Outlined.WaterDrop, null, tint = AppColors.AccentBlue, modifier = Modifier.size(18.dp))
                                    Column {
                                        Text("Water", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.62f))
                                        Text(
                                            waterUnit.format(daily.waterMl),
                                            fontSize = 15.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            style = TextStyle(fontFeatureSettings = "tnum")
                                        )
                                    }
                                }
                            }
                            AppCard(modifier = Modifier.weight(1f), padding = PaddingValues(14.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Icon(
                                        if (daily.workoutBurnCalories > 0) Icons.Outlined.LocalFireDepartment else Icons.Outlined.FitnessCenter,
                                        null,
                                        tint = AppColors.AccentOrange,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Column {
                                        Text("Workouts", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.62f))
                                        Text(
                                            if (daily.workoutCount == 0) "None"
                                            else if (daily.workoutBurnCalories > 0) "${daily.workoutCount} · ${energyText(daily.workoutBurnCalories)}"
                                            else "${daily.workoutCount} · ${daily.workoutMinutes}m",
                                            fontSize = 15.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            style = TextStyle(fontFeatureSettings = "tnum")
                                        )
                                    }
                                }
                            }
                        }
                    }

                    item {
                        AppCard(padding = PaddingValues(16.dp)) {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text(
                                    "Meals (${daily.mealCount})",
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                if (daily.mealsByType.isEmpty()) {
                                    Text(
                                        "No meals logged on this day.",
                                        fontSize = 13.sp,
                                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                                    )
                                } else {
                                    daily.mealsByType.entries.forEachIndexed { groupIdx, (mealType, list) ->
                                        if (groupIdx > 0) HorizontalDivider(color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f))
                                        Text(
                                            "${stringResource(mealType.displayNameRes)} · ${energyText(list.sumOf { it.calories })}",
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = AppColors.AccentOrange,
                                            style = TextStyle(fontFeatureSettings = "tnum")
                                        )
                                        list.forEach { entry ->
                                            Row(
                                                Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Column(Modifier.weight(1f)) {
                                                    Text(
                                                        entry.name,
                                                        fontSize = 14.sp,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                    Text(
                                                        "P ${entry.protein.roundToInt()}g · C ${entry.carbs.roundToInt()}g · F ${entry.fat.roundToInt()}g",
                                                        fontSize = 12.sp,
                                                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.58f),
                                                        style = TextStyle(fontFeatureSettings = "tnum")
                                                    )
                                                }
                                                Text(
                                                    energyText(entry.calories),
                                                    fontSize = 14.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    style = TextStyle(fontFeatureSettings = "tnum")
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                } else {
                    item {
                        AppCard(padding = PaddingValues(16.dp)) {
                            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    ReportStatCell("Avg / Day", weekly.avgCalories?.let { energyText(it) } ?: "—")
                                    ReportStatCell("Logged Days", "${weekly.loggedDays} / 7")
                                    ReportStatCell("Protein Hits", "${weekly.proteinGoalDays} / 7")
                                }
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    ReportStatCell("On Target", "${weekly.calorieTargetDays} days")
                                    ReportStatCell("Workouts", "${weekly.totalWorkouts}")
                                    ReportStatCell(
                                        "Weight Δ",
                                        weekly.weightChangeKg?.let { delta ->
                                            val value = if (weightMetric) delta else delta * 2.20462
                                            val unit = if (weightMetric) "kg" else "lb"
                                            String.format(Locale.US, "%+.1f %s", value, unit)
                                        } ?: "—"
                                    )
                                }
                            }
                        }
                    }

                    item {
                        AppCard(padding = PaddingValues(16.dp)) {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text("7-Day Calorie Pattern", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                                val maxKcal = maxOf(
                                    weekly.calorieGoal,
                                    weekly.days.maxOfOrNull { it.calories } ?: 0,
                                    1
                                )
                                Row(
                                    Modifier.fillMaxWidth().height(130.dp),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalAlignment = Alignment.Bottom
                                ) {
                                    weekly.days.forEach { d ->
                                        val frac = (d.calories.toFloat() / maxKcal.toFloat()).coerceIn(0f, 1f)
                                        val barColor = when {
                                            d.mealCount == 0 -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)
                                            weekly.calorieGoal > 0 && abs(d.calories - weekly.calorieGoal) <= weekly.calorieGoal * 0.12 -> AppColors.AccentBlue
                                            else -> AppColors.AccentOrange
                                        }
                                        Column(
                                            modifier = Modifier.weight(1f).fillMaxHeight(),
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.Bottom
                                        ) {
                                            Text(
                                                if (d.calories > 0) "${d.calories}" else "",
                                                fontSize = 9.sp,
                                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.58f),
                                                style = TextStyle(fontFeatureSettings = "tnum")
                                            )
                                            Spacer(Modifier.height(3.dp))
                                            Box(
                                                Modifier
                                                    .fillMaxWidth(0.7f)
                                                    .height((80.dp * frac).coerceAtLeast(4.dp))
                                                    .clip(RoundedCornerShape(6.dp))
                                                    .background(barColor)
                                            )
                                            Spacer(Modifier.height(5.dp))
                                            Text(
                                                d.date.format(shortFmt).take(2),
                                                fontSize = 11.sp,
                                                fontWeight = if (d.date == activeDate) FontWeight.Bold else FontWeight.Normal,
                                                color = MaterialTheme.colorScheme.onSurface.copy(
                                                    alpha = if (d.date == activeDate) 1f else 0.6f
                                                )
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (onAskCoach != null) {
                val avgKcal = if (weekly.loggedDays > 0) (weekly.avgCalories ?: 0) else 0
                val avgProt = if (weekly.loggedDays > 0) (weekly.avgProtein?.roundToInt() ?: 0) else 0
                val prompt = remember(daily, avgKcal, avgProt, weekly.loggedDays, calorieGoal, proteinGoal) {
                    buildImprovePrompt(daily, avgKcal, avgProt, weekly.loggedDays, calorieGoal, proteinGoal)
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = AppLayout.SideMargin)
                        .padding(top = 8.dp)
                        .heightIn(min = 44.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f))
                        .clickable {
                            onDismiss()
                            onAskCoach(prompt)
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        "Ask Coach how to improve",
                        color = AppColors.AccentBlue,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = AppLayout.SideMargin, vertical = 12.dp)
                    .heightIn(min = 50.dp)
                    .clip(CircleShape)
                    .background(AppColors.Calorie)
                    .clickable(onClick = onDismiss),
                contentAlignment = Alignment.Center
            ) {
                Text("Done", color = AppColors.OnCalorie, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun ReportMacroBar(
    label: String,
    current: Double,
    goal: Double,
    unit: String,
    color: Color
) {
    val ratio = if (goal > 0.0) (current / goal).toFloat().coerceIn(0f, 1f) else 0f
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, fontSize = 13.sp, fontWeight = FontWeight.Medium)
            Text(
                if (goal > 0.0) "${current.roundToInt()} / ${goal.roundToInt()} $unit" else "${current.roundToInt()} $unit",
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.68f),
                style = TextStyle(fontFeatureSettings = "tnum")
            )
        }
        Box(
            Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f))
        ) {
            Box(
                Modifier
                    .fillMaxWidth(ratio)
                    .height(6.dp)
                    .clip(CircleShape)
                    .background(color)
            )
        }
    }
}

@Composable
private fun ReportStatCell(label: String, value: String) {
    Column(horizontalAlignment = Alignment.Start) {
        Text(label, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.58f))
        Text(
            value,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
            style = TextStyle(fontFeatureSettings = "tnum")
        )
    }
}
