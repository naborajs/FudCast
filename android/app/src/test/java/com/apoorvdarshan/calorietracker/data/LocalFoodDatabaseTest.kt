package com.apoorvdarshan.calorietracker.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class LocalFoodDatabaseTest {

    private fun loadBundled(): List<LocalFoodItem> {
        val tsvFile = File("src/main/assets/indian_foods.tsv")
        assertTrue("Expected indian_foods.tsv at ${tsvFile.absolutePath}", tsvFile.exists())
        return LocalFoodDatabase.parseTsv(tsvFile.readText())
    }

    @Test
    fun `parses bundled indian_foods tsv and finds key staples including brinjal`() {
        val items = loadBundled()
        assertTrue("Expected at least 220 curated Indian foods, got ${items.size}", items.size >= 220)

        val chapati = LocalFoodDatabase.search(items, "chapati").firstOrNull()
        assertTrue("Expected chapati match", chapati != null)
        val oneRoti = chapati!!.toIngredient()
        assertEquals(35.0, oneRoti.grams, 0.01)
        assertTrue("Expected realistic roti calories", oneRoti.calories in 70..100)

        val ghee = LocalFoodDatabase.search(items, "ghee").firstOrNull()
        assertTrue("Expected ghee match", ghee != null)
        assertEquals(45, ghee!!.toIngredient(5.0).calories)

        val paneer = LocalFoodDatabase.search(items, "paneer")
        assertTrue("Expected multiple paneer dishes", paneer.size >= 6)

        val sattu = LocalFoodDatabase.search(items, "sattu").firstOrNull()
        assertTrue("Expected sattu match", sattu != null)
        assertEquals(390.0, sattu!!.kcalPer100g, 0.01)

        val brinjalResults = LocalFoodDatabase.search(items, "brinjal")
        assertTrue("Expected brinjal and brinjal fry variants, got ${brinjalResults.size}", brinjalResults.size >= 4)
        assertTrue(
            "Expected Brinjal Fry / Begun Bhaja in results",
            LocalFoodDatabase.search(items, "brinjal fry").any { it.name.contains("Begun Bhaja", ignoreCase = true) }
        )
    }

    @Test
    fun `supports regional synonyms and typo tolerance`() {
        val items = loadBundled()

        listOf("eggplant", "baingan", "begun", "aubergine", "kathirikai", "vangi").forEach { term ->
            val hits = LocalFoodDatabase.search(items, term)
            assertTrue("Expected '$term' to match brinjal/baingan dishes", hits.isNotEmpty())
            assertTrue(
                "Expected '$term' top hit to relate to brinjal/baingan/begun, got ${hits.first().name}",
                hits.first().name.lowercase().let {
                    it.contains("brinjal") || it.contains("baingan") || it.contains("begun")
                }
            )
        }

        // Typo tolerance on tokens length >= 5
        assertTrue(
            "Expected 'brinjol' typo to find brinjal",
            LocalFoodDatabase.search(items, "brinjol").any { it.name.contains("Brinjal", ignoreCase = true) }
        )
        assertTrue(
            "Expected 'baingn' typo to find brinjal/baingan",
            LocalFoodDatabase.search(items, "baingn").any {
                it.name.contains("Baingan", ignoreCase = true) || it.name.contains("Brinjal", ignoreCase = true)
            }
        )
    }

    @Test
    fun `adaptive memory learns custom foods, remembers preferred grams, and boosts frequent items`() {
        val items = loadBundled()
        val now = 1_798_000_000_000L
        var memory = AdaptiveFoodMemory()

        // Learn a brand-new food not in bundled TSV
        memory = LocalFoodDatabase.recordUsageAndLearn(
            memory = memory,
            bundledItems = items,
            name = "Homemade Brinjal Posto",
            grams = 150.0,
            calories = 195,
            protein = 4.5,
            carbs = 12.0,
            fat = 14.0,
            servingLabel = "1 katori",
            category = "veg",
            nowEpochMs = now
        )
        // Log bundled Brinjal Fry multiple times with custom 120g serving
        repeat(4) {
            memory = LocalFoodDatabase.recordUsageAndLearn(
                memory = memory,
                bundledItems = items,
                name = "Brinjal Fry (tawa crisp, light oil)",
                grams = 120.0,
                calories = 106,
                protein = 1.9,
                carbs = 9.8,
                fat = 6.6,
                servingLabel = "1 katori",
                category = "veg",
                nowEpochMs = now
            )
        }

        val hits = LocalFoodDatabase.searchAdaptive(items, "brinjal", memory, nowEpochMs = now)
        assertTrue(hits.any { it.item.name == "Homemade Brinjal Posto" && it.item.isCustom })

        val tawaHit = hits.first { it.item.name == "Brinjal Fry (tawa crisp, light oil)" }
        assertEquals(4, tawaHit.useCount)
        assertEquals(120.0, tawaHit.preferredGrams, 0.01)

        // Blank query floats most-used items to the very top
        val defaults = LocalFoodDatabase.searchAdaptive(items, "", memory, nowEpochMs = now, limit = 5)
        assertEquals("Brinjal Fry (tawa crisp, light oil)", defaults.first().item.name)

        // JSON persistence round-trip works on pure JVM
        val encoded = LocalFoodDatabase.encodeMemory(memory)
        val decoded = LocalFoodDatabase.decodeMemory(encoded)
        assertEquals(memory.customFoods.size, decoded.customFoods.size)
        assertEquals(4, decoded.usage[LocalFoodDatabase.normalizeKey("Brinjal Fry (tawa crisp, light oil)")]?.useCount)

        // Generic names are ignored
        val unchanged = LocalFoodDatabase.recordUsageAndLearn(
            memory = decoded,
            bundledItems = items,
            name = "Meal",
            grams = 200.0,
            calories = 400,
            protein = 10.0,
            carbs = 40.0,
            fat = 20.0,
            nowEpochMs = now
        )
        assertFalse(unchanged.customFoods.any { it.name.equals("Meal", ignoreCase = true) })
    }

    @Test
    fun `all bundled foods have unique names, positive servings, and sane Atwater calories`() {
        val items = loadBundled()
        assertTrue("Expected at least 220 curated foods, got ${items.size}", items.size >= 220)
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

    @Test
    fun `finds separated fish, chicken leg, mutton cuts, gravies, and global cuisines`() {
        val items = loadBundled()
        assertTrue("Expected at least 500 curated foods, got ${items.size}", items.size >= 500)

        assertTrue(LocalFoodDatabase.search(items, "rohu piece").any { it.name.contains("no gravy", ignoreCase = true) || it.name.contains("meat only", ignoreCase = true) })
        assertTrue(LocalFoodDatabase.search(items, "fish curry gravy").any { it.name.contains("no fish", ignoreCase = true) })
        assertTrue(LocalFoodDatabase.search(items, "chicken leg piece").any { it.servingLabel.contains("leg piece", ignoreCase = true) })
        assertTrue(LocalFoodDatabase.search(items, "mutton nalli").any { it.name.contains("Nalli", ignoreCase = true) })
        assertTrue(LocalFoodDatabase.search(items, "khasir mangsho").any { it.name.contains("Mutton", ignoreCase = true) })
        assertTrue(LocalFoodDatabase.search(items, "mutton gravy").any { it.name.contains("no meat", ignoreCase = true) })
        assertTrue(LocalFoodDatabase.search(items, "kaleji").any { it.name.contains("Liver", ignoreCase = true) })

        // Global cuisines
        assertTrue(LocalFoodDatabase.search(items, "momo").any { it.name.contains("Momo", ignoreCase = true) })
        assertTrue(LocalFoodDatabase.search(items, "mapo tofu").isNotEmpty())
        assertTrue(LocalFoodDatabase.search(items, "ramen broth").any { it.name.contains("no noodles", ignoreCase = true) })
        assertTrue(LocalFoodDatabase.search(items, "salmon nigiri").isNotEmpty())
        assertTrue(LocalFoodDatabase.search(items, "ribeye steak").isNotEmpty())
        assertTrue(LocalFoodDatabase.search(items, "marinara sauce").isNotEmpty())
    }
}
