package com.apoorvdarshan.calorietracker.models

import com.apoorvdarshan.calorietracker.services.ai.FoodAnalysis
import java.util.Locale
import java.util.UUID

private val nonCountGramUnits = setOf("g", "gm", "gms", "gram", "grams")

private fun resolveUnitMetadata(
    grams: Double,
    selectedUnit: String?,
    selectedQuantity: Double?,
    options: List<ServingUnitOption>
): Triple<Double?, String?, Double?> {
    val cleanedSelected = selectedUnit?.trim()?.takeIf { it.isNotEmpty() }
    val cleanedLower = cleanedSelected?.lowercase(Locale.US)
    // Explicit gram selection must never fall back to a piece/count option (avoids "150g" -> "150 pieces").
    if (cleanedLower != null && cleanedLower in nonCountGramUnits) {
        return Triple(null, null, null)
    }
    val matchingOption = if (cleanedLower != null) {
        options.firstOrNull {
            it.isValid && !it.isGramUnit &&
                (it.id == cleanedLower || it.unit.trim().lowercase(Locale.US) == cleanedLower)
        }
    } else {
        options.firstOrNull { it.isValid && !it.isGramUnit }
    }

    val unit = cleanedSelected ?: matchingOption?.unit ?: return Triple(null, null, null)
    if (unit.lowercase(Locale.US) in nonCountGramUnits) return Triple(null, null, null)

    val selectedMatchesUnit = cleanedLower != null &&
        matchingOption?.unit?.trim()?.lowercase(Locale.US) == cleanedLower
    val qty = when {
        selectedMatchesUnit && selectedQuantity != null && selectedQuantity.isFinite() && selectedQuantity > 0.0 -> selectedQuantity
        cleanedLower != null && matchingOption == null && selectedQuantity != null && selectedQuantity.isFinite() && selectedQuantity > 0.0 -> selectedQuantity
        matchingOption?.quantity != null && matchingOption.quantity.isFinite() && matchingOption.quantity > 0.0 -> matchingOption.quantity
        matchingOption != null && grams > 0.0 -> matchingOption.quantityFor(grams)
        else -> null
    }
    val gramsPerUnit = matchingOption?.gramsPerUnit?.takeIf { it.isFinite() && it > 0.0 }
        ?: if (qty != null && qty > 0.0 && grams > 0.0) grams / qty else null
    if (gramsPerUnit == null || gramsPerUnit <= 0.0) return Triple(null, null, null)
    val resolvedQty = qty ?: if (grams > 0.0) grams / gramsPerUnit else 1.0
    return Triple(resolvedQty, unit, gramsPerUnit)
}

/** Map a diary food to one ingredient line (nested ingredients stay collapsed). */
fun FoodEntry.toMealIngredient(): MealIngredient {
    val grams = servingSizeGrams?.takeIf { it.isFinite() && it > 0.0 } ?: 0.0
    val (quantity, unit, gramsPerUnit) = resolveUnitMetadata(
        grams = grams,
        selectedUnit = selectedServingUnit,
        selectedQuantity = selectedServingQuantity,
        options = servingUnitOptions
    )
    return MealIngredient(
        name = name,
        grams = grams,
        calories = calories,
        protein = protein,
        carbs = carbs,
        fat = fat,
        imageFilename = allImageFilenames.firstOrNull(),
        additionalImageFilenames = allImageFilenames.drop(1),
        emoji = emoji,
        aiAllergens = CanonicalFoodAllergens.clean(aiAllergens + ingredients.flatMap { it.aiAllergens }),
        quantity = quantity,
        unit = unit,
        gramsPerUnit = gramsPerUnit,
        servingLabel = if (quantity != null && unit != null) MealIngredient.formatUnitLabel(quantity, unit) else null
    )
}

/**
 * Map an analysis result to one ingredient line (nested ingredients stay collapsed). An unknown
 * weight stays 0 g, like [FoodEntry.toMealIngredient]: such an analysis carries a serving count
 * (a saved label restored without its mass) or a placeholder in [FoodAnalysis.servingSizeGrams].
 */
