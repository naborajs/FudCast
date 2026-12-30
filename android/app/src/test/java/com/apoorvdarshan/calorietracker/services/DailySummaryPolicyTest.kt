package com.apoorvdarshan.calorietracker.services

import com.apoorvdarshan.calorietracker.models.EnergyUnit
import com.apoorvdarshan.calorietracker.models.FoodEntry
import com.apoorvdarshan.calorietracker.models.FoodSource
import com.apoorvdarshan.calorietracker.models.WaterUnit
import com.apoorvdarshan.calorietracker.ui.home.DailyReportCalculator
import com.apoorvdarshan.calorietracker.ui.home.MicronutrientTotals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

class DailySummaryPolicyTest {
    @Test
    fun `measured total burn wins over active plus bmr fallback`() {
        assertEquals(
            2_400,
            DailySummaryPolicy.resolveBurnedCalories(
                measuredTotalCalories = 2_400,
                externalActiveCalories = 500,
                profileBmrCalories = 1_700
            )
        )
    }

    @Test
    fun `active plus bmr is used when measured total is missing`() {
        assertEquals(
            2_200,
            DailySummaryPolicy.resolveBurnedCalories(
                measuredTotalCalories = null,
                externalActiveCalories = 500,
                profileBmrCalories = 1_700
            )
        )
    }

    @Test
    fun `missing measured and active burn keeps static summary fallback`() {
        assertNull(
            DailySummaryPolicy.resolveBurnedCalories(
                measuredTotalCalories = null,
                externalActiveCalories = 0,
                profileBmrCalories = 1_700
            )
        )
    }

    @Test
    fun `burn above intake is a deficit`() {
        val result = DailySummaryPolicy.balance(eatenCalories = 2_000, burnedCalories = 2_400)
        assertEquals(CalorieBalanceDirection.DEFICIT, result.direction)
        assertEquals(400, result.differenceCalories)
    }

    @Test
    fun `intake above burn is a surplus`() {
        val result = DailySummaryPolicy.balance(eatenCalories = 2_600, burnedCalories = 2_400)
        assertEquals(CalorieBalanceDirection.SURPLUS, result.direction)
        assertEquals(200, result.differenceCalories)
    }

    @Test
    fun `equal intake and burn is balanced`() {
        val result = DailySummaryPolicy.balance(eatenCalories = 2_400, burnedCalories = 2_400)
        assertEquals(CalorieBalanceDirection.BALANCED, result.direction)
        assertEquals(0, result.differenceCalories)
    }

    @Test
    fun `morning noon and early afternoon schedules summarize yesterday`() {
        val today = LocalDate.of(2026, 12, 30)
        val yesterday = LocalDate.of(2026, 12, 29)
        assertEquals(yesterday, DailySummaryPolicy.reportDateFor(today, scheduledHour = 8))
        assertEquals(yesterday, DailySummaryPolicy.reportDateFor(today, scheduledHour = 12))
        assertEquals(yesterday, DailySummaryPolicy.reportDateFor(today, scheduledHour = 15))
        assertTrue(DailySummaryPolicy.isYesterdayRecap(0))
        assertTrue(DailySummaryPolicy.isYesterdayRecap(8))
        assertTrue(DailySummaryPolicy.isYesterdayRecap(12))
        assertTrue(DailySummaryPolicy.isYesterdayRecap(15))
    }

    @Test
    fun `late afternoon and evening schedules summarize today`() {
        val today = LocalDate.of(2026, 12, 30)
        assertEquals(today, DailySummaryPolicy.reportDateFor(today, scheduledHour = 16))
        assertEquals(today, DailySummaryPolicy.reportDateFor(today, scheduledHour = 21))
        assertFalse(DailySummaryPolicy.isYesterdayRecap(16))
        assertFalse(DailySummaryPolicy.isYesterdayRecap(21))
        assertFalse(DailySummaryPolicy.isYesterdayRecap(23))
    }

    @Test
    fun `goal alert evaluation triggers calorie protein water and streak alerts once`() {
        val date = LocalDate.of(2026, 12, 30)
        val firstPass = DailySummaryPolicy.evaluateGoalAlerts(
            date = date,
            totalCalories = 2_000,
            calorieGoal = 2_000,
            totalProtein = 150.0,
            proteinGoal = 140,
            waterMl = 2_500,
            waterGoalMl = 2_000,
            waterTrackingEnabled = true,
            activeStreakDays = 7,
            alreadySentKeys = emptySet()
        )
        assertEquals(
            setOf(
                GoalAlertKind.CALORIE_TARGET,
                GoalAlertKind.PROTEIN_GOAL,
                GoalAlertKind.WATER_GOAL,
                GoalAlertKind.STREAK_MILESTONE
            ),
            firstPass.map { it.kind }.toSet()
        )

        val sent = firstPass.map { it.key }.toSet()
        val secondPass = DailySummaryPolicy.evaluateGoalAlerts(
            date = date,
            totalCalories = 2_000,
            calorieGoal = 2_000,
            totalProtein = 150.0,
            proteinGoal = 140,
            waterMl = 2_500,
            waterGoalMl = 2_000,
            waterTrackingEnabled = true,
            activeStreakDays = 7,
            alreadySentKeys = sent
        )
        assertTrue(secondPass.isEmpty())
    }

