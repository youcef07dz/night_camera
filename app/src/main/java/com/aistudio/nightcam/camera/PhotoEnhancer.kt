package com.aistudio.nightcam.camera

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Memory-safe ARMv7 JPEG enhancer & MediaStore saver.
 * Applies a precomputed 256-entry LUT matching the live OpenGL night enhancement shader
 * without allocating excessive heap memory on 32-bit devices.
 */
object PhotoEnhancer {

    private const val MAX_DECODE_PIXELS_ARMV7 = 12_000_000 // ~12MP cap prevents OOM on 32-bit ARMv7

    suspend fun savePhoto(
        context: Context,
        jpegBytes: ByteArray,
        lightEnhance: Float,
        nightFilter: NightFilter,
        applyEnhance: Boolean,
        jpegOrientationFallback: Int,
        shutterLabel: String,
        isoLabel: String
    ): CaptureMediaItem? = withContext(Dispatchers.IO) {
        val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val fileName = "NOCTIS_$timestamp.jpg"

        val finalBytes = if (applyEnhance && (lightEnhance > 0.01f || nightFilter != NightFilter.NATURAL)) {
            enhanceJpegSafe(jpegBytes, lightEnhance, nightFilter, jpegOrientationFallback) ?: jpegBytes
        } else {
            jpegBytes
        }

        val mimeType = "image/jpeg"
        val savedUri: Uri?
        var outWidth = 0
        var outHeight = 0

        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(finalBytes, 0, finalBytes.size, bounds)
        outWidth = bounds.outWidth.coerceAtLeast(0)
        outHeight = bounds.outHeight.coerceAtLeast(0)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
                put(MediaStore.Images.Media.MIME_TYPE, mimeType)
                put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/NoctisCam")
                put(MediaStore.Images.Media.IS_PENDING, 1)
                put(MediaStore.Images.Media.DESCRIPTION, "Noctis Cam | SS:$shutterLabel ISO:$isoLabel")
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return@withContext null
            try {
                resolver.openOutputStream(uri)?.use { os ->
                    os.write(finalBytes)
                    os.flush()
                }
                values.clear()
                values.put(MediaStore.Images.Media.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
                savedUri = uri
            } catch (_: Exception) {
                resolver.delete(uri, null, null)
                return@withContext null
            }
        } else {
            @Suppress("DEPRECATION")
            val dir = File(
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES),
                "NoctisCam"
            )
            if (!dir.exists()) dir.mkdirs()
            val file = File(dir, fileName)
            FileOutputStream(file).use { os ->
                os.write(finalBytes)
                os.flush()
            }
            MediaScannerConnection.scanFile(context, arrayOf(file.absolutePath), arrayOf(mimeType), null)
            savedUri = Uri.fromFile(file)
        }

