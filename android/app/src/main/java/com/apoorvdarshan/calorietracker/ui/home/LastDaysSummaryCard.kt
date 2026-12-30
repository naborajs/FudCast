package com.apoorvdarshan.calorietracker.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Assessment
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apoorvdarshan.calorietracker.models.EnergyUnit
import com.apoorvdarshan.calorietracker.models.FoodEntry
import com.apoorvdarshan.calorietracker.models.UserProfile
import com.apoorvdarshan.calorietracker.models.WaterEntry
import com.apoorvdarshan.calorietracker.models.WaterUnit
import com.apoorvdarshan.calorietracker.models.WorkoutSession
import com.apoorvdarshan.calorietracker.ui.components.AppLayout
import com.apoorvdarshan.calorietracker.ui.components.LocalEnergyUnit
import com.apoorvdarshan.calorietracker.ui.components.energyText
import com.apoorvdarshan.calorietracker.ui.theme.AppColors
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Visible daily review + last-7-days summary card placed below the meal list on Home.
 * Lets users inspect recent days at a glance and ask Coach how to improve in one tap.
 */
@Composable
fun LastDaysSummaryCard(
    selectedDate: LocalDate,
    today: LocalDate,
    allEntries: List<FoodEntry>,
    allWaters: List<WaterEntry>,
    allWorkouts: List<WorkoutSession>,
    profile: UserProfile?,
    waterGoalMl: Int,
    onOpenReport: (LocalDate, String) -> Unit,
    onAskCoach: (String) -> Unit,
    modifier: Modifier = Modifier,
    waterUnit: WaterUnit = WaterUnit.MILLILITERS
) {
    val zone = remember { ZoneId.systemDefault() }
    val dayShortFmt = remember { DateTimeFormatter.ofPattern("E", Locale.getDefault()) }
    val calorieGoal = profile?.effectiveCalories ?: 0
    val proteinGoal = profile?.effectiveProtein ?: 0
    val carbsGoal = profile?.effectiveCarbs ?: 0
    val fatGoal = profile?.effectiveFat ?: 0

    val recentDays = remember(today, allEntries, allWaters, allWorkouts, calorieGoal, proteinGoal, carbsGoal, fatGoal, waterGoalMl) {
        (6 downTo 0).map { offset ->
            val day = today.minusDays(offset.toLong())
            DailyReportCalculator.computeDaily(
                date = day,
                allFoods = allEntries,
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
    }

    val activeReport = remember(selectedDate, allEntries, allWaters, allWorkouts, calorieGoal, proteinGoal, carbsGoal, fatGoal, waterGoalMl) {
        DailyReportCalculator.computeDaily(
            date = selectedDate,
            allFoods = allEntries,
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

    val loggedCount = recentDays.count { it.mealCount > 0 }
    val avgKcal = if (loggedCount > 0) recentDays.filter { it.mealCount > 0 }.map { it.totalCalories }.average().roundToInt() else 0
    val avgProtein = if (loggedCount > 0) recentDays.filter { it.mealCount > 0 }.map { it.totalProtein }.average().roundToInt() else 0

    val borderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.24f)
    val surfaceColor = MaterialTheme.colorScheme.surface
    val mutedColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.62f)
    val accentColor = MaterialTheme.colorScheme.primary
    val energyUnit = LocalEnergyUnit.current
    val cardShape = RoundedCornerShape(18.dp)

    val coachPrompt = remember(activeReport, recentDays, calorieGoal, proteinGoal, energyUnit, waterUnit) {
        buildImprovePrompt(activeReport, avgKcal, avgProtein, loggedCount, calorieGoal, proteinGoal, energyUnit, waterUnit)
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(cardShape)
            .background(surfaceColor)
            .border(1.dp, borderColor, cardShape)
            .padding(AppLayout.CardPadding),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    Icons.Outlined.Assessment,
                    contentDescription = null,
                    tint = accentColor,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    "Daily Review & Last 7 Days",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(20.dp))
                    .clickable { onOpenReport(selectedDate, "weekly") }
                    .padding(horizontal = 6.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "7-day report",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    color = accentColor
                )
                Icon(
                    Icons.Outlined.ChevronRight,
                    contentDescription = null,
                    tint = accentColor,
                    modifier = Modifier.size(15.dp)
                )
            }
        }

        // Snapshot line for selected day vs 7-day avg
        val dayLabel = DailyReportCalculator.displayDayLabel(selectedDate, today)
        val waterTail = if (activeReport.waterMl > 0) " · ${waterUnit.format(activeReport.waterMl)}" else ""
        val energyLine = if (calorieGoal > 0) {
            "${energyText(activeReport.totalCalories)} / ${energyText(calorieGoal)}"
        } else {
            energyText(activeReport.totalCalories)
        }
        Text(
            "$dayLabel: $energyLine · ${activeReport.totalProtein.roundToInt()}g protein · ${activeReport.mealCount} meal${if (activeReport.mealCount == 1) "" else "s"}$waterTail",
            fontSize = 13.sp,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        if (selectedDate == today) {
            val yesterday = recentDays.firstOrNull { it.date == today.minusDays(1) }
            if (yesterday != null && yesterday.mealCount > 0) {
                val yEnergy = if (calorieGoal > 0) "${energyText(yesterday.totalCalories)} / ${energyText(calorieGoal)}" else energyText(yesterday.totalCalories)
                Text(
                    "Yesterday: $yEnergy · ${yesterday.totalProtein.roundToInt()}g protein · ${waterUnit.format(yesterday.waterMl)}",
                    fontSize = 12.sp,
                    color = mutedColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (loggedCount > 0) {
            Text(
                "7-day avg ($loggedCount logged days): ${energyText(avgKcal)} · ${avgProtein}g protein",
                fontSize = 12.sp,
                color = mutedColor
            )
        }

        // Clickable 7-day mini strip
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            recentDays.forEach { rep ->
                val isSelected = rep.date == selectedDate
                val hitProtein = proteinGoal > 0 && rep.totalProtein >= proteinGoal * 0.85
                val dotColor = when {
                    rep.mealCount == 0 -> borderColor
                    hitProtein -> accentColor
                    else -> AppColors.AccentOrange
                }
                val tileBg = if (isSelected) {
                    MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)
                } else {
                    MaterialTheme.colorScheme.background.copy(alpha = 0.6f)
                }
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .background(tileBg)
                        .border(
                            width = if (isSelected) 1.dp else 0.5.dp,
                            color = if (isSelected) accentColor else borderColor,
                            shape = RoundedCornerShape(10.dp)
                        )
                        .clickable { onOpenReport(rep.date, "daily") }
                        .padding(vertical = 7.dp, horizontal = 2.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    val isYesterday = rep.date == today.minusDays(1)
                    Text(
                        if (isYesterday) "Yest" else rep.date.format(dayShortFmt).take(2),
                        fontSize = 10.sp,
                        fontWeight = if (isYesterday) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (isYesterday) accentColor else mutedColor
                    )
                    Text(
                        rep.date.dayOfMonth.toString(),
                        fontSize = 12.sp,
                        fontWeight = if (rep.date == today) FontWeight.Bold else FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Box(
                        Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(dotColor)
                    )
                }
            }
        }

        // Actions: Full Daily Review + Ask Coach to Improve
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedButton(
                onClick = { onOpenReport(selectedDate, "daily") },
                shape = RoundedCornerShape(32.dp),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                modifier = Modifier.weight(1f).height(40.dp)
            ) {
                Text("View report", fontSize = 13.sp, maxLines = 1)
            }
            Button(
                onClick = { onAskCoach(coachPrompt) },
                shape = RoundedCornerShape(32.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                ),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                modifier = Modifier.weight(1.25f).height(40.dp)
            ) {
                Icon(
                    Icons.Outlined.ChatBubbleOutline,
                    contentDescription = null,
                    modifier = Modifier.size(15.dp)
                )
                Text(
                    " Ask how to improve",
                    fontSize = 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

internal fun buildImprovePrompt(
    report: DailyReportData,
    avgKcal: Int,
    avgProtein: Int,
    loggedDays: Int,
    calorieGoal: Int,
    proteinGoal: Int,
    energyUnit: EnergyUnit = EnergyUnit.KCAL,
    waterUnit: WaterUnit = WaterUnit.MILLILITERS,
    locale: Locale = Locale.getDefault()
): String {
    val unitLabel = if (energyUnit == EnergyUnit.KJ) "kJ" else "kcal"
    fun fmtEnergy(kcal: Int) = "${energyUnit.number(kcal, locale)} $unitLabel"
    val flatMeals = report.mealsByType.values.flatten()
    val mealNames = flatMeals.take(6).joinToString(", ") {
        "${it.name} (${fmtEnergy(it.calories)}, ${it.protein.roundToInt()}g P)"
    }.ifBlank { "no meals logged yet" }
    val pGap = if (proteinGoal > 0) (proteinGoal - report.totalProtein.roundToInt()).coerceAtLeast(0) else 0
    return buildString {
        append("Review my summary for ${report.date} and give 3 specific, practical tips to improve. ")
        append("Logged: ${fmtEnergy(report.totalCalories)}")
        if (calorieGoal > 0) append(" (goal ${fmtEnergy(calorieGoal)})")
        append(", protein ${report.totalProtein.roundToInt()}g")
        if (proteinGoal > 0) append(" (goal ${proteinGoal}g, ${pGap}g remaining)")
        append(", carbs ${report.totalCarbs.roundToInt()}g, fat ${report.totalFat.roundToInt()}g, water ${waterUnit.format(report.waterMl)}. ")
        if (loggedDays > 0) append("7-day average ($loggedDays days): ${fmtEnergy(avgKcal)}, ${avgProtein}g protein. ")
        append("Meals: $mealNames.")
    }
}
