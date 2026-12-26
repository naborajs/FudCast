package com.apoorvdarshan.calorietracker.ui.components

import java.time.LocalTime
import kotlin.random.Random

/**
 * Live context passed into analyzing overlays so FudCast can show relatable, witty,
 * personalized tips and messages while waiting for AI inference.
 */
data class LoadingContext(
    val hour: Int = LocalTime.now().hour,
    val caloriesConsumed: Int = 0,
    val calorieGoal: Int = 2000,
    val proteinConsumed: Double = 0.0,
    val proteinGoal: Double = 100.0,
    val waterMl: Int = 0,
    val streakDays: Int = 0,
    val mealCount: Int = 0,
    val isPhoto: Boolean = true
)

/**
 * Pure-JVM library of playful, context-aware loading messages and non-food scan roasts.
 */
object ContextualLoadingMessages {

    private val generalPhotoJokes = listOf(
        "Zooming in on every suspicious grain of rice…",
        "Separating the fish pieces from the gravy drama…",
        "Hunting down hidden cooking oil like a detective…",
        "Have you touched grass today, or only the fridge handle?",
        "Asking the plate nicely for its macro breakdown…",
        "Counting protein grams while pretending oil doesn't hide…",
        "Checking if that's two pieces or 'just one more'…",
        "Running forensic spectroscopy on that tadka…",
        "Judging portion sizes gently (mostly)…",
        "Telling the gravy and the mutton to sit in separate rows…",
        "Calculating carbs — yes, even the extra spoon of rice.",
        "Scanning for bonus ghee you forgot to mention…",
        "Translating deliciousness into honest math…",
        "Consulting the elders of Indian kitchen physics…",
        "Checking if 'home-made light oil' really means 2 tbsp…",
        "Measuring your gains one bite at a time…",
        "Politely reminding you: chewing counts as cardio? No.",
        "Weighing pixels so you don't have to weigh the bowl…",
        "Breaking down the sauce before it breaks your cut…",
        "Reading your plate faster than you can say 'one more roti'…"
    )

    private val generalTextJokes = listOf(
        "Decoding your kitchen shorthand into actual macros…",
        "Splitting curry from pieces so the math stays honest…",
        "Checking if 'a little oil' meant a teaspoon or a swimming pool…",
        "Have you touched grass today? (Asking for your step count.)",
        "Converting vibes and portions into grams…",
        "Looking up real macros — no guessing game here…",
        "Doing the nutrition math you definitely didn't want to do…",
        "Respecting the home-cooked grind while tracking every gram…",
        "Parsing every roti, spoon, and bonus piece…"
    )

    private val lateNightLines = listOf(
        "Midnight snack patrol is active. No judgment, just macros.",
        "Eating past 10 PM? Your fridge really is a loyal friend.",
        "Late-night fuel! Hydrate after this and grab solid sleep.",
        "Bold move scanning food at this hour — respect the honesty.",
        "Your circadian rhythm is side-eyeing this snack right now.",
        "Night owl energy! Logging it beats pretending it didn't happen."
    )

    private val morningEmptyLines = listOf(
        "First fuel of the day! Pair breakfast with a glass of water.",
        "Good morning! Front-loading protein keeps cravings quiet all day.",
        "Have you seen sunlight and touched grass yet today?",
        "Starting strong — logging breakfast sets the tone for the whole day.",
        "Tip: 25–30g protein at breakfast makes afternoon focus way easier."
    )

    private val lowProteinLines = listOf(
        "Protein alert: your muscles filed a polite support ticket.",
        "Halfway through the day and protein is shy — eggs, paneer, fish, or dal next?",
        "Tip: Adding 2 boiled eggs or a scoop of whey closes the gap fast.",
        "Your biceps asked if you remember they exist. Let's bump that protein!",
        "Low protein so far — hope this meal brings the rescue crew."
    )

    private val highProteinLines = listOf(
        "Protein target nearly crushed! Your muscles are sending thank-you notes.",
        "Look at those protein numbers — pure discipline right there.",
        "Consistency looks good on you. Protein game is locked in."
    )

    private val lowWaterLines = listOf(
        "Hydration check: your water log is looking drier than plain toast.",
        "Quick tip: drink a glass of water while we crunch these macros.",
        "Have you had enough water today, or only chai and coffee?"
    )

