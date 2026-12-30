package com.apoorvdarshan.calorietracker.services.ai

import android.app.Activity
import android.app.Application
import android.content.Context
import android.os.Bundle
import android.util.Log
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.data.FailedMealDraft
import com.apoorvdarshan.calorietracker.data.FoodRepository
import com.apoorvdarshan.calorietracker.data.LocalFoodDatabase
import com.apoorvdarshan.calorietracker.data.PreferencesStore
import com.apoorvdarshan.calorietracker.models.BarcodeLabelMemory
import com.apoorvdarshan.calorietracker.models.FoodEntry
import com.apoorvdarshan.calorietracker.models.FoodSource
import com.apoorvdarshan.calorietracker.models.MealIngredient
import com.apoorvdarshan.calorietracker.models.MealType
import com.apoorvdarshan.calorietracker.models.PendingFoodAnalysisDraft
import com.apoorvdarshan.calorietracker.models.addingAnalyzedItem
import com.apoorvdarshan.calorietracker.services.FoodImageStore
import com.apoorvdarshan.calorietracker.services.SmartMealReminderService
import com.apoorvdarshan.calorietracker.ui.home.toFoodEntry
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.round

@Serializable
enum class PhotoJobKind {
    AUTO_SINGLE,
    MULTI_PHOTO,
    ADD_TO_ENTRY
}

@Serializable
private data class PersistedPhotoJob(
    val id: String,
    val kind: PhotoJobKind,
    val photoFilenames: List<String>,
    val note: String? = null,
    val progressiveMeal: Boolean = false,
    val labelBarcode: String? = null,
    val targetEntryId: String? = null,
    val targetEntryName: String? = null,
    val mealType: MealType = MealType.OTHER,
    val targetDateIso: String,
    val targetTimestampEpochMs: Long,
    val movedToBackground: Boolean = false,
    val createdAtEpochMs: Long = System.currentTimeMillis()
)

data class BackgroundPhotoJobStatus(
    val id: String,
    val kind: PhotoJobKind,
    val stage: AnalysisStage,
    val progress: AnalysisProgressState? = null,
    val previewPhotoBytes: ByteArray? = null,
    val targetEntryId: UUID? = null,
    val targetEntryName: String? = null,
    val movedToBackground: Boolean = false,
    val label: String = "Analyzing meal…",
    val startedAtMillis: Long = analysisClockMillis()
)

sealed interface BackgroundPhotoEvent {
    data class ReadyForReview(
        val jobId: String,
        val analysis: FoodAnalysis,
        val mealType: MealType,
        val date: LocalDate,
        val photoBytes: List<ByteArray>,
        val note: String?,
        val source: FoodSource,
        val timestamp: Instant,
        val usesSavedBarcodeLabel: Boolean = false
    ) : BackgroundPhotoEvent

    data class AutoLogged(
        val jobId: String,
        val entryId: UUID,
        val name: String,
        val calories: Int,
        val protein: Double,
        val date: LocalDate
    ) : BackgroundPhotoEvent

    data class AddedToEntry(
        val jobId: String,
        val entryId: UUID,
        val entryName: String,
        val addedName: String,
        val addedCalories: Int,
        val date: LocalDate
    ) : BackgroundPhotoEvent

    @ConsistentCopyVisibility
    data class Failed internal constructor(
        val jobId: String,
        val message: String,
        val isNotFood: Boolean = false,
        val detectedObject: String? = null,
        val error: AiError? = null,
        internal val retryableDraft: FailedMealDraft? = null
    ) : BackgroundPhotoEvent

    data class Cancelled(val jobId: String) : BackgroundPhotoEvent
}

/**
 * Application-scoped queue for photo meal analysis jobs.
 *
 * - Persists every job and its compressed input JPEGs to `noBackupFilesDir/pending_photo_jobs/`
 *   BEFORE making any network call so jobs survive minimize and process death.
 * - Runs on an Application-scoped `SupervisorJob() + Dispatchers.IO` coroutine scope so
 *   leaving Home or closing the app never cancels an in-flight scan.
 * - Automatically logs completed meals (or appends photos to an existing meal) and posts
 *   a notification when the user leaves the app or taps "Finish in background".
 */
