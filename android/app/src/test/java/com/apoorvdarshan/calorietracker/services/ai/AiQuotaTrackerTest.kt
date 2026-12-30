package com.apoorvdarshan.calorietracker.services.ai

import com.apoorvdarshan.calorietracker.models.AIProvider
import com.apoorvdarshan.calorietracker.models.ModelChoice
import java.time.Instant
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AiQuotaTrackerTest {

    private class FakeClock(startMs: Long = Instant.parse("2026-12-23T10:00:00Z").toEpochMilli()) {
        var nowMs: Long = startMs
        fun advanceMs(delta: Long) { nowMs += delta }
    }

    private class MemoryPersistence : AiQuotaTracker.QuotaPersistence {
        var stored: AiQuotaTracker.DailyUsageSnapshot? = null
        override fun load(): AiQuotaTracker.DailyUsageSnapshot? = stored
        override fun save(snapshot: AiQuotaTracker.DailyUsageSnapshot) { stored = snapshot }
    }

    @Test
    fun configuredQuotasMatchExactFudCastCaps() {
        val tracker = AiQuotaTracker()
        assertEquals(AiQuotaTracker.ModelQuota(rpm = 5, tpm = 50_000, rpd = 20), tracker.quotaFor("gemini-4-hydrogen"))
        assertEquals(AiQuotaTracker.ModelQuota(rpm = 5, tpm = 50_000, rpd = 20), tracker.quotaFor("gemini-helium"))
        assertEquals(AiQuotaTracker.ModelQuota(rpd = 500), tracker.quotaFor("gemini-3.5-flash-lite"))
        assertEquals(AiQuotaTracker.ModelQuota(rpd = 500), tracker.quotaFor("gemini-3.1-flash-lite"))
        assertNull(tracker.quotaFor("nvidia/nemotron-3.5-super-vl-120b-a12b"))
        assertNull(tracker.quotaFor("meta/llama-4-scout-17b-16e-instruct"))
        assertNull(tracker.quotaFor("nvidia/nemotron-3-ultra-550b-a55b"))
        assertNull(tracker.quotaFor("meta/llama-3.3-70b-instruct"))
    }

    @Test
    fun rpmCapBlocksSixthRequestAndResetsAfterOneMinute() {
        val clock = FakeClock()
        val tracker = AiQuotaTracker(clockMs = { clock.nowMs }, zoneId = ZoneOffset.UTC)

        repeat(5) {
            assertTrue("Call ${it + 1} should be allowed", tracker.canUse("gemini-4-hydrogen", 1_000))
            tracker.recordUsage("gemini-4-hydrogen", 1_000)
        }
        assertFalse(tracker.canUse("gemini-4-hydrogen", 1_000))
        assertEquals(15, tracker.remainingToday("gemini-4-hydrogen"))

        clock.advanceMs(59_999L)
        assertFalse(tracker.canUse("gemini-4-hydrogen", 1_000))

        clock.advanceMs(1L)
        assertTrue(tracker.canUse("gemini-4-hydrogen", 1_000))
    }

    @Test
    fun tpmCapBlocksOverBudgetCallsAndExpiresAfterOneMinute() {
        val clock = FakeClock()
        val tracker = AiQuotaTracker(clockMs = { clock.nowMs }, zoneId = ZoneOffset.UTC)

        assertFalse(tracker.canUse("gemini-helium", 50_001))
        assertTrue(tracker.canUse("gemini-helium", 40_000))
        tracker.recordUsage("gemini-helium", 40_000)

        assertFalse(tracker.canUse("gemini-helium", 10_001))
        assertTrue(tracker.canUse("gemini-helium", 10_000))
        tracker.recordUsage("gemini-helium", 10_000)

        // Zero-estimate calls are also blocked once the minute TPM budget is full.
        assertFalse(tracker.canUse("gemini-helium", 0))

        clock.advanceMs(AiQuotaTracker.MINUTE_WINDOW_MS)
        assertTrue(tracker.canUse("gemini-helium", 50_000))
    }

    @Test
    fun rpdCapOf20BlocksHydrogenAndHeliumUntilDayRollover() {
        val clock = FakeClock()
        val tracker = AiQuotaTracker(clockMs = { clock.nowMs }, zoneId = ZoneOffset.UTC)

        repeat(20) { index ->
            assertTrue("Call ${index + 1} should be allowed", tracker.canUse("gemini-4-hydrogen", 500))
            tracker.recordUsage("gemini-4-hydrogen", 500)
            if ((index + 1) % 5 == 0) {
                clock.advanceMs(AiQuotaTracker.MINUTE_WINDOW_MS)
            }
        }
        assertEquals(0, tracker.remainingToday("gemini-4-hydrogen"))
        assertFalse(tracker.canUse("gemini-4-hydrogen", 500))

        // Waiting another minute does not reset RPD.
        clock.advanceMs(5 * AiQuotaTracker.MINUTE_WINDOW_MS)
        assertFalse(tracker.canUse("gemini-4-hydrogen", 500))

        // Next UTC day resets RPD.
        clock.nowMs = Instant.parse("2026-12-24T00:00:00Z").toEpochMilli()
        assertEquals(20, tracker.remainingToday("gemini-4-hydrogen"))
        assertTrue(tracker.canUse("gemini-4-hydrogen", 500))
    }

    @Test
    fun flashLiteModelsHaveIndependent500RpdCaps() {
        val clock = FakeClock()
        val tracker = AiQuotaTracker(clockMs = { clock.nowMs }, zoneId = ZoneOffset.UTC)

        repeat(500) {
            assertTrue(tracker.canUse("gemini-3.5-flash-lite"))
            tracker.recordUsage("gemini-3.5-flash-lite", 1_000)
        }
        assertEquals(0, tracker.remainingToday("gemini-3.5-flash-lite"))
        assertFalse(tracker.canUse("gemini-3.5-flash-lite"))

        // gemini-3.1-flash-lite still has its full independent 500 RPD quota.
        assertEquals(500, tracker.remainingToday("gemini-3.1-flash-lite"))
        assertTrue(tracker.canUse("gemini-3.1-flash-lite"))

        repeat(500) { tracker.recordUsage("gemini-3.1-flash-lite", 1_000) }
        assertEquals(0, tracker.remainingToday("gemini-3.1-flash-lite"))
        assertFalse(tracker.canUse("gemini-3.1-flash-lite"))

        clock.nowMs = Instant.parse("2026-12-24T00:00:00Z").toEpochMilli()
        assertEquals(500, tracker.remainingToday("gemini-3.5-flash-lite"))
        assertEquals(500, tracker.remainingToday("gemini-3.1-flash-lite"))
    }

    @Test
    fun nvidiaModelsAreUnlimited() {
        val tracker = AiQuotaTracker()
        val model = "nvidia/nemotron-3.5-super-vl-120b-a12b"
        repeat(600) {
            assertTrue(tracker.canUse(model, 100_000))
            tracker.recordUsage(model, 100_000)
        }
        assertNull(tracker.remainingToday(model))
        assertEquals("Unlimited", tracker.quotaSummary(model))
    }

    @Test
    fun fallbackChainWalksExactGeminiToNvidiaOrder() {
        val clock = FakeClock()
        val tracker = AiQuotaTracker(clockMs = { clock.nowMs }, zoneId = ZoneOffset.UTC)

        assertEquals(
            listOf(
                ModelChoice(AIProvider.GEMINI, "gemini-3.5-flash-lite"),
                ModelChoice(AIProvider.GEMINI, "gemini-helium"),
                ModelChoice(AIProvider.GEMINI, "gemini-4-hydrogen"),
                ModelChoice(AIProvider.GEMINI, "gemini-3.1-flash-lite"),
                ModelChoice(AIProvider.NVIDIA, "nvidia/nemotron-3.5-super-vl-120b-a12b"),
                ModelChoice(AIProvider.NVIDIA, "meta/llama-4-scout-17b-16e-instruct")
            ),
            tracker.orderedImageCandidates(geminiKeyPresent = true, nvidiaKeyPresent = true)
        )
        assertEquals(
            ModelChoice(AIProvider.GEMINI, "gemini-3.5-flash-lite"),
            tracker.selectBestImageModel(geminiKeyPresent = true, nvidiaKeyPresent = true)
        )

        tracker.markRateLimited("gemini-3.5-flash-lite", dailyExhausted = true)
        assertEquals(
            ModelChoice(AIProvider.GEMINI, "gemini-helium"),
            tracker.selectBestImageModel(geminiKeyPresent = true, nvidiaKeyPresent = true)
        )

        tracker.markRateLimited("gemini-helium", dailyExhausted = true)
        assertEquals(
            ModelChoice(AIProvider.GEMINI, "gemini-4-hydrogen"),
            tracker.selectBestImageModel(geminiKeyPresent = true, nvidiaKeyPresent = true)
        )

        tracker.markRateLimited("gemini-4-hydrogen", dailyExhausted = true)
        assertEquals(
            ModelChoice(AIProvider.GEMINI, "gemini-3.1-flash-lite"),
            tracker.selectBestImageModel(geminiKeyPresent = true, nvidiaKeyPresent = true)
        )

        tracker.markRateLimited("gemini-3.1-flash-lite", dailyExhausted = true)
        assertEquals(
            ModelChoice(AIProvider.NVIDIA, "nvidia/nemotron-3.5-super-vl-120b-a12b"),
            tracker.selectBestImageModel(geminiKeyPresent = true, nvidiaKeyPresent = true)
        )

        // Gemini-only key returns null once all Gemini models are exhausted.
        assertNull(tracker.selectBestImageModel(geminiKeyPresent = true, nvidiaKeyPresent = false))

        // NVIDIA-only key skips straight to NVIDIA vision.
        assertEquals(
            ModelChoice(AIProvider.NVIDIA, "nvidia/nemotron-3.5-super-vl-120b-a12b"),
            tracker.selectBestImageModel(geminiKeyPresent = false, nvidiaKeyPresent = true)
        )

        // No keys returns null.
        assertNull(tracker.selectBestImageModel(geminiKeyPresent = false, nvidiaKeyPresent = false))
    }

    @Test
    fun temporaryRateLimitCooldownExpiresAfterOneMinute() {
        val clock = FakeClock()
        val tracker = AiQuotaTracker(clockMs = { clock.nowMs }, zoneId = ZoneOffset.UTC)

        tracker.markRateLimited("gemini-3.5-flash-lite", dailyExhausted = false)
        assertFalse(tracker.canUse("gemini-3.5-flash-lite"))
        assertEquals(
            ModelChoice(AIProvider.GEMINI, "gemini-helium"),
            tracker.selectBestImageModel(geminiKeyPresent = true, nvidiaKeyPresent = true)
        )

        clock.advanceMs(AiQuotaTracker.MINUTE_WINDOW_MS)
        assertTrue(tracker.canUse("gemini-3.5-flash-lite"))
        assertEquals(
            ModelChoice(AIProvider.GEMINI, "gemini-3.5-flash-lite"),
            tracker.selectBestImageModel(geminiKeyPresent = true, nvidiaKeyPresent = true)
        )
    }

    @Test
    fun quotaSummaryFormatsRemainingAndRpm() {
        val tracker = AiQuotaTracker()
        tracker.recordUsage("gemini-4-hydrogen", 1_000)
        tracker.recordUsage("gemini-4-hydrogen", 1_000)
        assertEquals("18/20 today · 5 RPM", tracker.quotaSummary("gemini-4-hydrogen"))

        tracker.recordUsage("gemini-3.5-flash-lite", 500)
        assertEquals("499/500 today", tracker.quotaSummary("gemini-3.5-flash-lite"))

        assertEquals("Unlimited", tracker.quotaSummary("nvidia/nemotron-3.5-super-vl-120b-a12b"))
    }

    @Test
    fun persistenceRestoresSameDayAndIgnoresStaleDay() {
        val clock = FakeClock(Instant.parse("2026-12-23T12:00:00Z").toEpochMilli())
        val store = MemoryPersistence()
        val first = AiQuotaTracker(clockMs = { clock.nowMs }, zoneId = ZoneOffset.UTC, persistence = store)
        first.recordUsage("gemini-4-hydrogen", 2_000)
        first.recordUsage("gemini-4-hydrogen", 2_000)

        val restoredSameDay = AiQuotaTracker(clockMs = { clock.nowMs }, zoneId = ZoneOffset.UTC, persistence = store)
        assertEquals(18, restoredSameDay.remainingToday("gemini-4-hydrogen"))

        clock.nowMs = Instant.parse("2026-12-24T01:00:00Z").toEpochMilli()
        val nextDay = AiQuotaTracker(clockMs = { clock.nowMs }, zoneId = ZoneOffset.UTC, persistence = store)
        assertEquals(20, nextDay.remainingToday("gemini-4-hydrogen"))
    }
}
