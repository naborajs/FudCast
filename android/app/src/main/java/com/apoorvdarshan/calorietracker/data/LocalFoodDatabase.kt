package com.apoorvdarshan.calorietracker.data

import android.content.Context
import android.content.SharedPreferences
import com.apoorvdarshan.calorietracker.models.FoodEntry
import com.apoorvdarshan.calorietracker.models.MealIngredient
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * A single food/ingredient entry from FudCast's bundled Indian Food & Staples database
 * (curated from ICMR-NIN / IFCT & standard household measures), or learned locally from the user.
 */
@Serializable
data class LocalFoodItem(
    val name: String,
    val servingLabel: String,
    val servingGrams: Double,
    val kcalPer100g: Double,
    val proteinPer100g: Double,
    val carbsPer100g: Double,
    val fatPer100g: Double,
    val fiberPer100g: Double,
    val category: String,
    val isCustom: Boolean = false
) {
    /** Converts the chosen portion weight (in grams) to a ready-to-save [MealIngredient] with unit metadata. */
    fun toIngredient(grams: Double = servingGrams): MealIngredient {
        val safeGrams = grams.takeIf { it.isFinite() && it > 0.0 } ?: servingGrams
        val factor = safeGrams / 100.0
        val parsed = LocalFoodDatabase.parseServingLabel(servingLabel, servingGrams)
        val unit = parsed?.unit
        val gramsPerUnit = parsed?.gramsPerUnit
        val quantity = if (parsed != null && gramsPerUnit != null && gramsPerUnit > 0.0) {
            if (abs(safeGrams - servingGrams) < 0.001) parsed.quantity
            else (safeGrams / gramsPerUnit * 100.0).roundToInt() / 100.0
        } else null
        return MealIngredient(
            name = name,
            grams = (safeGrams * 10.0).roundToInt() / 10.0,
            calories = (kcalPer100g * factor).roundToInt(),
            protein = ((proteinPer100g * factor) * 10.0).roundToInt() / 10.0,
            carbs = ((carbsPer100g * factor) * 10.0).roundToInt() / 10.0,
            fat = ((fatPer100g * factor) * 10.0).roundToInt() / 10.0,
            quantity = quantity,
            unit = unit,
            gramsPerUnit = gramsPerUnit,
            servingLabel = if (quantity != null && unit != null) MealIngredient.formatUnitLabel(quantity, unit) else servingLabel
        )
    }
}

internal data class ParsedServingUnit(
    val quantity: Double,
    val unit: String,
    val gramsPerUnit: Double
)

/** Local-only usage record that lets FudCast rank frequent foods and remember preferred portions. */
@Serializable
data class FoodUsageRecord(
    val nameKey: String,
    val useCount: Int = 1,
    val lastUsedEpochMs: Long = 0L,
    val preferredGrams: Double = 0.0
)

/** Serializable local adaptive food memory stored only on-device (excluded from cloud backup). */
@Serializable
data class AdaptiveFoodMemory(
    val usage: Map<String, FoodUsageRecord> = emptyMap(),
    val customFoods: List<LocalFoodItem> = emptyList()
)

/** Enriched search result carrying personal usage metadata for UI badges. */
data class FoodSearchHit(
    val item: LocalFoodItem,
    val useCount: Int = 0,
    val preferredGrams: Double = item.servingGrams,
    val matchedViaSynonym: Boolean = false,
    val matchedViaFuzzy: Boolean = false
)

/**
 * Fast, 100% offline local database loader, regional synonym/typo-tolerant search engine,
 * and adaptive on-device food memory for Indian staples, custom foods, and logged meals.
 */
object LocalFoodDatabase {
    private const val PREFS_NAME = "fudcast_local_food_memory"
    private const val KEY_MEMORY = "memory_v1"
    private const val MAX_CUSTOM_FOODS = 300
    private const val MAX_USAGE_RECORDS = 600
    private const val DAY_MS = 86_400_000L

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val memoryLock = Any()

    @Volatile
    private var cached: List<LocalFoodItem>? = null

