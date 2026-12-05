package com.crimsonlibrary.app

/** Process-local sequence; seed from persisted revision whenever a book is opened. */
object PositionClock {
    private var last: Long = 0
    @Synchronized fun next(persisted: Long): Long {
        last = maxOf(last, persisted) + 1
        return last
    }
}