    private val streakLines = listOf(
        "Streak still alive! Small daily logs beat rare perfect weeks.",
        "Keeping the streak rolling — future-you is smiling right now.",
        "Look at that consistency! Logging even messy meals is the secret weapon."
    )

    private val overGoalLines = listOf(
        "Calories are near the ceiling — no panic, just zoom out over the week.",
        "One big meal never ruins progress. Honest logging always wins.",
        "Tip: a brisk 15-minute walk after eating helps smooth out blood sugar."
    )

    private val emptyDayLines = listOf(
        "First entry of the day! Once it's logged, the rest feels effortless.",
        "Fresh slate today — log the truth, adjust the next meal, win the week."
    )

    private val nonFoodTemplates = listOf(
        "Hey, what are you doing? That looks like %s — zero protein, 100%% not lunch!",
        "Nice try! Unless %s is your new cheat meal, I can't log that.",
        "Plot twist: %s has 0 kcal and terrible texture. Point me at actual food!",
        "Wait a second… did you just ask me to count macros for %s?",
        "Bro, I track food — not %s. Have you eaten yet or are we testing my patience?",
        "Zero carbs, zero protein, 100%% confusion. That looks like %s!",
        "I zoomed in twice and that's definitely %s. Go grab something edible!",
        "My AI eyes are confused — %s is not on the Indian, Chinese, Japanese, or US menu.",
        "Respect the curiosity, but eating %s is not doctor-recommended. Try a real plate!",
        "Denied! %s has been officially rejected from your food diary."
    )

    private val nonFoodGenericLines = listOf(
        "Hey, what are you doing? That doesn't look like food at all!",
        "Nice try! Zero calories, zero protein — point the camera at your actual meal.",
        "Wait… I checked twice and there's no food here. Hungry or just testing me?",
        "My food radar came up empty. Have you eaten yet, or touched grass today?"
    )

    /** Returns a context-aware ordered list so overlays can rotate smoothly without repeats. */
    fun poolFor(context: LoadingContext): List<String> {
        val tailored = mutableListOf<String>()
        if (context.hour >= 22 || context.hour < 5) tailored += lateNightLines
        if (context.hour in 5..10 && context.mealCount == 0) tailored += morningEmptyLines
        if (context.mealCount == 0) tailored += emptyDayLines
        if (context.proteinGoal > 0.0 && context.proteinConsumed < context.proteinGoal * 0.45 && context.hour >= 14) {
            tailored += lowProteinLines
        }
        if (context.proteinGoal > 0.0 && context.proteinConsumed >= context.proteinGoal * 0.85) {
            tailored += highProteinLines
        }
        if (context.waterMl < 600 && context.hour >= 13) tailored += lowWaterLines
        if (context.streakDays >= 3) tailored += streakLines
        if (context.calorieGoal > 0 && context.caloriesConsumed >= context.calorieGoal) tailored += overGoalLines

        val base = if (context.isPhoto) generalPhotoJokes else generalTextJokes
        return (tailored + base).distinct()
    }

    /** Formats a funny, friendly non-food rejection popup message. */
    fun nonFoodRoast(detectedObject: String?, random: Random = Random.Default): String {
        val cleaned = detectedObject
            ?.trim()
            ?.takeIf { it.isNotEmpty() && !it.equals("unknown", ignoreCase = true) && !it.equals("null", ignoreCase = true) }
        if (cleaned == null) {
            return nonFoodGenericLines[random.nextInt(nonFoodGenericLines.size)]
        }
        val phrase = if (cleaned.startsWith("a ", true) || cleaned.startsWith("an ", true) || cleaned.startsWith("the ", true)) {
            cleaned
        } else {
            val article = if (cleaned.first().lowercaseChar() in "aeiou") "an" else "a"
            "$article $cleaned"
        }
        return nonFoodTemplates[random.nextInt(nonFoodTemplates.size)].format(phrase)
    }

    fun pick(context: LoadingContext, seed: Int = Random.nextInt()): String {
        val list = poolFor(context)
        val idx = ((seed % list.size) + list.size) % list.size
        return list[idx]
    }
}
