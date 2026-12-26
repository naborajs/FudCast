package com.apoorvdarshan.calorietracker.services

import com.apoorvdarshan.calorietracker.models.FoodEntry
import com.apoorvdarshan.calorietracker.models.MealType
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs

/** A learned recurring eating window inferred strictly on-device from logged meals. */
data class LearnedMealWindow(
    val mealType: MealType,
    val typicalMinuteOfDay: Int,
    val remindMinuteOfDay: Int,
    val sampleCount: Int
) {
    val typicalHour: Int get() = typicalMinuteOfDay / 60
    val typicalMinute: Int get() = typicalMinuteOfDay % 60
    val remindHour: Int get() = remindMinuteOfDay / 60
    val remindMinute: Int get() = remindMinuteOfDay % 60

    fun formatLabel(leadMinutes: Int): String {
        val fmt = DateTimeFormatter.ofPattern("h:mm a", Locale.getDefault())
        val typical = LocalTime.of(typicalHour.coerceIn(0, 23), typicalMinute.coerceIn(0, 59)).format(fmt)
        val remind = LocalTime.of(remindHour.coerceIn(0, 23), remindMinute.coerceIn(0, 59)).format(fmt)
        val name = mealType.name.lowercase().replaceFirstChar { it.titlecase(Locale.getDefault()) }
        return "$name ~$typical → remind $remind (-${leadMinutes}m · $sampleCount logs)"
    }
}

/**
 * Pure JVM analyzer that learns when the user typically eats (prioritizing photo logs when
 * available) using median minute-of-day so one late meal never skews reminders.
 */
object MealPatternAnalyzer {
    private val trackedMeals = listOf(MealType.BREAKFAST, MealType.LUNCH, MealType.SNACK, MealType.DINNER)
    const val MIN_SAMPLES_PER_SLOT = 2
    const val LOOKBACK_DAYS = 30L
    const val NEARBY_LOG_SUPPRESS_MINUTES = 90

    fun analyze(
        allEntries: List<FoodEntry>,
        today: LocalDate = LocalDate.now(),
        leadMinutes: Int = 15,
        zone: ZoneId = ZoneId.systemDefault()
    ): List<LearnedMealWindow> {
        val cutoff = today.minusDays(LOOKBACK_DAYS)
        val recent = allEntries.filter { entry ->
            val d = entry.timestamp.atZone(zone).toLocalDate()
            d in cutoff..today && entry.mealType in trackedMeals
        }
        val safeLead = leadMinutes.coerceIn(5, 60)

        return trackedMeals.mapNotNull { mealType ->
            val slotEntries = recent.filter { it.mealType == mealType }
            val photoEntries = slotEntries.filter { it.imageFilename != null }
            val chosen = if (photoEntries.size >= MIN_SAMPLES_PER_SLOT) photoEntries else slotEntries
            if (chosen.size < MIN_SAMPLES_PER_SLOT) return@mapNotNull null

            val minutes = chosen.map { entry ->
                val lt = entry.timestamp.atZone(zone).toLocalTime()
                lt.hour * 60 + lt.minute
            }.sorted()

            val median = if (minutes.size % 2 == 1) {
                minutes[minutes.size / 2]
            } else {
                (minutes[minutes.size / 2 - 1] + minutes[minutes.size / 2]) / 2
            }
            val clampedMedian = median.coerceIn(0, 23 * 60 + 59)
            val remindMinute = (clampedMedian - safeLead).coerceAtLeast(0)
            LearnedMealWindow(
                mealType = mealType,
                typicalMinuteOfDay = clampedMedian,
                remindMinuteOfDay = remindMinute,
                sampleCount = chosen.size
            )
        }
    }

    /** Suppresses the reminder if the user already logged this meal or ate within ±90 min today. */
    fun shouldSendReminder(
        mealType: MealType,
        typicalMinuteOfDay: Int,
        todayEntries: List<FoodEntry>,
        zone: ZoneId = ZoneId.systemDefault()
    ): Boolean {
        if (todayEntries.any { it.mealType == mealType }) return false
        return todayEntries.none { entry ->
            val lt = entry.timestamp.atZone(zone).toLocalTime()
            val mins = lt.hour * 60 + lt.minute
            abs(mins - typicalMinuteOfDay) <= NEARBY_LOG_SUPPRESS_MINUTES
        }
    }
}
