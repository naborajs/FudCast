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
        assertTrue("Expected multiple paneer dishes", paneer.size >= 3)
    }
}
