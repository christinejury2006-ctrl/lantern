package com.crimsonlibrary.app.notifications

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import com.crimsonlibrary.app.MainActivity
import com.crimsonlibrary.app.R
import java.util.UUID

class CrimsonMessagingService : FirebaseMessagingService() {
    override fun onNewToken(token: String) {
        // Keep the latest token locally until a signed-in Crimson account is available.
        // It is deliberately not written to Lore's user documents or token registry.
        getSharedPreferences("crimson_push", Context.MODE_PRIVATE).edit()
            .putString("pending_fcm_token", token)
            .putLong("token_updated_at", System.currentTimeMillis())
            .apply()
    }

    override fun onMessageReceived(message: RemoteMessage) {
        val data = message.data
        val category = CrimsonNotificationCategory.fromWire(data["category"])
        val title = message.notification?.title ?: data["title"] ?: category.label
        val body = message.notification?.body ?: data["body"] ?: return
        val id = data["notification_id"]?.takeIf { it.isNotBlank() } ?: UUID.randomUUID().toString()
        val item = CrimsonNotification(id, category.wireName, title, body, System.currentTimeMillis(), false)
        CrimsonNotificationStore.add(this, item)

        val manager = getSystemService(NotificationManager::class.java)
        ensureChannels(manager)
        val launchIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra("openNotificationCenter", true)
        }
        val pending = PendingIntent.getActivity(
            this, id.hashCode(), launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = Notification.Builder(this, category.channelId)
            .setSmallIcon(R.drawable.ic_crimson_notification)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(Notification.BigTextStyle().bigText(body))
            .setContentIntent(pending)
            .setAutoCancel(true)
            .build()
        manager.notify(id.hashCode(), notification)
    }

    private fun ensureChannels(manager: NotificationManager) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        CrimsonNotificationCategory.entries.forEach { category ->
            manager.createNotificationChannel(
                NotificationChannel(category.channelId, category.label, NotificationManager.IMPORTANCE_DEFAULT)
                    .apply { description = "Crimson ${category.label.lowercase()} updates" }
            )
        }
    }
}
