package com.crimsonlibrary.app.notifications

import android.content.Context
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import com.google.firebase.messaging.FirebaseMessaging
import java.security.MessageDigest

/**
 * Crimson uses its own Firestore namespace in the shared Firebase project.
 * Never read or write Lore's /users collection from this application.
 */
object CrimsonFirebase {
    const val USER_DATA_COLLECTION = "crimsonUsers"
    private const val PUSH_PREFS = "crimson_push"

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

    /** Register this app's token only beneath the currently authenticated Crimson user. */
    fun registerDeviceToken(context: Context, token: String) {
        if (token.isBlank()) return
        context.getSharedPreferences(PUSH_PREFS, Context.MODE_PRIVATE).edit()
            .putString("pending_fcm_token", token)
            .putLong("token_updated_at", System.currentTimeMillis())
            .apply()
        val app = appOrNull(context) ?: return
        val uid = runCatching { FirebaseAuth.getInstance(app).currentUser?.uid }.getOrNull() ?: return
        val firestore = runCatching { FirebaseFirestore.getInstance(app) }.getOrNull() ?: return
        val deviceId = MessageDigest.getInstance("SHA-256").digest(token.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
        firestore.collection(USER_DATA_COLLECTION).document(uid).collection("devices")
            .document(deviceId).set(
                mapOf(
                    "token" to token,
                    "platform" to "android",
                    "application" to "crimson",
                    "updatedAt" to com.google.firebase.firestore.FieldValue.serverTimestamp(),
                    "enabled" to true
                ),
                SetOptions.merge()
            )
    }

    /**
     * Crimson has no Lore account dependency. A per-install anonymous Firebase identity
     * owns this device's push registration until an explicit Crimson account-linking flow
     * is added. Google Drive remains the user's portable library backup.
     */
    fun refreshDeviceToken(context: Context) {
        val app = appOrNull(context) ?: return
        val auth = runCatching { FirebaseAuth.getInstance(app) }.getOrNull() ?: return
        FirebaseMessaging.getInstance(app).token.addOnSuccessListener { token ->
            if (token.isBlank()) return@addOnSuccessListener
            if (auth.currentUser != null) {
                registerDeviceToken(context, token)
            } else {
                auth.signInAnonymously().addOnSuccessListener {
                    registerDeviceToken(context, token)
                }
            }
        }
    }
}
