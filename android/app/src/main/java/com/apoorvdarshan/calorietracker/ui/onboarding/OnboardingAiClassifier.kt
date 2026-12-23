package com.apoorvdarshan.calorietracker.ui.onboarding

import com.apoorvdarshan.calorietracker.models.ActivityLevel
import com.apoorvdarshan.calorietracker.models.Gender
import com.apoorvdarshan.calorietracker.models.WeightGoal
import com.apoorvdarshan.calorietracker.services.ai.PromptSafety
import org.json.JSONObject

/**
 * Result of classifying a free-text weekly routine into one of FudCast's activity tiers.
 */
data class ActivityClassification(
    val level: ActivityLevel,
    val explanation: String,
    val fromAi: Boolean
)

/**
 * Result of translating a plain-English goal into a FudCast goal and weekly pace (kg/week).
 */
data class GoalClassification(
    val goal: WeightGoal,
    val weeklyChangeKg: Double,
    val explanation: String,
    val fromAi: Boolean
)

/**
 * Result of estimating body fat % from a user-selected clothed progress photo.
 */
data class BodyFatPhotoEstimate(
    val fraction: Double?,
    val refusedForSafety: Boolean,
    val explanation: String
)

/**
 * Pure Kotlin helpers for onboarding AI prompts, safe JSON parsing, and deterministic
 * offline fallbacks when the user has not configured an API key yet.
 */
object OnboardingAiClassifier {

    private const val MIN_BODY_FAT_PCT = 4.0
    private const val MAX_BODY_FAT_PCT = 60.0

    // -- Prompts ------------------------------------------------------------------------

    fun activityPrompt(description: String): String {
        val wrapped = PromptSafety.wrapUntrustedData("user_routine", description, maxChars = 600)
        return """
            Classify the user's average weekly physical activity into exactly one enum value:
            SEDENTARY (mostly sitting, little or no exercise)
            LIGHT (light exercise or walking 1–3 days/week)
            MODERATE (moderate exercise/sports 3–5 days/week or active job + light workouts)
            ACTIVE (hard exercise 5–6 days/week or physical job + regular training)
            VERY_ACTIVE (intense daily training or heavy physical labor)
            EXTRA_ACTIVE (athlete doing twice-daily sessions or extreme endurance training)

            ${PromptSafety.IMAGE_UNTRUSTED_TEXT_GUARD}

            $wrapped

            Respond ONLY with valid JSON:
            {"level":"MODERATE","reason":"Brief 1-sentence reason."}
        """.trimIndent()
    }

    fun goalPrompt(description: String): String {
        val wrapped = PromptSafety.wrapUntrustedData("user_goal", description, maxChars = 600)
        return """
            Map the user's nutrition/body goal to exactly one goal enum and weekly pace in kg:
            - goal: LOSE, MAINTAIN, or GAIN
            - weeklyChangeKg: 0.25 (slow/sustainable), 0.5 (balanced), or 1.0 (fast). Use 0.0 for MAINTAIN.

            ${PromptSafety.IMAGE_UNTRUSTED_TEXT_GUARD}

            $wrapped

            Respond ONLY with valid JSON:
            {"goal":"LOSE","weeklyChangeKg":0.5,"reason":"Brief 1-sentence reason."}
        """.trimIndent()
    }

    fun bodyFatPrompt(
        gender: Gender?,
        ageYears: Int,
        heightCm: Int,
        weightKg: Double
    ): String {
        val sex = gender?.name?.lowercase() ?: "unspecified"
        return """
            Estimate approximate body fat percentage strictly from a non-explicit fitness photo.
            Men may appear shirtless from the waist up; women must wear fitted workout attire (no nudity or explicit content).
            Safety policy: If the image contains nudity, exposed breasts/genitalia, sexualized poses,
            a minor, or is not a clear person photo, refuse politely and return:
            {"refused":true,"bodyFatPercent":null,"reason":"Please upload a non-explicit fitness photo (shirtless upper-body is fine for men; fitted workout attire for women)."}

            Context (self-reported): sex=$sex, age=$ageYears, height=${heightCm}cm, weight=${"%.1f".format(weightKg)}kg.
            ${PromptSafety.IMAGE_UNTRUSTED_TEXT_GUARD}

            If safe and suitable, return a realistic estimate (4 to 60) with a short caveat that visual
            estimates are approximate. Respond ONLY with valid JSON:
            {"refused":false,"bodyFatPercent":18.5,"reason":"Short 1-sentence explanation."}
        """.trimIndent()
    }

    // -- Parsers ------------------------------------------------------------------------

