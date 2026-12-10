package com.crimsonlibrary.app.storage

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** Keep the reader lease until a detached checkpoint finishes, even if its reader closes. */
internal fun launchBookCheckpoint(context: Context, bookId: String, scope: CoroutineScope, block: suspend CoroutineScope.() -> Unit): Job {
    val lease = BookAccess.read(context, bookId) ?: error("The book is being offloaded; position was not saved.")
    return try {
        scope.launch(block = block).also { job -> job.invokeOnCompletion { lease.close() } }
    } catch (failure: Throwable) {
        lease.close()
        throw failure
    }
}
