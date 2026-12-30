package com.apoorvdarshan.calorietracker.models

import kotlinx.serialization.Serializable
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

@Serializable
data class MealIngredient(
    val name: String,
    val grams: Double,
    val calories: Int,
    val protein: Double,
    val carbs: Double,
    val fat: Double,
    val imageFilename: String? = null,
    val additionalImageFilenames: List<String> = emptyList(),
    val emoji: String? = null,
    val aiAllergens: List<String> = emptyList(),
    /**
     * The USDA FoodData Central description whose values these calories and macros are, for
     * the estimated weight (#762). Null for the model's own estimate and for values edited by hand.
     */
    val referenceFood: String? = null,
    val quantity: Double? = null,
    val unit: String? = null,
    val gramsPerUnit: Double? = null,
    val servingLabel: String? = null
) {
    val allImageFilenames: List<String>
        get() = (listOfNotNull(imageFilename) + additionalImageFilenames).distinct()

    val hasCountUnit: Boolean
        get() {
            val normalized = unit?.trim()?.lowercase(Locale.US).orEmpty()
            return normalized.isNotEmpty() &&
                normalized !in GRAM_UNITS &&
                gramsPerUnit != null &&
                gramsPerUnit.isFinite() &&
                gramsPerUnit > 0.0
        }

    val effectiveQuantity: Double
        get() {
            val q = quantity?.takeIf { it.isFinite() && it > 0.0 }
            if (q != null) return q
            if (hasCountUnit) return (grams / gramsPerUnit!!).takeIf { it.isFinite() && it > 0.0 } ?: 1.0
            return 1.0
        }

    fun scaled(factor: Double): MealIngredient {
        val safeFactor = factor.takeIf { it.isFinite() && it >= 0.0 } ?: 1.0
        val newGrams = grams * safeFactor
        val newQty = when {
            quantity != null && quantity.isFinite() && quantity > 0.0 -> quantity * safeFactor
            hasCountUnit -> newGrams / gramsPerUnit!!
            else -> null
        }
        val newLabel = if (hasCountUnit && newQty != null) {
            formatUnitLabel(newQty, unit!!)
        } else {
            servingLabel
        }
        return copy(
            grams = newGrams,
            calories = (calories * safeFactor).roundToInt(),
            protein = protein * safeFactor,
            carbs = carbs * safeFactor,
            fat = fat * safeFactor,
            quantity = newQty,
            servingLabel = newLabel
        )
    }

    /** Scales this ingredient cleanly to a target piece/unit quantity while keeping unit metadata. */
    fun scaledToQuantity(newQuantity: Double): MealIngredient {
        // Never scale to 0 (would permanently wipe macros since ratio scaling divides by grams).
        val safeQty = newQuantity.takeIf { it.isFinite() && it > 0.0 } ?: return this
        if (hasCountUnit) {
            val newGrams = safeQty * gramsPerUnit!!
            val baseQty = effectiveQuantity
            val factor = when {
                grams > 0.0 -> newGrams / grams
                baseQty > 0.0 -> safeQty / baseQty
                else -> 0.0
            }
            return copy(
                grams = newGrams,
                calories = (calories * factor).roundToInt(),
                protein = protein * factor,
                carbs = carbs * factor,
                fat = fat * factor,
                quantity = safeQty,
                servingLabel = formatUnitLabel(safeQty, unit!!)
            )
        }
        val baseQty = effectiveQuantity
        val factor = if (baseQty > 0.0) safeQty / baseQty else 0.0
        return scaled(factor).copy(quantity = safeQty)
    }

    /** Human-readable portion label such as "1 egg", "2 pieces", "1.5 tbsp", or "75 g". */
    fun formattedQuantityLabel(): String {
        if (hasCountUnit) return formatUnitLabel(effectiveQuantity, unit!!)
        val roundedGrams = ServingUnitOption.formatQuantity((grams * 10.0).roundToInt() / 10.0)
        return "$roundedGrams g"
    }

    /** Increments piece/egg/unit count by +1, or doubles a gram-only portion. */
    fun duplicateOneMore(): MealIngredient =
        if (hasCountUnit) scaledToQuantity(effectiveQuantity + 1.0) else scaled(2.0)

    companion object {
        private val GRAM_UNITS = setOf("g", "gm", "gms", "gram", "grams")
        private val INVARIANT_UNITS = setOf("g", "gm", "gms", "gram", "grams", "kg", "mg", "ml", "l", "oz", "fl oz", "tbsp", "tsp", "katori")

        fun formatUnitLabel(quantity: Double, unit: String): String {
            val cleanUnit = unit.trim()
            val normalized = cleanUnit.lowercase(Locale.US)
            val roundedQty = (quantity * 100.0).roundToInt() / 100.0
            val qtyText = ServingUnitOption.formatQuantity(roundedQty)
            val isSingular = abs(roundedQty - 1.0) <= 0.001
            val displayUnit = when {
                isSingular || normalized in INVARIANT_UNITS -> cleanUnit
                normalized == "piece" -> "pieces"
                normalized == "half head" -> "half heads"
                normalized == "fillet" -> "fillets"
                normalized == "slice" -> "slices"
                normalized == "scoop" -> "scoops"
                normalized == "egg" -> "eggs"
                normalized == "yolk" -> "yolks"
                normalized == "white" -> "whites"
                normalized == "cup" -> "cups"
                normalized == "bowl" -> "bowls"
                normalized == "plate" -> "plates"
                normalized == "roti" -> "rotis"
                normalized == "paratha" -> "parathas"
                normalized == "naan" -> "naans"
                normalized == "idli" -> "idlis"
                normalized == "dosa" -> "dosas"
                normalized == "omelette" -> "omelettes"
                normalized == "serving" -> "servings"
                normalized == "wing" -> "wings"
                normalized == "leg piece" -> "leg pieces"
                normalized == "skewer" -> "skewers"
                normalized == "chop" -> "chops"
                normalized == "roll" -> "rolls"
                normalized == "bun" -> "buns"
                cleanUnit.endsWith("s", ignoreCase = true) -> cleanUnit
                else -> "${cleanUnit}s"
            }
            return "$qtyText $displayUnit"
        }
    }
}

/**
 * [edited] keeps its USDA mark only when the user changed nothing but the weight (#762): the
 * same name, and calories and macros that still follow the old ones by weight. Mirrors iOS
 * MealIngredient.referenceFood(keptFrom:edited:).
 */
fun MealIngredient.referenceFoodKeptFrom(original: MealIngredient): String? {
    val reference = original.referenceFood ?: return null
    if (original.grams <= 0 || name != original.name) return null
    val factor = grams / original.grams
    val follows = abs(calories - (original.calories * factor).roundToInt()) <= 1 &&
        abs(protein - original.protein * factor) <= 0.1 &&
        abs(carbs - original.carbs * factor) <= 0.1 &&
        abs(fat - original.fat * factor) <= 0.1
    return reference.takeIf { follows }
}

data class MealIngredientTotals(
    val grams: Double,
    val calories: Int,
    val protein: Double,
    val carbs: Double,
    val fat: Double
)

fun List<MealIngredient>.totals(): MealIngredientTotals = MealIngredientTotals(
    grams = sumOf { it.grams },
    calories = sumOf { it.calories },
    protein = sumOf { it.protein },
    carbs = sumOf { it.carbs },
    fat = sumOf { it.fat }
)