    /**
     * Bidirectional regional synonym groups so searching in English, Hindi, Bengali, Marathi,
     * or Tamil finds the exact same dish offline.
     */
    private val synonymGroups: List<Set<String>> = listOf(
        setOf("brinjal", "eggplant", "baingan", "begun", "aubergine", "kathirikai", "vangi", "bengan", "bringle"),
        setOf("bhaja", "fry", "fried", "tawa"),
        setOf("bharta", "bhorta", "mashed", "pora"),
        setOf("okra", "bhindi", "ladyfinger", "ladiesfinger", "bendakaya", "vendakkai"),
        setOf("gourd", "lauki", "ghiya", "dudhi", "bottle", "sorakaya"),
        setOf("karela", "bitter", "bittergourd", "korola"),
        setOf("turai", "ridge", "dodka", "jhinge", "tori"),
        setOf("parwal", "potol", "pointed"),
        setOf("tinda", "roundgourd"),
        setOf("gobhi", "gobi", "cauliflower", "phoolgobhi"),
        setOf("cabbage", "pattagobhi", "bandhgobhi", "bandhakopi"),
        setOf("spinach", "palak", "saag"),
        setOf("potato", "aloo", "alu", "batata"),
        setOf("onion", "pyaz", "pyaaz", "kanda", "peyaj"),
        setOf("tomato", "tamatar"),
        setOf("cucumber", "kheera", "kakdi", "shosha"),
        setOf("carrot", "gajar"),
        setOf("beetroot", "beet", "chukandar"),
        setOf("radish", "mooli", "muli"),
        setOf("pumpkin", "kaddu", "kumro", "lalbhopla"),
        setOf("capsicum", "shimla", "bellpepper"),
        setOf("peas", "matar", "mutter"),
        setOf("jackfruit", "kathal", "echor"),
        setOf("fenugreek", "methi"),
        setOf("curd", "dahi", "yogurt", "yoghurt", "thayir", "doi"),
        setOf("buttermilk", "chaas", "mattha", "majjige"),
        setOf("paneer", "cottage", "chhena"),
        setOf("chicken", "murgh", "murgi", "murg"),
        setOf("drumstick", "legpiece", "tangdi", "leg"),
        setOf("fish", "machli", "mach", "macher", "meen"),
        setOf("rohu", "rui"),
        setOf("katla", "catla"),
        setOf("hilsa", "ilish"),
        setOf("pomfret", "paplet"),
        setOf("mackerel", "bangda", "ayla"),
        setOf("kingfish", "surmai", "anjal"),
        setOf("seabass", "bhetki"),
        setOf("prawns", "prawn", "shrimp", "jhinga", "chingri"),
        setOf("egg", "eggs", "anda", "dim", "muttai"),
        setOf("mutton", "lamb", "goat", "gosht", "mangsho", "khasir", "khashi"),
        setOf("nalli", "marrow", "shank"),
        setOf("chaap", "chop", "chops"),
        setOf("kaleji", "liver"),
        setOf("bheja", "brain"),
        setOf("gurda", "kidney"),
        setOf("keema", "kheema", "mince", "minced"),
        setOf("gravy", "curry", "jhol", "rassa", "shorba", "sauce"),
        setOf("momo", "momos", "dumpling", "dumplings", "gyoza", "jiaozi"),
        setOf("noodles", "chowmein", "hakka", "ramen", "udon", "soba"),
        setOf("lentil", "dal", "daal", "dahl"),
        setOf("chickpeas", "chickpea", "chana", "chole", "chhole"),
        setOf("rajma", "kidney"),
        setOf("lobia", "cowpea", "blackeyed"),
        setOf("rice", "chawal", "bhat", "bhaat", "sadam"),
        setOf("chapati", "roti", "phulka", "ruti"),
        setOf("flatbread", "paratha", "parotta", "thepla", "bhakri"),
        setOf("puri", "poori", "luchi"),
        setOf("flattened", "poha", "chivda", "aval"),
        setOf("semolina", "suji", "sooji", "rava"),
        setOf("millet", "bajra", "jowar", "ragi"),
        setOf("sweetpotato", "shakarkandi", "rangaalu"),
        setOf("banana", "kela", "kola"),
        setOf("apple", "seb"),
        setOf("mango", "aam"),
        setOf("guava", "amrood", "peyara"),
        setOf("pomegranate", "anar"),
        setOf("orange", "santra"),
        setOf("watermelon", "tarbooz", "tormuj"),
        setOf("grapes", "angoor"),
        setOf("papaya", "papita", "pepe"),
        setOf("dates", "khajoor", "khejur"),
        setOf("sapodilla", "chikoo", "chiku"),
        setOf("almonds", "almond", "badam"),
        setOf("peanuts", "peanut", "moongfali", "groundnut"),
        setOf("walnuts", "walnut", "akhrot"),
        setOf("cashews", "cashew", "kaju"),
        setOf("pistachios", "pistachio", "pista"),
        setOf("raisins", "raisin", "kishmish"),
        setOf("ghee", "clarified"),
        setOf("oil", "tel"),
        setOf("mustard", "sarso", "sarson", "shorshe"),
        setOf("honey", "shahad", "modhu"),
        setOf("jaggery", "gud", "gur"),
        setOf("tea", "chai", "cha"),
        setOf("lemon", "nimbu", "lebu", "shikanji"),
        setOf("makhana", "foxnuts", "lotus"),
        setOf("soy", "soya", "soybean")
    )

