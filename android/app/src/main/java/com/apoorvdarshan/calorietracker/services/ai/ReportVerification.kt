package com.apoorvdarshan.calorietracker.services.ai

import com.apoorvdarshan.calorietracker.models.FoodEntry
import com.apoorvdarshan.calorietracker.models.UserProfile
import org.json.JSONObject
import kotlin.math.abs
import kotlin.math.roundToInt

/** Proposed upgrade returned after re-auditing a logged meal against its saved image(s) & profile. */
data class MealAuditResult(
    val original: FoodEntry,
    val refined: FoodEntry,
    val changed: Boolean,
    val reason: String
) {
    val deltaCalories: Int get() = refined.calories - original.calories
    val deltaProtein: Double get() = refined.protein - original.protein
    val newlyFilledMicronutrients: Int get() = countMicronutrients(refined) - countMicronutrients(original)

    companion object {
        fun countMicronutrients(e: FoodEntry): Int = listOf(
            e.fiber, e.sugar, e.saturatedFat, e.cholesterol, e.omega3,
            e.sodium, e.potassium, e.calcium, e.iron, e.magnesium, e.zinc,
            e.vitaminA, e.vitaminC, e.vitaminD, e.vitaminB12, e.vitaminE, e.vitaminK, e.folate
        ).count { it != null && it > 0.0 }
    }
}

/**
 * Pure-JVM helpers for re-auditing logged meals during Daily Report review.
 * Checks cooking method, hidden oil/ghee/tadka sheen, rice/gravy volume, Bengali/Indian dish
 * accuracy, and missing vitamins/minerals against the saved meal image(s).
 */
object ReportVerification {

    fun buildAuditPrompt(
        entry: FoodEntry,
        profile: UserProfile?,
        usualMealsPerDay: Int,
        hasImages: Boolean
    ): String {
        val ingSummary = if (entry.ingredients.isEmpty()) "none recorded"
        else entry.ingredients.joinToString("; ") {
            "${it.name}: ${it.grams.roundToInt()}g (${it.calories} kcal, P${it.protein.roundToInt()}g C${it.carbs.roundToInt()}g F${it.fat.roundToInt()}g)"
        }
        val profileLine = if (profile != null) {
            "User profile: ${profile.gender.name.lowercase()}, age ${profile.age}, " +
                "${profile.heightCm.roundToInt()} cm, ${String.format(java.util.Locale.US, "%.1f", profile.weightKg)} kg, " +
                "goal=${profile.goal.name.lowercase()}, daily target=${profile.effectiveCalories} kcal, " +
                "usual meals/day=${usualMealsPerDay.coerceAtLeast(1)}."
        } else {
            "User usual meals/day=${usualMealsPerDay.coerceAtLeast(1)}."
        }
        val visualTask = if (hasImages) {
            "Re-examine the attached meal photo(s) VERY carefully from scratch — look at small details, side bowls, oil sheen/float, frying crust, gravy thickness, rice mound depth, potato/aloo pieces, fish/mutton/chicken piece counts, and Bengali/Indian home-cooking cues."
        } else {
            "No saved photo is attached; audit the recorded text, portion size, ingredients, and typical Indian/Bengali/global cooking oil for this exact dish."
        }
        return buildString {
            appendLine("AUDIT & REFINE PREVIOUSLY LOGGED MEAL.")
            appendLine(visualTask)
            appendLine(profileLine)
            appendLine("Previously recorded meal:")
            appendLine("- Name: ${entry.name}")
            appendLine("- Calories: ${entry.calories} kcal | P: ${entry.protein.roundToInt()}g | C: ${entry.carbs.roundToInt()}g | F: ${entry.fat.roundToInt()}g")
            appendLine("- Serving grams: ${entry.servingSizeGrams?.roundToInt() ?: "unknown"}")
            appendLine("- Ingredients: $ingSummary")
            entry.customNote?.takeIf { it.isNotBlank() }?.let {
                appendLine("- User note: ${PromptSafety.wrapUntrustedData("user_note", PromptSafety.sanitizeMealNote(it))}")
            }
            appendLine()
            appendLine("Check strictly for:")
            appendLine("1. Cooking method errors (boiled/steamed vs tawa vs shallow pan-fried/bhaja vs deep-fried beguni/luchi/pakora).")
            appendLine("2. Missed hidden cooking oil, mustard oil sheen, tadka ghee, butter, cashew/posto paste, or coconut milk calories.")
            appendLine("3. Undercounted rice/bhaat mound depth, gravy grams, or fish/chicken/mutton piece counts (ALWAYS keep pieces separate from gravy!).")
            appendLine("4. Misidentified Bengali/Indian/regional dishes or small side items.")
            appendLine("5. Missing minerals and vitamins (iron, calcium, magnesium, potassium, sodium, zinc, fiber, omega_3, vitamins A/C/D/B12/E/K, folate).")
            appendLine()
            appendLine("Respond ONLY with the complete food JSON object including TWO extra fields:")
            appendLine("\"audit_changed\": true/false, \"audit_reason\": \"<1 crisp sentence explaining what was corrected or confirming it looks accurate>\"")
            appendLine("Keep the exact schema:")
            appendLine("{\"name\":\"...\",\"audit_changed\":false,\"audit_reason\":\"...\",${AiPrompts.text("food.fields")}")
            appendLine()
            appendLine(AiPrompts.text("food.rules"))
        }
    }

