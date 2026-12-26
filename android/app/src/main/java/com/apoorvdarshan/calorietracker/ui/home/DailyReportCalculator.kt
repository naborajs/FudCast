package com.apoorvdarshan.calorietracker.ui.home

import com.apoorvdarshan.calorietracker.models.FoodEntry
import com.apoorvdarshan.calorietracker.models.MealType
import com.apoorvdarshan.calorietracker.models.WaterEntry
import com.apoorvdarshan.calorietracker.models.WeightEntry
import com.apoorvdarshan.calorietracker.models.WorkoutDate
import com.apoorvdarshan.calorietracker.models.WorkoutSession
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.abs
import kotlin.math.roundToInt

/** Snapshot of one calendar day for FudCast's Daily Report sheet and notification text. */
data class DailyReportData(
    val date: LocalDate,
    val totalCalories: Int,
    val calorieGoal: Int,
    val totalProtein: Double,
    val proteinGoal: Int,
    val totalCarbs: Double,
    val carbsGoal: Int,
    val totalFat: Double,
    val fatGoal: Int,
    val totalFiber: Double,
    val waterMl: Int,
    val waterGoalMl: Int,
    val workoutCount: Int,
    val workoutMinutes: Int,
    val workoutBurnCalories: Int,
    val mealsByType: Map<MealType, List<FoodEntry>>,
    val mealCount: Int,
    val activeStreakDays: Int
) {
    val caloriesRemaining: Int get() = calorieGoal - totalCalories
    val isCalorieOnTarget: Boolean
        get() = calorieGoal > 0 && abs(totalCalories - calorieGoal) <= calorieGoal * 0.12
    val isProteinHit: Boolean
        get() = proteinGoal > 0 && totalProtein.roundToInt() >= proteinGoal
}

data class WeeklyDaySummary(
    val date: LocalDate,
    val calories: Int,
    val protein: Double,
    val mealCount: Int,
    val waterMl: Int,
    val workoutBurn: Int
)

data class WeeklyReportData(
    val startDate: LocalDate,
    val endDate: LocalDate,
    val days: List<WeeklyDaySummary>,
    val calorieGoal: Int,
    val proteinGoal: Int,
    val loggedDays: Int,
    val avgCalories: Int?,
    val avgProtein: Double?,
    val totalCalories: Int,
    val calorieTargetDays: Int,
    val proteinGoalDays: Int,
    val totalWaterMl: Int,
    val totalWorkouts: Int,
    val totalWorkoutBurn: Int,
    val weightChangeKg: Double?
)

/**
 * Pure JVM calculator powering FudCast's clickable Daily / Weekly report sheet and richer
 * daily summary notifications.
 */
object DailyReportCalculator {

    fun computeDaily(
        date: LocalDate,
        allFoods: List<FoodEntry>,
        allWaters: List<WaterEntry>,
        allWorkouts: List<WorkoutSession>,
        calorieGoal: Int,
        proteinGoal: Int,
        carbsGoal: Int,
        fatGoal: Int,
        waterGoalMl: Int,
        zone: ZoneId = ZoneId.systemDefault()
    ): DailyReportData {
        val dayFoods = allFoods
            .filter { it.timestamp.atZone(zone).toLocalDate() == date }
            .sortedBy { it.timestamp }
        val dayWaters = allWaters.filter { it.date.atZone(zone).toLocalDate() == date }
        val dateKey = WorkoutDate.key(date)
        val dayWorkouts = allWorkouts.filter { it.diaryDateKey == dateKey }

        val mealsByType = MealType.entries
            .mapNotNull { type ->
                val list = dayFoods.filter { it.mealType == type }
                if (list.isEmpty()) null else type to list
            }
            .toMap()

        val loggedDates = allFoods.map { it.timestamp.atZone(zone).toLocalDate() }.toSet()
        var streak = 0
        var cursor = date
        while (cursor in loggedDates) {
            streak++
            cursor = cursor.minusDays(1)
        }

        return DailyReportData(
            date = date,
            totalCalories = dayFoods.sumOf { it.calories },
            calorieGoal = calorieGoal.coerceAtLeast(0),
            totalProtein = dayFoods.sumOf { it.protein },
            proteinGoal = proteinGoal.coerceAtLeast(0),
            totalCarbs = dayFoods.sumOf { it.carbs },
            carbsGoal = carbsGoal.coerceAtLeast(0),
            totalFat = dayFoods.sumOf { it.fat },
            fatGoal = fatGoal.coerceAtLeast(0),
            totalFiber = dayFoods.sumOf { it.fiber ?: 0.0 },
            waterMl = dayWaters.sumOf { it.milliliters },
            waterGoalMl = waterGoalMl.coerceAtLeast(0),
            workoutCount = dayWorkouts.size,
            workoutMinutes = dayWorkouts.sumOf { it.durationMinutes },
            workoutBurnCalories = dayWorkouts.sumOf { it.caloriesBurned ?: 0 },
            mealsByType = mealsByType,
            mealCount = dayFoods.size,
            activeStreakDays = streak
        )
    }

