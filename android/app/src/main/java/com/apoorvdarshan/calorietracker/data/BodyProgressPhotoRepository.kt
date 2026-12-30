package com.apoorvdarshan.calorietracker.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import kotlin.math.max
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

@Serializable
data class BodyProgressPhoto(
    val id: String,
    val fileName: String,
    val capturedAtEpochMs: Long,
    val note: String? = null,
    val weightKgSnapshot: Double? = null
)

/**
 * Local-only, opt-in repository for weekly body progress photos.
 *
 * Photos are stored strictly in private app storage (`filesDir/body_progress_photos/`),
 * never uploaded to any server, and never written to the shared system gallery.
 * Tracking defaults to OFF until the user explicitly opts in.
 */
class BodyProgressPhotoRepository(context: Context) {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val photosDir = File(appContext.filesDir, PHOTOS_DIR_NAME).apply { mkdirs() }
    private val metadataFile = File(photosDir, METADATA_FILE_NAME)
    private val mutex = Mutex()
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val _enabled = MutableStateFlow(prefs.getBoolean(KEY_ENABLED, false))
    val enabled: StateFlow<Boolean> = _enabled.asStateFlow()

    private val _photos = MutableStateFlow(loadMetadataSync())
    val photos: StateFlow<List<BodyProgressPhoto>> = _photos.asStateFlow()

