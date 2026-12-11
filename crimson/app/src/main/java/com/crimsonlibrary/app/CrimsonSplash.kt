package com.crimsonlibrary.app

import android.animation.ValueAnimator
import android.net.Uri
import android.view.View
import android.widget.VideoView
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay

/** Plays the supplied artwork locally, without changing the painting or its lettering. */
@Composable
internal fun CrimsonSplash(onFinished: () -> Unit) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val finish by rememberUpdatedState(onFinished)
    val animated = remember { ValueAnimator.areAnimatorsEnabled() }
    // Keep the view outside Compose state: changing an effect key while the
    // AndroidView is created can dispose the observer and stop a preparing player.
    val video = remember { arrayOfNulls<VideoView>(1) }

    BackHandler { finish() }

    // Never trap the user if a device cannot prepare or finish the video. Pause the
    // watchdog while backgrounded, just as we pause playback. Reduced motion uses
    // the complete still rather than playing the animation.
    LaunchedEffect(lifecycle, animated) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            delay(if (animated) 12_000L else 1_200L)
            finish()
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

    Box(Modifier.fillMaxSize().background(Color(0xFFE5C6C7)).testTag("crimson-splash")) {
        Image(
            painter = painterResource(R.drawable.crimson_splash_still),
            contentDescription = stringResource(R.string.splash_description),
            contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxSize()
        )
        if (animated) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { viewContext ->
                    VideoView(viewContext).apply {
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
        Button(
            onClick = { finish() },
            modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp).testTag("skip-splash")
        ) { Text(stringResource(R.string.splash_continue)) }
    }
}