        val id = savedUri?.lastPathSegment?.toLongOrNull() ?: System.currentTimeMillis()
        CaptureMediaItem(
            id = id,
            uri = savedUri ?: return@withContext null,
            displayName = fileName,
            isVideo = false,
            width = outWidth,
            height = outHeight,
            sizeBytes = finalBytes.size.toLong(),
            durationMs = 0L,
            dateAddedSec = System.currentTimeMillis() / 1000L
        )
    }

    private fun enhanceJpegSafe(
        jpegBytes: ByteArray,
        lightEnhance: Float,
        nightFilter: NightFilter,
        fallbackOrientationDeg: Int
    ): ByteArray? {
        return try {
            val exifDeg = readExifRotation(jpegBytes, fallbackOrientationDeg)
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(jpegBytes, 0, jpegBytes.size, bounds)
            val totalPixels = bounds.outWidth.toLong() * bounds.outHeight.toLong()
            var sampleSize = 1
            while (totalPixels / (sampleSize * sampleSize) > MAX_DECODE_PIXELS_ARMV7) {
                sampleSize *= 2
            }

            val opts = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
                inMutable = true
            }
            val decoded = BitmapFactory.decodeByteArray(jpegBytes, 0, jpegBytes.size, opts) ?: return null

            val gain = ShutterFormatters.lightLevelToGain(lightEnhance)
            val invGamma = 1.0f / ShutterFormatters.lightLevelToGamma(lightEnhance)
            val lift = lightEnhance * 0.045f

            // Precompute 256-entry LUT matching NightGlSurfaceView fragment shader
            val lut = IntArray(256)
            for (i in 0..255) {
                var v = i / 255f
                if (gain > 1.001f) {
                    v *= gain
                    v /= (1.0f + v * 0.28f)
                    v = (v + lift).coerceIn(0f, 1f).pow(invGamma)
                    v = ((v - 0.5f) * 1.08f + 0.5f).coerceIn(0f, 1f)
                }
                lut[i] = (v * 255f).roundToInt().coerceIn(0, 255)
            }

            val w = decoded.width
            val h = decoded.height
            val row = IntArray(w)
            val mode = nightFilter.shaderMode

            // Process row-by-row to minimize peak memory on 32-bit ARMv7 devices
            for (y in 0 until h) {
                decoded.getPixels(row, 0, w, 0, y, w, 1)
                for (x in 0 until w) {
                    val px = row[x]
                    val a = px and -0x1000000
                    var r = lut[(px ushr 16) and 0xFF]
                    var g = lut[(px ushr 8) and 0xFF]
                    var b = lut[px and 0xFF]

                    if (mode != 0) {
                        val luma = (0.299f * r + 0.587f * g + 0.114f * b) / 255f
                        when (mode) {
                            1 -> { // NVG Green
                                val boost = (luma.pow(0.90f) * 1.12f).coerceIn(0f, 1f)
                                r = (boost * 0.14f * 255f).roundToInt()
                                g = (boost * 255f).roundToInt()
                                b = (boost * 0.30f * 255f).roundToInt()
                            }
                            2 -> { // Night Amber
                                val boost = (luma.pow(0.92f) * 1.08f).coerceIn(0f, 1f)
                                r = (boost * 255f).roundToInt()
                                g = (boost * 0.66f * 255f).roundToInt()
                                b = (boost * 0.12f * 255f).roundToInt()
                            }
                            3 -> { // Monochrome
                                val boost = (((luma - 0.45f) * 1.18f) + 0.45f).coerceIn(0f, 1f)
                                val ch = (boost * 255f).roundToInt()
                                r = ch
                                g = ch
                                b = ch
                            }
                        }
                    }
                    row[x] = a or (r shl 16) or (g shl 8) or b
                }
                decoded.setPixels(row, 0, w, 0, y, w, 1)
            }

            val rotated = if (exifDeg != 0) {
                val matrix = Matrix().apply { postRotate(exifDeg.toFloat()) }
                val res = Bitmap.createBitmap(decoded, 0, 0, w, h, matrix, true)
                if (res != decoded) decoded.recycle()
                res
            } else {
                decoded
            }

            val out = java.io.ByteArrayOutputStream(jpegBytes.size)
            rotated.compress(Bitmap.CompressFormat.JPEG, 92, out)
            rotated.recycle()
            out.toByteArray()
        } catch (_: OutOfMemoryError) {
            null
        } catch (_: Exception) {
            null
        }
    }

    private fun readExifRotation(bytes: ByteArray, fallbackDeg: Int): Int {
        return try {
            val exif = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                ExifInterface(ByteArrayInputStream(bytes))
            } else {
                return fallbackDeg
            }
            when (exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_UNDEFINED)) {
                ExifInterface.ORIENTATION_ROTATE_90 -> 90
                ExifInterface.ORIENTATION_ROTATE_180 -> 180
                ExifInterface.ORIENTATION_ROTATE_270 -> 270
                else -> 0
            }
        } catch (_: Exception) {
            0
        }
    }
}
