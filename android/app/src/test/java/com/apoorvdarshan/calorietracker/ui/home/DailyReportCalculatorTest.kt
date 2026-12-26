package com.apoorvdarshan.calorietracker.ui.home

import com.apoorvdarshan.calorietracker.models.FoodEntry
import com.apoorvdarshan.calorietracker.models.FoodSource
import com.apoorvdarshan.calorietracker.models.MealType
import com.apoorvdarshan.calorietracker.models.WaterEntry
import com.apoorvdarshan.calorietracker.models.WeightEntry
import com.apoorvdarshan.calorietracker.models.WorkoutDate
import com.apoorvdarshan.calorietracker.models.WorkoutSession
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset

class DailyReportCalculatorTest {
    private val zone = ZoneOffset.UTC
    private val day = LocalDate.of(2026, 12, 26)

    @Test
    fun `computeDaily summarizes meals, macros, water, workouts, and streak for exact target date`() {
        val yesterday = day.minusDays(1)
        val foods = listOf(
            FoodEntry(
                name = "Oats", calories = 400, protein = 20.0, carbs = 55.0, fat = 10.0, fiber = 6.0,
                timestamp = yesterday.atTime(9, 0).atZone(zone).toInstant(),
                source = FoodSource.SNAP_FOOD, mealType = MealType.BREAKFAST
            ),
            FoodEntry(
                name = "Dal Chawal", calories = 650, protein = 28.0, carbs = 95.0, fat = 16.0, fiber = 9.0,
                timestamp = day.atTime(13, 30).atZone(zone).toInstant(),
                source = FoodSource.SNAP_FOOD, mealType = MealType.LUNCH
            ),
            FoodEntry(
                name = "Brinjal Fry & Roti", calories = 500, protein = 16.0, carbs = 52.0, fat = 22.0, fiber = 7.0,
                timestamp = day.atTime(20, 30).atZone(zone).toInstant(),
                source = FoodSource.SNAP_FOOD, mealType = MealType.DINNER
            )
        )
        val waters = listOf(
            WaterEntry(date = day.atTime(10, 0).atZone(zone).toInstant(), milliliters = 500),
            WaterEntry(date = day.atTime(15, 0).atZone(zone).toInstant(), milliliters = 750)
        )
        val workouts = listOf(
            WorkoutSession(
                diaryDateKey = WorkoutDate.key(day),
                startedAt = day.atTime(18, 0).atZone(zone).toInstant(),
                completedAt = day.atTime(18, 45).atZone(zone).toInstant(),
                durationSeconds = 2700,
                exercises = emptyList(),
                caloriesBurned = 280
            )
        )

        val report = DailyReportCalculator.computeDaily(
            date = day,
            allFoods = foods,
            allWaters = waters,
            allWorkouts = workouts,
            calorieGoal = 2000,
            proteinGoal = 120,
            carbsGoal = 220,
            fatGoal = 65,
            waterGoalMl = 2500,
            zone = zone
        )

        assertEquals(day, report.date)
        assertEquals(1150, report.totalCalories)
        assertEquals(44.0, report.totalProtein, 0.01)
        assertEquals(16.0, report.totalFiber, 0.01)
        assertEquals(1250, report.waterMl)
        assertEquals(1, report.workoutCount)
        assertEquals(280, report.workoutBurnCalories)
        assertEquals(2, report.mealCount)
        assertEquals(2, report.activeStreakDays)

        val body = DailyReportCalculator.formatNotificationBody(report)
        assertTrue(body.contains("1150 / 2000 kcal"))
        assertTrue(body.contains("44/120g protein"))
        assertTrue(body.contains("2-day streak"))
    }

    @Test
    fun `computeWeekly calculates 7-day averages, hit days, and weight change`() {
        val foods = listOf(
            FoodEntry(
                name = "Day1", calories = 2000, protein = 130.0, carbs = 200.0, fat = 60.0,
                timestamp = day.minusDays(2).atTime(12, 0).atZone(zone).toInstant(),
                source = FoodSource.MANUAL, mealType = MealType.LUNCH
            ),
            FoodEntry(
                name = "Day2", calories = 1800, protein = 110.0, carbs = 180.0, fat = 55.0,
                timestamp = day.atTime(12, 0).atZone(zone).toInstant(),
                source = FoodSource.MANUAL, mealType = MealType.LUNCH
            )
        )
        val weights = listOf(
            WeightEntry(date = day.minusDays(5).atTime(8, 0).atZone(zone).toInstant(), weightKg = 70.5),
            WeightEntry(date = day.atTime(8, 0).atZone(zone).toInstant(), weightKg = 69.8)
        )

        val weekly = DailyReportCalculator.computeWeekly(
            endDate = day,
            allFoods = foods,
            allWaters = emptyList(),
            allWorkouts = emptyList(),
            allWeights = weights,
            calorieGoal = 2000,
            proteinGoal = 120,
            zone = zone
        )

        assertEquals(7, weekly.days.size)
        assertEquals(2, weekly.loggedDays)
        assertEquals(1900, weekly.avgCalories)
        assertEquals(2, weekly.calorieTargetDays)
        assertEquals(1, weekly.proteinGoalDays)
        assertEquals(-0.7, weekly.weightChangeKg!!, 0.01)
    }
}
