package com.crimsonlibrary.app

import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag

internal enum class ComicReadingDirection { LEFT_TO_RIGHT, RIGHT_TO_LEFT }

/** Page order and persisted indices stay unchanged; only the swipe direction is reversed. */
internal fun comicSwipePageDelta(drag: Float, direction: ComicReadingDirection, zoomed: Boolean): Int {
    if (zoomed || !drag.isFinite() || kotlin.math.abs(drag) <= 60f) return 0
    val leftToRightDelta = if (drag < 0) 1 else -1
    return if (direction == ComicReadingDirection.LEFT_TO_RIGHT) leftToRightDelta else -leftToRightDelta
}

@Composable
internal fun ComicDirectionButton(direction: ComicReadingDirection, onToggle: () -> Unit) {
    TextButton(onClick = onToggle, modifier = Modifier.testTag("comic-direction")) {
        Text(if (direction == ComicReadingDirection.LEFT_TO_RIGHT) "Reading: left to right" else "Reading: right to left")
    }
}
