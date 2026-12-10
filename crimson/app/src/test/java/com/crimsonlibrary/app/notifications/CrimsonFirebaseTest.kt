package com.crimsonlibrary.app.notifications

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class CrimsonFirebaseTest {
    @Test fun crimsonDocumentsUseAnIsolatedFirestoreRoot() {
        assertEquals("crimsonUsers/user-123", CrimsonFirebase.userDocumentPath("user-123"))
    }

    @Test fun blankUserIdsAreRejected() {
        assertThrows(IllegalArgumentException::class.java) {
            CrimsonFirebase.userDocumentPath(" ")
        }
    }

    @Test fun deviceDocumentIdIsStableAndDoesNotExposeTheFcmToken() {
        val token = "example-fcm-registration-token"
        val first = CrimsonFirebase.deviceDocumentId(token)
        assertEquals(first, CrimsonFirebase.deviceDocumentId(token))
        assertNotEquals(token, first)
        assertEquals(64, first.length)
    }
}