    @Test
    fun `calorie alert respects 90 to 105 percent band`() {
        val date = LocalDate.of(2026, 12, 30)
        val tooLow = DailySummaryPolicy.evaluateGoalAlerts(
            date = date, totalCalories = 1_799, calorieGoal = 2_000,
            totalProtein = 0.0, proteinGoal = 0, waterMl = 0, waterGoalMl = 0,
            waterTrackingEnabled = false, activeStreakDays = 1, alreadySentKeys = emptySet()
        )
        val tooHigh = DailySummaryPolicy.evaluateGoalAlerts(
            date = date, totalCalories = 2_101, calorieGoal = 2_000,
            totalProtein = 0.0, proteinGoal = 0, waterMl = 0, waterGoalMl = 0,
            waterTrackingEnabled = false, activeStreakDays = 1, alreadySentKeys = emptySet()
        )
        val inBand = DailySummaryPolicy.evaluateGoalAlerts(
            date = date, totalCalories = 2_100, calorieGoal = 2_000,
            totalProtein = 0.0, proteinGoal = 0, waterMl = 0, waterGoalMl = 0,
            waterTrackingEnabled = false, activeStreakDays = 1, alreadySentKeys = emptySet()
        )
        assertTrue(tooLow.isEmpty())
        assertTrue(tooHigh.isEmpty())
        assertEquals(listOf(GoalAlertKind.CALORIE_TARGET), inBand.map { it.kind })
    }

    @Test
    fun `notification body uses friendly yesterday label macros fiber water and energy unit`() {
        val zone = ZoneId.of("UTC")
        val today = LocalDate.of(2026, 12, 30)
        val yesterday = today.minusDays(1)
        val entry = FoodEntry(
            name = "Dal Rice",
            calories = 1_000,
            protein = 40.0,
            carbs = 120.0,
            fat = 25.0,
            fiber = 12.0,
            timestamp = yesterday.atTime(13, 0).atZone(zone).toInstant(),
            source = FoodSource.MANUAL
        )
        val report = DailyReportCalculator.computeDaily(
            date = yesterday,
            allFoods = listOf(entry),
            allWaters = emptyList(),
            allWorkouts = emptyList(),
            calorieGoal = 2_000,
            proteinGoal = 100,
            carbsGoal = 220,
            fatGoal = 65,
            waterGoalMl = 2_000,
            zone = zone
        ).copy(waterMl = 1_500)

        val kcalBody = DailyReportCalculator.formatNotificationBody(
            report = report,
            energyUnit = EnergyUnit.KCAL,
            waterUnit = WaterUnit.MILLILITERS,
            today = today
        )
        assertTrue(kcalBody.startsWith("Yesterday: 1000 / 2000 kcal"))
        assertTrue(kcalBody.contains("40/100g protein"))
        assertTrue(kcalBody.contains("C 120g"))
        assertTrue(kcalBody.contains("F 25g"))
        assertTrue(kcalBody.contains("Fiber 12g"))

        val backfilledAlerts = DailySummaryPolicy.evaluateGoalAlerts(
            date = yesterday,
            totalCalories = 2000,
            calorieGoal = 2000,
            totalProtein = 120.0,
            proteinGoal = 100,
            waterMl = 2500,
            waterGoalMl = 2000,
            waterTrackingEnabled = true,
            activeStreakDays = 2,
            alreadySentKeys = emptySet(),
            today = today
        )
        assertTrue("Past-date backfill must not fire 'today' goal alerts", backfilledAlerts.isEmpty())

        val kjBody = DailyReportCalculator.formatNotificationBody(
            report = report,
            energyUnit = EnergyUnit.KJ,
            waterUnit = WaterUnit.FLUID_OUNCES,
            today = today
        )
        assertTrue(kjBody.startsWith("Yesterday: 4184 / 8368 kJ"))
        assertTrue(kjBody.contains("fl oz"))
    }

    @Test
    fun `empty notification body uses friendly day label`() {
        val today = LocalDate.of(2026, 12, 30)
        val yesterday = today.minusDays(1)
        val emptyReport = DailyReportCalculator.computeDaily(
            date = yesterday,
            allFoods = emptyList(),
            allWaters = emptyList(),
            allWorkouts = emptyList(),
            calorieGoal = 2_000,
            proteinGoal = 100,
            carbsGoal = 200,
            fatGoal = 65,
            waterGoalMl = 2_000,
            zone = ZoneId.of("UTC")
        )
        assertEquals(
            "No meals logged on Yesterday. Tap to review your daily report.",
            DailyReportCalculator.formatNotificationBody(emptyReport, today = today)
        )
    }

    @Test
    fun `micronutrient hasAnyTracked detects fats caffeine and supplemental nutrients`() {
        assertTrue(MicronutrientTotals(monounsaturatedFat = 1.0).hasAnyTracked)
        assertTrue(MicronutrientTotals(polyunsaturatedFat = 1.0).hasAnyTracked)
        assertTrue(MicronutrientTotals(transFat = 0.2).hasAnyTracked)
        assertTrue(MicronutrientTotals(caffeine = 80.0).hasAnyTracked)
        assertTrue(MicronutrientTotals(supplementalNutrients = mapOf("creatine" to 5.0)).hasAnyTracked)
        assertFalse(MicronutrientTotals().hasAnyTracked)

        val food = FoodEntry(
            name = "Shake",
            calories = 200,
            protein = 25.0,
            carbs = 5.0,
            fat = 2.0,
            timestamp = Instant.parse("2026-12-30T10:00:00Z"),
            source = FoodSource.MANUAL,
            supplementalNutrients = mapOf("creatine" to 5.0)
        )
        val totals = MicronutrientTotals.fromEntries(listOf(food))
        assertEquals(5.0, totals.supplementalNutrients["creatine"] ?: 0.0, 0.001)
    }
}