    private val synonymIndex: Map<String, Set<String>> by lazy {
        val map = mutableMapOf<String, MutableSet<String>>()
        for (group in synonymGroups) {
            for (term in group) {
                map.getOrPut(term) { mutableSetOf() }.addAll(group)
            }
        }
        map.mapValues { it.value.toSet() }
    }

    private val genericNamesToSkip = setOf("meal", "food", "snack", "breakfast", "lunch", "dinner", "other", "custom")

    fun load(context: Context): List<LocalFoodItem> {
        cached?.let { return it }
        return synchronized(this) {
            cached ?: runCatching {
                context.assets.open("indian_foods.tsv").bufferedReader().use { parseTsv(it.readText()) }
            }.getOrDefault(emptyList()).also { cached = it }
        }
    }

    /** Returns bundled foods merged with user-learned custom foods (read strictly from local prefs). */
    fun loadAdaptive(context: Context): List<LocalFoodItem> {
        val bundled = load(context)
        val memory = readMemory(context)
        return mergeCatalog(bundled, memory.customFoods)
    }

    fun readMemory(context: Context): AdaptiveFoodMemory = synchronized(memoryLock) {
        readMemoryLocked(context)
    }

    private fun readMemoryLocked(context: Context): AdaptiveFoodMemory {
        val raw = runCatching {
            context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getString(KEY_MEMORY, null)
        }.getOrNull() ?: return AdaptiveFoodMemory()
        return decodeMemory(raw)
    }

    private fun writeMemoryLocked(context: Context, memory: AdaptiveFoodMemory) {
        runCatching {
            val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            preserveCorruptMemoryLocked(context, prefs)
            prefs.edit()
                .putString(KEY_MEMORY, encodeMemory(memory))
                .apply()
        }
    }

    private fun preserveCorruptMemoryLocked(context: Context, prefs: SharedPreferences) {
        val raw = prefs.getString(KEY_MEMORY, null) ?: return
        if (runCatching { json.decodeFromString<AdaptiveFoodMemory>(raw) }.isSuccess) return
        val archived = CorruptBlobArchive(
            File(context.applicationContext.filesDir, CorruptBlobArchive.DIRECTORY_NAME)
        ).preserveText("local_food_memory.json", raw)
        if (archived == null) {
            prefs.edit()
                .putString(CorruptBlobArchive.backupName(KEY_MEMORY), raw)
                .apply()
        }
    }

    /** Records that the user picked an ingredient from search (or custom-added it). */
    fun recordSelection(
        context: Context,
        ingredient: MealIngredient,
        category: String = "custom",
        servingLabel: String = "${ingredient.grams.roundToInt()}g",
        nowEpochMs: Long = System.currentTimeMillis()
    ) {
        val bundled = load(context)
        synchronized(memoryLock) {
            val updated = recordUsageAndLearn(
                memory = readMemoryLocked(context),
                bundledItems = bundled,
                name = ingredient.name,
                grams = ingredient.grams,
                calories = ingredient.calories,
                protein = ingredient.protein,
                carbs = ingredient.carbs,
                fat = ingredient.fat,
                servingLabel = servingLabel,
                category = category,
                nowEpochMs = nowEpochMs
            )
            writeMemoryLocked(context, updated)
        }
    }

