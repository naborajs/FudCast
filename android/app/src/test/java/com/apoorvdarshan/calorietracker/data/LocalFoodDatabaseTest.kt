package com.apoorvdarshan.calorietracker.data

import com.apoorvdarshan.calorietracker.models.FoodEntry
import com.apoorvdarshan.calorietracker.models.FoodSource
import com.apoorvdarshan.calorietracker.models.MealIngredient
import com.apoorvdarshan.calorietracker.models.addingAnalyzedItem
import com.apoorvdarshan.calorietracker.models.toMealIngredient
import com.apoorvdarshan.calorietracker.services.ai.FoodAnalysis
import com.apoorvdarshan.calorietracker.services.ai.FoodJsonParser
import com.apoorvdarshan.calorietracker.services.ai.ServingUnitRepairPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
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

    @Test
    fun `expanded catalog has over 600 items with realistic fish piece, gravy, and egg portions`() {
        val items = loadBundled()
        assertTrue("Expected at least 600 curated foods, got ${items.size}", items.size >= 600)

        // Fish piece entries should have realistic single-piece weights, not all 100g.
        val solidFishPieces = items.filter {
            val n = it.name.lowercase()
            (n.contains("rohu") || n.contains("katla") || n.contains("parshe") || n.contains("bata") || n.contains("singhi") || n.contains("magur")) &&
                it.servingLabel.contains("piece", ignoreCase = true)
        }
        assertTrue("Expected many fish piece items, got ${solidFishPieces.size}", solidFishPieces.size >= 10)
        assertTrue(
            "Expected fish pieces to have varied realistic weights (< 100g)",
            solidFishPieces.count { it.servingGrams in 50.0..95.0 } >= 10
        )

        // Gravies must use realistic ladle/tbsp serving weights (<= 90g, thick gravies <= 65g).
        val gravies = items.filter {
            val n = it.name.lowercase()
            n.contains("gravy") && (n.contains("no fish") || n.contains("no meat") || n.contains("no egg") || n.contains("no balls") || n.contains("sauce only"))
        }
        assertTrue("Expected plenty of gravy-only items, got ${gravies.size}", gravies.size >= 25)
        gravies.forEach { gravy ->
            val isThinJhol = gravy.name.contains("jhol", ignoreCase = true)
            val maxGrams = if (isThinJhol) 90.0 else 65.0
            assertTrue("Gravy serving too large for ${gravy.name}: ${gravy.servingGrams}g", gravy.servingGrams <= maxGrams)
        }

        // Egg varieties exist with unit == "egg"
        val softBoiled = items.firstOrNull { it.name == "Soft-Boiled Egg" }
        assertNotNull("Expected Soft-Boiled Egg", softBoiled)
        val eggIng = softBoiled!!.toIngredient()
        assertEquals("egg", eggIng.unit)
        assertEquals(1.0, eggIng.quantity ?: 0.0, 0.01)
        assertEquals(50.0, eggIng.gramsPerUnit ?: 0.0, 0.01)
        assertTrue(eggIng.hasCountUnit)
        assertEquals("1 egg", eggIng.formattedQuantityLabel())

        // scaling to 2.0 doubles grams and macros cleanly
        val twoEggs = eggIng.scaledToQuantity(2.0)
        assertEquals(2.0, twoEggs.quantity ?: 0.0, 0.01)
        assertEquals(100.0, twoEggs.grams, 0.01)
        assertEquals(eggIng.calories * 2, twoEggs.calories)
        assertEquals(eggIng.protein * 2.0, twoEggs.protein, 0.05)
        assertEquals(eggIng.carbs * 2.0, twoEggs.carbs, 0.05)
        assertEquals(eggIng.fat * 2.0, twoEggs.fat, 0.05)
        assertEquals("2 eggs", twoEggs.formattedQuantityLabel())

        // duplicateOneMore increments by +1
        val threeEggs = twoEggs.duplicateOneMore()
        assertEquals(3.0, threeEggs.quantity ?: 0.0, 0.01)
        assertEquals("3 eggs", threeEggs.formattedQuantityLabel())

        // Multi-piece fish / gravy labels parse cleanly
        val chital = items.first { it.name == "Chital Macher Muitha" }.toIngredient()
        assertEquals("piece", chital.unit)
        assertEquals(2.0, chital.quantity ?: 0.0, 0.01)
        assertEquals(37.5, chital.gramsPerUnit ?: 0.0, 0.01)

        val jholBroth = items.first { it.name.contains("Bengali Fish Jhol Broth") }.toIngredient()
        assertEquals("cup", jholBroth.unit)
        assertEquals(0.5, jholBroth.quantity ?: 0.0, 0.01)
        assertEquals(180.0, jholBroth.gramsPerUnit ?: 0.0, 0.01)

        // Pure gram labels remain gram-only
        val tofu = items.first { it.name == "Tofu (firm)" }.toIngredient()
        assertFalse(tofu.hasCountUnit)
    }

    @Test
    fun `synthesizes local piece units and preserves units on addingAnalyzedItem and mixed JSON`() {
        val eggUnits = ServingUnitRepairPolicy.synthesizeLocalUnitOptions("2 boiled eggs", 100.0)
        assertEquals(1, eggUnits.size)
        assertEquals("egg", eggUnits.first().unit)
        assertEquals(2.0, eggUnits.first().quantity ?: 0.0, 0.01)
        assertEquals(50.0, eggUnits.first().gramsPerUnit, 0.01)

        val rohuUnits = ServingUnitRepairPolicy.synthesizeLocalUnitOptions("Rohu fish fry (2 pieces)", 140.0)
        assertEquals("piece", rohuUnits.first().unit)
        assertEquals(2.0, rohuUnits.first().quantity ?: 0.0, 0.01)

        // Composite meals must NOT get a bogus whole-plate piece unit
        assertTrue(ServingUnitRepairPolicy.synthesizeLocalUnitOptions("Rohu fish curry with rice", 350.0).isEmpty())

        // Mixed unit_options keeps valid egg option instead of dropping all
        val mixedUnits = FoodJsonParser.parseServingUnitOptionsResult(
            text = """{"name":"Eggs","serving_size_grams":100.0,"unit_options":["bad",{"unit":"egg","quantity":2.0,"grams_per_unit":50.0}]}""",
            servingSizeGrams = 100.0
        )
        assertFalse(mixedUnits.shouldRequestFallback)
        assertEquals(1, mixedUnits.options.size)
        assertEquals("egg", mixedUnits.options.first().unit)

        // addingAnalyzedItem preserves counts and adds micronutrients directly (no gram-ratio stretching)
        val existing = FoodEntry(
            name = "Lunch",
            calories = 300,
            protein = 20.0,
            carbs = 40.0,
            fat = 6.0,
            source = FoodSource.SNAP_FOOD,
            fiber = 4.0,
            sodium = 300.0,
            servingSizeGrams = 200.0,
            selectedServingUnit = "piece",
            selectedServingQuantity = 2.0
        )
        val egg = FoodAnalysis(
            name = "Boiled egg",
            calories = 78,
            protein = 6.3,
            carbs = 0.6,
            fat = 5.3,
            servingSizeGrams = 50.0,
            fiber = 0.0,
            sodium = 62.0,
            vitaminD = 1.1,
            selectedServingUnit = "egg",
            selectedServingQuantity = 1.0
        )
        val combined = existing.addingAnalyzedItem(egg)
        assertEquals(378, combined.calories)
        assertEquals(4.0, combined.fiber ?: 0.0, 0.01)
        assertEquals(362.0, combined.sodium ?: 0.0, 0.01)
        assertEquals(1.1, combined.vitaminD ?: 0.0, 0.01)
        assertEquals(250.0, combined.servingSizeGrams ?: 0.0, 0.01)
        assertEquals("egg", combined.ingredients.last().unit)
        assertEquals(1.0, combined.ingredients.last().quantity ?: 0.0, 0.01)
    }

    @Test
    fun `gram selection and weight prefixes are never misclassified as piece counts`() {
        val analysis = FoodAnalysis(
            name = "Boiled egg",
            calories = 234,
            protein = 18.9,
            carbs = 1.8,
            fat = 15.9,
            servingSizeGrams = 150.0,
            servingUnitOptions = listOf(com.apoorvdarshan.calorietracker.models.ServingUnitOption("egg", 50.0, 3.0)),
            selectedServingUnit = "g",
            selectedServingQuantity = 150.0
        )
        val ing = analysis.toMealIngredient()
        assertNull(ing.unit)
        assertNull(ing.quantity)
        assertEquals(150.0, ing.grams, 0.01)

        val synthesized = ServingUnitRepairPolicy.synthesizeLocalUnitOptions("50g egg", 50.0)
        assertEquals(1, synthesized.size)
        assertEquals(1.0, synthesized.first().quantity ?: 0.0, 0.01)
        assertEquals(50.0, synthesized.first().gramsPerUnit, 0.01)

        val fishSynthesized = ServingUnitRepairPolicy.synthesizeLocalUnitOptions("30g fried fish", 30.0)
        assertEquals(1, fishSynthesized.size)
        assertEquals(1.0, fishSynthesized.first().quantity ?: 0.0, 0.01)

        // Scaling a countable ingredient to 0 must never wipe macros.
        val egg = MealIngredient(
            name = "Boiled Egg",
            grams = 50.0,
            calories = 78,
            protein = 6.3,
            carbs = 0.6,
            fat = 5.3,
            quantity = 1.0,
            unit = "egg",
            gramsPerUnit = 50.0,
            servingLabel = "1 egg"
        )
        val clamped = egg.scaledToQuantity(0.0)
        assertEquals(78, clamped.calories)
        assertEquals(50.0, clamped.grams, 0.01)
        assertEquals(1.0, clamped.effectiveQuantity, 0.01)
    }
}
