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
 * operations are retried by WorkManager with exponential backoff.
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
            val token = applicationContext
                .getSharedPreferences(CrimsonFirebase.PUSH_PREFS, Context.MODE_PRIVATE)
                .getString(CrimsonFirebase.PENDING_TOKEN, null)
                ?.takeIf { it.isNotBlank() }
                ?: Tasks.await(FirebaseMessaging.getInstance(app).token).takeIf { it.isNotBlank() }
                ?: return@withContext Result.retry()

            val firestore = FirebaseFirestore.getInstance(app)
            val deviceId = CrimsonFirebase.deviceDocumentId(token)
            Tasks.await(
                firestore.collection(CrimsonFirebase.USER_DATA_COLLECTION)
                    .document(user.uid)
                    .collection("devices")
                    .document(deviceId)
                    .set(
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

            // Do not erase a newer token that arrived while this worker was uploading.
            val prefs = applicationContext.getSharedPreferences(
                CrimsonFirebase.PUSH_PREFS,
                Context.MODE_PRIVATE
            )
            if (prefs.getString(CrimsonFirebase.PENDING_TOKEN, null) == token) {
                prefs.edit().remove(CrimsonFirebase.PENDING_TOKEN).apply()
            }
            Result.success()
        } catch (_: Exception) {
            Result.retry()
        }
    }
}
