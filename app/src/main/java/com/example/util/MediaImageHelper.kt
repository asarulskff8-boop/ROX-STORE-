package com.example.util

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.net.Uri
import android.util.Base64
import android.util.Log
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import com.example.MainActivity
import com.example.R
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

private const val MEDIA_TAG = "MediaImageHelper"

enum class CropTarget(
    val aspectRatio: Float,
    val outputWidth: Int,
    val outputHeight: Int,
    val recommendedLabel: String,
    val dialogTitle: String,
    val helperTip: String
) {
    BANNER(
        aspectRatio = 2f,
        outputWidth = 1080,
        outputHeight = 540,
        recommendedLabel = "Recommended Size: 1200 × 600 px (2:1 Wide)",
        dialogTitle = "Crop Home Banner (2:1)",
        helperTip = "Drag or pinch/zoom to frame your banner brightly. No text required."
    ),
    APP_ICON(
        aspectRatio = 1f,
        outputWidth = 512,
        outputHeight = 512,
        recommendedLabel = "Recommended Size: 512 × 512 px (1:1 Square / Circle)",
        dialogTitle = "Crop App Logo (1:1)",
        helperTip = "Center your logo inside the circle safe-zone for crisp Store & Launcher icons."
    )
}

data class CroppedMediaResult(
    val localFilePath: String,
    val syncPayload: String
)

object MediaImageHelper {

    fun resolveCoilModel(source: String?): Any? {
        val trimmed = source?.trim().orEmpty()
        if (trimmed.isEmpty()) return null
        if (trimmed.startsWith("data:image", ignoreCase = true)) {
            val base64Part = trimmed.substringAfter("base64,", missingDelimiterValue = "")
            if (base64Part.isNotBlank()) {
                return runCatching { Base64.decode(base64Part, Base64.DEFAULT) }.getOrNull()
            }
        }
        if (trimmed.startsWith("http://", ignoreCase = true) || trimmed.startsWith("https://", ignoreCase = true)) {
            return trimmed
        }
        val file = File(trimmed)
        if (file.exists()) return file
        return null
    }

