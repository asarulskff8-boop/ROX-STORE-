package com.example.notifications

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import android.util.Base64
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap

object NotificationHelper {
    const val CHANNEL_DOWNLOADS = "sweetapp_downloads"
    const val CHANNEL_UPLOADS = "sweetapp_uploads"
    const val CHANNEL_APPROVALS = "sweetapp_approvals_v2"
    const val CHANNEL_ANNOUNCEMENTS = "sweetapp_announcements_v2"
    const val EXTRA_DEEP_LINK_APP_ID = "extra_deep_link_app_id"

    private val activeProgressIds: MutableSet<Int> =
        Collections.synchronizedSet(mutableSetOf())
    private val iconCache = ConcurrentHashMap<String, Bitmap>()

    fun uploadProgressId(uploadId: String): Int = ("up_prog_$uploadId").hashCode()
    fun uploadAlertId(uploadId: String): Int = ("up_alert_$uploadId").hashCode()
    fun downloadProgressId(appId: String): Int = ("dl_prog_$appId").hashCode()
    fun downloadAlertId(appId: String): Int = ("dl_alert_$appId").hashCode()

    fun activeProgressNotificationIds(): Set<Int> = synchronized(activeProgressIds) {
        activeProgressIds.toSet()
    }

    fun ensureChannels(context: Context) {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val soundUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
        val audioAttrs = AudioAttributes.Builder()
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .setUsage(AudioAttributes.USAGE_NOTIFICATION)
            .build()

        val channels = listOf(
            NotificationChannel(
                CHANNEL_DOWNLOADS,
                "App Downloads",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Shows APK download progress and completion"
            },
            NotificationChannel(
                CHANNEL_UPLOADS,
                "Developer Uploads",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Shows fast multipart APK upload progress"
            },
            NotificationChannel(
                CHANNEL_APPROVALS,
                "App Approvals & Installs",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Alerts with sound when apps are approved, published, or ready to install"
                setSound(soundUri, audioAttrs)
                enableVibration(true)
                vibrationPattern = longArrayOf(0L, 180L, 90L, 180L)
                enableLights(true)
            },
            NotificationChannel(
                CHANNEL_ANNOUNCEMENTS,
                "New Apps & Store Features",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Alerts with sound for new apps, updates, and store announcements"
                setSound(soundUri, audioAttrs)
                enableVibration(true)
                vibrationPattern = longArrayOf(0L, 200L, 100L, 200L)
                enableLights(true)
            }
        )
        channels.forEach { manager.createNotificationChannel(it) }
    }