    /** Learns the logged meal and each of its ingredients so offline DB search adapts to the user. */
    fun recordMealLogged(
        context: Context,
        entry: FoodEntry,
        nowEpochMs: Long = System.currentTimeMillis()
    ) {
        val bundled = load(context)
        synchronized(memoryLock) {
            var memory = readMemoryLocked(context)
            val entryGrams = entry.servingSizeGrams?.takeIf { it.isFinite() && it > 0.0 } ?: 0.0
            if (entryGrams > 0.0 && entry.calories > 0) {
                memory = recordUsageAndLearn(
                    memory = memory,
                    bundledItems = bundled,
                    name = entry.name,
                    grams = entryGrams,
                    calories = entry.calories,
                    protein = entry.protein,
                    carbs = entry.carbs,
                    fat = entry.fat,
                    servingLabel = entry.selectedServingUnit?.takeIf { it.isNotBlank() } ?: "${entryGrams.roundToInt()}g",
                    category = entry.mealType.name.lowercase(),
                    nowEpochMs = nowEpochMs
                )
            }
            entry.ingredients.forEach { ing ->
                if (ing.grams > 0.0 && ing.calories >= 0) {
                    memory = recordUsageAndLearn(
                        memory = memory,
                        bundledItems = bundled,
                        name = ing.name,
                        grams = ing.grams,
                        calories = ing.calories,
                        protein = ing.protein,
                        carbs = ing.carbs,
                        fat = ing.fat,
                        servingLabel = "${ing.grams.roundToInt()}g",
                        category = "custom",
                        nowEpochMs = nowEpochMs
                    )
                }
            }
            writeMemoryLocked(context, memory)
        }
    }

    /** Explicitly saves a custom food item into local adaptive memory so it appears in future searches. */
    fun saveCustomFood(
        context: Context,
        item: LocalFoodItem,
        nowEpochMs: Long = System.currentTimeMillis()
    ): MealIngredient {
        val ingredient = item.toIngredient()
        val bundled = load(context)
        synchronized(memoryLock) {
            val updated = recordUsageAndLearn(
                memory = readMemoryLocked(context),
                bundledItems = bundled,
                name = item.name,
                grams = item.servingGrams,
                calories = ingredient.calories,
                protein = ingredient.protein,
                carbs = ingredient.carbs,
                fat = ingredient.fat,
                fiberPer100g = item.fiberPer100g,
                servingLabel = item.servingLabel.ifBlank { "${item.servingGrams.roundToInt()}g" },
                category = item.category.ifBlank { "custom" },
                nowEpochMs = nowEpochMs
            )
            writeMemoryLocked(context, updated)
        }
        return ingredient
    }

    fun encodeMemory(memory: AdaptiveFoodMemory): String = json.encodeToString(memory)

