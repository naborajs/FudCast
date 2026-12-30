package com.apoorvdarshan.calorietracker.ui.home

import com.apoorvdarshan.calorietracker.models.EnergyUnit
import com.apoorvdarshan.calorietracker.models.FoodEntry
import com.apoorvdarshan.calorietracker.models.MealType
import com.apoorvdarshan.calorietracker.models.WaterEntry
import com.apoorvdarshan.calorietracker.models.WaterUnit
import com.apoorvdarshan.calorietracker.models.WeightEntry
import com.apoorvdarshan.calorietracker.models.WorkoutDate
import com.apoorvdarshan.calorietracker.models.WorkoutSession
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/** Aggregated vitamins, minerals, fats, sugar, caffeine, and supplemental totals. */
data class MicronutrientTotals(
    val fiber: Double = 0.0,
    val sugar: Double = 0.0,
    val addedSugar: Double = 0.0,
    val saturatedFat: Double = 0.0,
    val monounsaturatedFat: Double = 0.0,
    val polyunsaturatedFat: Double = 0.0,
    val transFat: Double = 0.0,
    val cholesterol: Double = 0.0,
    val omega3: Double = 0.0,
    val caffeine: Double = 0.0,
    val sodium: Double = 0.0,
    val potassium: Double = 0.0,
    val calcium: Double = 0.0,
    val iron: Double = 0.0,
    val magnesium: Double = 0.0,
    val zinc: Double = 0.0,
    val vitaminA: Double = 0.0,
    val vitaminC: Double = 0.0,
    val vitaminD: Double = 0.0,
    val vitaminB12: Double = 0.0,
    val vitaminE: Double = 0.0,
    val vitaminK: Double = 0.0,
    val folate: Double = 0.0,
    val supplementalNutrients: Map<String, Double> = emptyMap()
) {
    val hasAnyTracked: Boolean
        get() = listOf(
            fiber, sugar, addedSugar, saturatedFat, monounsaturatedFat, polyunsaturatedFat,
            transFat, cholesterol, omega3, caffeine, sodium, potassium, calcium, iron,
            magnesium, zinc, vitaminA, vitaminC, vitaminD, vitaminB12, vitaminE, vitaminK, folate
        ).any { it > 0.0 } || supplementalNutrients.values.any { it > 0.0 }

    companion object {
        fun fromEntries(entries: List<FoodEntry>, divisor: Double = 1.0): MicronutrientTotals {
            val d = divisor.coerceAtLeast(1.0)
            fun sum(sel: (FoodEntry) -> Double?) = entries.sumOf { sel(it) ?: 0.0 } / d
            val supplementalSums = mutableMapOf<String, Double>()
            entries.forEach { entry ->
                entry.supplementalNutrients.forEach { (key, value) ->
                    if (value > 0.0) {
                        supplementalSums[key] = (supplementalSums[key] ?: 0.0) + value
                    }
                }
            }
            val supplementalAveraged = supplementalSums.mapValues { (_, total) -> total / d }
            return MicronutrientTotals(
                fiber = sum { it.fiber },
                sugar = sum { it.sugar },
                addedSugar = sum { it.addedSugar },
                saturatedFat = sum { it.saturatedFat },
                monounsaturatedFat = sum { it.monounsaturatedFat },
                polyunsaturatedFat = sum { it.polyunsaturatedFat },
                transFat = sum { it.transFat },
                cholesterol = sum { it.cholesterol },
                omega3 = sum { it.omega3 },
                caffeine = sum { it.caffeine },
                sodium = sum { it.sodium },
                potassium = sum { it.potassium },
                calcium = sum { it.calcium },
                iron = sum { it.iron },
                magnesium = sum { it.magnesium },
                zinc = sum { it.zinc },
                vitaminA = sum { it.vitaminA },
                vitaminC = sum { it.vitaminC },
                vitaminD = sum { it.vitaminD },
                vitaminB12 = sum { it.vitaminB12 },
                vitaminE = sum { it.vitaminE },
                vitaminK = sum { it.vitaminK },
                folate = sum { it.folate },
                supplementalNutrients = supplementalAveraged
            )
        }
    }
}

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
    val activeStreakDays: Int,
    val micros: MicronutrientTotals = MicronutrientTotals(),
    val imageMealCount: Int = 0
) {
    val caloriesRemaining: Int get() = calorieGoal - totalCalories
    val isCalorieOnTarget: Boolean
        get() = calorieGoal > 0 && abs(totalCalories - calorieGoal) <= calorieGoal * 0.12
    val isProteinHit: Boolean
        get() = proteinGoal > 0 && totalProtein.roundToInt() >= proteinGoal
    val underLoggedHint: Boolean
        get() = mealCount in 1..2 && calorieGoal > 0 && totalCalories < (calorieGoal * 0.65).roundToInt()

    fun isYesterday(today: LocalDate = LocalDate.now()): Boolean = date == today.minusDays(1)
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
    val weightChangeKg: Double?,
    val avgMicros: MicronutrientTotals = MicronutrientTotals(),
    val avgCarbs: Double? = null,
    val avgFat: Double? = null,
    val avgFiber: Double? = null,
    val carbsGoal: Int = 0,
    val fatGoal: Int = 0,
    val waterGoalMl: Int = 0
) {
    val unloggedDays: Int get() = (7 - loggedDays).coerceAtLeast(0)
    val loggedDaysBalance: Int get() = (calorieGoal * loggedDays) - totalCalories
}

