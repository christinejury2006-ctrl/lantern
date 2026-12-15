package com.crimsonlibrary.app

import android.animation.ValueAnimator
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import kotlin.math.PI
import kotlin.math.sin

/**
 * Number of drifts in one cycle: petals outnumber leaves three to one.
 *
 * The reference walkthrough asks for "more blossoms, falling gently", so the shelf carries a
 * generous drift rather than a sparse one while the individual flecks stay small and soft.
 */
internal const val BLOSSOM_FLECK_COUNT = 144

/** Pure normalized motion, independent of screen size and with no random recomposition jumps. */
internal object BlossomPetalMotion {
    data class Petal(val x: Float, val y: Float, val angle: Float, val size: Float, val opacity: Float)

    /** Three flecks in four are blossom petals; the rest are leaves. */
    fun isPetal(index: Int): Boolean = index % 4 != 3

    fun positions(cycle: Float): List<Petal> = (0 until BLOSSOM_FLECK_COUNT).map { index ->
        // The cycle is wrapped before use so positions(1f) is bit-identical to positions(0f):
        // float phase rounding at high indices otherwise drifts past the motion test's tolerance.
        val phase = (index * 0.137f + (cycle % 1f) * if (index % 4 == 0) 2f else 1f) % 1f
        val breeze = sin((phase * 2.0 * PI + index * 1.7)).toFloat() * 0.045f
        val x = ((index * 0.271f + 0.08f) % 1f) + breeze
        val fade = minOf(phase * 8f, (1f - phase) * 8f, 1f).coerceIn(0f, 1f)
        Petal(x, phase * 1.12f - 0.06f, index * 37f + phase * (if (index % 2 == 0) 220f else -190f),
            7f + (index % 4) * 2f, fade * (0.40f + (index % 3) * 0.05f))
    }
}

/**
 * Decorative, pointer-free drift over the shelf artwork.
 *
 * Blossom petals dominate and a few crimson leaves drift among them.
 * System-disabled animations and background lifecycle stop all motion, so reduced-motion users
 * get a completely still shelf.
 */
@Composable
internal fun FallingBlossomLeaves(modifier: Modifier = Modifier) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var active by remember(lifecycle) { mutableStateOf(lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) && ValueAnimator.areAnimatorsEnabled()) }
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, _ ->
            active = lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) && ValueAnimator.areAnimatorsEnabled()
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    if (!active) return
    val leaf = ImageBitmap.imageResource(id = R.drawable.crimson_falling_leaf)
    val petal = ImageBitmap.imageResource(id = R.drawable.crimson_falling_petal)
    val transition = rememberInfiniteTransition(label = "falling leaves")
    val cycle by transition.animateFloat(
        initialValue = 0f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(26000, easing = LinearEasing), RepeatMode.Restart),
        label = "leaf drift"
    )
    Canvas(modifier.fillMaxSize()) {
        BlossomPetalMotion.positions(cycle).forEachIndexed { index, item ->
            val isPetal = BlossomPetalMotion.isPetal(index)
            val image = if (isPetal) petal else leaf
            val x = item.x * size.width
            val y = item.y * size.height
            val target = (if (isPetal) item.size else item.size + 4f).dp.toPx().toInt().coerceAtLeast(1)
            val width = target
            val height = (width * image.height.toFloat() / image.width).coerceAtLeast(1f)
            rotate(item.angle, pivot = Offset(x, y)) {
                drawImage(
                    image,
                    dstOffset = IntOffset((x - width / 2f).toInt(), (y - height / 2f).toInt()),
                    dstSize = IntSize(width, height.toInt()),
                    alpha = if (isPetal) item.opacity else (item.opacity * 0.9f)
                )
            }
        }
    }
}

/** Kept for existing callers that only want petals. */
@Composable
internal fun FallingBlossomPetals(modifier: Modifier = Modifier) = FallingBlossomLeaves(modifier)
