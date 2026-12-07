package com.moneymind.app.notifications

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Base64
import androidx.compose.runtime.mutableStateListOf
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.moneymind.app.MainActivity
import com.moneymind.app.R
import com.moneymind.app.data.remote.RetrofitClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class AppNotificationItem(
    val id: String = "",
    val title: String = "",
    val body: String = "",
    val channelId: String = "",
    val timestamp: String = "",
    val isRead: Boolean = false,
    val emailStatus: String? = ""
)

object NotificationHelper {
    const val CHANNEL_SPENDING_ALERTS = "moneymind_spending_alerts"
    const val CHANNEL_IMPORTANT = "moneymind_important_notifications"
    const val CHANNEL_REPORTS = "moneymind_reports"

    private const val PREFS_NAME = "moneymind_fcm_prefs"
    private const val KEY_FCM_TOKEN = "fcm_token"
    private const val KEY_USER_EMAIL = "logged_in_email"
    private const val KEY_HISTORY_JSON = "notification_history"
    private const val MAX_HISTORY_ITEMS = 50

    private val gson = Gson()
    private val mainHandler = Handler(Looper.getMainLooper())
    private val emailScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val notificationHistory = mutableStateListOf<AppNotificationItem>()

    val unreadCount: Int
        get() = notificationHistory.count { !it.isRead }

