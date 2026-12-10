package com.crimsonlibrary.app

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.crimsonlibrary.app.notifications.CrimsonFirebase
import com.crimsonlibrary.app.notifications.CrimsonNotification
import com.crimsonlibrary.app.notifications.CrimsonNotificationCategory
import com.crimsonlibrary.app.notifications.CrimsonNotificationStore
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CrimsonNotificationStoreTest {
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext

    @Before fun clearBefore() = CrimsonNotificationStore.clear(context)
    @After fun clearAfter() = CrimsonNotificationStore.clear(context)

    @Test fun notificationCenterPersistsOrdersAndMarksRead() {
        CrimsonNotificationStore.add(context, CrimsonNotification(
            "old", "library", "Older item", "Older body", 100L, false
        ))
        CrimsonNotificationStore.add(context, CrimsonNotification(
            "new", "sync", "Backup verified", "Your backup is ready.", 200L, false
        ))

        assertEquals(listOf("new", "old"), CrimsonNotificationStore.all(context).map { it.id })
        CrimsonNotificationStore.markRead(context, "new")
        assertTrue(CrimsonNotificationStore.all(context).first().read)
        assertFalse(CrimsonNotificationStore.all(context).last().read)
        CrimsonNotificationStore.markAllRead(context)
        assertTrue(CrimsonNotificationStore.all(context).all { it.read })
    }

    @Test fun notificationCenterCapsHistoryAtOneHundredItems() {
        repeat(125) { index ->
            CrimsonNotificationStore.add(context, CrimsonNotification(
                "item-$index", "downloads", "Download $index", "Complete", index.toLong(), false
            ))
        }
        val saved = CrimsonNotificationStore.all(context)
        assertEquals(100, saved.size)
        assertEquals("item-124", saved.first().id)
        assertEquals("item-25", saved.last().id)
    }

    @Test fun categoriesAndFirebasePathsAreCrimsonScoped() {
        assertEquals(CrimsonNotificationCategory.RECOMMENDATIONS,
            CrimsonNotificationCategory.fromWire("recommendations"))
        assertEquals(CrimsonNotificationCategory.LIBRARY,
            CrimsonNotificationCategory.fromWire("unknown"))
        assertEquals("crimsonUsers/user-123", CrimsonFirebase.userDocumentPath("user-123"))
    }
}
