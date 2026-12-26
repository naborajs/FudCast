package com.apoorvdarshan.calorietracker.services.ai

import com.apoorvdarshan.calorietracker.models.FoodEntry
import com.apoorvdarshan.calorietracker.models.FoodSource
import com.apoorvdarshan.calorietracker.models.MealType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.util.UUID

class ReportVerificationTest {

    @Test
    fun `applyRefined preserves identity media and updates micronutrients and macros`() {
        val id = UUID.randomUUID()
        val ts = Instant.ofEpochSecond(1_798_000_000L)
        val original = FoodEntry(
            id = id,
            name = "Fish Curry",
            calories = 260,
            protein = 18.0,
            carbs = 8.0,
            fat = 16.0,
            timestamp = ts,
            imageFilename = "meal_1.jpg",
            source = FoodSource.SNAP_FOOD,
            mealType = MealType.LUNCH,
            iron = null,
            calcium = null
        )
        val refinedAnalysis = FoodAnalysis(
            name = "Rohu Fish (2 pieces) + Mustard Curry Gravy",
            calories = 420,
            protein = 26.0,
            carbs = 10.0,
            fat = 29.0,
            servingSizeGrams = 240.0,
            iron = 2.4,
            calcium = 110.0,
            omega3 = 0.9,
            vitaminB12 = 3.2
        )

        val updated = ReportVerification.applyRefined(original, refinedAnalysis)
        assertEquals(id, updated.id)
        assertEquals(ts, updated.timestamp)
        assertEquals("meal_1.jpg", updated.imageFilename)
        assertEquals(MealType.LUNCH, updated.mealType)
        assertEquals(FoodSource.SNAP_FOOD, updated.source)
        assertEquals(420, updated.calories)
        assertEquals(2.4, updated.iron ?: 0.0, 0.001)
        assertEquals(4, MealAuditResult.countMicronutrients(updated))
        assertTrue(ReportVerification.hasMeaningfulChange(original, updated, modelFlag = false))
    }

    @Test
    fun `hasMeaningfulChange returns false for identical entries when model says unchanged`() {
        val base = FoodEntry(
            name = "Boiled Eggs",
            calories = 140,
            protein = 12.0,
            carbs = 1.0,
            fat = 10.0,
            source = FoodSource.TEXT_INPUT,
            mealType = MealType.BREAKFAST,
            iron = 1.8
        )
        val same = base.copy(calories = 145)
        assertFalse(ReportVerification.hasMeaningfulChange(base, same, modelFlag = false))
    }
}
