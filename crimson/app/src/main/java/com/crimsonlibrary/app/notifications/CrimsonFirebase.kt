package com.crimsonlibrary.app.notifications

import android.content.Context
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore

/**
 * Crimson uses its own Firestore namespace in the shared Firebase project.
 * Never read or write Lore's /users collection from this application.
 */
object CrimsonFirebase {
    const val USER_DATA_COLLECTION = "crimsonUsers"

    fun appOrNull(context: Context): FirebaseApp? =
        runCatching { FirebaseApp.getApps(context).firstOrNull() }.getOrNull()

    fun authOrNull(context: Context): FirebaseAuth? =
        appOrNull(context)?.let { app -> runCatching { FirebaseAuth.getInstance(app) }.getOrNull() }

    fun firestoreOrNull(context: Context): FirebaseFirestore? =
        appOrNull(context)?.let { app -> runCatching { FirebaseFirestore.getInstance(app) }.getOrNull() }

    fun userDocumentPath(uid: String): String {
        require(uid.isNotBlank()) { "A Firebase user ID is required." }
        return "$USER_DATA_COLLECTION/$uid"
    }
}
