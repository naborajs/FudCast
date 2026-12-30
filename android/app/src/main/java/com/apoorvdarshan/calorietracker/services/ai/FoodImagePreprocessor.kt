package com.apoorvdarshan.calorietracker.services.ai

import android.graphics.Bitmap
import com.apoorvdarshan.calorietracker.services.FoodImageDecoder
import java.io.ByteArrayOutputStream

/** Prepares food photos for vision requests without changing the locally stored original. */
internal object FoodImagePreprocessor {
    const val MAX_DIMENSION = 1_024
    const val HIGH_DETAIL_MAX_DIMENSION = 1_280
    private const val JPEG_QUALITY = 75

    /**
     * Always returns a freshly encoded JPEG, because every provider client labels uploads
     * as `image/jpeg`. Undecodable input (corrupt data, or a HEIC/HEIF the device cannot
     * decode) fails with [AiError.ImageConversionFailed] instead of being uploaded as-is —
     * mislabeled raw bytes made Gemini stall until the request timeout.
     */
    fun prepareForUpload(bytes: ByteArray, maxDimension: Int = MAX_DIMENSION): ByteArray {
        val bitmap = runCatching { FoodImageDecoder.decode(bytes, maxDimension) }.getOrNull()
            ?: throw AiError.ImageConversionFailed
        try {
            return ByteArrayOutputStream().use { output ->
                if (!bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, output)) {
                    throw AiError.ImageConversionFailed
                }
                output.toByteArray()
            }
        } catch (error: AiError) {
            throw error
        } catch (error: Throwable) {
            throw AiError.ImageConversionFailed
        } finally {
            bitmap.recycle()
        }
    }
}
