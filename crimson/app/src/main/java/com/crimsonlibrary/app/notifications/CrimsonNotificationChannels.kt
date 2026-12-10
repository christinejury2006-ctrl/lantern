package com.crimsonlibrary.app.notifications

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build

object CrimsonNotificationChannels {
    fun ensureCreated(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        CrimsonNotificationCategory.entries.forEach { category ->
            manager.createNotificationChannel(
                NotificationChannel(category.channelId, category.label, NotificationManager.IMPORTANCE_DEFAULT)
                    .apply { description = "Crimson ${category.label.lowercase()} updates" }
            )
        }
    }
}
