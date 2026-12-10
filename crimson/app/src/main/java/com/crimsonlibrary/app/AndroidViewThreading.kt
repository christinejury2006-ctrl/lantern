package com.crimsonlibrary.app

import android.os.Handler
import android.os.Looper
import java.util.concurrent.ExecutionException
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit

/**
 * AndroidView factories normally run on the UI thread, but Compose test/runtime dispatch can
 * invoke a factory from a worker without a Looper. WebView must be constructed on the main
 * Looper, so marshal only the construction block and return the fully-created view.
 */
internal fun <T> createOnMainLooper(block: () -> T): T {
    val main = Looper.getMainLooper()
    if (Looper.myLooper() === main) return block()

    val task = FutureTask(block)
    check(Handler(main).post(task)) { "Main thread is not accepting view creation work" }
    return try {
        task.get(10, TimeUnit.SECONDS)
    } catch (e: InterruptedException) {
        Thread.currentThread().interrupt()
        throw IllegalStateException("Interrupted while creating an Android view", e)
    } catch (e: ExecutionException) {
        throw (e.cause ?: e)
    }
}
