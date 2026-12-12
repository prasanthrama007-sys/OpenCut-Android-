package com.opencut.editor.media

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import android.util.LruCache
import com.opencut.editor.model.Clip
import com.opencut.editor.model.ClipType
import com.opencut.editor.model.MusicTrack
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

object MediaProbe {

    const val IMAGE_SOURCE_DURATION_MS = 3_600_000L
    const val DEFAULT_IMAGE_MS = 3_000L

    fun takePermission(context: Context, uri: Uri) {
        if (uri.scheme != "content") return
        try {
            context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        } catch (_: Exception) {
        }
    }

    fun durationMs(context: Context, uri: Uri): Long {
        val r = MediaMetadataRetriever()
        return try {
            r.setDataSource(context, uri)
            r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
        } catch (_: Exception) {
            0L
        } finally {
            try { r.release() } catch (_: Exception) {}
        }
    }

    /** Builds a clip from a picked uri. Runs blocking I/O: call off the main thread. */
    fun toClip(context: Context, uri: Uri): Clip? {
        takePermission(context, uri)
        val mime = context.contentResolver.getType(uri) ?: ""
        val isImage = mime.startsWith("image") ||
            (mime.isEmpty() && uri.toString().lowercase().let { it.endsWith(".jpg") || it.endsWith(".png") || it.endsWith(".jpeg") || it.endsWith(".webp") })
        return if (isImage) {
            Clip(
                uri = uri.toString(),
                type = ClipType.IMAGE,
                sourceDurationMs = IMAGE_SOURCE_DURATION_MS,
                trimStartMs = 0,
                trimEndMs = DEFAULT_IMAGE_MS,
            )
        } else {
            val d = durationMs(context, uri)
            if (d <= 0) return null
            Clip(uri = uri.toString(), type = ClipType.VIDEO, sourceDurationMs = d, trimStartMs = 0, trimEndMs = d)
        }
    }

    fun displayName(context: Context, uri: Uri): String {
        try {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val n = c.getString(0)
                    if (!n.isNullOrBlank()) return n
                }
            }
        } catch (_: Exception) {
        }
        return uri.lastPathSegment ?: "Audio"
    }

    fun toMusic(context: Context, uri: Uri): MusicTrack? {
        takePermission(context, uri)
        val d = durationMs(context, uri)
        if (d <= 0) return null
        return MusicTrack(uri = uri.toString(), name = displayName(context, uri), durationMs = d)
    }

    /** Grabs a full-quality frame from a video and stores it as a JPEG. Returns a file:// uri. */
    fun extractFrame(context: Context, uri: String, timeMs: Long): String? {
        val r = MediaMetadataRetriever()
        return try {
            r.setDataSource(context, Uri.parse(uri))
            val bmp = r.getFrameAtTime(timeMs * 1000, MediaMetadataRetriever.OPTION_CLOSEST) ?: return null
            val dir = File(context.filesDir, "frames").apply { mkdirs() }
            val f = File(dir, "freeze_${System.currentTimeMillis()}.jpg")
            FileOutputStream(f).use { bmp.compress(Bitmap.CompressFormat.JPEG, 95, it) }
            bmp.recycle()
            Uri.fromFile(f).toString()
        } catch (_: Exception) {
            null
        } finally {
            try { r.release() } catch (_: Exception) {}
        }
    }
}

object Thumbnails {
    private val cache = object : LruCache<String, Bitmap>(48 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }

    suspend fun load(context: Context, uri: String, type: ClipType, timeMs: Long, maxSize: Int = 240): Bitmap? =
        withContext(Dispatchers.IO) {
            val key = "$uri@$timeMs@$maxSize"
            cache.get(key)?.let { return@withContext it }
            val bmp: Bitmap? = try {
                if (type == ClipType.IMAGE) {
                    val src = ImageDecoder.createSource(context.contentResolver, Uri.parse(uri))
                    ImageDecoder.decodeBitmap(src) { decoder, info, _ ->
                        val w = info.size.width
                        val h = info.size.height
                        val scale = maxOf(1, maxOf(w, h) / maxSize)
                        decoder.setTargetSize((w / scale).coerceAtLeast(1), (h / scale).coerceAtLeast(1))
                        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    }
                } else {
                    val r = MediaMetadataRetriever()
                    try {
                        r.setDataSource(context, Uri.parse(uri))
                        r.getScaledFrameAtTime(
                            timeMs * 1000,
                            MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                            maxSize,
                            maxSize,
                        )
                    } finally {
                        try { r.release() } catch (_: Exception) {}
                    }
                }
            } catch (_: Throwable) {
                null
            }
            if (bmp != null) cache.put(key, bmp)
            bmp
        }
}
