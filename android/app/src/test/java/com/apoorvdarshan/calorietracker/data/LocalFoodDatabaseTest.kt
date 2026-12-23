package com.apoorvdarshan.calorietracker.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class LocalFoodDatabaseTest {

    @Test
    fun `parses bundled indian_foods tsv and finds key staples`() {
        val tsvFile = File("src/main/assets/indian_foods.tsv")
        assertTrue("Expected indian_foods.tsv at ${tsvFile.absolutePath}", tsvFile.exists())
        val items = LocalFoodDatabase.parseTsv(tsvFile.readText())
        assertTrue("Expected at least 80 curated Indian foods, got ${items.size}", items.size >= 80)

        val chapati = LocalFoodDatabase.search(items, "chapati").firstOrNull()
        assertTrue("Expected chapati match", chapati != null)
        val oneRoti = chapati!!.toIngredient()
        assertEquals(35.0, oneRoti.grams, 0.01)
        assertTrue("Expected realistic roti calories", oneRoti.calories in 70..100)

        val ghee = LocalFoodDatabase.search(items, "ghee").firstOrNull()
        assertTrue("Expected ghee match", ghee != null)
        assertEquals(45, ghee!!.toIngredient(5.0).calories)

        val paneer = LocalFoodDatabase.search(items, "paneer")
        assertTrue("Expected multiple paneer dishes", paneer.size >= 4)

        val sattu = LocalFoodDatabase.search(items, "sattu").firstOrNull()
        assertTrue("Expected sattu match", sattu != null)
        assertEquals(390.0, sattu!!.kcalPer100g, 0.01)
    }

    @Test
    fun `all bundled foods have unique names, positive servings, and sane Atwater calories`() {
        val items = LocalFoodDatabase.parseTsv(File("src/main/assets/indian_foods.tsv").readText())
        assertTrue("Expected at least 120 curated foods, got ${items.size}", items.size >= 120)
        val names = items.map { it.name.lowercase() }
        assertEquals("Duplicate food names found", names.size, names.toSet().size)

        items.forEach { item ->
            assertTrue("Non-positive serving grams for ${item.name}", item.servingGrams > 0.0)
            assertTrue("Negative calories for ${item.name}", item.kcalPer100g >= 0.0)
            val atwater = 4.0 * item.proteinPer100g + 4.0 * item.carbsPer100g + 9.0 * item.fatPer100g
            val netAtwater = 4.0 * item.proteinPer100g +
                4.0 * maxOf(0.0, item.carbsPer100g - item.fiberPer100g) +
                2.0 * item.fiberPer100g +
                9.0 * item.fatPer100g
            // Allow USDA Atwater-specific fat/nut factors (~55 kcal tolerance on 100g oils/nuts).
            val minGap = minOf(kotlin.math.abs(item.kcalPer100g - atwater), kotlin.math.abs(item.kcalPer100g - netAtwater))
            assertTrue(
                "Calorie mismatch for ${item.name}: stated=${item.kcalPer100g}, atwater=$atwater, net=$netAtwater",
                minGap <= 55.0
            )
        }
    }
}