fun FoodAnalysis.toMealIngredient(): MealIngredient {
    val grams = servingSizeGrams.takeIf { servingSizeIsKnown && it.isFinite() && it > 0.0 } ?: 0.0
    val (quantity, unit, gramsPerUnit) = resolveUnitMetadata(
        grams = grams,
        selectedUnit = selectedServingUnit,
        selectedQuantity = selectedServingQuantity,
        options = servingUnitOptions
    )
    return MealIngredient(
        name = name,
        grams = grams,
        calories = calories,
        protein = protein,
        carbs = carbs,
        fat = fat,
        emoji = emoji,
        aiAllergens = CanonicalFoodAllergens.clean(aiAllergens + ingredients.flatMap { it.aiAllergens }),
        // A single food matched as a whole keeps its USDA mark as an ingredient (#762).
        referenceFood = referenceFood.takeIf { ingredients.isEmpty() },
        quantity = quantity,
        unit = unit,
        gramsPerUnit = gramsPerUnit,
        servingLabel = if (quantity != null && unit != null) MealIngredient.formatUnitLabel(quantity, unit) else null
    )
}

private fun addOptional(a: Double?, b: Double?): Double? = when {
    a == null && b == null -> null
    else -> (a ?: 0.0) + (b ?: 0.0)
}

private fun addSupplemental(a: Map<String, Double>, b: Map<String, Double>): Map<String, Double> {
    if (a.isEmpty()) return b
    if (b.isEmpty()) return a
    val merged = a.toMutableMap()
    b.forEach { (key, value) -> merged[key] = (merged[key] ?: 0.0) + value }
    return merged
}

/**
 * Appends a newly analyzed food/item to an existing meal entry: preserves piece counts & unit
 * metadata on both existing and newly added ingredients, and SUMS calories, macros, and every
 * micronutrient directly instead of stretching existing micros by gram ratio.
 */
fun FoodEntry.addingAnalyzedItem(
    analysis: FoodAnalysis,
    name: String = this.name
): FoodEntry {
    val baseIngredients = when {
        ingredients.isNotEmpty() -> ingredients
        calories > 0 || (servingSizeGrams ?: 0.0) > 0.0 -> listOf(toMealIngredient())
        else -> emptyList()
    }
    val newIngredients = if (analysis.ingredients.isNotEmpty()) {
        analysis.ingredients
    } else {
        listOf(analysis.toMealIngredient())
    }
    val combinedIngredients = baseIngredients + newIngredients
    val existingGrams = baseIngredients.totals().grams.takeIf { it > 0.0 }
        ?: servingSizeGrams?.takeIf { it.isFinite() && it > 0.0 }
        ?: 0.0
    val addedGrams = newIngredients.totals().grams.takeIf { it > 0.0 }
        ?: analysis.servingSizeGrams.takeIf { analysis.servingSizeIsKnown && it.isFinite() && it > 0.0 }
        ?: 0.0
    val totalGrams = (existingGrams + addedGrams).takeIf { it > 0.0 }
    return copy(
        name = name,
        calories = calories + analysis.calories,
        protein = protein + analysis.protein,
        carbs = carbs + analysis.carbs,
        fat = fat + analysis.fat,
        servingSizeGrams = totalGrams,
        servingUnitOptions = emptyList(),
        selectedServingUnit = null,
        selectedServingQuantity = null,
        sugar = addOptional(sugar, analysis.sugar),
        addedSugar = addOptional(addedSugar, analysis.addedSugar),
        fiber = addOptional(fiber, analysis.fiber),
        saturatedFat = addOptional(saturatedFat, analysis.saturatedFat),
        monounsaturatedFat = addOptional(monounsaturatedFat, analysis.monounsaturatedFat),
        polyunsaturatedFat = addOptional(polyunsaturatedFat, analysis.polyunsaturatedFat),
        transFat = addOptional(transFat, analysis.transFat),
        cholesterol = addOptional(cholesterol, analysis.cholesterol),
        caffeine = addOptional(caffeine, analysis.caffeine),
        sodium = addOptional(sodium, analysis.sodium),
        potassium = addOptional(potassium, analysis.potassium),
        calcium = addOptional(calcium, analysis.calcium),
        iron = addOptional(iron, analysis.iron),
        magnesium = addOptional(magnesium, analysis.magnesium),
        zinc = addOptional(zinc, analysis.zinc),
        vitaminA = addOptional(vitaminA, analysis.vitaminA),
        vitaminC = addOptional(vitaminC, analysis.vitaminC),
        vitaminD = addOptional(vitaminD, analysis.vitaminD),
        vitaminB12 = addOptional(vitaminB12, analysis.vitaminB12),
        vitaminE = addOptional(vitaminE, analysis.vitaminE),
        vitaminK = addOptional(vitaminK, analysis.vitaminK),
        folate = addOptional(folate, analysis.folate),
        omega3 = addOptional(omega3, analysis.omega3),
        supplementalNutrients = addSupplemental(supplementalNutrients, analysis.supplementalNutrients),
        aiAllergens = CanonicalFoodAllergens.clean(aiAllergens + analysis.aiAllergens + newIngredients.flatMap { it.aiAllergens }),
        ingredients = combinedIngredients
    )
}

