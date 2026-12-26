package com.apoorvdarshan.calorietracker.services.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AiActivityLogTest {

    @Test
    fun `records entries, enforces cap, tracks fallbacks and latency, and round-trips persistence`() {
        var stored: String? = null
        val persistence = object : AiActivityLog.Persistence {
            override fun load(): String? = stored
            override fun save(raw: String) { stored = raw }
            override fun clear() { stored = null }
        }
        val log = AiActivityLog(maxEntries = 3, persistence = persistence)
        log.record(AiTaskKind.PHOTO_SCAN, "Gemini", "gemini-4-hydrogen", usedFallback = false, latencyMs = 900L, success = false, errorNote = "RATE_LIMIT", timestampMs = 1L)
        log.record(AiTaskKind.PHOTO_SCAN, "NVIDIA", "nvidia/nemotron-3.5-super-vl-120b-a12b", usedFallback = true, primaryModel = "gemini-4-hydrogen", latencyMs = 1100L, success = true, timestampMs = 2L)
        log.record(AiTaskKind.COACH_CHAT, "NVIDIA", "nvidia/nemotron-3-ultra-550b-a55b", usedFallback = false, latencyMs = 700L, success = true, timestampMs = 3L)
        log.record(AiTaskKind.TEXT_ANALYSIS, "Gemini", "gemini-3.5-flash-lite", usedFallback = false, latencyMs = 500L, success = true, timestampMs = 4L)

        assertEquals(3, log.entries.value.size)
        assertEquals("gemini-3.5-flash-lite", log.entries.value.first().model)

        val reloaded = AiActivityLog(maxEntries = 3, persistence = persistence)
        val stats = AiActivityLog.computeStats(reloaded.entries.value)
        assertEquals(3, stats.totalCalls)
        assertEquals(3, stats.succeeded)
        assertEquals(1, stats.fallbackCount)
        assertEquals(100, stats.successRatePercent)
        assertEquals(767L, stats.avgLatencyMs)
        assertEquals("gemini-3.5-flash-lite", stats.lastModel)

        reloaded.clear()
        assertTrue(reloaded.entries.value.isEmpty())
        assertEquals(null, stored)
    }
}
