package com.crimsonlibrary.app.storage

/**
 * Scope and UI-flow constants for Crimson's Google Drive authorization.
 *
 * Access tokens are intentionally held only in memory by the Activity. The
 * Android AuthorizationClient can return a fresh short-lived token whenever
 * Crimson needs to make a Drive request; no token is written to Room, files,
 * preferences or logs.
 */
object GoogleDriveAuthorization {
    const val DRIVE_FILE_SCOPE = "https://www.googleapis.com/auth/drive.file"
    const val TOKEN_LIFETIME_NOTE = "Google access tokens are short-lived; request authorization again when needed."
}