    fun setEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_ENABLED, enabled).apply()
        _enabled.value = enabled
    }

    fun fileFor(photo: BodyProgressPhoto): File {
        val safeName = File(photo.fileName).name
        return File(photosDir, safeName)
    }

    suspend fun saveFromBitmap(
        bitmap: Bitmap,
        note: String? = null,
        weightKgSnapshot: Double? = null,
        capturedAtEpochMs: Long = System.currentTimeMillis()
    ): BodyProgressPhoto? = withContext(Dispatchers.IO) {
        mutex.withLock {
            runCatching {
                photosDir.mkdirs()
                val id = UUID.randomUUID().toString()
                val fileName = "progress_${capturedAtEpochMs}_${id.take(8)}.jpg"
                val target = File(photosDir, fileName)
                val scaled = scaleDownIfNeeded(bitmap, MAX_STORED_DIMENSION_PX)
                FileOutputStream(target).use { out ->
                    scaled.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out)
                }
                if (scaled !== bitmap) {
                    scaled.recycle()
                }
                val entry = BodyProgressPhoto(
                    id = id,
                    fileName = fileName,
                    capturedAtEpochMs = capturedAtEpochMs,
                    note = note?.trim()?.takeIf { it.isNotEmpty() },
                    weightKgSnapshot = weightKgSnapshot?.takeIf { it.isFinite() && it > 0.0 }
                )
                val updated = (_photos.value + entry).sortedByDescending { it.capturedAtEpochMs }
                writeMetadataSync(updated)
                _photos.value = updated
                entry
            }.getOrNull()
        }
    }

    suspend fun saveFromUri(
        uri: Uri,
        note: String? = null,
        weightKgSnapshot: Double? = null,
        capturedAtEpochMs: Long = System.currentTimeMillis()
    ): BodyProgressPhoto? = withContext(Dispatchers.IO) {
        val decoded = decodeSampledBitmapFromUri(uri, MAX_STORED_DIMENSION_PX) ?: return@withContext null
        try {
            saveFromBitmap(
                bitmap = decoded,
                note = note,
                weightKgSnapshot = weightKgSnapshot,
                capturedAtEpochMs = capturedAtEpochMs
            )
        } finally {
            decoded.recycle()
        }
    }

    suspend fun deletePhoto(id: String) = withContext(Dispatchers.IO) {
        mutex.withLock {
            val current = _photos.value
            val target = current.firstOrNull { it.id == id } ?: return@withLock
            runCatching {
                val file = fileFor(target)
                if (file.exists()) file.delete()
            }
            val updated = current.filterNot { it.id == id }
            writeMetadataSync(updated)
            _photos.value = updated
        }
    }

    /** Completely erases all local transformation photos, metadata, and the opt-in preference. */
    suspend fun clearAll() = withContext(Dispatchers.IO) {
        mutex.withLock {
            runCatching {
                photosDir.listFiles()?.forEach { file -> file.delete() }
            }
            prefs.edit().clear().apply()
            _photos.value = emptyList()
            _enabled.value = false
        }
    }

    suspend fun loadBitmap(
        photo: BodyProgressPhoto,
        maxDimensionPx: Int = MAX_PREVIEW_DIMENSION_PX
    ): Bitmap? = withContext(Dispatchers.IO) {
        val file = fileFor(photo)
        if (!file.exists()) return@withContext null
        decodeSampledBitmapFromFile(file, maxDimensionPx)
    }

    private fun loadMetadataSync(): List<BodyProgressPhoto> {
        if (!metadataFile.exists()) return emptyList()
        val raw = runCatching { metadataFile.readText() }.getOrElse { return emptyList() }
        return runCatching {
            json.decodeFromString(ListSerializer(BodyProgressPhoto.serializer()), raw)
                .filter { File(photosDir, File(it.fileName).name).exists() }
                .sortedByDescending { it.capturedAtEpochMs }
        }.getOrElse {
            CorruptBlobArchive(File(appContext.filesDir, CorruptBlobArchive.DIRECTORY_NAME))
                .preserveFile(metadataFile)
            emptyList()
        }
    }

    private fun writeMetadataSync(entries: List<BodyProgressPhoto>) {
        photosDir.mkdirs()
        val encoded = json.encodeToString(ListSerializer(BodyProgressPhoto.serializer()), entries)
        val tmp = File(photosDir, "$METADATA_FILE_NAME.tmp")
        tmp.writeText(encoded)
        if (!tmp.renameTo(metadataFile)) {
            metadataFile.writeText(encoded)
            tmp.delete()
        }
    }

    private fun decodeSampledBitmapFromUri(uri: Uri, maxDim: Int): Bitmap? = runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        appContext.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, bounds)
        }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        val sampleSize = calculateInSampleSize(bounds.outWidth, bounds.outHeight, maxDim)
        val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        val decoded = appContext.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, decodeOpts)
        } ?: return null
        val orientation = runCatching {
            appContext.contentResolver.openInputStream(uri)?.use { stream ->
                ExifInterface(stream).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL
                )
            } ?: ExifInterface.ORIENTATION_NORMAL
        }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)
        applyExifOrientation(decoded, orientation)
    }.getOrNull()

    private fun decodeSampledBitmapFromFile(file: File, maxDim: Int): Bitmap? = runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        val sampleSize = calculateInSampleSize(bounds.outWidth, bounds.outHeight, maxDim)
        val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        BitmapFactory.decodeFile(file.absolutePath, decodeOpts)
    }.getOrNull()

    private fun applyExifOrientation(bitmap: Bitmap, orientation: Int): Bitmap {
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.setScale(-1f, 1f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.setRotate(180f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.setScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.setRotate(90f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.setRotate(90f)
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.setRotate(-90f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.setRotate(-90f)
            else -> return bitmap
        }
        val rotated = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        if (rotated !== bitmap) bitmap.recycle()
        return rotated
    }

    private fun calculateInSampleSize(width: Int, height: Int, maxDim: Int): Int {
        if (width <= 0 || height <= 0) return 1
        var sample = 1
        val largest = max(width, height)
        while (largest / (sample * 2) >= maxDim) {
            sample *= 2
        }
        return sample
    }

    private fun scaleDownIfNeeded(bitmap: Bitmap, maxDim: Int): Bitmap {
        val largest = max(bitmap.width, bitmap.height)
        if (largest <= maxDim || largest <= 0) return bitmap
        val ratio = maxDim.toFloat() / largest.toFloat()
        val width = (bitmap.width * ratio).roundToInt().coerceAtLeast(1)
        val height = (bitmap.height * ratio).roundToInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(bitmap, width, height, true)
    }

    companion object {
        private const val PREFS_NAME = "fudcast_body_photos"
        private const val KEY_ENABLED = "body_photos_enabled"
        private const val PHOTOS_DIR_NAME = "body_progress_photos"
        private const val METADATA_FILE_NAME = "photos.json"
        private const val MAX_STORED_DIMENSION_PX = 1600
        private const val MAX_PREVIEW_DIMENSION_PX = 1600
        private const val JPEG_QUALITY = 88
    }
}
