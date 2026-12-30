package com.apoorvdarshan.calorietracker.services.ai

import com.apoorvdarshan.calorietracker.models.ServingUnitOption
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Decides whether a food-analysis result that omitted or mangled `unit_options` is worth a second
 * "repair" round-trip to the model.
 *
 * The repair call runs while the user is still staring at the analyzing overlay and roughly doubles
 * the wait (Flash-Lite frequently drops `unit_options`). It can only ever add non-gram serving
 * units — it never fixes macros — so when the primary response already has usable nutrition the
 * review sheet is shown immediately with gram-based portions and the repair is skipped. Only a
 * result with no macros at all (water, black coffee, zero-calorie drinks) gets the repair, because
 * there a volume unit like ml/cup is the whole point of the entry.
 */
internal object ServingUnitRepairPolicy {
    private data class CountableRule(
        val keywords: List<String>,
        val unit: String,
        val typicalGrams: Double
    )

    private val compositeMealMarkers = listOf(
        " with ", " and ", " + ", " & ",
        "thali", "combo", "platter", "biryani", "pulao", "khichdi", "khichuri",
        "curry", "gravy", "jhol", "kalia", "soup", "salad", "bowl", "plate",
        "bhurji", "fried rice", "chowmein", "hakka", "noodles"
    )

    private val countableRules = listOf(
        CountableRule(listOf("egg", "anda", "dim"), "egg", 50.0),
        CountableRule(listOf("drumstick", "leg piece"), "leg piece", 90.0),
        CountableRule(listOf("wing"), "wing", 45.0),
        CountableRule(listOf("nugget"), "piece", 20.0),
        CountableRule(listOf("prawn", "shrimp", "chingri"), "piece", 15.0),
        CountableRule(listOf("momo", "dumpling", "gyoza", "jiaozi"), "piece", 32.0),
        CountableRule(listOf("rohu", "katla", "catla", "pomfret", "surmai", "hilsa", "ilish", "bhetki", "salmon", "tilapia", "fish"), "piece", 75.0),
        CountableRule(listOf("roti", "chapati", "phulka", "ruti"), "roti", 35.0),
        CountableRule(listOf("paratha"), "paratha", 80.0),
        CountableRule(listOf("naan"), "naan", 90.0),
        CountableRule(listOf("idli"), "idli", 40.0),
        CountableRule(listOf("dosa"), "dosa", 100.0),
        CountableRule(listOf("samosa"), "piece", 80.0),
        CountableRule(listOf("cutlet", "chop"), "piece", 60.0),
        CountableRule(listOf("banana", "kela"), "banana", 118.0),
        CountableRule(listOf("apple", "seb"), "apple", 180.0),
        CountableRule(listOf("orange", "santra"), "orange", 130.0),
        CountableRule(listOf("cookie", "biscuit"), "cookie", 15.0),
        CountableRule(listOf("toast", "slice"), "slice", 30.0)
    )

    private val explicitCountRegex = Regex(
        """^\s*(\d+(?:\.\d+)?)(?:\s*x\s+|\s+)(?!(?:g|gm|gms|gram|grams|kg|ml|l|oz|kcal|cal|%)\b)(?:(?:large|small|medium|xl|extra\s+large|boiled|fried|grilled|steamed|baked|tawa|pan-fried|crispy|plain|masala)\s+)*"""
    )

    fun shouldRepair(
        shouldRequestFallback: Boolean,
        servingSizeIsKnown: Boolean,
        calories: Number,
        protein: Double,
        carbs: Double,
        fat: Double
    ): Boolean {
        if (!shouldRequestFallback || !servingSizeIsKnown) return false
        val hasUsableMacros = calories.toDouble() > 0 || protein > 0 || carbs > 0 || fat > 0
        return !hasUsableMacros
    }

    fun shouldRepair(analysis: FoodAnalysis, shouldRequestFallback: Boolean): Boolean =
        shouldRepair(
            shouldRequestFallback = shouldRequestFallback,
            servingSizeIsKnown = analysis.servingSizeIsKnown,
            calories = analysis.calories,
            protein = analysis.protein,
            carbs = analysis.carbs,
            fat = analysis.fat
        )

    fun shouldRepair(analysis: NutritionLabelAnalysis, shouldRequestFallback: Boolean): Boolean =
        shouldRepair(
            shouldRequestFallback = shouldRequestFallback,
            servingSizeIsKnown = analysis.servingSizeGrams != null,
            calories = analysis.caloriesPer100g,
            protein = analysis.proteinPer100g,
            carbs = analysis.carbsPer100g,
            fat = analysis.fatPer100g
        )

    /**
     * Zero-API-call local fallback that synthesizes practical countable unit options (egg, piece,
     * roti, momo, slice, etc.) when the AI omitted `unit_options` on a single countable food.
     */
    fun synthesizeLocalUnitOptions(name: String, totalGrams: Double): List<ServingUnitOption> {
        val option = synthesizeCountableUnit(name, totalGrams, allowComposite = false) ?: return emptyList()
        return listOf(option)
    }

    /** Synthesizes a unit option for an individual ingredient name + weight, if clearly countable. */
    fun synthesizeIngredientUnit(name: String, grams: Double): ServingUnitOption? =
        synthesizeCountableUnit(name, grams, allowComposite = false)

    private fun synthesizeCountableUnit(
        name: String,
        totalGrams: Double,
        allowComposite: Boolean
    ): ServingUnitOption? {
        if (!totalGrams.isFinite() || totalGrams <= 0.0) return null
        val lower = name.trim().lowercase(Locale.US)
        if (lower.isEmpty()) return null
        if (!allowComposite && compositeMealMarkers.any { lower.contains(it) }) return null

        val rule = countableRules.firstOrNull { rule ->
            rule.keywords.any { kw ->
                Regex("""\b${Regex.escape(kw)}s?\b""").containsMatchIn(lower)
            }
        } ?: return null

        val explicitCount = extractExplicitCount(lower)
        val quantity = if (explicitCount != null && explicitCount > 0.0) {
            explicitCount
        } else {
            val estimated = (totalGrams / rule.typicalGrams).roundToInt().coerceAtLeast(1)
            estimated.toDouble()
        }
        val gramsPerUnit = ((totalGrams / quantity) * 10.0).roundToInt() / 10.0
        if (!gramsPerUnit.isFinite() || gramsPerUnit <= 0.0) return null
        return ServingUnitOption(
            unit = rule.unit,
            gramsPerUnit = gramsPerUnit,
            quantity = quantity
        )
    }

    private fun extractExplicitCount(lowerName: String): Double? {
        // Matches "(2 pieces)", "(3 eggs)", or leading "2 boiled eggs".
        val parenMatch = Regex("""\((\d+(?:\.\d+)?)\s*(?:pcs?|pieces?|eggs?|rotis?|parathas?|naans?|idlis?|dosas?|slices?|momos?|dumplings?|prawns?|wings?|nuggets?|fillets?)\)""")
            .find(lowerName)
        if (parenMatch != null) {
            return parenMatch.groupValues[1].toDoubleOrNull()?.takeIf { it in 0.25..50.0 }
        }
        val leadMatch = explicitCountRegex.find(lowerName)
        if (leadMatch != null && leadMatch.groupValues[1].isNotEmpty()) {
            return leadMatch.groupValues[1].toDoubleOrNull()?.takeIf { it in 0.25..50.0 }
        }
        return null
    }
}
