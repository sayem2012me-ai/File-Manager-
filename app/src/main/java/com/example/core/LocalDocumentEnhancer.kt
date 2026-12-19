package com.example.core

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Simple local image loader and rotator for PDF creation.
 * Preserves the exact original photo with zero cropping, zero filters, and zero AI processing.
 */
object LocalDocumentEnhancer {

    suspend fun loadOrientedBitmap(path: String, maxEdgePx: Int = 2400): Bitmap? =
        withContext(Dispatchers.IO) {
            runCatching {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(path, bounds)
                if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null

                var sampleSize = 1
                val maxDim = max(bounds.outWidth, bounds.outHeight)
                while (maxDim / sampleSize > maxEdgePx * 2) {
                    sampleSize *= 2
                }
                val decodeOpts = BitmapFactory.Options().apply {
                    inSampleSize = sampleSize
                    inPreferredConfig = Bitmap.Config.ARGB_8888
                }
                var bmp = BitmapFactory.decodeFile(path, decodeOpts) ?: return@runCatching null

                // Respect EXIF orientation so camera photos appear upright exactly as shot
                val exifRotation = runCatching {
                    val exif = ExifInterface(path)
                    when (exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                        ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                        ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                        ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                        else -> 0f
                    }
                }.getOrDefault(0f)

                if (exifRotation != 0f) {
                    val m = Matrix().apply { postRotate(exifRotation) }
                    val rotated = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true)
                    if (rotated !== bmp) bmp.recycle()
                    bmp = rotated
                }

                // Only downscale if image exceeds selected PDF quality ceiling
                val curMax = max(bmp.width, bmp.height)
                if (curMax > maxEdgePx) {
                    val scale = maxEdgePx.toFloat() / curMax.toFloat()
                    val scaled = Bitmap.createScaledBitmap(
                        bmp,
                        (bmp.width * scale).roundToInt().coerceAtLeast(1),
                        (bmp.height * scale).roundToInt().coerceAtLeast(1),
                        true
                    )
                    if (scaled !== bmp) bmp.recycle()
                    bmp = scaled
                }
                bmp
            }.getOrNull()
        }

    /** Rotates a bitmap by multiples of 90 degrees without modifying colors or cropping. */
    fun rotateBitmap(source: Bitmap, rotationDegrees: Int): Bitmap {
        val normRot = ((rotationDegrees % 360) + 360) % 360
        if (normRot == 0) return source
        val matrix = Matrix().apply { postRotate(normRot.toFloat()) }
        return Bitmap.createBitmap(source, 0, 0, source.width, source.height, matrix, true)
    }

    suspend fun saveBitmapToCache(cacheDir: File, fileName: String, bitmap: Bitmap, quality: Int = 92): File =
        withContext(Dispatchers.IO) {
            val outDir = File(cacheDir, "scan_pages").also { if (!it.exists()) it.mkdirs() }
            val file = File(outDir, fileName)
            FileOutputStream(file).use { fos ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, quality, fos)
            }
            file
        }
}
