package com.apoorvdarshan.calorietracker.services

import com.apoorvdarshan.calorietracker.models.FoodEntry
import com.apoorvdarshan.calorietracker.models.FoodSource
import com.apoorvdarshan.calorietracker.models.MealType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset

class MealPatternAnalyzerTest {
    private val zone = ZoneOffset.UTC
    private val today = LocalDate.of(2026, 12, 26)

    @Test
    fun `learns median eating time, prefers photo logs, and subtracts lead time`() {
        val entries = listOf(
            // 3 lunch photos around 13:15 + 1 outlier at 16:00
            FoodEntry(name = "Dal", calories = 500, protein = 20.0, carbs = 70.0, fat = 12.0,
                imageFilename = "a.jpg", timestamp = today.minusDays(1).atTime(13, 10).atZone(zone).toInstant(),
                source = FoodSource.SNAP_FOOD, mealType = MealType.LUNCH),
            FoodEntry(name = "Rice", calories = 550, protein = 18.0, carbs = 80.0, fat = 10.0,
                imageFilename = "b.jpg", timestamp = today.minusDays(2).atTime(13, 20).atZone(zone).toInstant(),
                source = FoodSource.SNAP_FOOD, mealType = MealType.LUNCH),
            FoodEntry(name = "Late", calories = 600, protein = 20.0, carbs = 75.0, fat = 16.0,
                imageFilename = "c.jpg", timestamp = today.minusDays(3).atTime(16, 0).atZone(zone).toInstant(),
                source = FoodSource.SNAP_FOOD, mealType = MealType.LUNCH),
            // Only 1 breakfast log -> should NOT learn yet
            FoodEntry(name = "Oats", calories = 350, protein = 12.0, carbs = 50.0, fat = 8.0,
                timestamp = today.minusDays(1).atTime(8, 30).atZone(zone).toInstant(),
                source = FoodSource.MANUAL, mealType = MealType.BREAKFAST)
        )

        val windows = MealPatternAnalyzer.analyze(entries, today = today, leadMinutes = 15, zone = zone)
        assertEquals(1, windows.size)
        val lunch = windows.single()
        assertEquals(MealType.LUNCH, lunch.mealType)
        assertEquals(13 * 60 + 20, lunch.typicalMinuteOfDay)
        assertEquals(13 * 60 + 5, lunch.remindMinuteOfDay)
    }

    @Test
    fun `suppresses reminder when meal already logged or another meal logged within 90 minutes`() {
        val lunchAt13 = listOf(
            FoodEntry(name = "Meal", calories = 450, protein = 20.0, carbs = 50.0, fat = 12.0,
                timestamp = today.atTime(13, 0).atZone(zone).toInstant(),
                source = FoodSource.SNAP_FOOD, mealType = MealType.LUNCH)
        )
        assertFalse(MealPatternAnalyzer.shouldSendReminder(MealType.LUNCH, 13 * 60 + 20, lunchAt13, zone))
        assertFalse(MealPatternAnalyzer.shouldSendReminder(MealType.SNACK, 14 * 60, lunchAt13, zone))
        assertTrue(MealPatternAnalyzer.shouldSendReminder(MealType.DINNER, 20 * 60 + 30, lunchAt13, zone))
    }
}
