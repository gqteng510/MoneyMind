package com.moneymind.app.notifications

import android.util.Log
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import com.moneymind.app.data.firebase.FirebaseRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class MoneyMindFirebaseMessagingService : FirebaseMessagingService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onNewToken(token: String) {
        super.onNewToken(token)
        Log.d(TAG, "Refreshed FCM token received")
        NotificationHelper.saveFcmTokenLocally(applicationContext, token)

        val email = NotificationHelper.getLoggedInEmail(applicationContext)
        if (!email.isNullOrBlank()) {
            serviceScope.launch {
                FirebaseRepository.syncFcmToken(email, token)
            }
        }
    }

    override fun onMessageReceived(remoteMessage: RemoteMessage) {
        super.onMessageReceived(remoteMessage)

        val data = remoteMessage.data
        val title = remoteMessage.notification?.title
            ?: data["title"]
            ?: "MoneyMind Alert"
        val body = remoteMessage.notification?.body
            ?: data["body"]
            ?: data["message"]
            ?: "You have a new financial update."

        val type = (data["type"] ?: "").lowercase()
        val channelId = if (
            type in setOf("spending_alert", "budget_warning", "budget_exceeded", "anomaly", "alert") ||
            title.contains("budget", ignoreCase = true) ||
            title.contains("spending", ignoreCase = true) ||
            title.contains("alert", ignoreCase = true)
        ) {
            NotificationHelper.CHANNEL_SPENDING_ALERTS
        } else {
            NotificationHelper.CHANNEL_IMPORTANT
        }

        NotificationHelper.showNotification(
            context = applicationContext,
            title = title,
            body = body,
            channelId = channelId
        )
    }

    companion object {
        private const val TAG = "MoneyMindFCM"
    }
}
