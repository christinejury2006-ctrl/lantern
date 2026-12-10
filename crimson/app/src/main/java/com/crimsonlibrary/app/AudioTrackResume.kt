package com.crimsonlibrary.app

/** A completed track restarts; an unfinished one resumes without trusting a negative/stale offset. */
internal fun audioTrackResumePosition(saved: AudioTrackPosition?): Long {
    if (saved == null || saved.completed) return 0L
    val position = saved.positionMs.coerceAtLeast(0L)
    return if (saved.durationMs > 0L) position.coerceAtMost(saved.durationMs) else position
}
