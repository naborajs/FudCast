package com.apoorvdarshan.calorietracker.ui.home

import com.apoorvdarshan.calorietracker.models.FoodEntry
import com.apoorvdarshan.calorietracker.models.FoodSource
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.UUID
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeStreakCalculatorTest {
    private val zone = ZoneOffset.UTC
    private val today = LocalDate.of(2026, 12, 23)

    private fun entryOn(date: LocalDate, hour: Int = 12): FoodEntry = FoodEntry(
        id = UUID.randomUUID(),
        name = "Meal $date",
        calories = 500,
        protein = 30.0,
        carbs = 50.0,
        fat = 15.0,
        timestamp = date.atTime(hour, 0).toInstant(zone),
        source = FoodSource.MANUAL
    )

    @Test
    fun emptyEntriesReturnZeroStreak() {
        val result = HomeStreakCalculator.computeStreak(emptyList(), today, zone)
        assertEquals(0, result.currentDays)
        assertEquals(0, result.longestDays)
        assertFalse(result.loggedToday)
    }

    @Test
    fun todayOnlyReturnsOneDayStreakLoggedToday() {
        val result = HomeStreakCalculator.computeStreak(listOf(entryOn(today)), today, zone)
        assertEquals(1, result.currentDays)
        assertEquals(1, result.longestDays)
        assertTrue(result.loggedToday)
    }

    @Test
    fun yesterdayOnlyKeepsStreakAliveBeforeTodaysFirstLog() {
        val entries = listOf(
            entryOn(today.minusDays(1)),
            entryOn(today.minusDays(2)),
            entryOn(today.minusDays(3))
        )
        val result = HomeStreakCalculator.computeStreak(entries, today, zone)
        assertEquals(3, result.currentDays)
        assertEquals(3, result.longestDays)
        assertFalse(result.loggedToday)
    }

    @Test
    fun duplicateEntriesOnSameDayCountOnce() {
        val entries = listOf(
            entryOn(today, hour = 8),
            entryOn(today, hour = 13),
            entryOn(today, hour = 20),
            entryOn(today.minusDays(1), hour = 9),
            entryOn(today.minusDays(1), hour = 19),
            entryOn(today.minusDays(2), hour = 12)
        )
        val result = HomeStreakCalculator.computeStreak(entries, today, zone)
        assertEquals(3, result.currentDays)
        assertEquals(3, result.longestDays)
        assertTrue(result.loggedToday)
    }

    @Test
    fun brokenGapResetsCurrentButPreservesLongest() {
        val entries = listOf(
            entryOn(today.minusDays(2)),
            entryOn(today.minusDays(3)),
            entryOn(today.minusDays(4))
        )
        val result = HomeStreakCalculator.computeStreak(entries, today, zone)
        assertEquals(0, result.currentDays)
        assertEquals(3, result.longestDays)
        assertFalse(result.loggedToday)
    }

    @Test
    fun historicalLongerStreakIsTrackedSeparatelyFromCurrent() {
        val entries = listOf(
            // Current 2-day streak
            entryOn(today),
            entryOn(today.minusDays(1)),
            // Gap on today - 2
            // Older 5-day streak
            entryOn(today.minusDays(3)),
            entryOn(today.minusDays(4)),
            entryOn(today.minusDays(5)),
            entryOn(today.minusDays(6)),
            entryOn(today.minusDays(7))
        )
        val result = HomeStreakCalculator.computeStreak(entries, today, zone)
        assertEquals(2, result.currentDays)
        assertEquals(5, result.longestDays)
        assertTrue(result.loggedToday)
    }

    @Test
    fun futurePlannedEntriesAreIgnored() {
        val entries = listOf(
            entryOn(today.plusDays(1)),
            entryOn(today.plusDays(2)),
            entryOn(today)
        )
        val result = HomeStreakCalculator.computeStreak(entries, today, zone)
        assertEquals(1, result.currentDays)
        assertEquals(1, result.longestDays)
        assertTrue(result.loggedToday)
    }
}
