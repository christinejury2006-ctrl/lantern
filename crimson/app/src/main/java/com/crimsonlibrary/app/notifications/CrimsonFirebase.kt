package com.crimsonlibrary.app.notifications

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.messaging.FirebaseMessaging
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

/**
 * Crimson uses its own Firestore namespace in the shared Lore Firebase project.
 * Never read or write Lore's /users collection from this application.
 */
object CrimsonFirebase {
    const val USER_DATA_COLLECTION = "crimsonUsers"
    internal const val PUSH_PREFS = "crimson_push"
    internal const val PENDING_TOKEN = "pending_fcm_token"
    internal const val REGISTERED_UID = "registered_fcm_uid"
    internal const val REGISTERED_TOKEN_HASH = "registered_fcm_token_hash"
    private const val PUSH_WORK = "crimson-push-registration"

    fun appOrNull(context: Context): FirebaseApp? =
        runCatching { FirebaseApp.getInstance() }.getOrNull()

    fun authOrNull(context: Context): FirebaseAuth? =
        appOrNull(context)?.let { app -> runCatching { FirebaseAuth.getInstance(app) }.getOrNull() }

    fun firestoreOrNull(context: Context): FirebaseFirestore? =
        appOrNull(context)?.let { app -> runCatching { FirebaseFirestore.getInstance(app) }.getOrNull() }

    fun userDocumentPath(uid: String): String {
        require(uid.isNotBlank()) { "A Firebase user ID is required." }
        return "$USER_DATA_COLLECTION/$uid"
    }

    /** Keep the latest token locally until a network-constrained worker confirms its write. */
    fun registerDeviceToken(context: Context, token: String) {
        if (token.isBlank()) return
        context.getSharedPreferences(PUSH_PREFS, Context.MODE_PRIVATE).edit()
            .putString(PENDING_TOKEN, token)
            .putLong("token_updated_at", System.currentTimeMillis())
            .apply()
        enqueuePushRegistration(context)
    }

    /**
     * Registration is retried when connectivity returns. This intentionally uses an
     * anonymous Crimson identity until a first-party account-linking flow is implemented.
     */
    fun refreshDeviceToken(context: Context) {
        val app = appOrNull(context) ?: return
        runCatching { FirebaseMessaging.getInstance(app).token }
            .onSuccess { task ->
                task.addOnSuccessListener { token ->
                    if (token.isNotBlank()) registerDeviceToken(context, token)
                }
            }
    }

    private fun enqueuePushRegistration(context: Context) {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()
        val request = OneTimeWorkRequestBuilder<CrimsonPushRegistrationWorker>()
            .setConstraints(constraints)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .build()
        runCatching {
            // APPEND_OR_REPLACE prevents a token rotation arriving during an active upload
            // from being stranded behind a KEEP request that the running worker cannot see.
            WorkManager.getInstance(context).enqueueUniqueWork(
                PUSH_WORK,
                ExistingWorkPolicy.APPEND_OR_REPLACE,
                request
            )
        }
    }

    internal fun deviceDocumentId(token: String): String =
        MessageDigest.getInstance("SHA-256").digest(token.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
}