/** Recompute parent macros from an ingredient list. */
fun FoodEntry.withIngredients(ingredients: List<MealIngredient>): FoodEntry {
    val totals = ingredients.totals()
    return copy(
        calories = totals.calories,
        protein = totals.protein,
        carbs = totals.carbs,
        fat = totals.fat,
        servingSizeGrams = totals.grams.takeIf { it > 0 } ?: servingSizeGrams,
        servingUnitOptions = emptyList(),
        selectedServingUnit = null,
        selectedServingQuantity = null,
        ingredients = ingredients
    )
}

object CombinedMeal {
    /** The defaults are English; the app passes the translated words. */
    fun combinedName(
        entries: List<FoodEntry>,
        unnamed: String = "Combined meal",
        withMore: (names: String, more: Int) -> String = { names, more -> "$names + $more more" }
    ): String {
        val names = entries.map { it.name.trim() }.filter { it.isNotEmpty() }
        if (names.isEmpty()) return unnamed
        if (names.size <= 3) return names.joinToString(" + ")
        return withMore(names.take(2).joinToString(" + "), names.size - 2)
    }

    private fun sumOptional(entries: List<FoodEntry>, selector: (FoodEntry) -> Double?): Double? =
        entries.fold<FoodEntry, Double?>(null) { acc, entry -> addOptional(acc, selector(entry)) }

    fun combineFoodEntries(entries: List<FoodEntry>, name: String = combinedName(entries)): FoodEntry {
        require(entries.size >= 2) { "Combine requires at least two food entries" }
        val ingredients = entries.map { it.toMealIngredient() }
        val totals = ingredients.totals()
        val latest = entries.maxByOrNull { it.timestamp } ?: entries.first()
        val filenames = entries.flatMap { it.allImageFilenames }.distinct()
        val sharedHealthConnectOrigin = entries.first().healthConnectOrigin?.takeIf { origin ->
            entries.all { it.healthConnectOrigin == origin }
        }
        return FoodEntry(
            id = UUID.randomUUID(),
            name = name,
            calories = totals.calories,
            protein = totals.protein,
            carbs = totals.carbs,
            fat = totals.fat,
            timestamp = latest.timestamp,
            imageFilename = filenames.firstOrNull(),
            additionalImageFilenames = filenames.drop(1),
            emoji = entries.firstNotNullOfOrNull { it.emoji },
            source = FoodSource.MANUAL,
            healthConnectOrigin = sharedHealthConnectOrigin,
            mealType = latest.mealType,
            sugar = sumOptional(entries) { it.sugar },
            addedSugar = sumOptional(entries) { it.addedSugar },
            fiber = sumOptional(entries) { it.fiber },
            saturatedFat = sumOptional(entries) { it.saturatedFat },
            monounsaturatedFat = sumOptional(entries) { it.monounsaturatedFat },
            polyunsaturatedFat = sumOptional(entries) { it.polyunsaturatedFat },
            transFat = sumOptional(entries) { it.transFat },
            cholesterol = sumOptional(entries) { it.cholesterol },
            caffeine = sumOptional(entries) { it.caffeine },
            sodium = sumOptional(entries) { it.sodium },
            potassium = sumOptional(entries) { it.potassium },
            calcium = sumOptional(entries) { it.calcium },
            iron = sumOptional(entries) { it.iron },
            magnesium = sumOptional(entries) { it.magnesium },
            zinc = sumOptional(entries) { it.zinc },
            vitaminA = sumOptional(entries) { it.vitaminA },
            vitaminC = sumOptional(entries) { it.vitaminC },
            vitaminD = sumOptional(entries) { it.vitaminD },
            vitaminB12 = sumOptional(entries) { it.vitaminB12 },
            vitaminE = sumOptional(entries) { it.vitaminE },
            vitaminK = sumOptional(entries) { it.vitaminK },
            folate = sumOptional(entries) { it.folate },
            omega3 = sumOptional(entries) { it.omega3 },
            supplementalNutrients = entries.fold(emptyMap()) { acc, entry -> addSupplemental(acc, entry.supplementalNutrients) },
            aiAllergens = CanonicalFoodAllergens.clean(entries.flatMap { it.aiAllergens } + ingredients.flatMap { it.aiAllergens }),
            servingSizeGrams = totals.grams.takeIf { it > 0 },
            ingredients = ingredients
        )
    }
}

fun combineFoodEntries(
    entries: List<FoodEntry>,
    name: String = CombinedMeal.combinedName(entries)
): FoodEntry = CombinedMeal.combineFoodEntries(entries, name)
