package com.example.notifications

import android.util.Log
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage

class StoreFirebaseMessagingService : FirebaseMessagingService() {

    override fun onNewToken(token: String) {
        super.onNewToken(token)
        Log.d(TAG, "FCM token refreshed: ${token.take(12)}…")
    }

    override fun onMessageReceived(message: RemoteMessage) {
        super.onMessageReceived(message)
        val title = message.notification?.title ?: message.data["title"] ?: "ROX STORE"
        val body = message.notification?.body ?: message.data["body"] ?: "New update from ROX STORE"
        val targetAppId = message.data["targetAppId"]?.takeIf { it.isNotBlank() }
        val iconPath = message.data["iconUrl"]?.takeIf { it.isNotBlank() }
            ?: message.notification?.imageUrl?.toString()
        NotificationHelper.showAlertNotification(
            context = applicationContext,
            channelId = NotificationHelper.CHANNEL_ANNOUNCEMENTS,
            notificationId = (System.currentTimeMillis() % Int.MAX_VALUE).toInt(),
            title = title,
            body = body,
            targetAppId = targetAppId,
            iconPath = iconPath
        )
    }

    companion object {
        private const val TAG = "StoreFCM"
    }
}
