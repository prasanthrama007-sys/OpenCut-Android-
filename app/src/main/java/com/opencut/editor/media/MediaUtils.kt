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
import com.opencut.editor.model.AudioTrack
import com.opencut.editor.model.OverlayItem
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

    /** Display size (rotation applied) of a video or photo; (0, 0) when unknown. */
    fun dimensions(context: Context, uri: Uri, isImage: Boolean): Pair<Int, Int> {
        if (isImage) {
            return try {
                val o = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
                context.contentResolver.openInputStream(uri)?.use { android.graphics.BitmapFactory.decodeStream(it, null, o) }
                var w = o.outWidth
                var h = o.outHeight
                val orientation = context.contentResolver.openInputStream(uri)?.use {
                    androidx.exifinterface.media.ExifInterface(it).getAttributeInt(
                        androidx.exifinterface.media.ExifInterface.TAG_ORIENTATION,
                        androidx.exifinterface.media.ExifInterface.ORIENTATION_NORMAL,
                    )
                } ?: androidx.exifinterface.media.ExifInterface.ORIENTATION_NORMAL
                if (orientation == androidx.exifinterface.media.ExifInterface.ORIENTATION_ROTATE_90 ||
                    orientation == androidx.exifinterface.media.ExifInterface.ORIENTATION_ROTATE_270
                ) {
                    val t = w; w = h; h = t
                }
                Pair(maxOf(w, 0), maxOf(h, 0))
            } catch (_: Exception) {
                Pair(0, 0)
            }
        }
        val r = MediaMetadataRetriever()
        return try {
            r.setDataSource(context, uri)
            val w = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
            val h = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
            val rot = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
            if (rot == 90 || rot == 270) Pair(h, w) else Pair(w, h)
        } catch (_: Exception) {
            Pair(0, 0)
        } finally {
            try { r.release() } catch (_: Exception) {}
        }
    }

    fun isImage(context: Context, uri: Uri): Boolean {
        val mime = context.contentResolver.getType(uri) ?: ""
        if (mime.startsWith("image")) return true
        if (mime.isNotEmpty()) return false
        val s = uri.toString().lowercase()
        return s.endsWith(".jpg") || s.endsWith(".png") || s.endsWith(".jpeg") || s.endsWith(".webp")
    }

    /** Builds a clip from a picked uri. Runs blocking I/O: call off the main thread. */
    fun toClip(context: Context, uri: Uri): Clip? {
        takePermission(context, uri)
        val image = isImage(context, uri)
        val (w, h) = dimensions(context, uri, image)
        return if (image) {
            Clip(
                uri = uri.toString(),
                type = ClipType.IMAGE,
                sourceDurationMs = IMAGE_SOURCE_DURATION_MS,
                trimStartMs = 0,
                trimEndMs = DEFAULT_IMAGE_MS,
                srcW = w,
                srcH = h,
            )
        } else {
            val d = durationMs(context, uri)
            if (d <= 0) return null
            Clip(uri = uri.toString(), type = ClipType.VIDEO, sourceDurationMs = d, trimStartMs = 0, trimEndMs = d, srcW = w, srcH = h)
        }
    }

    fun toOverlay(context: Context, uri: Uri): OverlayItem? {
        takePermission(context, uri)
        val image = isImage(context, uri)
        val (w, h) = dimensions(context, uri, image)
        return if (image) {
            OverlayItem(uri = uri.toString(), type = ClipType.IMAGE, srcW = w, srcH = h)
        } else {
            val d = durationMs(context, uri)
            if (d <= 0) return null
            OverlayItem(uri = uri.toString(), type = ClipType.VIDEO, srcW = w, srcH = h, srcDurationMs = d)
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

    fun toAudioTrack(context: Context, uri: Uri, kind: String = "music", startAtMs: Long = 0, loop: Boolean = false): AudioTrack? {
        takePermission(context, uri)
        val d = durationMs(context, uri)
        if (d <= 0) return null
        return AudioTrack(
            uri = uri.toString(),
            name = displayName(context, uri),
            kind = kind,
            sourceDurationMs = d,
            trimStartMs = 0,
            trimEndMs = d,
            startAtMs = startAtMs,
            loop = loop,
            volume = if (kind == "music") 0.8f else 1f,
        )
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
