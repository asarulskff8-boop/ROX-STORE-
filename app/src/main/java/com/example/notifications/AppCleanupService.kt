package com.example.notifications

import android.app.Service
import android.content.Intent
import android.os.IBinder

/**
 * Lightweight non-foreground service whose only responsibility is to clear any ongoing
 * upload/download progress notifications immediately if the user swipes Sweet App from Recents.
 */
class AppCleanupService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        return START_NOT_STICKY
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        NotificationHelper.cancelAllProgressNotifications(applicationContext)
        stopSelf()
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        NotificationHelper.cancelAllProgressNotifications(applicationContext)
        super.onDestroy()
    }
}
