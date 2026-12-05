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

    fun client(activity: Activity): AuthorizationClient = Identity.getAuthorizationClient(activity)

    fun request(): AuthorizationRequest = AuthorizationRequest.builder()
        .setRequestedScopes(listOf(Scope(DRIVE_FILE_SCOPE)))
        .build()

    fun resultFromIntent(activity: Activity, data: Intent): AuthorizationResult =
        client(activity).getAuthorizationResultFromIntent(data)

    fun accessToken(result: AuthorizationResult): String =
        result.accessToken?.takeIf { it.isNotBlank() }
            ?: error("Google Drive authorization did not return an access token.")
}