/**
 * Pure JVM calculator powering FudCast's clickable Daily / Weekly report sheet and richer
 * daily & weekly summary notifications.
 */
object DailyReportCalculator {

    fun displayDayLabel(date: LocalDate, today: LocalDate = LocalDate.now()): String = when (date) {
        today -> "Today"
        today.minusDays(1) -> "Yesterday"
        else -> date.format(DateTimeFormatter.ofPattern("EEE, MMM d", Locale.getDefault()))
    }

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
            activeStreakDays = streak,
            micros = MicronutrientTotals.fromEntries(dayFoods),
            imageMealCount = dayFoods.count { it.allImageFilenames.isNotEmpty() }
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
        zone: ZoneId = ZoneId.systemDefault(),
        carbsGoal: Int = 0,
        fatGoal: Int = 0,
        waterGoalMl: Int = 0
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
        val loggedDatesSet = logged.map { it.date }.toSet()
        val loggedWeekFoods = allFoods.filter { it.timestamp.atZone(zone).toLocalDate() in loggedDatesSet }
        val avgCarbs = if (loggedDays > 0) loggedWeekFoods.sumOf { it.carbs } / loggedDays else null
        val avgFat = if (loggedDays > 0) loggedWeekFoods.sumOf { it.fat } / loggedDays else null
        val avgFiber = if (loggedDays > 0) loggedWeekFoods.sumOf { it.fiber ?: 0.0 } / loggedDays else null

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
            weightChangeKg = weightChange,
            avgMicros = if (loggedDays > 0) MicronutrientTotals.fromEntries(loggedWeekFoods, loggedDays.toDouble()) else MicronutrientTotals(),
            avgCarbs = avgCarbs,
            avgFat = avgFat,
            avgFiber = avgFiber,
            carbsGoal = carbsGoal.coerceAtLeast(0),
            fatGoal = fatGoal.coerceAtLeast(0),
            waterGoalMl = waterGoalMl.coerceAtLeast(0)
        )
    }

    /** Formats a rich local-diary summary sentence for the daily notification body. */
    fun formatNotificationBody(
        report: DailyReportData,
        energyUnit: EnergyUnit = EnergyUnit.KCAL,
        waterUnit: WaterUnit = WaterUnit.MILLILITERS,
        today: LocalDate = LocalDate.now()
    ): String {
        val label = displayDayLabel(report.date, today)
        if (report.mealCount == 0 && report.workoutCount == 0 && report.waterMl == 0) {
            return "No meals logged on $label. Tap to review your daily report."
        }
        val unitLabel = if (energyUnit == EnergyUnit.KJ) "kJ" else "kcal"
        val eatenVal = energyUnit.displayValue(report.totalCalories)
        val energyPart = if (report.calorieGoal > 0) {
            "$eatenVal / ${energyUnit.displayValue(report.calorieGoal)} $unitLabel"
        } else {
            "$eatenVal $unitLabel"
        }
        val macroParts = buildList {
            val p = report.totalProtein.roundToInt()
            add(if (report.proteinGoal > 0) "$p/${report.proteinGoal}g protein" else "${p}g protein")
            add("C ${report.totalCarbs.roundToInt()}g")
            add("F ${report.totalFat.roundToInt()}g")
            if (report.totalFiber >= 0.5) add("Fiber ${report.totalFiber.roundToInt()}g")
        }
        val extras = buildList {
            if (report.waterMl > 0) add("Water ${waterUnit.format(report.waterMl)}")
            if (report.mealCount > 0) add("${report.mealCount} meal${if (report.mealCount == 1) "" else "s"}")
            if (report.workoutBurnCalories > 0) {
                add("${energyUnit.displayValue(report.workoutBurnCalories)} $unitLabel burned")
            } else if (report.workoutCount > 0) {
                add("${report.workoutCount} workout${if (report.workoutCount == 1) "" else "s"}")
            }
            if (report.activeStreakDays > 1) add("${report.activeStreakDays}-day streak")
        }
        return "$label: $energyPart · ${macroParts.joinToString(" · ")}" +
            if (extras.isNotEmpty()) "\n${extras.joinToString(" · ")}" else ""
    }

    /** Formats a rich 7-day weekly summary sentence for the weekly notification body. */
    fun formatWeeklyNotificationBody(
        report: WeeklyReportData,
        energyUnit: EnergyUnit = EnergyUnit.KCAL,
        waterUnit: WaterUnit = WaterUnit.MILLILITERS
    ): String {
        if (report.loggedDays == 0 && report.totalWorkouts == 0 && report.totalWaterMl == 0) {
            return "No meals logged this past week. Tap to open your weekly report."
        }
        val unitLabel = if (energyUnit == EnergyUnit.KJ) "kJ" else "kcal"
        val line1 = buildList {
            add("${report.loggedDays}/7 days logged")
            report.avgCalories?.let { add("Avg ${energyUnit.displayValue(it)} $unitLabel/day") }
            if (report.calorieTargetDays > 0) add("${report.calorieTargetDays} on target")
        }
        val line2 = buildList {
            report.avgProtein?.let { add("P ${it.roundToInt()}g") }
            report.avgCarbs?.let { add("C ${it.roundToInt()}g") }
            report.avgFat?.let { add("F ${it.roundToInt()}g") }
            report.avgFiber?.takeIf { it >= 0.5 }?.let { add("Fiber ${it.roundToInt()}g") }
        }
        val line3 = buildList {
            if (report.totalWaterMl > 0) add("Water ${waterUnit.format(report.totalWaterMl)}")
            if (report.totalWorkouts > 0) {
                val burnTail = if (report.totalWorkoutBurn > 0) " (${energyUnit.displayValue(report.totalWorkoutBurn)} $unitLabel)" else ""
                add("${report.totalWorkouts} workout${if (report.totalWorkouts == 1) "" else "s"}$burnTail")
            }
        }
        return buildString {
            append(line1.joinToString(" · "))
            if (line2.isNotEmpty()) append("\nAvg macros: ").append(line2.joinToString(" · "))
            if (line3.isNotEmpty()) append("\n").append(line3.joinToString(" · "))
        }
    }
}
