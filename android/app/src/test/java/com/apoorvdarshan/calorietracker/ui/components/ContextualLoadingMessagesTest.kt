package com.apoorvdarshan.calorietracker.ui.components

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class ContextualLoadingMessagesTest {

    @Test
    fun `nonFoodRoast handles detected object and generic null cleanly`() {
        val withObject = ContextualLoadingMessages.nonFoodRoast("pencil case", Random(42))
        assertTrue(withObject.contains("pencil case", ignoreCase = true))

        val vowelObject = ContextualLoadingMessages.nonFoodRoast("orange keyboard", Random(1))
        assertTrue(vowelObject.contains("an orange keyboard", ignoreCase = true))

        val generic = ContextualLoadingMessages.nonFoodRoast(null, Random(7))
        assertTrue(generic.isNotBlank())
        assertFalse(generic.contains("%s"))
    }

    @Test
    fun `poolFor personalizes messages for late night and low protein`() {
        val lateNight = ContextualLoadingMessages.poolFor(
            LoadingContext(hour = 23, mealCount = 2, proteinConsumed = 20.0, proteinGoal = 120.0, waterMl = 300, streakDays = 5)
        )
        assertTrue(lateNight.size >= 25)
        assertTrue(lateNight.take(15).any { it.contains("midnight", true) || it.contains("10 PM", true) || it.contains("night", true) || it.contains("hour", true) || it.contains("fridge", true) })
        assertTrue(lateNight.any { it.contains("protein", true) })
        assertTrue(lateNight.any { it.contains("water", true) || it.contains("Hydration", true) })
        assertTrue(lateNight.any { it.contains("touched grass", true) })
    }
}
