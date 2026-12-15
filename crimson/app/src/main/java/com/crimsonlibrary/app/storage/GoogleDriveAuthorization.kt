package com.crimsonlibrary.app.storage

import android.app.Activity
import android.content.Intent
import com.google.android.gms.auth.api.identity.AuthorizationClient
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope

/** Scoped, on-demand authorization for Crimson's Google Drive provider. */
object GoogleDriveAuthorization {
    const val DRIVE_FILE_SCOPE = "https://www.googleapis.com/auth/drive.file"
    const val GOOGLE_BOOKS_SCOPE = "https://www.googleapis.com/auth/books"

    fun client(activity: Activity): AuthorizationClient = Identity.getAuthorizationClient(activity)

    fun request(): AuthorizationRequest = requestScopes(DRIVE_FILE_SCOPE)

    /** Requests Books API access only when the user opts into personalized recommendations. */
    fun booksRequest(): AuthorizationRequest = requestScopes(GOOGLE_BOOKS_SCOPE)

    private fun requestScopes(vararg scopes: String): AuthorizationRequest = AuthorizationRequest.builder()
        .setRequestedScopes(scopes.map(::Scope))
        .build()

    fun resultFromIntent(activity: Activity, data: Intent): AuthorizationResult =
        client(activity).getAuthorizationResultFromIntent(data)

    fun accessToken(result: AuthorizationResult): String =
        result.accessToken?.takeIf { it.isNotBlank() }
            ?: error("Google authorization did not return an access token.")

    /**
     * Human-readable cause for a failed authorization step.
     *
     * Play services distinguishes "no resolution available", "developer error" (an OAuth
     * client whose package/signing certificate is not registered), "network error" and so on.
     * Reporting the status code lets the user (and the log) tell a configuration problem apart
     * from a genuine dismissal, instead of claiming they cancelled.
     */
    fun describe(error: Throwable): String {
        if (error is com.google.android.gms.common.api.ApiException) {
            val message = error.status?.statusMessage?.takeIf { it.isNotBlank() }?.take(160)
            return "Google Play services status " + error.statusCode + (message?.let { " (" + it + ")" } ?: "")
        }
        return error.message?.takeIf { it.isNotBlank() } ?: error.javaClass.simpleName
    }
}
