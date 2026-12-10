package com.crimsonlibrary.app.notifications

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.google.android.gms.tasks.Tasks
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import com.google.firebase.messaging.FirebaseMessaging

/**
 * Durable, network-constrained FCM token registration.
 *
 * A token is not discarded until Firestore confirms the write. Failed auth/network/rules
 * operations are retried by WorkManager with exponential backoff. Rotated tokens are
 * registered before the previous token document is retired.
 */
class CrimsonPushRegistrationWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val app = CrimsonFirebase.appOrNull(applicationContext) ?: return@withContext Result.retry()
        try {
            val auth = FirebaseAuth.getInstance(app)
            val user = auth.currentUser ?: Tasks.await(auth.signInAnonymously()).user
                ?: return@withContext Result.retry()
            val prefs = applicationContext.getSharedPreferences(
                CrimsonFirebase.PUSH_PREFS,
                Context.MODE_PRIVATE
            )
            val token = prefs.getString(CrimsonFirebase.PENDING_TOKEN, null)
                ?.takeIf { it.isNotBlank() }
                ?: Tasks.await(FirebaseMessaging.getInstance(app).token).takeIf { it.isNotBlank() }
                ?: return@withContext Result.retry()

            val firestore = FirebaseFirestore.getInstance(app)
            val devices = firestore.collection(CrimsonFirebase.USER_DATA_COLLECTION)
                .document(user.uid)
                .collection("devices")
            val deviceId = CrimsonFirebase.deviceDocumentId(token)

            // Publish the new token first. A failed write must never remove the previous
            // working registration or clear the pending token.
            Tasks.await(
                devices.document(deviceId).set(
                    mapOf(
                        "token" to token,
                        "platform" to "android",
                        "application" to "crimson",
                        "updatedAt" to FieldValue.serverTimestamp(),
                        "enabled" to true
                    ),
                    SetOptions.merge()
                )
            )

            val previousUid = prefs.getString(CrimsonFirebase.REGISTERED_UID, null)
            val previousHash = prefs.getString(CrimsonFirebase.REGISTERED_TOKEN_HASH, null)
            if (previousUid == user.uid && !previousHash.isNullOrBlank() && previousHash != deviceId) {
                // The same anonymous installation identity owns both documents. Delete only
                // after the replacement has been accepted by Firestore. Never cross UIDs.
                Tasks.await(devices.document(previousHash).delete())
            }

            // Persist the registered identity/hash even if a newer token arrived mid-upload;
            // the appended worker will then rotate from this confirmed registration.
            prefs.edit()
                .putString(CrimsonFirebase.REGISTERED_UID, user.uid)
                .putString(CrimsonFirebase.REGISTERED_TOKEN_HASH, deviceId)
                .apply()

            // Do not erase a newer token that arrived while this worker was uploading.
            if (prefs.getString(CrimsonFirebase.PENDING_TOKEN, null) == token) {
                prefs.edit().remove(CrimsonFirebase.PENDING_TOKEN).apply()
            }
            Result.success()
        } catch (_: Exception) {
            Result.retry()
        }
    }
}