    fun decodeMemory(raw: String): AdaptiveFoodMemory =
        runCatching { json.decodeFromString<AdaptiveFoodMemory>(raw) }.getOrDefault(AdaptiveFoodMemory())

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
                category = cols[8].trim(),
                isCustom = false
            )
        }
    }

    /** Combines bundled catalog and user-learned custom items without duplicating normalized names. */
    fun mergeCatalog(bundled: List<LocalFoodItem>, custom: List<LocalFoodItem>): List<LocalFoodItem> {
        val seen = bundled.map { normalizeKey(it.name) }.toMutableSet()
        val extras = custom.filter { item ->
            val key = normalizeKey(item.name)
            key.isNotEmpty() && seen.add(key)
        }
        return bundled + extras
    }

    /**
     * Pure-JVM adaptive updater: increments usage count, remembers preferred grams, and auto-learns
     * unknown foods (capped at [MAX_CUSTOM_FOODS] LRU) so the DB gets smarter with every meal logged.
     */
    fun recordUsageAndLearn(
        memory: AdaptiveFoodMemory,
        bundledItems: List<LocalFoodItem>,
        name: String,
        grams: Double,
        calories: Int,
        protein: Double,
        carbs: Double,
        fat: Double,
        fiberPer100g: Double = 0.0,
        servingLabel: String = "${grams.roundToInt()}g",
        category: String = "custom",
        nowEpochMs: Long = System.currentTimeMillis()
    ): AdaptiveFoodMemory {
        val trimmed = name.trim()
        val key = normalizeKey(trimmed)
        if (key.length < 2 || key in genericNamesToSkip) return memory
        val safeGrams = grams.takeIf { it.isFinite() && it in 1.0..2500.0 } ?: return memory

        val prev = memory.usage[key]
        val nextRecord = FoodUsageRecord(
            nameKey = key,
            useCount = (prev?.useCount ?: 0) + 1,
            lastUsedEpochMs = maxOf(prev?.lastUsedEpochMs ?: 0L, nowEpochMs),
            preferredGrams = (safeGrams * 10.0).roundToInt() / 10.0
        )
        val nextUsage = memory.usage.toMutableMap().apply { put(key, nextRecord) }
        val trimmedUsage = if (nextUsage.size > MAX_USAGE_RECORDS) {
            nextUsage.entries
                .sortedWith(compareByDescending<Map.Entry<String, FoodUsageRecord>> { it.value.lastUsedEpochMs }
                    .thenByDescending { it.value.useCount })
                .take(MAX_USAGE_RECORDS)
                .associate { it.key to it.value }
        } else {
            nextUsage
        }

        val existsInBundled = bundledItems.any { normalizeKey(it.name) == key }
        val nextCustom = memory.customFoods.toMutableList()
        if (!existsInBundled && calories > 0) {
            val scale = 100.0 / safeGrams
            val per100Kcal = (calories * scale).coerceIn(0.0, 950.0)
            val per100Protein = (protein * scale).coerceIn(0.0, 100.0)
            val per100Carbs = (carbs * scale).coerceIn(0.0, 100.0)
            val per100Fat = (fat * scale).coerceIn(0.0, 100.0)
            val learned = LocalFoodItem(
                name = trimmed,
                servingLabel = servingLabel.ifBlank { "${safeGrams.roundToInt()}g" },
                servingGrams = (safeGrams * 10.0).roundToInt() / 10.0,
                kcalPer100g = (per100Kcal * 10.0).roundToInt() / 10.0,
                proteinPer100g = (per100Protein * 10.0).roundToInt() / 10.0,
                carbsPer100g = (per100Carbs * 10.0).roundToInt() / 10.0,
                fatPer100g = (per100Fat * 10.0).roundToInt() / 10.0,
                fiberPer100g = fiberPer100g.coerceIn(0.0, 100.0),
                category = category.ifBlank { "custom" },
                isCustom = true
            )
            val existingIdx = nextCustom.indexOfFirst { normalizeKey(it.name) == key }
            if (existingIdx >= 0) {
                nextCustom[existingIdx] = learned
            } else {
                nextCustom.add(0, learned)
            }
            if (nextCustom.size > MAX_CUSTOM_FOODS) {
                val sorted = nextCustom.sortedByDescending { trimmedUsage[normalizeKey(it.name)]?.lastUsedEpochMs ?: 0L }
                nextCustom.clear()
                nextCustom.addAll(sorted.take(MAX_CUSTOM_FOODS))
            }
        }

        return AdaptiveFoodMemory(usage = trimmedUsage, customFoods = nextCustom)
    }

    /** Returns the user's preferred serving grams for [item] if previously logged. */
    fun preferredGrams(item: LocalFoodItem, memory: AdaptiveFoodMemory): Double {
        val saved = memory.usage[normalizeKey(item.name)]?.preferredGrams ?: return item.servingGrams
        return saved.takeIf { it.isFinite() && it in 1.0..2500.0 } ?: item.servingGrams
    }

    /** Backward-compatible search with regional synonym expansion & lightweight typo tolerance. */
    fun search(items: List<LocalFoodItem>, query: String, limit: Int = 30): List<LocalFoodItem> =
        searchAdaptive(items = items, query = query, memory = AdaptiveFoodMemory(), limit = limit)
            .map { it.item }

    /**
     * Adaptive search ranking exact/prefix > substring > synonym > fuzzy typo matches,
     * boosted by personal usage frequency & recency so daily favorites float to the top.
     */
    fun searchAdaptive(
        items: List<LocalFoodItem>,
        query: String,
        memory: AdaptiveFoodMemory,
        nowEpochMs: Long = System.currentTimeMillis(),
        limit: Int = 30
    ): List<FoodSearchHit> {
        val catalog = mergeCatalog(items, memory.customFoods)
        val q = query.trim().lowercase()
        if (q.isEmpty()) {
            return catalog.mapIndexed { index, item ->
                val record = memory.usage[normalizeKey(item.name)]
                val boost = adaptiveBoost(record, nowEpochMs)
                // Frequently logged items float straight to the top; unlogged keep curated order.
                Triple(item, record, if (boost > 0.0) 1000.0 + boost else (catalog.size - index).toDouble())
            }
                .sortedByDescending { it.third }
                .take(limit)
                .map { (item, record, _) ->
                    FoodSearchHit(
                        item = item,
                        useCount = record?.useCount ?: 0,
                        preferredGrams = preferredGrams(item, memory)
                    )
                }
        }

        val tokens = tokenize(q)
        if (tokens.isEmpty()) return emptyList()

        return catalog.mapNotNull { item ->
            val nameLower = item.name.lowercase()
            val catLower = item.category.lowercase()
            val haystackTokens = tokenize("$nameLower $catLower")
            var matchScore = 0
            var viaSynonym = false
            var viaFuzzy = false

            for (token in tokens) {
                val tokenResult = matchToken(token, nameLower, catLower, haystackTokens)
                    ?: return@mapNotNull null
                matchScore += tokenResult.score
                if (tokenResult.viaSynonym) viaSynonym = true
                if (tokenResult.viaFuzzy) viaFuzzy = true
            }

            // Phrase bonus keeps exact prefix and substring hits clearly above synonym/fuzzy hits.
            val phraseBonus = when {
                nameLower.startsWith(q) -> 120
                nameLower.contains(q) -> 70
                else -> 0
            }
            val record = memory.usage[normalizeKey(item.name)]
            val totalScore = matchScore + phraseBonus + adaptiveBoost(record, nowEpochMs)
            FoodSearchHit(
                item = item,
                useCount = record?.useCount ?: 0,
                preferredGrams = preferredGrams(item, memory),
                matchedViaSynonym = viaSynonym,
                matchedViaFuzzy = viaFuzzy
            ) to totalScore
        }
            .sortedWith(
                compareByDescending<Pair<FoodSearchHit, Double>> { it.second }
                    .thenBy { it.first.item.name }
            )
            .take(limit)
            .map { it.first }
    }

    private data class TokenMatch(val score: Int, val viaSynonym: Boolean = false, val viaFuzzy: Boolean = false)

    private fun matchToken(
        token: String,
        nameLower: String,
        catLower: String,
        haystackTokens: List<String>
    ): TokenMatch? {
        if (haystackTokens.any { it == token }) return TokenMatch(50)
        if (haystackTokens.any { it.startsWith(token) }) return TokenMatch(42)
        if (nameLower.contains(token)) return TokenMatch(35)
        if (catLower.contains(token)) return TokenMatch(15)

        val synonyms = synonymIndex[token].orEmpty()
        for (syn in synonyms) {
            if (syn == token) continue
            if (haystackTokens.any { it == syn || it.startsWith(syn) } || nameLower.contains(syn)) {
                return TokenMatch(30, viaSynonym = true)
            }
        }

        // Typo tolerance: edit distance <= 1 for tokens of length >= 5.
        if (token.length >= 5) {
            val fuzzyDirect = haystackTokens.any { target ->
                target.length >= 4 && abs(target.length - token.length) <= 1 && withinEditDistanceOne(token, target)
            }
            if (fuzzyDirect) return TokenMatch(20, viaFuzzy = true)

            // Also catch typos of synonyms (e.g., "baingn" -> "baingan" -> brinjal).
            val matchedSyn = synonymIndex.keys.firstOrNull { synKey ->
                synKey.length >= 5 && abs(synKey.length - token.length) <= 1 && withinEditDistanceOne(token, synKey)
            }
            if (matchedSyn != null) {
                val related = synonymIndex[matchedSyn].orEmpty()
                if (related.any { syn -> haystackTokens.any { it == syn } || nameLower.contains(syn) }) {
                    return TokenMatch(18, viaSynonym = true, viaFuzzy = true)
                }
            }
        }

        return null
    }

    private fun adaptiveBoost(record: FoodUsageRecord?, nowEpochMs: Long): Double {
        if (record == null || record.useCount <= 0) return 0.0
        val freqBoost = ln(1.0 + record.useCount.toDouble()) * 14.0
        val ageMs = (nowEpochMs - record.lastUsedEpochMs).coerceAtLeast(0L)
        val recencyBoost = when {
            record.lastUsedEpochMs <= 0L -> 0.0
            ageMs <= 7L * DAY_MS -> 14.0
            ageMs <= 30L * DAY_MS -> 7.0
            else -> 0.0
        }
        return min(freqBoost + recencyBoost, 55.0)
    }

    internal fun normalizeKey(raw: String): String =
        raw.trim().lowercase().replace(Regex("[^a-z0-9]+"), " ").trim()

    private val servingLabelRegex = Regex("""^(\d+(?:/\d+|\.\d+)?)\s+(.+)$""")
    private val pureWeightUnitRegex = Regex("""^(?:g|gm|gms|gram|grams|ml|kg|l)\b.*$""", RegexOption.IGNORE_CASE)
    private val sizePrefixRegex = Regex("""^(?:large|small|medium|xl|mini|regular|thick|thin)\s+""", RegexOption.IGNORE_CASE)

    /**
     * Parses structured count & unit metadata from a curated serving label
     * (e.g. "1 egg", "1 large egg", "2 pieces", "3 tbsp", "1/2 cup", "1 half head").
     * Returns null for pure weight/volume labels like "100g" or "100g gravy".
     */
    internal fun parseServingLabel(label: String, totalGrams: Double): ParsedServingUnit? {
        if (!totalGrams.isFinite() || totalGrams <= 0.0) return null
        val cleaned = label.trim()
        if (cleaned.isEmpty()) return null
        // Reject labels like "100g", "40g bowl", "100ml", "50g gravy"
        if (Regex("""^\d+(?:\.\d+)?\s*(?:g|gm|gms|gram|grams|ml|kg|l)\b""", RegexOption.IGNORE_CASE).containsMatchIn(cleaned)) {
            return null
        }
        val match = servingLabelRegex.matchEntire(cleaned) ?: return null
        val qtyToken = match.groupValues[1]
        val quantity = if ('/' in qtyToken) {
            val parts = qtyToken.split('/')
            val num = parts.getOrNull(0)?.toDoubleOrNull() ?: return null
            val den = parts.getOrNull(1)?.toDoubleOrNull()?.takeIf { it > 0.0 } ?: return null
            num / den
        } else {
            qtyToken.toDoubleOrNull() ?: return null
        }
        if (!quantity.isFinite() || quantity <= 0.0) return null

        var unit = match.groupValues[2].trim()
        if (unit.isEmpty() || pureWeightUnitRegex.matches(unit)) return null
        unit = sizePrefixRegex.replace(unit, "").trim()
        if (unit.isEmpty()) return null
        // Normalize simple English plurals to singular base unit for consistent scaling labels.
        unit = when (unit.lowercase()) {
            "pieces" -> "piece"
            "half heads" -> "half head"
            "eggs" -> "egg"
            "fillets" -> "fillet"
            "slices" -> "slice"
            "yolks" -> "yolk"
            "whites" -> "white"
            "rotis" -> "roti"
            "parathas" -> "paratha"
            "naans" -> "naan"
            "idlis" -> "idli"
            "dosas" -> "dosa"
            "omelettes" -> "omelette"
            "servings" -> "serving"
            "wings" -> "wing"
            "rolls" -> "roll"
            "buns" -> "bun"
            "chops" -> "chop"
            "skewers" -> "skewer"
            "biscuits" -> "biscuit"
            "squares" -> "square"
            "almonds" -> "almond"
            "cashews" -> "cashew"
            "halves" -> "half"
            "dates" -> "date"
            "nuts" -> "nut"
            "rings" -> "ring"
            "ribs" -> "rib"
            "cups" -> "cup"
            "bowls" -> "bowl"
            "plates" -> "plate"
            else -> unit
        }
        val gramsPerUnit = totalGrams / quantity
        if (!gramsPerUnit.isFinite() || gramsPerUnit <= 0.0) return null
        return ParsedServingUnit(quantity = quantity, unit = unit, gramsPerUnit = gramsPerUnit)
    }

    private fun tokenize(raw: String): List<String> =
        raw.lowercase().split(Regex("[^a-z0-9]+")).filter { it.isNotEmpty() }

    /** Fast O(n) check for Levenshtein / adjacent-transposition distance <= 1. */
    private fun withinEditDistanceOne(a: String, b: String): Boolean {
        if (a == b) return true
        val lenA = a.length
        val lenB = b.length
        if (abs(lenA - lenB) > 1) return false

        var i = 0
        var j = 0
        var edits = 0
        while (i < lenA && j < lenB) {
            if (a[i] == b[j]) {
                i++
                j++
                continue
            }
            edits++
            if (edits > 1) return false
            // Adjacent swap (e.g., "briajnl" / "begin" -> "begun" handled by substitution below).
            if (lenA == lenB && i + 1 < lenA && a[i] == b[j + 1] && a[i + 1] == b[j]) {
                i += 2
                j += 2
                continue
            }
            when {
                lenA > lenB -> i++
                lenB > lenA -> j++
                else -> {
                    i++
                    j++
                }
            }
        }
        if (i < lenA || j < lenB) edits++
        return edits <= 1
    }
}
