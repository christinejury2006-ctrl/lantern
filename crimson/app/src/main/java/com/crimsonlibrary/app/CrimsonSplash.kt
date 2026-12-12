package com.crimsonlibrary.app

import android.animation.ValueAnimator
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay

/** Length of the animated splash before the library takes over. */
internal const val CRIMSON_SPLASH_MILLIS = 6_000L

/**
 * The launch painting: the realistic crimson blossom tree, rooted at the bottom edge of the
 * screen so it appears to grow out of the app itself.
 *
 * The tree is the same artwork the shelf uses, mirrored vertically so its trunk meets the
 * bottom-left corner and its canopy sweeps up and across the screen. The painting's own navy
 * ground is kept (no purple, no second background colour): a single vertical fade takes it into
 * the app's navy so there is no visible edge where the artwork ends. Petals drift down in
 * greater numbers than leaves, and the skip control is a small dim pill in the top corner.
 *
 * Reduced motion shows the still painting for a moment and continues without any drift.
 */
@Composable
internal fun CrimsonSplash(onFinished: () -> Unit) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val finish by rememberUpdatedState(onFinished)
    val animated = remember { ValueAnimator.areAnimatorsEnabled() }
    var skipVisible by remember { mutableStateOf(!animated) }
    val skipOpacity by animateFloatAsState(
        targetValue = if (skipVisible) 0.86f else 0f,
        animationSpec = tween(durationMillis = 650),
        label = "skip visibility"
    )

    BackHandler { finish() }

    // Never trap the user: the splash always hands over, even if a frame never draws.
    LaunchedEffect(lifecycle, animated) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            delay(if (animated) CRIMSON_SPLASH_MILLIS else 1_400L)
            finish()
        }
    }
    LaunchedEffect(animated) {
        if (animated) {
            delay(1_500L)
            skipVisible = true
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color(CrimsonPalette.BACKGROUND))
            .testTag("crimson-splash")
    ) {
        // The painting is oversized and mirrored so its trunk is cut by the bottom edge: the
        // tree grows out of the screen rather than sitting on it as a picture.
        Image(
            painter = painterResource(R.drawable.crimson_rich_blossoms),
            contentDescription = stringResource(R.string.splash_description),
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth(1.28f)
                .fillMaxHeight(0.98f)
                .offset(x = (-18).dp, y = 14.dp)
                .graphicsLayer { scaleY = -1f }
                .testTag("crimson-splash-art")
        )
        // One fade only, from the app's navy at the top into the painting, so the artwork has no
        // visible rectangle and the wordmark stays legible.
        Box(
            Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0.00f to Color(CrimsonPalette.BACKGROUND),
                        0.28f to Color(CrimsonPalette.BACKGROUND).copy(alpha = 0.55f),
                        0.55f to Color(0x000E101D),
                        1.00f to Color(0x000E101D)
                    )
                )
        )

        Column(
            modifier = Modifier
                .align(Alignment.TopStart)
                .statusBarsPadding()
                .padding(start = 26.dp, top = 26.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                "Crimson",
                color = Color(CrimsonPalette.ON_SURFACE),
                fontFamily = FontFamily.Serif,
                fontWeight = FontWeight.Bold,
                fontSize = 44.sp
            )
            Text(
                "Where stories come alive",
                color = Color(CrimsonPalette.ROSE),
                fontFamily = FontFamily.Serif,
                fontSize = 14.sp
            )
        }

        // Petals outnumber leaves here as on the shelf.
        FallingBlossomPetals(Modifier.fillMaxSize())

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
