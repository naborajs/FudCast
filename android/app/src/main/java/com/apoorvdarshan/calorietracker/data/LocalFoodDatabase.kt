package com.apoorvdarshan.calorietracker.data

import android.content.Context
import com.apoorvdarshan.calorietracker.models.MealIngredient
import kotlin.math.roundToInt

/**
 * A single food/ingredient entry from FudCast's bundled Indian Food & Staples database
 * (curated from ICMR-NIN / IFCT & standard household measures).
 */
data class LocalFoodItem(
    val name: String,
    val servingLabel: String,
    val servingGrams: Double,
    val kcalPer100g: Double,
    val proteinPer100g: Double,
    val carbsPer100g: Double,
    val fatPer100g: Double,
    val fiberPer100g: Double,
    val category: String
) {
    /** Converts the chosen portion weight (in grams) to a ready-to-save [MealIngredient]. */
    fun toIngredient(grams: Double = servingGrams): MealIngredient {
        val factor = grams / 100.0
        return MealIngredient(
            name = name,
            grams = grams,
            calories = (kcalPer100g * factor).roundToInt(),
            protein = ((proteinPer100g * factor) * 10.0).roundToInt() / 10.0,
            carbs = ((carbsPer100g * factor) * 10.0).roundToInt() / 10.0,
            fat = ((fatPer100g * factor) * 10.0).roundToInt() / 10.0
        )
    }
}

/**
 * Fast, 100% offline local database loader and search engine for Indian staples and ingredients.
 */
object LocalFoodDatabase {
    @Volatile
    private var cached: List<LocalFoodItem>? = null

    fun load(context: Context): List<LocalFoodItem> {
        cached?.let { return it }
        return synchronized(this) {
            cached ?: runCatching {
                context.assets.open("indian_foods.tsv").bufferedReader().use { parseTsv(it.readText()) }
            }.getOrDefault(emptyList()).also { cached = it }
        }
    }

    /** Pure JVM parser so unit tests run with zero Android dependency. */
    fun parseTsv(content: String): List<LocalFoodItem> {
        val lines = content.lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .toList()
        if (lines.size <= 1) return emptyList()
        return lines.drop(1).mapNotNull { line ->
            val cols = line.split('\t')
            if (cols.size < 9) return@mapNotNull null
            val servingGrams = cols[2].toDoubleOrNull() ?: return@mapNotNull null
            val kcal = cols[3].toDoubleOrNull() ?: return@mapNotNull null
            val protein = cols[4].toDoubleOrNull() ?: 0.0
            val carbs = cols[5].toDoubleOrNull() ?: 0.0
            val fat = cols[6].toDoubleOrNull() ?: 0.0
            val fiber = cols[7].toDoubleOrNull() ?: 0.0
            LocalFoodItem(
                name = cols[0].trim(),
                servingLabel = cols[1].trim(),
                servingGrams = servingGrams,
                kcalPer100g = kcal,
                proteinPer100g = protein,
                carbsPer100g = carbs,
                fatPer100g = fat,
                fiberPer100g = fiber,
                category = cols[8].trim()
            )
        }
    }

    /** Case-insensitive keyword search ranking prefix matches above substring & category matches. */
    fun search(items: List<LocalFoodItem>, query: String, limit: Int = 30): List<LocalFoodItem> {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return items.take(limit)
        val tokens = q.split(Regex("\\s+")).filter { it.isNotEmpty() }
        return items.mapNotNull { item ->
            val name = item.name.lowercase()
            val cat = item.category.lowercase()
            val allMatch = tokens.all { token -> name.contains(token) || cat.contains(token) }
            if (!allMatch) return@mapNotNull null
            val score = when {
                name.startsWith(q) -> 100
                name.contains(q) -> 60
                else -> 25
            }
            item to score
        }
            .sortedWith(compareByDescending<Pair<LocalFoodItem, Int>> { it.second }.thenBy { it.first.name })
            .take(limit)
            .map { it.first }
    }
}