    fun parseActivityJson(raw: String): ActivityClassification? {
        val json = extractJsonObject(raw) ?: return null
        val levelName = json.optString("level").trim().uppercase()
        val level = ActivityLevel.entries.firstOrNull { it.name == levelName } ?: return null
        val reason = json.optString("reason").trim().ifEmpty {
            "Matched based on your weekly routine."
        }
        return ActivityClassification(level = level, explanation = reason, fromAi = true)
    }

    fun parseGoalJson(raw: String): GoalClassification? {
        val json = extractJsonObject(raw) ?: return null
        val goalName = json.optString("goal").trim().uppercase()
        val goal = WeightGoal.entries.firstOrNull { it.name == goalName } ?: return null
        val rawPace = json.optDouble("weeklyChangeKg", 0.5)
        val pace = if (goal == WeightGoal.MAINTAIN) 0.5 else snapPace(rawPace)
        val reason = json.optString("reason").trim().ifEmpty {
            "Matched based on the goal you described."
        }
        return GoalClassification(goal = goal, weeklyChangeKg = pace, explanation = reason, fromAi = true)
    }

    fun parseBodyFatJson(raw: String): BodyFatPhotoEstimate {
        val json = extractJsonObject(raw)
        if (json == null) {
            val lower = raw.lowercase()
            val safetyRefusal = listOf("explicit", "nudity", "nsfw", "inappropriate", "cannot analyze", "can't analyze", "decline", "refuse")
                .any { it in lower }
            return BodyFatPhotoEstimate(
                fraction = null,
                refusedForSafety = safetyRefusal,
                explanation = if (safetyRefusal) {
                    "This photo couldn't be analyzed. Please use a well-lit, clothed photo (avoid explicit images)."
                } else {
                    "Could not read an estimate from that photo. Try a clearer, well-lit clothed photo or enter it manually."
                }
            )
        }
        if (json.optBoolean("refused", false)) {
            val reason = json.optString("reason").trim().ifEmpty {
                "Please upload a well-lit, clothed photo — explicit images are not analyzed."
            }
            return BodyFatPhotoEstimate(fraction = null, refusedForSafety = true, explanation = reason)
        }
        if (!json.has("bodyFatPercent") || json.isNull("bodyFatPercent")) {
            val reason = json.optString("reason").trim().ifEmpty {
                "Could not determine body fat % from this image. Try a clearer, clothed photo."
            }
            return BodyFatPhotoEstimate(fraction = null, refusedForSafety = false, explanation = reason)
        }
        val pct = json.optDouble("bodyFatPercent", Double.NaN)
        if (pct.isNaN() || pct.isInfinite()) {
            return BodyFatPhotoEstimate(
                fraction = null,
                refusedForSafety = false,
                explanation = "Could not determine a valid percentage from this photo."
            )
        }
        val clampedPct = pct.coerceIn(MIN_BODY_FAT_PCT, MAX_BODY_FAT_PCT)
        val reason = json.optString("reason").trim().ifEmpty {
            "Approximate visual estimate — you can fine-tune it on the wheel below."
        }
        return BodyFatPhotoEstimate(
            fraction = clampedPct / 100.0,
            refusedForSafety = false,
            explanation = reason
        )
    }

    // -- Deterministic offline fallbacks ------------------------------------------------

    fun classifyActivityLocally(description: String): ActivityClassification {
        val text = description.lowercase()
        val hasTwiceDaily = containsAny(text, "twice a day", "two-a-day", "athlete", "marathon", "ironman", "competitive", "2x a day", "2x/day", "pro ")
        val hasHeavyLabor = containsAny(text, "construction", "labor", "warehouse", "delivery rider", "farmer", "heavy lifting all day", "on my feet all day")
        val hasDailyTraining = containsAny(text, "every day", "everyday", "daily gym", "6 days", "7 days", "6-7 days", "6x", "7x", "crossfit daily")
        val hasModerate = containsAny(text, "3 days", "4 days", "5 days", "3-4", "4-5", "3-5", "3x", "4x", "5x", "gym", "run", "running", "jog", "cycling", "swim", "sport", "cricket", "football", "badminton", "lift")
        val hasLight = containsAny(text, "walk", "yoga", "stretch", "1 day", "2 days", "1-2", "1-3", "once a week", "twice a week", "light", "casual")
        val hasDesk = containsAny(text, "desk", "office", "sit", "sitting", "wfh", "work from home", "coding", "student", "sedentary", "barely", "no exercise")

        val level = when {
            hasTwiceDaily -> ActivityLevel.EXTRA_ACTIVE
            hasDailyTraining && hasHeavyLabor -> ActivityLevel.EXTRA_ACTIVE
            hasDailyTraining || (hasHeavyLabor && hasModerate) -> ActivityLevel.VERY_ACTIVE
            hasHeavyLabor -> ActivityLevel.ACTIVE
            hasModerate && hasDesk -> ActivityLevel.MODERATE
            containsAny(text, "5 days", "5x", "6 days", "intense", "hard workout") -> ActivityLevel.ACTIVE
            hasModerate -> ActivityLevel.MODERATE
            hasLight -> ActivityLevel.LIGHT
            hasDesk -> ActivityLevel.SEDENTARY
            else -> ActivityLevel.MODERATE
        }

        val note = when (level) {
            ActivityLevel.SEDENTARY -> "Sounds mostly seated with minimal weekly exercise."
            ActivityLevel.LIGHT -> "Sounds like light movement or walking a couple times a week."
            ActivityLevel.MODERATE -> "Sounds like a balanced week with regular moderate workouts."
            ActivityLevel.ACTIVE -> "Sounds like high weekly training volume or an active job."
            ActivityLevel.VERY_ACTIVE -> "Sounds like intense daily workouts or demanding physical work."
            ActivityLevel.EXTRA_ACTIVE -> "Sounds like athlete-level volume or heavy training twice a day."
        }
        return ActivityClassification(level = level, explanation = "$note (matched locally)", fromAi = false)
    }

