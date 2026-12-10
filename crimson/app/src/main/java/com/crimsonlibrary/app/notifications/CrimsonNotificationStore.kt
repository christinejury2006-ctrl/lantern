package com.crimsonlibrary.app.notifications

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

enum class CrimsonNotificationCategory(val wireName: String, val channelId: String, val label: String) {
    LIBRARY("library", "crimson_library", "Library"),
    SYNC("sync", "crimson_sync", "Sync"),
    DOWNLOADS("downloads", "crimson_downloads", "Downloads"),
    ACCOUNT("account", "crimson_account", "Account"),
    RECOMMENDATIONS("recommendations", "crimson_recommendations", "Recommendations");

    companion object {
        fun fromWire(value: String?): CrimsonNotificationCategory =
            entries.firstOrNull { it.wireName == value?.trim()?.lowercase() } ?: LIBRARY
    }
}

data class CrimsonNotification(
    val id: String,
    val category: String,
    val title: String,
    val body: String,
    val createdAtEpochMillis: Long,
    val read: Boolean
)

object CrimsonNotificationStore {
    private const val PREFS = "crimson_notification_center"
    private const val ITEMS = "items"
    private const val MAX_ITEMS = 100

    @Synchronized
    fun all(context: Context): List<CrimsonNotification> {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(ITEMS, null)
            ?: return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            (0 until array.length()).mapNotNull { index ->
                val item = array.optJSONObject(index) ?: return@mapNotNull null
                CrimsonNotification(
                    id = item.optString("id"),
                    category = item.optString("category", "library"),
                    title = item.optString("title"),
                    body = item.optString("body"),
                    createdAtEpochMillis = item.optLong("createdAt"),
                    read = item.optBoolean("read")
                ).takeIf { it.id.isNotBlank() && it.title.isNotBlank() }
            }.sortedByDescending { it.createdAtEpochMillis }
        }.getOrDefault(emptyList())
    }

    fun record(context: Context, category: CrimsonNotificationCategory, title: String, body: String) {
        if (title.isBlank() || body.isBlank()) return
        add(context, CrimsonNotification(
            id = UUID.randomUUID().toString(),
            category = category.wireName,
            title = title,
            body = body,
            createdAtEpochMillis = System.currentTimeMillis(),
            read = false
        ))
    }

    @Synchronized
    fun add(context: Context, notification: CrimsonNotification) {
        val items = (listOf(notification) + all(context).filterNot { it.id == notification.id })
            .take(MAX_ITEMS)
        persist(context, items)
    }

    @Synchronized
    fun markRead(context: Context, id: String) {
        persist(context, all(context).map { if (it.id == id) it.copy(read = true) else it })
    }

    @Synchronized
    fun markAllRead(context: Context) {
        persist(context, all(context).map { it.copy(read = true) })
    }

    @Synchronized
    fun clear(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove(ITEMS).apply()
    }

    private fun persist(context: Context, items: List<CrimsonNotification>) {
        val array = JSONArray()
        items.forEach { item ->
            array.put(JSONObject().apply {
                put("id", item.id)
                put("category", item.category)
                put("title", item.title)
                put("body", item.body)
                put("createdAt", item.createdAtEpochMillis)
                put("read", item.read)
            })
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(ITEMS, array.toString()).apply()
    }
}
