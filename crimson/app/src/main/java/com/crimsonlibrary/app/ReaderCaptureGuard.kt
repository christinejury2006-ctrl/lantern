package com.crimsonlibrary.app

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/** Discard a suspended reader capture after its locator changes or its lifecycle is cancelled. */
internal suspend fun <T, R> captureIfCurrent(expected: T, current: () -> T, capture: suspend () -> R?): R? {
    val result = capture()
    currentCoroutineContext().ensureActive()
    return result?.takeIf { current() == expected }
}