    fun loadHistory(context: Context) {
        val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_HISTORY_JSON, null) ?: return
        try {
            val type = object : TypeToken<List<AppNotificationItem>>() {}.type
            val rawList: List<AppNotificationItem> = gson.fromJson(raw, type) ?: emptyList()
            val list = rawList.map {
                it.copy(
                    id = it.id.ifBlank { "notif_${System.nanoTime()}" },
                    emailStatus = it.emailStatus.orEmpty()
                )
            }
            updateHistoryOnMain {
                notificationHistory.clear()
                notificationHistory.addAll(list)
            }
        } catch (_: Exception) {}
    }

    fun markAllRead(context: Context) {
        updateHistoryOnMain {
            val updated = notificationHistory.map { it.copy(isRead = true) }
            notificationHistory.clear()
            notificationHistory.addAll(updated)
            persistHistory(context, updated)
        }
    }

    fun clearHistory(context: Context) {
        updateHistoryOnMain {
            notificationHistory.clear()
            persistHistory(context, emptyList())
        }
    }

    private fun recordNotification(
        context: Context,
        title: String,
        body: String,
        channelId: String,
        initialEmailStatus: String
    ): String {
        val nowStr = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date())
        val notifId = "notif_${System.currentTimeMillis()}"
        val item = AppNotificationItem(
            id = notifId,
            title = title,
            body = body,
            channelId = channelId,
            timestamp = nowStr,
            isRead = false,
            emailStatus = initialEmailStatus
        )
        updateHistoryOnMain {
            notificationHistory.add(0, item)
            if (notificationHistory.size > MAX_HISTORY_ITEMS) {
                notificationHistory.removeRange(MAX_HISTORY_ITEMS, notificationHistory.size)
            }
            persistHistory(context, notificationHistory.toList())
        }
        return notifId
    }

    private fun updateEmailStatus(context: Context, notifId: String, status: String) {
        updateHistoryOnMain {
            val idx = notificationHistory.indexOfFirst { it.id == notifId }
            if (idx >= 0) {
                notificationHistory[idx] = notificationHistory[idx].copy(emailStatus = status)
                persistHistory(context, notificationHistory.toList())
            }
        }
    }

    private fun persistHistory(context: Context, items: List<AppNotificationItem>) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_HISTORY_JSON, gson.toJson(items))
            .apply()
    }

    private fun updateHistoryOnMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            block()
        } else {
            mainHandler.post(block)
        }
    }

    fun createNotificationChannels(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

            val alertsChannel = NotificationChannel(
                CHANNEL_SPENDING_ALERTS,
                "Spending & Budget Alerts",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Alerts when spending approaches or exceeds your budget, or unusual expenses occur."
                enableVibration(true)
            }

            val importantChannel = NotificationChannel(
                CHANNEL_IMPORTANT,
                "Important Notifications",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Account updates, financial reports, and important MoneyMind notices."
            }

            val reportsChannel = NotificationChannel(
                CHANNEL_REPORTS,
                "PDF & Report Exports",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Confirmation alerts when financial reports are exported to PDF."
            }

            manager.createNotificationChannel(alertsChannel)
            manager.createNotificationChannel(importantChannel)
            manager.createNotificationChannel(reportsChannel)
        }
    }

    fun hasNotificationPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    fun showNotification(
        context: Context,
        title: String,
        body: String,
        channelId: String = CHANNEL_SPENDING_ALERTS,
        notificationId: Int = (System.currentTimeMillis() and 0x7FFFFFFF).toInt(),
        contentIntent: Intent? = null,
        sendEmail: Boolean = true,
        attachmentBase64: String? = null,
        attachmentFilename: String? = null
    ) {
        val appContext = context.applicationContext
        val recipientEmail = getLoggedInEmail(appContext)
        val initialEmailStatus = if (sendEmail && !recipientEmail.isNullOrBlank()) {
            "Sending email to $recipientEmail..."
        } else {
            ""
        }
        val historyId = recordNotification(appContext, title, body, channelId, initialEmailStatus)

        if (sendEmail && !recipientEmail.isNullOrBlank()) {
            val alertType = when (channelId) {
                CHANNEL_REPORTS -> "report_export"
                CHANNEL_SPENDING_ALERTS -> "spending_alert"
                else -> "important_notification"
            }
            emailScope.launch {
                try {
                    val payload = mutableMapOf(
                        "email" to recipientEmail,
                        "title" to title,
                        "body" to body,
                        "alert_type" to alertType
                    )
                    if (!attachmentBase64.isNullOrBlank() && !attachmentFilename.isNullOrBlank()) {
                        payload["pdf_base64"] = attachmentBase64
                        payload["pdf_filename"] = attachmentFilename
                    }
                    val resp = RetrofitClient.apiService.sendEmailNotification(payload)
                    val resBody = resp.body()
                    val sent = resBody?.get("sent") == true
                    val statusText = if (sent) {
                        if (!attachmentFilename.isNullOrBlank()) {
                            "PDF emailed to $recipientEmail"
                        } else {
                            "Email sent to $recipientEmail"
                        }
                    } else {
                        val reason = resBody?.get("reason")?.toString() ?: "HTTP ${resp.code()}"
                        if (reason.contains("SMTP credentials", ignoreCase = true)) {
                            "Email skipped (configure SMTP in backend)"
                        } else {
                            "Email not sent: $reason"
                        }
                    }
                    updateEmailStatus(appContext, historyId, statusText)
                } catch (_: Exception) {
                    updateEmailStatus(appContext, historyId, "Email pending (backend offline)")
                }
            }
        }

        createNotificationChannels(appContext)
        if (!hasNotificationPermission(appContext)) return

        val intent = contentIntent ?: Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            notificationId,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val priority = if (channelId == CHANNEL_SPENDING_ALERTS || channelId == CHANNEL_REPORTS) {
            NotificationCompat.PRIORITY_HIGH
        } else {
            NotificationCompat.PRIORITY_DEFAULT
        }

        val notification = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(priority)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()

        try {
            NotificationManagerCompat.from(context).notify(notificationId, notification)
        } catch (_: SecurityException) {
            // Ignored if notification permission was revoked at runtime
        }
    }

    fun showPdfSavedNotification(
        context: Context,
        fileName: String,
        displayLocation: String,
        contentUri: Uri?,
        pdfBytes: ByteArray? = null
    ) {
        val viewIntent = contentUri?.let { uri ->
            Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/pdf")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }.takeIf { it.resolveActivity(context.packageManager) != null }
        }

        val body = if (viewIntent != null) {
            "Saved to $displayLocation. Tap to open PDF."
        } else {
            "Saved automatically to $displayLocation."
        }

        val pdfBase64 = pdfBytes?.let { Base64.encodeToString(it, Base64.NO_WRAP) }

        showNotification(
            context = context,
            title = "Financial Report Exported ($fileName)",
            body = body,
            channelId = CHANNEL_REPORTS,
            contentIntent = viewIntent,
            attachmentBase64 = pdfBase64,
            attachmentFilename = fileName
        )
    }

    fun saveFcmTokenLocally(context: Context, token: String) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_FCM_TOKEN, token)
            .apply()
    }

    fun getSavedFcmToken(context: Context): String? =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_FCM_TOKEN, null)

    fun setLoggedInEmail(context: Context, email: String?) {
        val editor = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
        if (email.isNullOrBlank()) {
            editor.remove(KEY_USER_EMAIL)
        } else {
            editor.putString(KEY_USER_EMAIL, email.trim().lowercase())
        }
        editor.apply()
    }

    fun getLoggedInEmail(context: Context): String? =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_USER_EMAIL, null)
}