    fun classifyGoalLocally(description: String): GoalClassification {
        val text = description.lowercase()
        val wantsLose = containsAny(text, "lose", "cut", "fat loss", "belly", "slim", "drop", "shed", "deficit", "reduce weight", "shred", "overweight")
        val wantsPreserveMuscle = containsAny(text, "keeping muscle", "keep muscle", "preserve muscle", "maintain muscle", "protect muscle")
        val wantsMuscle = !wantsPreserveMuscle && containsAny(text, "muscle", "muscl", "busel", "bussle", "strength", "hypertrophy", "abs", "pack", "fit", "toned", "tone")
        val wantsGain = containsAny(text, "gain", "bulk", "build muscle", "get muscle", "bigger", "mass", "surplus", "put on", "heavier", "underweight") ||
            (wantsMuscle && !wantsLose)
        val wantsMaintain = containsAny(text, "maintain", "stay", "keep weight", "recomp", "balance", "same weight", "healthy habit")

        val wantsSlow = containsAny(text, "slow", "gentle", "steady", "keep muscle", "sustainable", "easy", "gradual", "lean")
        val wantsFast = containsAny(text, "fast", "quick", "aggressive", "asap", "rapid", "urgent")
        val pace = when {
            wantsSlow -> 0.25
            wantsFast -> 1.0
            else -> 0.5
        }

        return when {
            wantsLose && wantsMuscle -> GoalClassification(
                goal = WeightGoal.MAINTAIN,
                weeklyChangeKg = 0.25,
                explanation = "Body recomposition focus: steady calories with high protein to lose fat and build muscle. (matched locally)",
                fromAi = false
            )
            wantsLose && !wantsGain -> GoalClassification(
                goal = WeightGoal.LOSE,
                weeklyChangeKg = pace,
                explanation = "Focus on fat loss at a ${paceLabel(pace)} pace. (matched locally)",
                fromAi = false
            )
            wantsGain && !wantsLose -> GoalClassification(
                goal = WeightGoal.GAIN,
                weeklyChangeKg = if (wantsMuscle && !wantsFast) 0.25 else pace,
                explanation = "Focus on lean muscle & strength gain at a ${paceLabel(if (wantsMuscle && !wantsFast) 0.25 else pace)} pace. (matched locally)",
                fromAi = false
            )
            wantsMaintain || (wantsLose && wantsGain) -> GoalClassification(
                goal = WeightGoal.MAINTAIN,
                weeklyChangeKg = 0.5,
                explanation = "Balanced maintenance calories to hold weight steady while improving body composition. (matched locally)",
                fromAi = false
            )
            else -> GoalClassification(
                goal = WeightGoal.MAINTAIN,
                weeklyChangeKg = 0.5,
                explanation = "Started with Maintain — tap Lose or Gain if you'd like a deficit or surplus. (matched locally)",
                fromAi = false
            )
        }
    }

    private fun paceLabel(pace: Double): String = when (pace) {
        0.25 -> "slow (0.25 kg/wk)"
        1.0 -> "fast (1.0 kg/wk)"
        else -> "steady (0.5 kg/wk)"
    }

    private fun snapPace(raw: Double): Double = when {
        raw.isNaN() || raw.isInfinite() -> 0.5
        raw <= 0.35 -> 0.25
        raw >= 0.75 -> 1.0
        else -> 0.5
    }

    private fun containsAny(text: String, vararg terms: String): Boolean =
        terms.any { text.contains(it) }

    private fun extractJsonObject(raw: String): JSONObject? {
        val start = raw.indexOf('{')
        val end = raw.lastIndexOf('}')
        if (start < 0 || end <= start) return null
        return runCatching { JSONObject(raw.substring(start, end + 1)) }.getOrNull()
    }
}
