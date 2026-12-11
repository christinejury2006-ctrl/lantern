package com.crimsonlibrary.app

import android.animation.ValueAnimator
import android.net.Uri
import android.view.View
import android.widget.VideoView
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateTopPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay

/** The approved splash artwork is 720 x 1260. */
internal const val CRIMSON_SPLASH_WIDTH = 720f
internal const val CRIMSON_SPLASH_HEIGHT = 1260f
internal const val CRIMSON_SPLASH_ASPECT = CRIMSON_SPLASH_WIDTH / CRIMSON_SPLASH_HEIGHT

/**
 * Plays the approved Drive file "Crimson splash - flowers only.mp4" exactly as rendered:
 * full un-cropped frame, original aspect ratio, integrated lettering and petal motion.
 *
 * The flat pink letterbox bars are gone. The space above and below the frame is filled with a
 * surround built from the frame itself: a gradient from the frame's own top-edge colour to its
 * bottom-edge colour under a translucent blurred copy, so the painting's colours continue to the
 * screen edges and the seam is invisible. The skip control fades in inside that surround rather
 * than sitting on the artwork.
 *
 * Reduced motion shows the completed frame (with its lettering) for a moment and continues.
 */
@Composable
internal fun CrimsonSplash(onFinished: () -> Unit) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val finish by rememberUpdatedState(onFinished)
    val animated = remember { ValueAnimator.areAnimatorsEnabled() }
    // Keep the view outside Compose state: changing an effect key while the
    // AndroidView is created can dispose the observer and stop a preparing player.
    val video = remember { arrayOfNulls<VideoView>(1) }
    var skipVisible by remember { mutableStateOf(!animated) }
    val skipOpacity by animateFloatAsState(
        targetValue = if (skipVisible) 0.86f else 0f,
        animationSpec = tween(durationMillis = 650),
        label = "skip visibility"
    )

    BackHandler { finish() }

    // The approval is 8 s long. Never trap the user if a device cannot prepare or finish
    // the video: the watchdog pauses while backgrounded, exactly like playback.
    LaunchedEffect(lifecycle, animated) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            delay(if (animated) 11_000L else 1_400L)
            finish()
        }
    }
    LaunchedEffect(animated) {
        if (animated) {
            delay(1_500L)
            skipVisible = true
        }
    }
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> video[0]?.start()
                Lifecycle.Event.ON_PAUSE -> video[0]?.pause()
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            video[0]?.stopPlayback()
            video[0] = null
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize().background(Color(CrimsonPalette.BACKGROUND)).testTag("crimson-splash")) {
        // Soft surround made from the approved frame itself: no flat colour bars.
        Image(
            painter = painterResource(R.drawable.crimson_splash_backdrop),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )
        // A gentle edge vignette only: darkening the whole surround would put a visible
        // step back at the frame boundary.
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(
                    0.00f to Color(0x380E101D),
                    0.10f to Color(0x0F0E101D),
                    0.50f to Color(0x000E101D),
                    0.90f to Color(0x140E101D),
                    1.00f to Color(0x5C0E101D)
                )
            )
        )

        // The artwork is an AndroidView, and child views draw above Compose content, so a skip
        // control placed over the frame would be hidden behind the video. On a tall phone the
        // frame already leaves a top band wide enough for the control; on a 16:9 window it does
        // not, so the frame gives up just enough height to keep the control off the painting.
        val statusBarInset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
        val skipReserve = statusBarInset + 58.dp
        val topBand = (maxHeight - maxWidth / CRIMSON_SPLASH_ASPECT) / 2
        val reserve = if (topBand >= skipReserve) 0.dp else skipReserve
        val frameWidth = minOf(maxWidth, (maxHeight - reserve) * CRIMSON_SPLASH_ASPECT)
        val frameHeight = frameWidth / CRIMSON_SPLASH_ASPECT
        Box(Modifier.fillMaxSize().padding(top = reserve), contentAlignment = Alignment.Center) {
            Box(Modifier.size(frameWidth, frameHeight)) {
                Image(
                    painter = painterResource(R.drawable.crimson_splash_still),
                    contentDescription = stringResource(R.string.splash_description),
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize()
                )
                if (animated) {
                    AndroidView(
                        modifier = Modifier.fillMaxSize().testTag("crimson-splash-video"),
                        factory = { viewContext ->
                            VideoView(viewContext).apply {
                                // The view is measured to the artwork's exact aspect ratio, so the
                                // decoder fills it without stretching or letterboxing inside it.
                                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                                setOnPreparedListener { player ->
                                    player.setVolume(0f, 0f)
                                    if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) start()
                                }
                                setOnCompletionListener { finish() }
                                setOnErrorListener { _, _, _ -> finish(); true }
                                setVideoURI(Uri.parse("android.resource://${context.packageName}/${R.raw.crimson_splash}"))
                                video[0] = this
                            }
                        }
                    )
                }
            }
        }

        // Unobtrusive skip: small, dim, in the surround when there is one, and never on the
        // painting on phones where the frame fills the width.
        val skipLabel = stringResource(R.string.splash_skip)
        Box(
            Modifier
                .align(Alignment.TopEnd)
                .statusBarsPadding()
                .padding(top = 6.dp, end = 12.dp)
                .alpha(skipOpacity)
                .sizeIn(minWidth = 64.dp, minHeight = 44.dp)
                .clip(CircleShape)
                .background(Color(0x520E101D))
                .clickable(onClick = finish)
                .testTag("skip-splash")
                .semantics { contentDescription = skipLabel },
            contentAlignment = Alignment.Center
        ) {
            Text(
                skipLabel,
                color = Color(CrimsonPalette.ON_SURFACE).copy(alpha = 0.92f),
                fontFamily = FontFamily.Serif,
                fontSize = 13.sp
            )
        }
    }
}
