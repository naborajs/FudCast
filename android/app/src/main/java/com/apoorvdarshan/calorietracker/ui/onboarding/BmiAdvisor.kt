package com.apoorvdarshan.calorietracker.ui.onboarding

import com.apoorvdarshan.calorietracker.models.WeightGoal
import kotlin.math.pow
import kotlin.math.roundToInt

/** Pure JVM helper that calculates BMI and gives grounded, age-aware goal guidance. */
object BmiAdvisor {
    enum class Category(val label: String) {
        UNDERWEIGHT("Underweight"),
        HEALTHY("Healthy weight"),
        OVERWEIGHT("Overweight"),
        OBESE("Above healthy range")
    }

    data class Advice(
        val bmi: Double,
        val category: Category,
        val suggestedGoal: WeightGoal,
        val headline: String,
        val message: String,
        val isTeen: Boolean
    )

    fun calculate(weightKg: Double, heightCm: Int): Double {
        if (weightKg <= 0.0 || heightCm <= 0) return 0.0
        val m = heightCm / 100.0
        return weightKg / m.pow(2.0)
    }

    fun analyze(weightKg: Double, heightCm: Int, ageYears: Int): Advice {
        val bmi = calculate(weightKg, heightCm)
        val rounded = ((bmi * 10.0).roundToInt() / 10.0)
        val isTeen = ageYears in 13..17
        val category = when {
            bmi < 18.5 -> Category.UNDERWEIGHT
            bmi < 25.0 -> Category.HEALTHY
            bmi < 30.0 -> Category.OVERWEIGHT
            else -> Category.OBESE
        }
        return when (category) {
            Category.UNDERWEIGHT -> Advice(
                bmi = rounded,
                category = category,
                suggestedGoal = WeightGoal.GAIN,
                headline = "BMI $rounded · Underweight",
                message = if (isTeen) {
                    "You're still growing — focus on balanced meals, enough protein, and light strength work rather than cutting weight."
                } else {
                    "Your weight is below the typical range for your height. Consider gaining weight steadily with protein-rich meals and strength training."
                },
                isTeen = isTeen
            )
            Category.HEALTHY -> Advice(
                bmi = rounded,
                category = category,
                suggestedGoal = WeightGoal.MAINTAIN,
                headline = "BMI $rounded · Healthy weight",
                message = if (isTeen) {
                    "Great height and healthy weight! Avoid aggressive dieting — focus on eating well, staying active, and building lean muscle."
                } else {
                    "You're already in a healthy range for your height. Maintaining weight or building lean muscle with high protein is a great fit — avoid steep fat loss unless advised."
                },
                isTeen = isTeen
            )
            Category.OVERWEIGHT -> Advice(
                bmi = rounded,
                category = category,
                suggestedGoal = WeightGoal.LOSE,
                headline = "BMI $rounded · Overweight",
                message = if (isTeen) {
                    "Focus on gentle, sustainable habits — daily movement, whole foods, and steady protein rather than extreme deficits."
                } else {
                    "A gentle, steady fat-loss pace (0.25–0.5 kg/week) with plenty of protein and resistance exercise works well here."
                },
                isTeen = isTeen
            )
            Category.OBESE -> Advice(
                bmi = rounded,
                category = category,
                suggestedGoal = WeightGoal.LOSE,
                headline = "BMI $rounded · Above healthy range",
                message = if (isTeen) {
                    "For teens, healthy habits matter most — check in with a doctor or parent and focus on whole foods and daily activity."
                } else {
                    "Steady fat loss (0.5 kg/week) paired with high protein and daily walking is sustainable and protects muscle. Consider a doctor check-in too."
                },
                isTeen = isTeen
            )
        }
    }

    /** Warns when a chosen goal conflicts with the user's current BMI (e.g., cutting when already lean). */
    fun goalWarning(goal: WeightGoal, weightKg: Double, heightCm: Int, ageYears: Int): String? {
        val bmi = calculate(weightKg, heightCm)
        if (bmi <= 0.0) return null
        return when {
            goal == WeightGoal.LOSE && bmi < 18.5 ->
                "Your BMI is already below 18.5. Cutting more weight isn't recommended — consider Maintain or Gain instead."
            goal == WeightGoal.LOSE && bmi < 21.5 ->
                "You're already lean for your height (BMI ${((bmi * 10).roundToInt() / 10.0)}). Rather than steep fat loss, consider Maintain or building lean muscle."
            goal == WeightGoal.LOSE && ageYears in 13..17 ->
                "At age $ageYears, keep calories moderate and avoid aggressive deficits — prioritize growth, protein, and daily movement."
            goal == WeightGoal.GAIN && bmi >= 27.0 ->
                "Your BMI is currently ${((bmi * 10).roundToInt() / 10.0)}. If your goal is muscle, a small maintenance/recomp plan may feel better than a large surplus."
            else -> null
        }
    }
}
