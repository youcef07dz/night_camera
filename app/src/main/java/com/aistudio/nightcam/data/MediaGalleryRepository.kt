package com.aistudio.nightcam.data

import android.content.ContentUris
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Size
import com.aistudio.nightcam.camera.CaptureMediaItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Zero-permission MediaStore reader for media captured by Noctis Cam.
 * Keeps memory footprint compact for 32-bit ARMv7 devices.
 */
class MediaGalleryRepository(private val context: Context) {

    suspend fun loadCaptures(): List<CaptureMediaItem> = withContext(Dispatchers.IO) {
        val items = mutableListOf<CaptureMediaItem>()
        items += queryImages()
        items += queryVideos()
        items.sortedByDescending { it.dateAddedSec }
    }

    private fun queryImages(): List<CaptureMediaItem> {
        val result = mutableListOf<CaptureMediaItem>()
        val projection = arrayOf(
            MediaStore.Images.Media._ID,
            MediaStore.Images.Media.DISPLAY_NAME,
            MediaStore.Images.Media.WIDTH,
            MediaStore.Images.Media.HEIGHT,
            MediaStore.Images.Media.SIZE,
            MediaStore.Images.Media.DATE_ADDED
        )
        val selection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            "${MediaStore.Images.Media.RELATIVE_PATH} LIKE ?"
        } else {
            "${MediaStore.Images.Media.DISPLAY_NAME} LIKE ?"
        }
        val args = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            arrayOf("%NoctisCam%")
        } else {
            arrayOf("NOCTIS_%")
        }

        try {
            context.contentResolver.query(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                projection,
                selection,
                args,
                "${MediaStore.Images.Media.DATE_ADDED} DESC"
            )?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media._ID)
                val nameCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DISPLAY_NAME)
                val wCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.WIDTH)
                val hCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.HEIGHT)
                val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.SIZE)
                val dateCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DATE_ADDED)
                while (cursor.moveToNext()) {
                    val id = cursor.getLong(idCol)
                    val uri = ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id)
                    result.add(
                        CaptureMediaItem(
                            id = id,
                            uri = uri,
                            displayName = cursor.getString(nameCol) ?: "NOCTIS.jpg",
                            isVideo = false,
                            width = cursor.getInt(wCol),
                            height = cursor.getInt(hCol),
                            sizeBytes = cursor.getLong(sizeCol),
                            durationMs = 0L,
                            dateAddedSec = cursor.getLong(dateCol)
                        )
                    )
                }
            }
        } catch (_: Exception) {
        }
        return result
    }

    private fun queryVideos(): List<CaptureMediaItem> {
        val result = mutableListOf<CaptureMediaItem>()
        val projection = arrayOf(
            MediaStore.Video.Media._ID,
            MediaStore.Video.Media.DISPLAY_NAME,
            MediaStore.Video.Media.WIDTH,
            MediaStore.Video.Media.HEIGHT,
            MediaStore.Video.Media.SIZE,
            MediaStore.Video.Media.DURATION,
            MediaStore.Video.Media.DATE_ADDED
        )
        val selection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            "${MediaStore.Video.Media.RELATIVE_PATH} LIKE ?"
        } else {
            "${MediaStore.Video.Media.DISPLAY_NAME} LIKE ?"
        }
        val args = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            arrayOf("%NoctisCam%")
        } else {
            arrayOf("NOCTIS_%")
        }

        try {
            context.contentResolver.query(
                MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                projection,
                selection,
                args,
                "${MediaStore.Video.Media.DATE_ADDED} DESC"
            )?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media._ID)
                val nameCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DISPLAY_NAME)
                val wCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.WIDTH)
                val hCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.HEIGHT)
                val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.SIZE)
                val durCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DURATION)
                val dateCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DATE_ADDED)
                while (cursor.moveToNext()) {
                    val id = cursor.getLong(idCol)
                    val uri = ContentUris.withAppendedId(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, id)
                    result.add(
                        CaptureMediaItem(
                            id = id,
                            uri = uri,
                            displayName = cursor.getString(nameCol) ?: "NOCTIS.mp4",
                            isVideo = true,
                            width = cursor.getInt(wCol),
                            height = cursor.getInt(hCol),
                            sizeBytes = cursor.getLong(sizeCol),
                            durationMs = cursor.getLong(durCol),
                            dateAddedSec = cursor.getLong(dateCol)
                        )
                    )
                }
            }
        } catch (_: Exception) {
        }
        return result
    }

    suspend fun loadThumbnail(item: CaptureMediaItem, maxSizePx: Int = 240): Bitmap? = withContext(Dispatchers.IO) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && item.uri.scheme == "content") {
                return@withContext context.contentResolver.loadThumbnail(item.uri, Size(maxSizePx, maxSizePx), null)
            }
            if (item.isVideo) {
                val mmr = MediaMetadataRetriever()
                mmr.setDataSource(context, item.uri)
                val frame = mmr.getFrameAtTime(0L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                mmr.release()
                if (frame != null) {
                    return@withContext scaleDown(frame, maxSizePx)
                }
            } else {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                context.contentResolver.openInputStream(item.uri)?.use {
                    BitmapFactory.decodeStream(it, null, bounds)
                }
                var sample = 1
                while (bounds.outWidth / sample > maxSizePx * 2 || bounds.outHeight / sample > maxSizePx * 2) {
                    sample *= 2
                }
                val opts = BitmapFactory.Options().apply {
                    inSampleSize = sample
                    inPreferredConfig = Bitmap.Config.RGB_565
                }
                return@withContext context.contentResolver.openInputStream(item.uri)?.use {
                    BitmapFactory.decodeStream(it, null, opts)
                }
            }
        } catch (_: Exception) {
        }
        null
    }

    suspend fun loadPreviewBitmap(item: CaptureMediaItem, maxEdgePx: Int = 1280): Bitmap? = withContext(Dispatchers.IO) {
        if (item.isVideo) return@withContext loadThumbnail(item, maxEdgePx)
        try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(item.uri)?.use {
                BitmapFactory.decodeStream(it, null, bounds)
            }
            var sample = 1
            while (bounds.outWidth / sample > maxEdgePx || bounds.outHeight / sample > maxEdgePx) {
                sample *= 2
            }
            val opts = BitmapFactory.Options().apply { inSampleSize = sample }
            context.contentResolver.openInputStream(item.uri)?.use {
                BitmapFactory.decodeStream(it, null, opts)
            }
        } catch (_: Exception) {
            null
        }
    }

    suspend fun deleteCapture(item: CaptureMediaItem): Boolean = withContext(Dispatchers.IO) {
        return@withContext try {
            if (item.uri.scheme == "content") {
                context.contentResolver.delete(item.uri, null, null) > 0
            } else {
                val path = item.uri.path ?: return@withContext false
                java.io.File(path).delete()
            }
        } catch (_: Exception) {
            false
        }
    }

    private fun scaleDown(src: Bitmap, maxEdge: Int): Bitmap {
        val largest = maxOf(src.width, src.height)
        if (largest <= maxEdge) return src
        val ratio = maxEdge.toFloat() / largest.toFloat()
        val w = (src.width * ratio).toInt().coerceAtLeast(1)
        val h = (src.height * ratio).toInt().coerceAtLeast(1)
        val scaled = Bitmap.createScaledBitmap(src, w, h, true)
        if (scaled != src) src.recycle()
        return scaled
    }
}
