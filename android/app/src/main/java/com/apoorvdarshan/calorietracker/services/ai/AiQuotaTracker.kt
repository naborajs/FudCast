package com.apoorvdarshan.calorietracker.services.ai

import com.apoorvdarshan.calorietracker.models.AIProvider
import com.apoorvdarshan.calorietracker.models.ModelChoice
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset

/**
 * Thread-safe per-model rate-limit tracker for FudCast's free-tier Gemini models and unlimited
 * NVIDIA NIM endpoints. Tracks sliding 60-second RPM/TPM windows and per-day RPD counts.
 */
class AiQuotaTracker(
    private val clockMs: () -> Long = { System.currentTimeMillis() },
    private val zoneId: ZoneId = ZoneOffset.UTC,
    private val persistence: QuotaPersistence? = null
) {
    data class ModelQuota(
        val rpm: Int? = null,
        val tpm: Int? = null,
        val rpd: Int? = null
    ) {
        val isUnlimited: Boolean get() = rpm == null && tpm == null && rpd == null
    }

    data class DailyUsageSnapshot(
        val epochDay: Long,
        val countsByModel: Map<String, Int>
    )

    interface QuotaPersistence {
        fun load(): DailyUsageSnapshot?
        fun save(snapshot: DailyUsageSnapshot)
    }

    private data class UsageEvent(val timestampMs: Long, val tokens: Int)

    private val lock = Any()
    private var trackedEpochDay: Long = epochDay(clockMs())
    private val dailyCounts = mutableMapOf<String, Int>()
    private val dailyExhausted = mutableSetOf<String>()
    private val recentEvents = mutableMapOf<String, ArrayDeque<UsageEvent>>()
    private val cooldownUntilMs = mutableMapOf<String, Long>()

    init {
        persistence?.load()?.let { snapshot ->
            if (snapshot.epochDay == trackedEpochDay) {
                snapshot.countsByModel.forEach { (model, count) ->
                    val key = normalizeModelKey(model)
                    if (count > 0) dailyCounts[key] = count
                }
            }
        }
    }

    fun quotaFor(model: String): ModelQuota? = QUOTAS[normalizeModelKey(model)]

    fun canUse(model: String, estimatedTokens: Int = 0): Boolean = synchronized(lock) {
        val now = clockMs()
        rollDayIfNeeded(now)
        val key = normalizeModelKey(model)
        val quota = QUOTAS[key] ?: return true
        val safeEstimate = estimatedTokens.coerceAtLeast(0)

        if (key in dailyExhausted) return false
        val cooldown = cooldownUntilMs[key]
        if (cooldown != null) {
            if (now < cooldown) return false
            cooldownUntilMs.remove(key)
        }

        val usedToday = dailyCounts[key] ?: 0
        if (quota.rpd != null && usedToday >= quota.rpd) return false

        val events = prunedEvents(key, now)
        if (quota.rpm != null && events.size >= quota.rpm) return false
        if (quota.tpm != null) {
            val usedTokens = events.sumOf { it.tokens }
            if (safeEstimate > 0) {
                if (usedTokens + safeEstimate > quota.tpm) return false
            } else {
                if (usedTokens >= quota.tpm) return false
            }
        }
        return true
    }

    fun recordUsage(model: String, tokens: Int = 0) = synchronized(lock) {
        val now = clockMs()
        rollDayIfNeeded(now)
        val key = normalizeModelKey(model)
        val safeTokens = tokens.coerceAtLeast(0)

        dailyCounts[key] = (dailyCounts[key] ?: 0) + 1
        prunedEvents(key, now).addLast(UsageEvent(now, safeTokens))
        persistDailyCounts()
    }

    /**
     * Marks a model temporarily unavailable after a server-side 429/quota response so subsequent
     * requests walk directly to the next fallback until the cooldown or day resets.
     */
    fun markRateLimited(model: String, dailyExhausted: Boolean = false) = synchronized(lock) {
        val now = clockMs()
        rollDayIfNeeded(now)
        val key = normalizeModelKey(model)
        val quota = QUOTAS[key] ?: return
        if (dailyExhausted && quota.rpd != null) {
            this.dailyExhausted.add(key)
            dailyCounts[key] = maxOf(dailyCounts[key] ?: 0, quota.rpd)
            persistDailyCounts()
        } else {
            cooldownUntilMs[key] = now + MINUTE_WINDOW_MS
        }
    }

    fun usedToday(model: String): Int = synchronized(lock) {
        rollDayIfNeeded(clockMs())
        dailyCounts[normalizeModelKey(model)] ?: 0
    }

    fun remainingToday(model: String): Int? = synchronized(lock) {
        rollDayIfNeeded(clockMs())
        val key = normalizeModelKey(model)
        val rpd = QUOTAS[key]?.rpd ?: return null
        if (key in dailyExhausted) return 0
        (rpd - (dailyCounts[key] ?: 0)).coerceAtLeast(0)
    }

    fun orderedImageCandidates(
        geminiKeyPresent: Boolean,
        nvidiaKeyPresent: Boolean,
        estimatedTokens: Int = 0
    ): List<ModelChoice> = synchronized(lock) {
        IMAGE_FALLBACK_CHAIN.filter { choice ->
            val hasKey = when (choice.provider) {
                AIProvider.GEMINI -> geminiKeyPresent
                AIProvider.NVIDIA -> nvidiaKeyPresent
                else -> false
            }
            hasKey && canUse(choice.model, estimatedTokens)
        }
    }

    fun selectBestImageModel(
        geminiKeyPresent: Boolean,
        nvidiaKeyPresent: Boolean,
        estimatedTokens: Int = 0
    ): ModelChoice? = orderedImageCandidates(geminiKeyPresent, nvidiaKeyPresent, estimatedTokens).firstOrNull()

    fun quotaSummary(model: String): String = synchronized(lock) {
        rollDayIfNeeded(clockMs())
        val key = normalizeModelKey(model)
        val quota = QUOTAS[key] ?: return UNLIMITED_LABEL
        if (quota.isUnlimited) return UNLIMITED_LABEL

        val parts = mutableListOf<String>()
        quota.rpd?.let { rpd ->
            val remaining = if (key in dailyExhausted) 0 else (rpd - (dailyCounts[key] ?: 0)).coerceAtLeast(0)
            parts.add("$remaining/$rpd today")
        }
        quota.rpm?.let { rpm ->
            parts.add("$rpm RPM")
        }
        return if (parts.isEmpty()) UNLIMITED_LABEL else parts.joinToString(" · ")
    }

    fun reset() = synchronized(lock) {
        dailyCounts.clear()
        dailyExhausted.clear()
        recentEvents.clear()
        cooldownUntilMs.clear()
        trackedEpochDay = epochDay(clockMs())
        persistDailyCounts()
    }

    private fun rollDayIfNeeded(nowMs: Long) {
        val currentDay = epochDay(nowMs)
        if (currentDay != trackedEpochDay) {
            trackedEpochDay = currentDay
            dailyCounts.clear()
            dailyExhausted.clear()
            persistDailyCounts()
        }
    }

    private fun prunedEvents(key: String, nowMs: Long): ArrayDeque<UsageEvent> {
        val queue = recentEvents.getOrPut(key) { ArrayDeque() }
        while (queue.isNotEmpty() && nowMs - queue.first().timestampMs >= MINUTE_WINDOW_MS) {
            queue.removeFirst()
        }
        return queue
    }

    private fun persistDailyCounts() {
        persistence?.save(DailyUsageSnapshot(trackedEpochDay, dailyCounts.toMap()))
    }

    private fun epochDay(nowMs: Long): Long =
        Instant.ofEpochMilli(nowMs).atZone(zoneId).toLocalDate().toEpochDay()

    private fun normalizeModelKey(model: String): String {
        val cleaned = model.trim().lowercase()
        return if (cleaned.startsWith("google/")) cleaned.removePrefix("google/") else cleaned
    }

    companion object {
        const val MINUTE_WINDOW_MS = 60_000L
        const val UNLIMITED_LABEL = "Unlimited"

        const val MODEL_GEMINI_HYDROGEN = "gemini-4-hydrogen"
        const val MODEL_GEMINI_HELIUM = "gemini-helium"
        const val MODEL_GEMINI_35_FLASH_LITE = "gemini-3.5-flash-lite"
        const val MODEL_GEMINI_31_FLASH_LITE = "gemini-3.1-flash-lite"
        const val MODEL_NVIDIA_NEMOTRON_VL = "nvidia/nemotron-3.5-super-vl-120b-a12b"
        const val MODEL_NVIDIA_LLAMA4_SCOUT = "meta/llama-4-scout-17b-16e-instruct"
        const val MODEL_NVIDIA_NEMOTRON_ULTRA = "nvidia/nemotron-3-ultra-550b-a55b"

        val QUOTAS: Map<String, ModelQuota> = mapOf(
            MODEL_GEMINI_HYDROGEN to ModelQuota(rpm = 5, tpm = 50_000, rpd = 20),
            MODEL_GEMINI_HELIUM to ModelQuota(rpm = 5, tpm = 50_000, rpd = 20),
            MODEL_GEMINI_35_FLASH_LITE to ModelQuota(rpd = 500),
            MODEL_GEMINI_31_FLASH_LITE to ModelQuota(rpd = 500)
        )

        val IMAGE_FALLBACK_CHAIN: List<ModelChoice> = listOf(
            ModelChoice(AIProvider.GEMINI, MODEL_GEMINI_HYDROGEN),
            ModelChoice(AIProvider.GEMINI, MODEL_GEMINI_HELIUM),
            ModelChoice(AIProvider.GEMINI, MODEL_GEMINI_35_FLASH_LITE),
            ModelChoice(AIProvider.GEMINI, MODEL_GEMINI_31_FLASH_LITE),
            ModelChoice(AIProvider.NVIDIA, MODEL_NVIDIA_NEMOTRON_VL),
            ModelChoice(AIProvider.NVIDIA, MODEL_NVIDIA_LLAMA4_SCOUT)
        )

        val TEXT_FALLBACK_CHAIN: List<ModelChoice> = listOf(
            ModelChoice(AIProvider.NVIDIA, MODEL_NVIDIA_NEMOTRON_ULTRA),
            ModelChoice(AIProvider.GEMINI, MODEL_GEMINI_35_FLASH_LITE),
            ModelChoice(AIProvider.GEMINI, MODEL_GEMINI_31_FLASH_LITE)
        )

        @Volatile
        var shared: AiQuotaTracker = AiQuotaTracker()
            private set

        fun installSharedPersistence(persistence: QuotaPersistence) {
            shared = AiQuotaTracker(persistence = persistence)
        }
    }
}
