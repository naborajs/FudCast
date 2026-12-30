package com.apoorvdarshan.calorietracker.services.ai

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlin.math.roundToInt

enum class AiTaskKind(val label: String) {
    PHOTO_SCAN("Photo scan"),
    TEXT_ANALYSIS("Text analysis"),
    COACH_CHAT("Coach chat"),
    GOALS("Goal calculation"),
    WORKOUT("Workout"),
    OTHER("AI task")
}

/**
 * Privacy-safe, local-only record of a single AI invocation. Never stores prompts,
 * responses, images, or API keys — only routing, timing, fallback, and outcome metadata.
 */
@Serializable
data class AiActivityEntry(
    val timestampMs: Long,
    val task: String,
    val provider: String,
    val model: String,
    val usedFallback: Boolean = false,
    val primaryModel: String? = null,
    val latencyMs: Long = 0L,
    val success: Boolean = true,
    val errorNote: String? = null
)

data class AiActivityStats(
    val totalCalls: Int = 0,
    val succeeded: Int = 0,
    val failed: Int = 0,
    val fallbackCount: Int = 0,
    val avgLatencyMs: Long = 0L,
    val lastProvider: String? = null,
    val lastModel: String? = null,
    val lastAtMs: Long? = null,
    val countsByTask: Map<String, Int> = emptyMap()
) {
    val successRatePercent: Int
        get() = if (totalCalls == 0) 0 else ((succeeded * 100.0) / totalCalls).roundToInt()
}

/**
 * Thread-safe local circular buffer of recent AI calls (max 200) so users can always inspect
 * which model answered, whether fallback fired, latency, totals, and clear past logs anytime.
 */
class AiActivityLog(
    private val maxEntries: Int = DEFAULT_MAX_ENTRIES,
    private val persistence: Persistence? = null
) {
    interface Persistence {
        fun load(): String?
        fun save(raw: String)
        fun clear()
    }

    private val lock = Any()
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val _entries = MutableStateFlow<List<AiActivityEntry>>(emptyList())
    val entries: StateFlow<List<AiActivityEntry>> = _entries.asStateFlow()

    init {
        persistence?.load()?.let { raw ->
            _entries.value = decodeEntries(raw).take(maxEntries)
        }
    }

    fun record(
        task: AiTaskKind,
        provider: String,
        model: String,
        usedFallback: Boolean = false,
        primaryModel: String? = null,
        latencyMs: Long = 0L,
        success: Boolean = true,
        errorNote: String? = null,
        timestampMs: Long = System.currentTimeMillis()
    ) {
        val entry = AiActivityEntry(
            timestampMs = timestampMs,
            task = task.name,
            provider = provider,
            model = model,
            usedFallback = usedFallback,
            primaryModel = primaryModel?.takeIf { it != model },
            latencyMs = latencyMs.coerceAtLeast(0L),
            success = success,
            errorNote = errorNote?.take(120)
        )
        val next = synchronized(lock) {
            val updated = (listOf(entry) + _entries.value).take(maxEntries)
            _entries.value = updated
            updated
        }
        persistence?.save(encodeEntries(next))
    }

    fun clear() {
        synchronized(lock) {
            _entries.value = emptyList()
        }
        persistence?.clear()
    }

    fun encodeEntries(list: List<AiActivityEntry>): String = json.encodeToString(list)

    fun decodeEntries(raw: String): List<AiActivityEntry> =
        runCatching { json.decodeFromString<List<AiActivityEntry>>(raw) }.getOrDefault(emptyList())

    companion object {
        const val DEFAULT_MAX_ENTRIES = 200

        fun computeStats(entries: List<AiActivityEntry>): AiActivityStats {
            if (entries.isEmpty()) return AiActivityStats()
            val succeeded = entries.count { it.success }
            val failed = entries.size - succeeded
            val fallbacks = entries.count { it.usedFallback }
            val avgLatency = entries.filter { it.latencyMs > 0L }.let { timed ->
                if (timed.isEmpty()) 0L else timed.map { it.latencyMs }.average().roundToInt().toLong()
            }
            val latest = entries.first()
            val counts = entries.groupingBy { it.task }.eachCount()
            return AiActivityStats(
                totalCalls = entries.size,
                succeeded = succeeded,
                failed = failed,
                fallbackCount = fallbacks,
                avgLatencyMs = avgLatency,
                lastProvider = latest.provider,
                lastModel = latest.model,
                lastAtMs = latest.timestampMs,
                countsByTask = counts
            )
        }

        fun taskLabel(taskName: String): String =
            runCatching { AiTaskKind.valueOf(taskName).label }.getOrDefault("AI task")

        @Volatile
        var shared: AiActivityLog = AiActivityLog()
            private set

        fun installSharedPersistence(persistence: Persistence) {
            shared = AiActivityLog(persistence = persistence)
        }
    }
}
