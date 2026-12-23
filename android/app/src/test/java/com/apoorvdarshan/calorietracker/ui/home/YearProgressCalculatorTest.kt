package com.apoorvdarshan.calorietracker.ui.home

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class YearProgressCalculatorTest {

    @Test
    fun `computes exact days left and missed days since start in 2026`() {
        val today = LocalDate.of(2026, 12, 23)
        val logged = setOf(
            LocalDate.of(2026, 12, 18),
            LocalDate.of(2026, 12, 19),
            // 20 missed
            LocalDate.of(2026, 12, 21),
            // 22 missed
            LocalDate.of(2026, 12, 23)
        )
        val snap = YearProgressCalculator.compute(logged, today)
        assertEquals(2026, snap.year)
        assertEquals(365, snap.totalDays)
        assertEquals(357, snap.dayOfYear)
        assertEquals(8, snap.daysLeft)
        assertEquals(4, snap.loggedThisYear)
        assertEquals(2, snap.missedSinceStart)
        assertEquals(6, snap.daysSinceStart)
    }

    @Test
    fun `handles leap year 2028 cleanly`() {
        val today = LocalDate.of(2028, 1, 1)
        val snap = YearProgressCalculator.compute(emptySet(), today)
        assertEquals(366, snap.totalDays)
        assertEquals(1, snap.dayOfYear)
        assertEquals(365, snap.daysLeft)
        assertEquals(0, snap.missedSinceStart)
    }
}
