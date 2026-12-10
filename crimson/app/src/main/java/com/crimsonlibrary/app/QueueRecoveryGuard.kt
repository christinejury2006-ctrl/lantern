package com.crimsonlibrary.app

/** Keep the last complete queue snapshot when some files cannot be restored at startup. */
internal class QueueRecoveryGuard {
    private var awaitingChoice = false
    fun restored(missing: Boolean, adoptedSnapshot: Boolean) { awaitingChoice = missing && adoptedSnapshot }
    fun userContinued() { awaitingChoice = false }
    fun mayPersist(): Boolean = !awaitingChoice
}
