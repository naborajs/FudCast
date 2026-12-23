package com.apoorvdarshan.calorietracker.ui.onboarding

import com.apoorvdarshan.calorietracker.models.ActivityLevel
import com.apoorvdarshan.calorietracker.models.WeightGoal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OnboardingAiClassifierTest {

    @Test
    fun `local activity classifier matches desk job with moderate gym`() {
        val result = OnboardingAiClassifier.classifyActivityLocally(
            "Desk job 9-6, walk 20 mins daily, gym 3 days a week"
        )
        assertEquals(ActivityLevel.MODERATE, result.level)
        assertFalse(result.fromAi)
    }

    @Test
    fun `local activity classifier matches heavy labor and daily training`() {
        val result = OnboardingAiClassifier.classifyActivityLocally(
            "Construction labor and gym every day"
        )
        assertEquals(ActivityLevel.EXTRA_ACTIVE, result.level)
    }

    @Test
    fun `local activity classifier matches sedentary office worker`() {
        val result = OnboardingAiClassifier.classifyActivityLocally(
            "Mostly sitting at an office desk, barely any exercise"
        )
        assertEquals(ActivityLevel.SEDENTARY, result.level)
    }

    @Test
    fun `local goal classifier detects slow fat loss`() {
        val result = OnboardingAiClassifier.classifyGoalLocally(
            "Lose belly fat slowly while keeping muscle"
        )
        assertEquals(WeightGoal.LOSE, result.goal)
        assertEquals(0.25, result.weeklyChangeKg, 0.001)
    }

    @Test
    fun `local goal classifier detects fast bulk`() {
        val result = OnboardingAiClassifier.classifyGoalLocally(
            "Want to bulk up and gain muscle fast"
        )
        assertEquals(WeightGoal.GAIN, result.goal)
        assertEquals(1.0, result.weeklyChangeKg, 0.001)
    }

    @Test
    fun `parseActivityJson extracts valid enum and reason`() {
        val parsed = OnboardingAiClassifier.parseActivityJson(
            """```json
            {"level":"ACTIVE","reason":"High training volume across the week."}
            ```"""
        )
        assertNotNull(parsed)
        assertEquals(ActivityLevel.ACTIVE, parsed?.level)
        assertTrue(parsed?.fromAi == true)
    }

    @Test
    fun `parseGoalJson snaps pace and rejects unknown goal`() {
        val parsed = OnboardingAiClassifier.parseGoalJson(
            """{"goal":"LOSE","weeklyChangeKg":0.48,"reason":"Steady deficit."}"""
        )
        assertNotNull(parsed)
        assertEquals(WeightGoal.LOSE, parsed?.goal)
        assertEquals(0.5, parsed?.weeklyChangeKg ?: 0.0, 0.001)
        assertNull(OnboardingAiClassifier.parseGoalJson("""{"goal":"INVALID"}"""))
    }

    @Test
    fun `parseBodyFatJson clamps percentage and handles safety refusal`() {
        val clamped = OnboardingAiClassifier.parseBodyFatJson(
            """{"refused":false,"bodyFatPercent":85.0,"reason":"Clamped estimate."}"""
        )
        assertFalse(clamped.refusedForSafety)
        assertEquals(0.60, clamped.fraction ?: 0.0, 0.001)

        val refused = OnboardingAiClassifier.parseBodyFatJson(
            """{"refused":true,"bodyFatPercent":null,"reason":"Explicit images are not analyzed."}"""
        )
        assertTrue(refused.refusedForSafety)
        assertNull(refused.fraction)

        val proseRefusal = OnboardingAiClassifier.parseBodyFatJson(
            "I cannot analyze explicit or nudity images."
        )
        assertTrue(proseRefusal.refusedForSafety)
        assertNull(proseRefusal.fraction)
    }
}
