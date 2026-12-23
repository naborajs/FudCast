package com.apoorvdarshan.calorietracker.ui.onboarding

import com.apoorvdarshan.calorietracker.models.WeightGoal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BmiAdvisorTest {

    @Test
    fun `70kg 182cm teen is healthy BMI and warns against aggressive fat loss`() {
        val advice = BmiAdvisor.analyze(weightKg = 70.0, heightCm = 182, ageYears = 16)
        assertEquals(BmiAdvisor.Category.HEALTHY, advice.category)
        assertEquals(WeightGoal.MAINTAIN, advice.suggestedGoal)
        assertTrue(advice.isTeen)
        assertEquals(21.1, advice.bmi, 0.1)

        val warning = BmiAdvisor.goalWarning(WeightGoal.LOSE, weightKg = 70.0, heightCm = 182, ageYears = 16)
        assertNotNull(warning)
    }

    @Test
    fun `underweight user gets gain suggestion and cut warning`() {
        val advice = BmiAdvisor.analyze(weightKg = 55.0, heightCm = 182, ageYears = 22)
        assertEquals(BmiAdvisor.Category.UNDERWEIGHT, advice.category)
        assertEquals(WeightGoal.GAIN, advice.suggestedGoal)
        assertNotNull(BmiAdvisor.goalWarning(WeightGoal.LOSE, 55.0, 182, 22))
    }

    @Test
    fun `overweight adult gets steady fat loss suggestion without cut warning`() {
        val advice = BmiAdvisor.analyze(weightKg = 92.0, heightCm = 175, ageYears = 30)
        assertEquals(BmiAdvisor.Category.OBESE, advice.category)
        assertEquals(WeightGoal.LOSE, advice.suggestedGoal)
        assertNull(BmiAdvisor.goalWarning(WeightGoal.LOSE, 92.0, 175, 30))
        assertNotNull(BmiAdvisor.goalWarning(WeightGoal.GAIN, 92.0, 175, 30))
    }

    @Test
    fun `muscle typo phrase maps to lean muscle gain`() {
        val goal = OnboardingAiClassifier.classifyGoalLocally("I want to get busel and look athletic")
        assertEquals(WeightGoal.GAIN, goal.goal)
        assertEquals(0.25, goal.weeklyChangeKg, 0.001)
    }

    @Test
    fun `katch-mcardle and mifflin-st jeor formulas match clinical equations`() {
        val maleNoBf = com.apoorvdarshan.calorietracker.models.UserProfile(
            gender = com.apoorvdarshan.calorietracker.models.Gender.MALE,
            birthday = java.time.LocalDate.now().minusYears(25).atStartOfDay(java.time.ZoneId.systemDefault()).toInstant(),
            heightCm = 180.0,
            weightKg = 80.0,
            bodyFatPercentage = null
        )
        // Mifflin-St Jeor (male): 10*80 + 6.25*180 - 5*25 + 5 = 800 + 1125 - 125 + 5 = 1805
        assertEquals(1805.0, maleNoBf.bmr, 0.01)

        val femaleNoBf = maleNoBf.copy(gender = com.apoorvdarshan.calorietracker.models.Gender.FEMALE)
        // Mifflin-St Jeor (female): 800 + 1125 - 125 - 161 = 1639
        assertEquals(1639.0, femaleNoBf.bmr, 0.01)

        val withBf = maleNoBf.copy(bodyFatPercentage = 0.15)
        // Katch-McArdle: 370 + 21.6 * (80 * 0.85) = 370 + 21.6 * 68 = 1838.8
        assertEquals(1838.8, withBf.bmr, 0.01)
        assertEquals(1838.8 * com.apoorvdarshan.calorietracker.models.ActivityLevel.MODERATE.multiplier, withBf.tdee, 0.01)
    }
}