    fun computeWeekly(
        endDate: LocalDate,
        allFoods: List<FoodEntry>,
        allWaters: List<WaterEntry>,
        allWorkouts: List<WorkoutSession>,
        allWeights: List<WeightEntry>,
        calorieGoal: Int,
        proteinGoal: Int,
        zone: ZoneId = ZoneId.systemDefault()
    ): WeeklyReportData {
        val startDate = endDate.minusDays(6)
        val dates = (0L..6L).map { startDate.plusDays(it) }
        val foodsByDate = allFoods.groupBy { it.timestamp.atZone(zone).toLocalDate() }
        val watersByDate = allWaters.groupBy { it.date.atZone(zone).toLocalDate() }
        val workoutsByKey = allWorkouts.groupBy { it.diaryDateKey }

        val days = dates.map { day ->
            val f = foodsByDate[day].orEmpty()
            val w = watersByDate[day].orEmpty()
            val ws = workoutsByKey[WorkoutDate.key(day)].orEmpty()
            WeeklyDaySummary(
                date = day,
                calories = f.sumOf { it.calories },
                protein = f.sumOf { it.protein },
                mealCount = f.size,
                waterMl = w.sumOf { it.milliliters },
                workoutBurn = ws.sumOf { it.caloriesBurned ?: 0 }
            )
        }

        val logged = days.filter { it.mealCount > 0 }
        val loggedDays = logged.size
        val totalCalories = logged.sumOf { it.calories }
        val avgCalories = if (loggedDays > 0) (totalCalories.toDouble() / loggedDays).roundToInt() else null
        val avgProtein = if (loggedDays > 0) logged.sumOf { it.protein } / loggedDays else null
        val calorieTargetDays = if (calorieGoal > 0) {
            logged.count { abs(it.calories - calorieGoal) <= calorieGoal * 0.12 }
        } else 0
        val proteinGoalDays = if (proteinGoal > 0) {
            logged.count { it.protein.roundToInt() >= proteinGoal }
        } else 0
        val totalWorkouts = dates.sumOf { workoutsByKey[WorkoutDate.key(it)].orEmpty().size }
        val weekWeights = allWeights
            .filter {
                val d = it.date.atZone(zone).toLocalDate()
                d in startDate..endDate
            }
            .sortedBy { it.date }
        val weightChange = if (weekWeights.size >= 2) {
            weekWeights.last().weightKg - weekWeights.first().weightKg
        } else null

        return WeeklyReportData(
            startDate = startDate,
            endDate = endDate,
            days = days,
            calorieGoal = calorieGoal.coerceAtLeast(0),
            proteinGoal = proteinGoal.coerceAtLeast(0),
            loggedDays = loggedDays,
            avgCalories = avgCalories,
            avgProtein = avgProtein,
            totalCalories = totalCalories,
            calorieTargetDays = calorieTargetDays,
            proteinGoalDays = proteinGoalDays,
            totalWaterMl = days.sumOf { it.waterMl },
            totalWorkouts = totalWorkouts,
            totalWorkoutBurn = days.sumOf { it.workoutBurn },
            weightChangeKg = weightChange
        )
    }

    /** Formats a concise local-diary summary sentence for the daily notification body. */
    fun formatNotificationBody(report: DailyReportData): String {
        if (report.mealCount == 0 && report.workoutCount == 0) {
            return "No meals logged yet on ${report.date}. Tap to open your daily report."
        }
        val kcalPart = if (report.calorieGoal > 0) {
            "${report.totalCalories} / ${report.calorieGoal} kcal"
        } else {
            "${report.totalCalories} kcal"
        }
        val proteinPart = if (report.proteinGoal > 0) {
            "${report.totalProtein.roundToInt()}/${report.proteinGoal}g protein"
        } else {
            "${report.totalProtein.roundToInt()}g protein"
        }
        val extras = buildList {
            if (report.mealCount > 0) add("${report.mealCount} meal${if (report.mealCount == 1) "" else "s"}")
            if (report.workoutBurnCalories > 0) add("${report.workoutBurnCalories} kcal burned")
            else if (report.workoutCount > 0) add("${report.workoutCount} workout${if (report.workoutCount == 1) "" else "s"}")
            if (report.activeStreakDays > 1) add("${report.activeStreakDays}-day streak")
        }
        return "$kcalPart · $proteinPart" + if (extras.isNotEmpty()) " · ${extras.joinToString(" · ")}" else ""
    }
}