    /** Parses `audit_changed` and `audit_reason` from raw model JSON safely. */
    fun parseAuditMeta(rawText: String): Pair<Boolean, String> {
        val cleaned = FoodJsonParser.extractJson(rawText)
        val obj = runCatching { JSONObject(cleaned) }.getOrNull()
        val changed = obj?.optBoolean("audit_changed", false) ?: false
        val reason = obj?.optString("audit_reason")
            ?.trim()
            ?.takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) }
            ?: if (changed) "Refined cooking oil, portions, or micronutrients." else "Looks accurate."
        return changed to reason.take(180)
    }

    /**
     * Merges a refined [FoodAnalysis] back onto [original], keeping identity, timestamp,
     * saved photo filenames, Health Connect linkage, and meal slot untouched.
     */
    fun applyRefined(original: FoodEntry, analysis: FoodAnalysis): FoodEntry = original.copy(
        name = analysis.name.takeIf { it.isNotBlank() } ?: original.name,
        calories = analysis.calories,
        protein = analysis.protein,
        carbs = analysis.carbs,
        fat = analysis.fat,
        emoji = analysis.emoji ?: original.emoji,
        sugar = analysis.sugar ?: original.sugar,
        addedSugar = analysis.addedSugar ?: original.addedSugar,
        fiber = analysis.fiber ?: original.fiber,
        saturatedFat = analysis.saturatedFat ?: original.saturatedFat,
        monounsaturatedFat = analysis.monounsaturatedFat ?: original.monounsaturatedFat,
        polyunsaturatedFat = analysis.polyunsaturatedFat ?: original.polyunsaturatedFat,
        transFat = analysis.transFat ?: original.transFat,
        cholesterol = analysis.cholesterol ?: original.cholesterol,
        caffeine = analysis.caffeine ?: original.caffeine,
        sodium = analysis.sodium ?: original.sodium,
        potassium = analysis.potassium ?: original.potassium,
        calcium = analysis.calcium ?: original.calcium,
        iron = analysis.iron ?: original.iron,
        magnesium = analysis.magnesium ?: original.magnesium,
        zinc = analysis.zinc ?: original.zinc,
        vitaminA = analysis.vitaminA ?: original.vitaminA,
        vitaminC = analysis.vitaminC ?: original.vitaminC,
        vitaminD = analysis.vitaminD ?: original.vitaminD,
        vitaminB12 = analysis.vitaminB12 ?: original.vitaminB12,
        vitaminE = analysis.vitaminE ?: original.vitaminE,
        vitaminK = analysis.vitaminK ?: original.vitaminK,
        folate = analysis.folate ?: original.folate,
        omega3 = analysis.omega3 ?: original.omega3,
        servingSizeGrams = analysis.servingSizeGrams.takeIf { it > 0.0 } ?: original.servingSizeGrams,
        ingredients = if (analysis.ingredients.isNotEmpty()) analysis.ingredients else original.ingredients,
        aiAllergens = if (analysis.aiAllergens.isNotEmpty()) analysis.aiAllergens else original.aiAllergens
    )

    /** True when nutrition changed meaningfully (macros, >= 15 kcal, or new micronutrients filled). */
    fun hasMeaningfulChange(original: FoodEntry, refined: FoodEntry, modelFlag: Boolean): Boolean {
        val kcalShift = abs(refined.calories - original.calories) >= 15
        val macroShift = abs(refined.protein - original.protein) >= 2.0 ||
            abs(refined.carbs - original.carbs) >= 5.0 ||
            abs(refined.fat - original.fat) >= 2.0
        val gainedMicros = MealAuditResult.countMicronutrients(refined) > MealAuditResult.countMicronutrients(original)
        return modelFlag || kcalShift || macroShift || gainedMicros
    }
}