class BackgroundPhotoAnalysisQueue(
    private val context: Context,
    private val prefs: PreferencesStore,
    private val foodRepository: FoodRepository,
    private val imageStore: FoodImageStore,
    private val foodAnalysisProvider: () -> FoodAnalysisService
) {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }
    private val queueDir: File by lazy {
        File(context.noBackupFilesDir, JOBS_DIR_NAME).apply { mkdirs() }
    }
    private val appliedJobsFile: File by lazy { File(queueDir, APPLIED_JOBS_FILE) }
    private val diskMutex = Mutex()
    private val scope = CoroutineScope(
        SupervisorJob() + Dispatchers.IO + CoroutineExceptionHandler { _, throwable ->
            Log.e(TAG, "Background photo queue task failed", throwable)
        }
    )

    private val runningJobs = ConcurrentHashMap<String, Job>()
    private val persistedCache = ConcurrentHashMap<String, PersistedPhotoJob>()
    private val trackers = ConcurrentHashMap<String, AnalysisProgressTracker>()
    private val cancelledBeforeStart = ConcurrentHashMap.newKeySet<String>()
    private val backgroundedBeforeStart = ConcurrentHashMap.newKeySet<String>()
    private val startedActivityCount = AtomicInteger(0)
    private val resumed = AtomicBoolean(false)

    @Volatile
    private var foregroundJobId: String? = null

    @Volatile
    private var appInBackgroundOverride: Boolean? = null

    private val _jobs = MutableStateFlow<List<BackgroundPhotoJobStatus>>(emptyList())
    val jobs: StateFlow<List<BackgroundPhotoJobStatus>> = _jobs.asStateFlow()

    private val _activeJob = MutableStateFlow<BackgroundPhotoJobStatus?>(null)
    val activeJob: StateFlow<BackgroundPhotoJobStatus?> = _activeJob.asStateFlow()

    private val _events = MutableSharedFlow<BackgroundPhotoEvent>(extraBufferCapacity = 16)
    val events: SharedFlow<BackgroundPhotoEvent> = _events.asSharedFlow()

    val isAppBackgrounded: Boolean
        get() = appInBackgroundOverride ?: (startedActivityCount.get() <= 0)

    init {
        (context.applicationContext as? Application)?.registerActivityLifecycleCallbacks(
            object : Application.ActivityLifecycleCallbacks {
                override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
                override fun onActivityStarted(activity: Activity) {
                    startedActivityCount.incrementAndGet()
                    appInBackgroundOverride = false
                }
                override fun onActivityResumed(activity: Activity) {
                    appInBackgroundOverride = false
                }
                override fun onActivityPaused(activity: Activity) = Unit
                override fun onActivityStopped(activity: Activity) {
                    val remaining = startedActivityCount.updateAndGet { (it - 1).coerceAtLeast(0) }
                    if (remaining == 0 && !activity.isChangingConfigurations) {
                        appInBackgroundOverride = true
                        promoteActiveForegroundJobNotification()
                    }
                }
                override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
                override fun onActivityDestroyed(activity: Activity) = Unit
            }
        )
    }

    fun setAppInForeground(inForeground: Boolean) {
        appInBackgroundOverride = !inForeground
        if (!inForeground) {
            promoteActiveForegroundJobNotification()
        }
    }

    fun markForegroundWatching(jobId: String?) {
        foregroundJobId = jobId
    }

    /** Enqueues a single auto-detect photo (food or nutrition label). Returns the job id. */
    fun enqueueSinglePhoto(
        imageBytes: ByteArray,
        mealType: MealType,
        targetDate: LocalDate,
        timestamp: Instant,
        watchInForeground: Boolean = true
    ): String {
        val jobId = UUID.randomUUID().toString()
        if (watchInForeground) foregroundJobId = jobId
        scope.launch {
            if (jobId in cancelledBeforeStart) {
                cancelledBeforeStart.remove(jobId)
                backgroundedBeforeStart.remove(jobId)
                return@launch
            }
            val filenames = writeJobPhotos(jobId, listOf(imageBytes))
            val movedBg = !watchInForeground || backgroundedBeforeStart.remove(jobId)
            val persisted = PersistedPhotoJob(
                id = jobId,
                kind = PhotoJobKind.AUTO_SINGLE,
                photoFilenames = filenames,
                mealType = mealType,
                targetDateIso = targetDate.toString(),
                targetTimestampEpochMs = timestamp.toEpochMilli(),
                movedToBackground = movedBg
            )
            if (jobId in cancelledBeforeStart) {
                cancelledBeforeStart.remove(jobId)
                deleteJobFiles(jobId, filenames)
                return@launch
            }
            persistAndStart(persisted, listOf(imageBytes))
        }
        return jobId
    }

    /** Enqueues one or more meal photos with optional note / progressive-meal / barcode. */
    fun enqueuePhotos(
        imageBytesList: List<ByteArray>,
        note: String? = null,
        progressiveMeal: Boolean = false,
        labelBarcode: String? = null,
        mealType: MealType,
        targetDate: LocalDate,
        timestamp: Instant,
        watchInForeground: Boolean = true
    ): String {
        val filtered = imageBytesList.filter { it.isNotEmpty() }.take(10)
        val jobId = UUID.randomUUID().toString()
        if (filtered.isEmpty()) return jobId
        if (watchInForeground) foregroundJobId = jobId
        scope.launch {
            if (jobId in cancelledBeforeStart) {
                cancelledBeforeStart.remove(jobId)
                backgroundedBeforeStart.remove(jobId)
                return@launch
            }
            val filenames = writeJobPhotos(jobId, filtered)
            val movedBg = !watchInForeground || backgroundedBeforeStart.remove(jobId)
            val persisted = PersistedPhotoJob(
                id = jobId,
                kind = PhotoJobKind.MULTI_PHOTO,
                photoFilenames = filenames,
                note = note?.takeIf { it.isNotBlank() },
                progressiveMeal = progressiveMeal,
                labelBarcode = labelBarcode?.takeIf { it.isNotBlank() },
                mealType = mealType,
                targetDateIso = targetDate.toString(),
                targetTimestampEpochMs = timestamp.toEpochMilli(),
                movedToBackground = movedBg
            )
            if (jobId in cancelledBeforeStart) {
                cancelledBeforeStart.remove(jobId)
                deleteJobFiles(jobId, filenames)
                return@launch
            }
            persistAndStart(persisted, filtered)
        }
        return jobId
    }

    /**
     * Enqueues a photo to analyze and append directly into an existing [FoodEntry].
     * Survives minimize/process death and posts a confirmation notification when finished.
     */
    fun enqueueAddPhotoToEntry(
        targetEntry: FoodEntry,
        imageBytesList: List<ByteArray>,
        note: String? = null,
        watchInForeground: Boolean = false
    ): String {
        val filtered = imageBytesList.filter { it.isNotEmpty() }.take(5)
        val jobId = UUID.randomUUID().toString()
        if (filtered.isEmpty()) return jobId
        if (watchInForeground) foregroundJobId = jobId
        val targetDate = targetEntry.timestamp.atZone(ZoneId.systemDefault()).toLocalDate()
        scope.launch {
            if (jobId in cancelledBeforeStart) {
                cancelledBeforeStart.remove(jobId)
                backgroundedBeforeStart.remove(jobId)
                return@launch
            }
            val filenames = writeJobPhotos(jobId, filtered)
            val movedBg = !watchInForeground || backgroundedBeforeStart.remove(jobId)
            val persisted = PersistedPhotoJob(
                id = jobId,
                kind = PhotoJobKind.ADD_TO_ENTRY,
                photoFilenames = filenames,
                note = note?.takeIf { it.isNotBlank() },
                targetEntryId = targetEntry.id.toString(),
                targetEntryName = targetEntry.name,
                mealType = targetEntry.mealType,
                targetDateIso = targetDate.toString(),
                targetTimestampEpochMs = targetEntry.timestamp.toEpochMilli(),
                movedToBackground = movedBg
            )
            if (jobId in cancelledBeforeStart) {
                cancelledBeforeStart.remove(jobId)
                deleteJobFiles(jobId, filenames)
                return@launch
            }
            persistAndStart(persisted, filtered)
        }
        return jobId
    }

    /**
     * Moves a running job to the background immediately: hides the modal overlay while
     * keeping the request alive and displaying the ongoing foreground notification.
     */
    fun moveToBackground(jobId: String) {
        if (foregroundJobId == jobId) {
            foregroundJobId = null
        }
        val existing = persistedCache[jobId]
        if (existing != null) {
            if (!existing.movedToBackground) {
                val updated = existing.copy(movedToBackground = true)
                persistedCache[jobId] = updated
                scope.launch { writeJobMetadata(updated) }
            }
        } else {
            backgroundedBeforeStart.add(jobId)
        }
        updateJobStatus(jobId) { status -> status.copy(movedToBackground = true) }
        if (!runningJobs.containsKey(jobId)) return
        val status = _jobs.value.firstOrNull { it.id == jobId }
        val text = status?.stage?.notificationText() ?: "We'll finish logging automatically in the background."
        val title = status?.label ?: "Analyzing meal…"
        PhotoAnalysisForegroundService.startOrUpdate(context, jobId, title, text)
    }

    fun cancelActiveJob() {
        val id = _activeJob.value?.id ?: runningJobs.keys().toList().firstOrNull() ?: return
        cancelJob(id)
    }

    fun cancelJob(jobId: String) {
        if (foregroundJobId == jobId) {
            foregroundJobId = null
        }
        val job = runningJobs.remove(jobId)
        if (job == null) {
            cancelledBeforeStart.add(jobId)
        }
        backgroundedBeforeStart.remove(jobId)
        job?.cancel()
        val persisted = persistedCache.remove(jobId)
        trackers.remove(jobId)
        removeJobStatus(jobId)
        scope.launch {
            deleteJobFiles(jobId, persisted?.photoFilenames)
            if (runningJobs.isEmpty()) {
                PhotoAnalysisForegroundService.stop(context)
            }
            _events.emit(BackgroundPhotoEvent.Cancelled(jobId))
        }
    }

    /**
     * Resumes any interrupted jobs persisted to disk from a previous process lifetime.
     * Safe to call multiple times; idempotent per job UUID.
     */
    fun resumePendingJobs() {
        if (!resumed.compareAndSet(false, true)) return
        scope.launch {
            val nowMs = System.currentTimeMillis()
            val orphanCutoffMs = nowMs - ORPHAN_FILE_AGE_MS
            val jsonFiles = diskMutex.withLock {
                val allFiles = queueDir.listFiles()?.toList().orEmpty()
                val validJsonIds = allFiles
                    .filter { it.extension == "json" }
                    .map { it.nameWithoutExtension }
                    .toSet()
                // Remove stale temp files and orphaned photo JPEGs whose job metadata no longer exists.
                allFiles.forEach { file ->
                    val isStale = file.lastModified() < orphanCutoffMs
                    if (isStale && file.name.endsWith(".json.tmp")) {
                        runCatching { file.delete() }
                    } else if (isStale && file.name.contains("_photo_") && file.extension == "jpg") {
                        val ownerId = file.name.substringBefore("_photo_")
                        if (ownerId !in validJsonIds && !runningJobs.containsKey(ownerId)) {
                            runCatching { file.delete() }
                        }
                    }
                }
                allFiles.filter { it.extension == "json" }
            }.sortedBy { it.lastModified() }

            if (jsonFiles.isEmpty()) return@launch
            val applied = readAppliedJobIds()
            val existingIds = safeSuspend {
                foodRepository.entries.first().map { it.id.toString() }.toSet()
            }.getOrDefault(emptySet())

            for (file in jsonFiles) {
                val persisted = runCatching {
                    json.decodeFromString<PersistedPhotoJob>(file.readText(Charsets.UTF_8))
                }.getOrNull()
                if (persisted == null) {
                    val corruptJobId = file.nameWithoutExtension
                    deleteJobFiles(corruptJobId, filenames = null)
                    continue
                }
                if (runningJobs.containsKey(persisted.id)) continue
                // Already completed before process death? Clean up without double-logging.
                if (persisted.id in applied || persisted.id in existingIds) {
                    deleteJobFiles(persisted.id, persisted.photoFilenames)
                    continue
                }
                val photos = readJobPhotos(persisted.photoFilenames)
                if (photos.isEmpty()) {
                    deleteJobFiles(persisted.id, persisted.photoFilenames)
                    continue
                }
                val resumedJob = persisted.copy(movedToBackground = true)
                persistAndStart(
                    resumedJob,
                    photos,
                    allowForegroundService = !isAppBackgrounded
                )
            }
        }
    }

    private suspend fun persistAndStart(
        persisted: PersistedPhotoJob,
        inMemoryPhotos: List<ByteArray>,
        allowForegroundService: Boolean = true
    ) {
        if (cancelledBeforeStart.remove(persisted.id)) {
            deleteJobFiles(persisted.id, persisted.photoFilenames)
            return
        }
        persistedCache[persisted.id] = persisted
        writeJobMetadata(persisted)

        val tracker = AnalysisProgressTracker()
        val run = tracker.start(AnalysisKind.IMAGE)
        trackers[persisted.id] = tracker

        val label = when {
            persisted.kind == PhotoJobKind.ADD_TO_ENTRY && !persisted.targetEntryName.isNullOrBlank() ->
                "Adding to ${persisted.targetEntryName}…"
            persisted.kind == PhotoJobKind.ADD_TO_ENTRY ->
                "Adding item to meal…"
            else -> "Analyzing meal…"
        }

        val initialStatus = BackgroundPhotoJobStatus(
            id = persisted.id,
            kind = persisted.kind,
            stage = AnalysisStage.PREPARING,
            progress = run.initial,
            previewPhotoBytes = inMemoryPhotos.firstOrNull(),
            targetEntryId = persisted.targetEntryId?.let { runCatching { UUID.fromString(it) }.getOrNull() },
            targetEntryName = persisted.targetEntryName,
            movedToBackground = persisted.movedToBackground,
            label = label,
            startedAtMillis = run.initial.startedAtMillis
        )
        upsertJobStatus(initialStatus)

        if (cancelledBeforeStart.remove(persisted.id)) {
            persistedCache.remove(persisted.id)
            trackers.remove(persisted.id)
            removeJobStatus(persisted.id)
            deleteJobFiles(persisted.id, persisted.photoFilenames)
            return
        }

        if (allowForegroundService && (persisted.movedToBackground || isAppBackgrounded)) {
            PhotoAnalysisForegroundService.startOrUpdate(
                context,
                persisted.id,
                label,
                AnalysisStage.PREPARING.notificationText()
            )
        }

        val job = scope.launch(start = CoroutineStart.LAZY) {
            if (persisted.id in cancelledBeforeStart) {
                cancelledBeforeStart.remove(persisted.id)
                return@launch
            }
            runJob(persisted, inMemoryPhotos, tracker, run.number, label)
        }
        runningJobs[persisted.id] = job
        if (cancelledBeforeStart.remove(persisted.id)) {
            runningJobs.remove(persisted.id)?.cancel()
            persistedCache.remove(persisted.id)
            trackers.remove(persisted.id)
            removeJobStatus(persisted.id)
            deleteJobFiles(persisted.id, persisted.photoFilenames)
            return
        }
        job.start()
    }

    private suspend fun runJob(
        persisted: PersistedPhotoJob,
        photos: List<ByteArray>,
        tracker: AnalysisProgressTracker,
        runNumber: Long,
        label: String
    ) {
        val reporter = AnalysisProgressReporter { update ->
            val next = tracker.onProgress(runNumber, update) ?: return@AnalysisProgressReporter
            updateJobStatus(persisted.id) { status ->
                status.copy(stage = next.stage, progress = next)
            }
            if (runningJobs.containsKey(persisted.id) &&
                (isAppBackgrounded || persistedCache[persisted.id]?.movedToBackground == true)
            ) {
                PhotoAnalysisForegroundService.updateNotificationIfRunning(
                    context,
                    persisted.id,
                    label,
                    next.stage.notificationText()
                )
            }
        }

        val targetDate = runCatching { LocalDate.parse(persisted.targetDateIso) }.getOrDefault(LocalDate.now())
        val targetTimestamp = Instant.ofEpochMilli(persisted.targetTimestampEpochMs)
        val source = when {
            persisted.labelBarcode != null -> FoodSource.NUTRITION_LABEL
            else -> FoodSource.SNAP_FOOD
        }

        try {
            val service = foodAnalysisProvider()
            val rawAnalysis = when (persisted.kind) {
                PhotoJobKind.AUTO_SINGLE -> {
                    service.analyzeAuto(photos.first(), progress = reporter)
                }
                PhotoJobKind.MULTI_PHOTO -> {
                    val analyzed = service.analyzeFood(
                        imageBytesList = photos,
                        description = persisted.note,
                        progressiveMeal = persisted.progressiveMeal,
                        progress = reporter
                    ).copy(customNote = persisted.note)
                    if (persisted.labelBarcode != null) {
                        analyzed.copy(
                            productMetadata = BarcodeLabelMemory.labelMetadata(
                                analyzed.productMetadata,
                                persisted.labelBarcode
                            )
                        )
                    } else {
                        analyzed
                    }
                }
                PhotoJobKind.ADD_TO_ENTRY -> {
                    if (photos.size == 1 && persisted.note.isNullOrBlank()) {
                        service.analyzeAuto(photos.first(), progress = reporter)
                    } else {
                        service.analyzeFood(
                            imageBytesList = photos,
                            description = persisted.note,
                            progressiveMeal = false,
                            progress = reporter
                        ).copy(customNote = persisted.note)
                    }
                }
            }

            tracker.finish(runNumber, AnalysisOutcome.COMPLETE)
            val latestPersisted = persistedCache[persisted.id] ?: persisted

            if (latestPersisted.kind == PhotoJobKind.ADD_TO_ENTRY && latestPersisted.targetEntryId != null) {
                handleAddToEntryResult(latestPersisted, rawAnalysis, photos, targetDate)
            } else {
                val watching = foregroundJobId == persisted.id &&
                    !isAppBackgrounded &&
                    !latestPersisted.movedToBackground
                if (watching) {
                    foregroundJobId = null
                    deleteJobFiles(persisted.id, latestPersisted.photoFilenames)
                    _events.emit(
                        BackgroundPhotoEvent.ReadyForReview(
                            jobId = persisted.id,
                            analysis = rawAnalysis,
                            mealType = latestPersisted.mealType,
                            date = targetDate,
                            photoBytes = photos,
                            note = latestPersisted.note,
                            source = source,
                            timestamp = targetTimestamp,
                            usesSavedBarcodeLabel = latestPersisted.labelBarcode != null
                        )
                    )
                } else {
                    handleBackgroundNewMealResult(latestPersisted, rawAnalysis, photos, source, targetDate, targetTimestamp)
                }
            }
        } catch (cancelled: CancellationException) {
            tracker.finish(runNumber, AnalysisOutcome.CANCELLED)
            throw cancelled
        } catch (error: Throwable) {
            tracker.finish(runNumber, AnalysisOutcome.FAILED)
            val latestPersisted = persistedCache[persisted.id] ?: persisted
            val aiError = error as? AiError
            val isNotFood = aiError is AiError.NotFood
            val message = aiError?.userMessage(context)
                ?: context.getString(R.string.ai_error_generic)
            val retryable = if (!isNotFood) {
                FailedMealDraft(
                    text = latestPersisted.note,
                    images = photos,
                    progressive = latestPersisted.progressiveMeal,
                    labelBarcode = latestPersisted.labelBarcode,
                    singlePhoto = latestPersisted.kind == PhotoJobKind.AUTO_SINGLE
                )
            } else null

            val watching = foregroundJobId == persisted.id &&
                !isAppBackgrounded &&
                !latestPersisted.movedToBackground
            if (watching) foregroundJobId = null
            deleteJobFiles(persisted.id, latestPersisted.photoFilenames)
            _events.emit(
                BackgroundPhotoEvent.Failed(
                    jobId = persisted.id,
                    message = message,
                    isNotFood = isNotFood,
                    detectedObject = (aiError as? AiError.NotFood)?.detectedObject,
                    error = aiError,
                    retryableDraft = retryable
                )
            )
            if (!watching) {
                PhotoAnalysisForegroundService.postFailureNotification(context, persisted.id, message)
            }
        } finally {
            runningJobs.remove(persisted.id)
            persistedCache.remove(persisted.id)
            trackers.remove(persisted.id)
            removeJobStatus(persisted.id)
            if (runningJobs.isEmpty()) {
                PhotoAnalysisForegroundService.stop(context)
            }
        }
    }

    private suspend fun handleBackgroundNewMealResult(
        persisted: PersistedPhotoJob,
        analysis: FoodAnalysis,
        photos: List<ByteArray>,
        source: FoodSource,
        targetDate: LocalDate,
        targetTimestamp: Instant
    ) {
        val autoLog = safeSuspend { prefs.autoLogBackgroundPhotos.first() }.getOrDefault(true)
        val entryUuid = runCatching { UUID.fromString(persisted.id) }.getOrElse { UUID.randomUUID() }

        if (autoLog) {
            // Idempotency guard: if an earlier attempt already saved this exact job UUID, skip insert.
            val existing = safeSuspend {
                foodRepository.entries.first().firstOrNull { it.id == entryUuid }
            }.getOrNull()
            if (existing != null) {
                markJobApplied(persisted.id)
                deleteJobFiles(persisted.id, persisted.photoFilenames)
                return
            }

            val filenames = withContext(Dispatchers.IO) {
                photos.mapIndexedNotNull { idx, bytes ->
                    imageStore.storeBytes(bytes, if (idx == 0) entryUuid else UUID.randomUUID())
                }
            }
            val entry = analysis.toFoodEntry(
                id = entryUuid,
                name = null,
                scale = 1.0,
                timestamp = targetTimestamp,
                source = source,
                mealType = persisted.mealType,
                imageFilenames = filenames,
                servingGrams = analysis.servingSizeGrams,
                servingSizeIsKnown = analysis.servingSizeIsKnown,
                selectedServingUnit = analysis.selectedServingUnit,
                selectedServingQuantity = analysis.selectedServingQuantity
            )
            val added = foodRepository.addEntry(entry)
            if (added) {
                markJobApplied(persisted.id)
                safeSuspend {
                    LocalFoodDatabase.recordMealLogged(context, entry)
                    SmartMealReminderService.refreshAlarms(context)
                    (context.applicationContext as? com.apoorvdarshan.calorietracker.FudAIApp)?.container?.let { c ->
                        c.notifications.checkAndNotifyDailyGoals(targetDate, c)
                    }
                }
                deleteJobFiles(persisted.id, persisted.photoFilenames)
                _events.emit(
                    BackgroundPhotoEvent.AutoLogged(
                        jobId = persisted.id,
                        entryId = entry.id,
                        name = entry.name,
                        calories = entry.calories,
                        protein = entry.protein,
                        date = targetDate
                    )
                )
                PhotoAnalysisForegroundService.postAutoLoggedNotification(
                    context = context,
                    entryId = entry.id,
                    dishName = entry.name,
                    calories = entry.calories,
                    proteinGrams = entry.protein,
                    targetDate = targetDate,
                    isAddedToExisting = false
                )
                return
            }
        }

        // Fallback when auto-log is disabled (or blocked by an active fast): persist as draft.
        val filenames = withContext(Dispatchers.IO) {
            photos.mapNotNull { imageStore.storeBytes(it, UUID.randomUUID(), writeThumbnail = false) }
        }
        prefs.setPendingFoodAnalysisDraft(
            PendingFoodAnalysisDraft(
                analysis = analysis,
                imageFilename = filenames.firstOrNull(),
                additionalImageFilenames = filenames.drop(1),
                source = source,
                usesSavedBarcodeLabel = persisted.labelBarcode != null,
                stashed = true
            )
        )
        markJobApplied(persisted.id)
        deleteJobFiles(persisted.id, persisted.photoFilenames)
        PhotoAnalysisForegroundService.postDraftReadyNotification(
            context = context,
            jobId = persisted.id,
            dishName = analysis.name,
            calories = analysis.calories,
            targetDate = targetDate
        )
        _events.emit(
            BackgroundPhotoEvent.ReadyForReview(
                jobId = persisted.id,
                analysis = analysis,
                mealType = persisted.mealType,
                date = targetDate,
                photoBytes = photos,
                note = persisted.note,
                source = source,
                timestamp = targetTimestamp,
                usesSavedBarcodeLabel = persisted.labelBarcode != null
            )
        )
    }

    private suspend fun handleAddToEntryResult(
        persisted: PersistedPhotoJob,
        analysis: FoodAnalysis,
        photos: List<ByteArray>,
        targetDate: LocalDate
    ) {
        val applied = readAppliedJobIds()
        if (persisted.id in applied) {
            deleteJobFiles(persisted.id, persisted.photoFilenames)
            return
        }
        val targetId = persisted.targetEntryId?.let { runCatching { UUID.fromString(it) }.getOrNull() }
        val existing = targetId?.let { id ->
            safeSuspend { foodRepository.entries.first().firstOrNull { it.id == id } }.getOrNull()
        }
        if (existing == null) {
            val fallbackUuid = runCatching { UUID.fromString(persisted.id) }.getOrNull()
            val alreadySavedFallback = fallbackUuid != null && safeSuspend {
                foodRepository.entries.first().any { it.id == fallbackUuid }
            }.getOrDefault(false)
            if (alreadySavedFallback) {
                markJobApplied(persisted.id)
                deleteJobFiles(persisted.id, persisted.photoFilenames)
                return
            }
            // Original entry was deleted before analysis completed — fall back to logging as a new meal.
            handleBackgroundNewMealResult(
                persisted = persisted,
                analysis = analysis,
                photos = photos,
                source = FoodSource.SNAP_FOOD,
                targetDate = targetDate,
                targetTimestamp = Instant.ofEpochMilli(persisted.targetTimestampEpochMs)
            )
            return
        }

        val addedFilenames = withContext(Dispatchers.IO) {
            photos.mapNotNull { bytes -> imageStore.storeBytes(bytes, UUID.randomUUID()) }
        }
        val updatedEntry = appendAnalyzedItemToEntry(existing, analysis, addedFilenames)
        foodRepository.updateEntry(updatedEntry)
        markJobApplied(persisted.id)
        safeSuspend {
            (context.applicationContext as? com.apoorvdarshan.calorietracker.FudAIApp)?.container?.let { c ->
                c.notifications.checkAndNotifyDailyGoals(targetDate, c)
            }
        }
        deleteJobFiles(persisted.id, persisted.photoFilenames)
        _events.emit(
            BackgroundPhotoEvent.AddedToEntry(
                jobId = persisted.id,
                entryId = updatedEntry.id,
                entryName = updatedEntry.name,
                addedName = analysis.name,
                addedCalories = analysis.calories,
                date = targetDate
            )
        )
        PhotoAnalysisForegroundService.postAutoLoggedNotification(
            context = context,
            entryId = updatedEntry.id,
            dishName = "${analysis.name} → ${updatedEntry.name}",
            calories = analysis.calories,
            proteinGrams = analysis.protein,
            targetDate = targetDate,
            isAddedToExisting = true
        )
    }

    /**
     * Appends an analyzed food item cleanly into an existing [FoodEntry] using the
     * canonical [FoodEntry.addingAnalyzedItem] helper (preserving piece counts and
     * summing micronutrients), then attaches any newly captured photo filenames.
     */
    private fun appendAnalyzedItemToEntry(
        entry: FoodEntry,
        analysis: FoodAnalysis,
        addedFilenames: List<String>
    ): FoodEntry {
        val merged = entry.addingAnalyzedItem(analysis)
        if (addedFilenames.isEmpty()) return merged
        val existingCount = if (entry.ingredients.isNotEmpty()) {
            entry.ingredients.size
        } else if (entry.calories > 0 || (entry.servingSizeGrams ?: 0.0) > 0.0) {
            1
        } else {
            0
        }
        val updatedIngredients = merged.ingredients.mapIndexed { idx, ing ->
            if (idx == existingCount && ing.imageFilename == null) {
                ing.copy(
                    imageFilename = addedFilenames.first(),
                    additionalImageFilenames = addedFilenames.drop(1)
                )
            } else {
                ing
            }
        }
        val allImages = (entry.allImageFilenames + addedFilenames).distinct()
        return merged.copy(
            imageFilename = allImages.firstOrNull(),
            additionalImageFilenames = allImages.drop(1),
            ingredients = updatedIngredients
        )
    }

    private fun promoteActiveForegroundJobNotification() {
        val status = _activeJob.value ?: return
        PhotoAnalysisForegroundService.startOrUpdate(
            context,
            status.id,
            status.label,
            status.stage.notificationText()
        )
    }

    private val jobsLock = Any()

    private fun upsertJobStatus(status: BackgroundPhotoJobStatus) {
        synchronized(jobsLock) {
            val updated = _jobs.value.filterNot { it.id == status.id } + status
            _jobs.value = updated
            _activeJob.value = updated.lastOrNull()
        }
    }

    private fun updateJobStatus(jobId: String, transform: (BackgroundPhotoJobStatus) -> BackgroundPhotoJobStatus) {
        synchronized(jobsLock) {
            val updated = _jobs.value.map { if (it.id == jobId) transform(it) else it }
            _jobs.value = updated
            _activeJob.value = updated.lastOrNull()
        }
    }

    private fun removeJobStatus(jobId: String) {
        synchronized(jobsLock) {
            val updated = _jobs.value.filterNot { it.id == jobId }
            _jobs.value = updated
            _activeJob.value = updated.lastOrNull()
        }
    }

    private suspend fun writeJobPhotos(jobId: String, photos: List<ByteArray>): List<String> =
        diskMutex.withLock {
            photos.mapIndexed { idx, bytes ->
                val filename = "${jobId}_photo_$idx.jpg"
                File(queueDir, filename).writeBytes(bytes)
                filename
            }
        }

    private suspend fun readJobPhotos(filenames: List<String>): List<ByteArray> =
        diskMutex.withLock {
            filenames.mapNotNull { name ->
                val f = File(queueDir, name)
                if (f.exists()) runCatching { f.readBytes() }.getOrNull() else null
            }
        }

    private suspend fun writeJobMetadata(job: PersistedPhotoJob) =
        diskMutex.withLock {
            val targetFile = File(queueDir, "${job.id}.json")
            val tmpFile = File(queueDir, "${job.id}.json.tmp")
            val encoded = json.encodeToString(job).toByteArray(Charsets.UTF_8)
            try {
                tmpFile.outputStream().use { out ->
                    out.write(encoded)
                    out.flush()
                    out.fd.sync()
                }
                if (!tmpFile.renameTo(targetFile)) {
                    if (targetFile.exists()) targetFile.delete()
                    if (!tmpFile.renameTo(targetFile)) {
                        targetFile.writeBytes(encoded)
                        tmpFile.delete()
                    }
                }
            } catch (e: Throwable) {
                runCatching { tmpFile.delete() }
                throw e
            }
        }

    private suspend inline fun <T> safeSuspend(block: () -> T): Result<T> = try {
        Result.success(block())
    } catch (e: CancellationException) {
        throw e
    } catch (e: Throwable) {
        Result.failure(e)
    }

    private suspend fun deleteJobFiles(jobId: String, filenames: List<String>?) =
        diskMutex.withLock {
            runCatching { File(queueDir, "$jobId.json").delete() }
            filenames?.forEach { name ->
                runCatching { File(queueDir, name).delete() }
            } ?: run {
                queueDir.listFiles { file -> file.name.startsWith("${jobId}_photo_") }
                    ?.forEach { runCatching { it.delete() } }
            }
        }

    private suspend fun readAppliedJobIds(): Set<String> = diskMutex.withLock {
        if (!appliedJobsFile.exists()) return@withLock emptySet()
        runCatching { appliedJobsFile.readLines(Charsets.UTF_8).filter { it.isNotBlank() }.toSet() }
            .getOrDefault(emptySet())
    }

    private suspend fun markJobApplied(jobId: String) = diskMutex.withLock {
        val existing = if (appliedJobsFile.exists()) {
            runCatching { appliedJobsFile.readLines(Charsets.UTF_8).filter { it.isNotBlank() } }.getOrDefault(emptyList())
        } else emptyList()
        val next = (existing + jobId).distinct().takeLast(MAX_APPLIED_IDS)
        runCatching { appliedJobsFile.writeText(next.joinToString("\n"), Charsets.UTF_8) }
    }

    private fun AnalysisStage.notificationText(): String = when (this) {
        AnalysisStage.PREPARING -> "Compressing photo…"
        AnalysisStage.REQUESTING -> "Analyzing meal…"
        AnalysisStage.RESPONDING -> "Reading nutrition details…"
        AnalysisStage.VALIDATING -> "Calculating nutrition…"
        AnalysisStage.FALLBACK -> "Trying backup model for faster answer…"
    }

    companion object {
        private const val TAG = "BgPhotoQueue"
        private const val JOBS_DIR_NAME = "pending_photo_jobs"
        private const val APPLIED_JOBS_FILE = "applied_jobs.txt"
        private const val MAX_APPLIED_IDS = 100
        private const val ORPHAN_FILE_AGE_MS = 2L * 60_000L
    }
}