    private fun canPostNotifications(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    fun decodeLargeIconBitmap(context: Context, iconSource: String?): Bitmap? {
        val key = iconSource?.trim().orEmpty()
        if (key.isNotEmpty()) {
            iconCache[key]?.let { cached ->
                if (!cached.isRecycled) return cached
            }
        }
        val rawBitmap: Bitmap? = runCatching {
            when {
                key.startsWith("data:image", ignoreCase = true) -> {
                    val b64 = key.substringAfter("base64,", "")
                    if (b64.isNotBlank()) {
                        val bytes = Base64.decode(b64, Base64.DEFAULT)
                        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                    } else null
                }
                key.startsWith("http://", ignoreCase = true) || key.startsWith("https://", ignoreCase = true) -> {
                    val conn = (URL(key).openConnection() as HttpURLConnection).apply {
                        connectTimeout = 2500
                        readTimeout = 2500
                        instanceFollowRedirects = true
                    }
                    try {
                        conn.inputStream.use { BitmapFactory.decodeStream(it) }
                    } finally {
                        conn.disconnect()
                    }
                }
                key.isNotEmpty() -> {
                    val f = File(key)
                    if (f.exists()) BitmapFactory.decodeFile(f.absolutePath) else null
                }
                else -> null
            }
        }.getOrNull() ?: runCatching {
            BitmapFactory.decodeResource(context.resources, R.drawable.img_sweetapp_icon)
        }.getOrNull()

        val styled = rawBitmap?.let { toRoundedNotificationIcon(it, 192) }
        if (styled != null && key.isNotEmpty()) {
            if (iconCache.size >= 16) iconCache.clear()
            iconCache[key] = styled
        }
        return styled
    }

    private fun toRoundedNotificationIcon(source: Bitmap, sizePx: Int): Bitmap {
        val out = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val rect = RectF(0f, 0f, sizePx.toFloat(), sizePx.toFloat())
        val radius = sizePx * 0.24f
        canvas.drawRoundRect(rect, radius, radius, paint)
        paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
        val scaled = if (source.width == sizePx && source.height == sizePx) {
            source
        } else {
            Bitmap.createScaledBitmap(source, sizePx, sizePx, true)
        }
        canvas.drawBitmap(scaled, 0f, 0f, paint)
        return out
    }

    fun showProgressNotification(
        context: Context,
        channelId: String,
        notificationId: Int,
        title: String,
        subtitle: String,
        progressPercent: Int,
        ongoing: Boolean,
        iconPath: String? = null
    ) {
        ensureChannels(context)
        if (!canPostNotifications(context)) return

        val clamped = progressPercent.coerceIn(0, 100)
        val largeIcon = decodeLargeIconBitmap(context, iconPath)
        val builder = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(subtitle)
            .setOnlyAlertOnce(true)
            .setOngoing(ongoing)
            .setSilent(true)
            .setProgress(100, clamped, false)
            .apply {
                if (largeIcon != null) setLargeIcon(largeIcon)
            }

        if (ongoing) {
            activeProgressIds.add(notificationId)
        } else {
            activeProgressIds.remove(notificationId)
        }

        try {
            NotificationManagerCompat.from(context).notify(notificationId, builder.build())
        } catch (_: SecurityException) {
        }
    }

    fun showAlertNotification(
        context: Context,
        channelId: String,
        notificationId: Int,
        title: String,
        body: String,
        targetAppId: String? = null,
        iconPath: String? = null
    ) {
        ensureChannels(context)
        if (!canPostNotifications(context)) return

        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            if (!targetAppId.isNullOrBlank()) {
                putExtra(EXTRA_DEEP_LINK_APP_ID, targetAppId)
            }
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            notificationId,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val largeIcon = decodeLargeIconBitmap(context, iconPath)
        val soundUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
        val builder = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setSound(soundUri)
            .setDefaults(NotificationCompat.DEFAULT_VIBRATE or NotificationCompat.DEFAULT_LIGHTS)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .apply {
                if (largeIcon != null) setLargeIcon(largeIcon)
            }

        try {
            NotificationManagerCompat.from(context).notify(notificationId, builder.build())
        } catch (_: SecurityException) {
        }
    }

    fun cancelNotification(context: Context, notificationId: Int) {
        activeProgressIds.remove(notificationId)
        runCatching {
            NotificationManagerCompat.from(context).cancel(notificationId)
        }
    }

    fun cancelProgressNotification(context: Context, notificationId: Int) {
        cancelNotification(context, notificationId)
    }

    fun cancelAllProgressNotifications(context: Context) {
        val idsToCancel = synchronized(activeProgressIds) {
            val copy = activeProgressIds.toList()
            activeProgressIds.clear()
            copy
        }
        val compat = NotificationManagerCompat.from(context)
        idsToCancel.forEach { id ->
            runCatching { compat.cancel(id) }
        }
        runCatching {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            nm?.activeNotifications?.forEach { sbn ->
                val ch = sbn.notification.channelId
                if (ch == CHANNEL_UPLOADS || ch == CHANNEL_DOWNLOADS) {
                    nm.cancel(sbn.id)
                }
            }
        }
    }

    fun playSuccessChime(context: Context) {
        runCatching {
            val alert = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            val ringtone = RingtoneManager.getRingtone(context, alert)
            ringtone?.play()
        }
    }
}
