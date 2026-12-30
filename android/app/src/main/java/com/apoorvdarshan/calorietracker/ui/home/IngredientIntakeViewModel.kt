package com.apoorvdarshan.calorietracker.ui.home

import android.content.ContentResolver
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.apoorvdarshan.calorietracker.models.MealIngredient
import com.apoorvdarshan.calorietracker.models.toMealIngredient
import com.apoorvdarshan.calorietracker.services.FoodImageStore
import com.apoorvdarshan.calorietracker.services.ai.AnalysisKind
import com.apoorvdarshan.calorietracker.services.ai.AnalysisOutcome
import com.apoorvdarshan.calorietracker.services.ai.AnalysisProgressReporter
import com.apoorvdarshan.calorietracker.services.ai.AnalysisProgressState
import com.apoorvdarshan.calorietracker.services.ai.AnalysisProgressTracker
import com.apoorvdarshan.calorietracker.services.ai.FoodAnalysis
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal data class IngredientIntakeState(
    val busy: Boolean = false,
    val progress: AnalysisProgressState? = null,
    val result: MealIngredient? = null,
    val resultAnalysis: FoodAnalysis? = null,
    val resultImageFilename: String? = null,
    val error: String? = null
)

/** Keeps an ingredient request alive without retaining callbacks to a recreated sheet. */
internal class IngredientIntakeViewModel : ViewModel() {
    private val mutableState = MutableStateFlow(IngredientIntakeState())
    val state = mutableState.asStateFlow()
    private val progressTracker = AnalysisProgressTracker()
    private var request: Job? = null
    private var imageStoreRef: FoodImageStore? = null
    /** Filename written for the in-flight/unpublished result; cleared once the host consumes it. */
    private var ownedImageFilename: String? = null

    fun analyze(
        imageBytes: ByteArray?,
        imageStore: FoodImageStore,
        failureMessage: (Exception) -> String,
        block: suspend (AnalysisProgressReporter) -> FoodAnalysis
    ) = start(
        kind = if (imageBytes != null) AnalysisKind.IMAGE else AnalysisKind.TEXT,
        imageStore = imageStore,
        failureMessage = failureMessage,
        loadImage = { imageBytes },
        analyze = { _, reporter -> block(reporter) }
    )

    /** Reads the picked photo on IO first; Photo Picker URIs may stream from the cloud. */
    fun analyzeImportedPhoto(
        resolver: ContentResolver,
        uri: Uri,
        imageStore: FoodImageStore,
        failureMessage: (Exception) -> String,
        block: suspend (ByteArray, AnalysisProgressReporter) -> FoodAnalysis
    ) = start(
        kind = AnalysisKind.IMAGE,
        imageStore = imageStore,
        failureMessage = failureMessage,
        loadImage = {
            withContext(Dispatchers.IO) {
                ContentUriBytes.readBounded(resolver, uri)
            } ?: throw IllegalStateException()
        },
        analyze = { bytes, reporter -> block(bytes ?: throw IllegalStateException(), reporter) }
    )

    private fun start(
        kind: AnalysisKind,
        imageStore: FoodImageStore,
        failureMessage: (Exception) -> String,
        loadImage: suspend () -> ByteArray?,
        analyze: suspend (ByteArray?, AnalysisProgressReporter) -> FoodAnalysis
    ) {
        if (mutableState.value.busy || mutableState.value.result != null) return
        imageStoreRef = imageStore
        val run = progressTracker.start(kind)
        val reporter = AnalysisProgressReporter { update ->
            val next = progressTracker.onProgress(run.number, update) ?: return@AnalysisProgressReporter
            mutableState.value = mutableState.value.copy(progress = next)
        }
        mutableState.value = IngredientIntakeState(busy = true, progress = run.initial)
        request = viewModelScope.launch {
            var storedFilename: String? = null
            try {
                val imageBytes = loadImage()
                val analysis = analyze(imageBytes, reporter)
                progressTracker.finish(run.number, AnalysisOutcome.COMPLETE)
                progressTracker.reset()
                storedFilename = imageBytes?.let {
                    withContext(Dispatchers.IO) { imageStore.storeBytes(it, UUID.randomUUID()) }
                }
                ownedImageFilename = storedFilename
                // Preserve unit metadata (quantity, unit, gramsPerUnit, servingLabel) via toMealIngredient()
                // AND retain full FoodAnalysis so callers supporting addingAnalyzedItem sum micros accurately.
                val ingredient = analysis.toMealIngredient().copy(imageFilename = storedFilename)
                mutableState.value = IngredientIntakeState(
                    result = ingredient,
                    resultAnalysis = analysis,
                    resultImageFilename = storedFilename
                )
            } catch (cancelled: CancellationException) {
                progressTracker.finish(run.number, AnalysisOutcome.CANCELLED)
                progressTracker.reset()
                deleteOwnedImage(imageStore, storedFilename)
                throw cancelled
            } catch (error: Exception) {
                progressTracker.finish(run.number, AnalysisOutcome.FAILED)
                progressTracker.reset()
                deleteOwnedImage(imageStore, storedFilename)
                mutableState.value = IngredientIntakeState(
                    error = failureMessage(error)
                )
            }
        }
    }

    fun consumeResult() {
        ownedImageFilename = null
        mutableState.value = mutableState.value.copy(
            result = null,
            resultAnalysis = null,
            resultImageFilename = null
        )
    }

    fun dismissError() {
        mutableState.value = mutableState.value.copy(error = null)
    }

    fun discard() {
        val job = request
        request = null
        job?.cancel()
        progressTracker.reset()
        val orphan = ownedImageFilename
        ownedImageFilename = null
        mutableState.value = IngredientIntakeState()
        val store = imageStoreRef
        if (orphan != null && store != null) {
            viewModelScope.launch(NonCancellable + Dispatchers.IO) { store.delete(orphan) }
        }
    }

    private suspend fun deleteOwnedImage(imageStore: FoodImageStore, filename: String?) {
        ownedImageFilename = null
        if (filename == null) return
        withContext(NonCancellable + Dispatchers.IO) { imageStore.delete(filename) }
    }
}