    fun decodeSourceBitmapForCrop(context: Context, uri: Uri, maxDim: Int = 1600): Bitmap? {
        return try {
            val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, boundsOpts)
            }
            var sampleSize = 1
            val longest = maxOf(boundsOpts.outWidth, boundsOpts.outHeight)
            while (longest / sampleSize > maxDim * 2) {
                sampleSize *= 2
            }
            val decodeOpts = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, decodeOpts)
            }
        } catch (e: Exception) {
            Log.e(MEDIA_TAG, "Failed to decode source bitmap", e)
            null
        }
    }

    /**
     * Renders the exact viewport crop region based on the cropper's base-cover transform + user zoom/pan.
     */
    fun renderCroppedBitmap(
        source: Bitmap,
        target: CropTarget,
        viewportWidthPx: Float,
        viewportHeightPx: Float,
        userZoom: Float,
        panX: Float,
        panY: Float
    ): Bitmap {
        val out = Bitmap.createBitmap(target.outputWidth, target.outputHeight, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)

        val vw = viewportWidthPx.coerceAtLeast(1f)
        val vh = viewportHeightPx.coerceAtLeast(1f)
        val srcW = source.width.toFloat().coerceAtLeast(1f)
        val srcH = source.height.toFloat().coerceAtLeast(1f)

        val baseScale = maxOf(vw / srcW, vh / srcH)
        val effectiveScale = baseScale * userZoom

        val toOutputX = target.outputWidth.toFloat() / vw
        val toOutputY = target.outputHeight.toFloat() / vh

        val matrix = Matrix().apply {
            postTranslate(-srcW / 2f, -srcH / 2f)
            postScale(effectiveScale, effectiveScale)
            postTranslate(vw / 2f + panX, vh / 2f + panY)
            postScale(toOutputX, toOutputY)
        }

        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        canvas.drawBitmap(source, matrix, paint)
        return out
    }

    fun persistCroppedBitmap(
        context: Context,
        cropped: Bitmap,
        target: CropTarget
    ): CroppedMediaResult {
        val dir = File(context.filesDir, "store_media").apply { mkdirs() }
        val prefix = if (target == CropTarget.BANNER) "banner" else "logo"
        val outFile = File(dir, "${prefix}_${UUID.randomUUID().toString().take(8)}.jpg")

        FileOutputStream(outFile).use { fos ->
            cropped.compress(Bitmap.CompressFormat.JPEG, 90, fos)
        }

        // Encode compact sync payload <= 180 KB so Firestore rules allow cross-device sync
        var quality = 84
        var encodedBytes: ByteArray
        do {
            val baos = ByteArrayOutputStream()
            cropped.compress(Bitmap.CompressFormat.JPEG, quality, baos)
            encodedBytes = baos.toByteArray()
            quality -= 10
        } while (encodedBytes.size > 165_000 && quality >= 34)

        val dataUri = "data:image/jpeg;base64," + Base64.encodeToString(encodedBytes, Base64.NO_WRAP)
        return CroppedMediaResult(
            localFilePath = outFile.absolutePath,
            syncPayload = dataUri
        )
    }

    fun pinCustomStoreShortcut(context: Context, logoSource: String?): Boolean {
        if (!ShortcutManagerCompat.isRequestPinShortcutSupported(context)) {
            return false
        }
        val bitmap: Bitmap? = runCatching {
            val resolved = resolveCoilModel(logoSource)
            when (resolved) {
                is ByteArray -> BitmapFactory.decodeByteArray(resolved, 0, resolved.size)
                is File -> BitmapFactory.decodeFile(resolved.absolutePath)
                else -> BitmapFactory.decodeResource(context.resources, R.drawable.ic_launcher_art)
            }
        }.getOrNull()

        val icon = if (bitmap != null) {
            IconCompat.createWithAdaptiveBitmap(bitmap)
        } else {
            IconCompat.createWithResource(context, R.mipmap.ic_launcher)
        }

        val launchIntent = Intent(context, MainActivity::class.java).apply {
            action = Intent.ACTION_MAIN
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }

        val shortcut = ShortcutInfoCompat.Builder(context, "roxstore_custom_brand_shortcut")
            .setShortLabel(context.getString(R.string.app_name))
            .setLongLabel(context.getString(R.string.app_name))
            .setIcon(icon)
            .setIntent(launchIntent)
            .build()

        return ShortcutManagerCompat.requestPinShortcut(context, shortcut, null)
    }

    /**
     * Converts a local file path or content URI into a compact Base64 data URI suitable for
     * lifetime Firestore cloud sync across app uninstall/reinstall and all user devices.
     * Iteratively compresses quality and downscales resolution so the full data URI strictly fits
     * within [maxPayloadBytes] characters (safe for Firestore's 260 KB field and 1 MiB doc limits).
     * Existing http(s) URLs and data:image URIs are preserved as-is.
     */
    fun encodePathToCloudDataUri(
        pathOrUri: String,
        maxDimension: Int = 1080,
        maxPayloadBytes: Int = 85_000,
        context: Context? = null
    ): String {
        val trimmed = pathOrUri.trim()
        if (trimmed.isEmpty()) return trimmed
        if (trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true)
        ) {
            return trimmed
        }

        val charBudget = maxPayloadBytes.coerceIn(18_000, 240_000)
        val isDataImage = trimmed.startsWith("data:image", ignoreCase = true)
        if (isDataImage && trimmed.length <= charBudget) {
            return trimmed
        }

        return try {
            val decoded: Bitmap = if (isDataImage) {
                val base64Part = trimmed.substringAfter("base64,", missingDelimiterValue = "")
                if (base64Part.isBlank()) return trimmed
                val rawBytes = Base64.decode(base64Part, Base64.DEFAULT)
                val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, boundsOpts)
                if (boundsOpts.outWidth <= 0 || boundsOpts.outHeight <= 0) return trimmed
                var sampleSize = 1
                val longest = maxOf(boundsOpts.outWidth, boundsOpts.outHeight)
                while (longest / sampleSize > maxDimension * 2) {
                    sampleSize *= 2
                }
                BitmapFactory.decodeByteArray(
                    rawBytes,
                    0,
                    rawBytes.size,
                    BitmapFactory.Options().apply {
                        inSampleSize = sampleSize
                        inPreferredConfig = Bitmap.Config.ARGB_8888
                    }
                ) ?: return trimmed
            } else {
                val isContentUri = trimmed.startsWith("content://", ignoreCase = true) ||
                    trimmed.startsWith("file://", ignoreCase = true)
                val file = if (!isContentUri) File(trimmed) else null
                if (!isContentUri && (file == null || !file.exists())) return trimmed

                fun openStream(): java.io.InputStream? {
                    return if (isContentUri) {
                        val uri = Uri.parse(trimmed)
                        context?.contentResolver?.openInputStream(uri)
                    } else {
                        file!!.inputStream()
                    }
                }

                val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                openStream()?.use { BitmapFactory.decodeStream(it, null, boundsOpts) }
                if (boundsOpts.outWidth <= 0 || boundsOpts.outHeight <= 0) return trimmed

                var sampleSize = 1
                val longest = maxOf(boundsOpts.outWidth, boundsOpts.outHeight)
                while (longest / sampleSize > maxDimension * 2) {
                    sampleSize *= 2
                }
                openStream()?.use { stream ->
                    BitmapFactory.decodeStream(
                        stream,
                        null,
                        BitmapFactory.Options().apply {
                            inSampleSize = sampleSize
                            inPreferredConfig = Bitmap.Config.ARGB_8888
                        }
                    )
                } ?: return trimmed
            }

            // Composite alpha over white so transparent PNG app icons stay crisp in JPEG format
            var working: Bitmap = if (decoded.hasAlpha()) {
                Bitmap.createBitmap(decoded.width, decoded.height, Bitmap.Config.ARGB_8888).also { flat ->
                    val canvas = Canvas(flat)
                    canvas.drawColor(android.graphics.Color.WHITE)
                    canvas.drawBitmap(decoded, 0f, 0f, null)
                    decoded.recycle()
                }
            } else {
                decoded
            }

            if (maxOf(working.width, working.height) > maxDimension) {
                val scale = maxDimension.toFloat() / maxOf(working.width, working.height).toFloat()
                val resized = Bitmap.createScaledBitmap(
                    working,
                    (working.width * scale).toInt().coerceAtLeast(1),
                    (working.height * scale).toInt().coerceAtLeast(1),
                    true
                )
                if (resized !== working) working.recycle()
                working = resized
            }

            var finalDataUri = ""
            for (downscalePass in 0..4) {
                var quality = 86
                var encodedBytes: ByteArray
                do {
                    val baos = ByteArrayOutputStream()
                    working.compress(Bitmap.CompressFormat.JPEG, quality, baos)
                    encodedBytes = baos.toByteArray()
                    finalDataUri = "data:image/jpeg;base64," + Base64.encodeToString(encodedBytes, Base64.NO_WRAP)
                    quality -= 10
                } while (finalDataUri.length > charBudget && quality >= 26)

                if (finalDataUri.length <= charBudget) break
                val nextW = (working.width * 0.72f).toInt()
                val nextH = (working.height * 0.72f).toInt()
                if (minOf(nextW, nextH) < 64) break
                val shrunk = Bitmap.createScaledBitmap(working, nextW, nextH, true)
                if (shrunk !== working) working.recycle()
                working = shrunk
            }

            working.recycle()
            if (finalDataUri.isNotBlank()) finalDataUri else trimmed
        } catch (e: Exception) {
            Log.w(MEDIA_TAG, "Failed to encode image to cloud payload: ${e.message}")
            trimmed
        }
    }

    private val youtubeIdRegex = Regex(
        """(?:https?://)?(?:www\.|m\.|music\.)?(?:youtube\.com/(?:watch\?(?:.*&)?v=|embed/|shorts/|live/|v/)|youtu\.be/)([A-Za-z0-9_-]{11})(?:[?&#/].*)?""",
        RegexOption.IGNORE_CASE
    )

    fun extractYouTubeVideoId(url: String?): String? {
        val trimmed = url?.trim().orEmpty()
        if (trimmed.isEmpty()) return null
        val directMatch = youtubeIdRegex.find(trimmed)?.groupValues?.getOrNull(1)
        if (!directMatch.isNullOrBlank()) return directMatch
        return runCatching {
            val normalized = if (trimmed.startsWith("http://", true) || trimmed.startsWith("https://", true)) {
                trimmed
            } else {
                "https://$trimmed"
            }
            val uri = Uri.parse(normalized)
            val host = uri.host?.lowercase().orEmpty()
            when {
                host == "youtu.be" -> uri.pathSegments.firstOrNull()?.takeIf { it.matches(Regex("[A-Za-z0-9_-]{11}")) }
                host.endsWith("youtube.com") -> {
                    uri.getQueryParameter("v")?.takeIf { it.matches(Regex("[A-Za-z0-9_-]{11}")) }
                        ?: uri.pathSegments.getOrNull(1)?.takeIf {
                            uri.pathSegments.firstOrNull() in listOf("shorts", "embed", "live", "v") &&
                                it.matches(Regex("[A-Za-z0-9_-]{11}"))
                        }
                }
                else -> null
            }
        }.getOrNull()
    }

    fun isYouTubeUrl(url: String?): Boolean = extractYouTubeVideoId(url) != null

    fun youTubeThumbnailUrl(videoId: String): String =
        "https://img.youtube.com/vi/$videoId/hqdefault.jpg"

    fun normalizeVideoUrlOrPath(raw: String?): String? {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isEmpty()) return null
        val ytId = extractYouTubeVideoId(trimmed)
        if (ytId != null) {
            return if (trimmed.startsWith("http://", true) || trimmed.startsWith("https://", true)) {
                trimmed
            } else {
                "https://www.youtube.com/watch?v=$ytId"
            }
        }
        return trimmed
    }

    data class VideoPreviewInfo(
        val thumbnail: Bitmap?,
        val aspectRatio: Float,
        val durationMs: Long
    )

    fun extractVideoPreview(sourcePathOrUrl: String): VideoPreviewInfo {
        val trimmed = sourcePathOrUrl.trim()
        if (trimmed.isBlank() || isYouTubeUrl(trimmed)) return VideoPreviewInfo(null, 16f / 9f, 0L)
        val retriever = android.media.MediaMetadataRetriever()
        return try {
            if (trimmed.startsWith("http://", ignoreCase = true) || trimmed.startsWith("https://", ignoreCase = true)) {
                retriever.setDataSource(trimmed, emptyMap())
            } else {
                val file = File(trimmed)
                if (!file.exists()) return VideoPreviewInfo(null, 16f / 9f, 0L)
                retriever.setDataSource(file.absolutePath)
            }
            val w = retriever.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
            val h = retriever.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
            val rot = retriever.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
            val dur = retriever.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L

            val effW = if (rot == 90 || rot == 270) h else w
            val effH = if (rot == 90 || rot == 270) w else h
            val ratio = if (effW > 0 && effH > 0) {
                (effW.toFloat() / effH.toFloat()).coerceIn(0.5625f, 1.95f)
            } else {
                16f / 9f
            }
            val frame = retriever.getFrameAtTime(0L, android.media.MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                ?: retriever.frameAtTime
            VideoPreviewInfo(thumbnail = frame, aspectRatio = ratio, durationMs = dur)
        } catch (e: Exception) {
            Log.w(MEDIA_TAG, "Video preview extraction failed: ${e.message}")
            VideoPreviewInfo(null, 16f / 9f, 0L)
        } finally {
            runCatching { retriever.release() }
        }
    }
}
