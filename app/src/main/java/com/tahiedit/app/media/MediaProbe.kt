package com.tahiedit.app.media

import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.provider.OpenableColumns
import com.tahiedit.app.app
import com.tahiedit.app.model.Clip
import com.tahiedit.app.model.MediaKind
import java.io.File
import kotlin.math.max
import kotlin.math.roundToInt

data class ProbeResult(
    val kind: MediaKind,
    val durationMs: Long,
    val width: Int,
    val height: Int,
    val hasAudio: Boolean,
    val name: String,
)

data class GalleryItem(
    val uri: Uri,
    val kind: MediaKind,
    val durationMs: Long,
    val name: String,
    val dateAdded: Long,
)

object MediaProbe {

    fun displayName(context: Context, uri: Uri): String {
        if (uri.scheme == "file") return uri.lastPathSegment ?: "media"
        return runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        }.getOrNull() ?: uri.lastPathSegment ?: "media"
    }

    fun mimeType(context: Context, uri: Uri): String? =
        if (uri.scheme == "file") {
            when (uri.path?.substringAfterLast('.')?.lowercase()) {
                "jpg", "jpeg" -> "image/jpeg"
                "png" -> "image/png"
                "webp" -> "image/webp"
                "mp4", "m4v" -> "video/mp4"
                "wav" -> "audio/wav"
                "m4a", "aac" -> "audio/mp4"
                "mp3" -> "audio/mpeg"
                else -> null
            }
        } else context.contentResolver.getType(uri)

    /** Keeps read access to a document across app restarts when the provider supports it. */
    fun persistAccess(context: Context, uri: Uri) {
        if (uri.scheme != "content") return
        runCatching {
            context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    fun probe(context: Context, uri: Uri): ProbeResult? {
        val mime = mimeType(context, uri) ?: ""
        val name = displayName(context, uri)
        if (mime.startsWith("image/")) {
            val (w, h) = imageSize(context, uri) ?: return null
            return ProbeResult(MediaKind.IMAGE, 0, w, h, false, name)
        }
        val r = MediaMetadataRetriever()
        return try {
            r.setDataSource(context, uri)
            val hasVideo = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO) == "yes"
            val hasAudio = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO) == "yes"
            val duration = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0
            if (!hasVideo) {
                if (hasAudio) return ProbeResult(MediaKind.VIDEO, duration, 0, 0, true, name)
                // Could still be an image with a generic mime type.
                val size = imageSize(context, uri) ?: return null
                return ProbeResult(MediaKind.IMAGE, 0, size.first, size.second, false, name)
            }
            var w = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
            var h = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
            val rot = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
            if (rot == 90 || rot == 270) { val t = w; w = h; h = t }
            ProbeResult(MediaKind.VIDEO, duration, w, h, hasAudio, name)
        } catch (e: Exception) {
            val size = imageSize(context, uri) ?: return null
            ProbeResult(MediaKind.IMAGE, 0, size.first, size.second, false, name)
        } finally {
            runCatching { r.release() }
        }
    }

    fun audioDurationMs(context: Context, uri: Uri): Long {
        val r = MediaMetadataRetriever()
        return try {
            r.setDataSource(context, uri)
            r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0
        } catch (e: Exception) {
            0
        } finally {
            runCatching { r.release() }
        }
    }

    private fun imageSize(context: Context, uri: Uri): Pair<Int, Int>? {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
        if (opts.outWidth <= 0) return null
        return opts.outWidth to opts.outHeight
    }

    /** Decodes an image honouring EXIF orientation, with the longest side limited to [maxSide]. */
    fun decodeImage(context: Context, uri: Uri, maxSide: Int): Bitmap? = runCatching {
        if (Build.VERSION.SDK_INT >= 28) {
            val src = ImageDecoder.createSource(context.contentResolver, uri)
            ImageDecoder.decodeBitmap(src) { decoder, info, _ ->
                val w = info.size.width
                val h = info.size.height
                val s = maxSide.toFloat() / max(w, h)
                if (s < 1f) decoder.setTargetSize((w * s).roundToInt().coerceAtLeast(1), (h * s).roundToInt().coerceAtLeast(1))
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                decoder.isMutableRequired = true
            }
        } else {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            var sample = 1
            while (max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxSide) sample *= 2
            val opts = BitmapFactory.Options().apply { inSampleSize = sample; inMutable = true }
            context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
        }
    }.getOrNull()

    /**
     * Copies a picture into the app storage at a size safe for editing on low-memory phones.
     * Returns a file:// uri that stays valid even if the gallery permission is revoked.
     */
    fun importImage(context: Context, uri: Uri, maxSide: Int = 2560, keepAlpha: Boolean = false): Uri? {
        val bmp = decodeImage(context, uri, maxSide) ?: return null
        val png = keepAlpha && bmp.hasAlpha()
        val out: File = context.app.repository.newMediaFile("img", if (png) "png" else "jpg")
        out.outputStream().use { bmp.compress(if (png) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG, 92, it) }
        bmp.recycle()
        return Uri.fromFile(out)
    }

    /** A frame for thumbnails / analysis. Times are in milliseconds. */
    fun frameAt(context: Context, uri: Uri, timeMs: Long, isImage: Boolean, maxSide: Int): Bitmap? {
        if (isImage) return decodeImage(context, uri, maxSide)
        val r = MediaMetadataRetriever()
        return try {
            r.setDataSource(context, uri)
            val f = r.getFrameAtTime(timeMs * 1000, MediaMetadataRetriever.OPTION_CLOSEST_SYNC) ?: return null
            scaleDown(f, maxSide)
        } catch (e: Exception) {
            null
        } finally {
            runCatching { r.release() }
        }
    }

    fun scaleDown(bmp: Bitmap, maxSide: Int): Bitmap {
        val s = maxSide.toFloat() / max(bmp.width, bmp.height)
        if (s >= 1f) return bmp
        val out = Bitmap.createScaledBitmap(bmp, (bmp.width * s).roundToInt().coerceAtLeast(1), (bmp.height * s).roundToInt().coerceAtLeast(1), true)
        if (out != bmp) bmp.recycle()
        return out
    }

    /** Builds a clip from a phone file, or null if the file can't be read. */
    fun clipFrom(context: Context, uri: Uri, imageDurationMs: Long = 3000): Clip? {
        persistAccess(context, uri)
        val info = probe(context, uri) ?: return null
        return if (info.kind == MediaKind.IMAGE) {
            val local = importImage(context, uri) ?: return null
            val (w, h) = imageSize(context, local) ?: (info.width to info.height)
            Clip(uri = local.toString(), kind = MediaKind.IMAGE, name = info.name, trimEndMs = imageDurationMs, width = w, height = h, hasAudio = false)
        } else {
            if (info.width == 0) return null // audio-only file
            Clip(
                uri = uri.toString(), kind = MediaKind.VIDEO, name = info.name,
                sourceDurationMs = info.durationMs, trimStartMs = 0, trimEndMs = info.durationMs,
                width = info.width, height = info.height, hasAudio = info.hasAudio,
            )
        }
    }

    /** Recent photos and videos from the phone (requires the media permission). */
    fun queryGallery(context: Context, includeImages: Boolean = true, limit: Int = 400): List<GalleryItem> {
        val out = ArrayList<GalleryItem>()
        val videoProj = arrayOf(
            MediaStore.Video.Media._ID, MediaStore.Video.Media.DURATION,
            MediaStore.Video.Media.DISPLAY_NAME, MediaStore.Video.Media.DATE_ADDED,
        )
        runCatching {
            context.contentResolver.query(
                MediaStore.Video.Media.EXTERNAL_CONTENT_URI, videoProj, null, null,
                "${MediaStore.Video.Media.DATE_ADDED} DESC",
            )?.use { c ->
                while (c.moveToNext() && out.size < limit) {
                    val id = c.getLong(0)
                    out.add(
                        GalleryItem(
                            ContentUris.withAppendedId(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, id),
                            MediaKind.VIDEO, c.getLong(1), c.getString(2) ?: "", c.getLong(3),
                        )
                    )
                }
            }
        }
        if (includeImages) {
            val imgProj = arrayOf(MediaStore.Images.Media._ID, MediaStore.Images.Media.DISPLAY_NAME, MediaStore.Images.Media.DATE_ADDED)
            runCatching {
                context.contentResolver.query(
                    MediaStore.Images.Media.EXTERNAL_CONTENT_URI, imgProj, null, null,
                    "${MediaStore.Images.Media.DATE_ADDED} DESC",
                )?.use { c ->
                    var n = 0
                    while (c.moveToNext() && n < limit) {
                        val id = c.getLong(0)
                        out.add(
                            GalleryItem(
                                ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id),
                                MediaKind.IMAGE, 0, c.getString(1) ?: "", c.getLong(2),
                            )
                        )
                        n++
                    }
                }
            }
        }
        return out.sortedByDescending { it.dateAdded }.take(limit)
    }
}
