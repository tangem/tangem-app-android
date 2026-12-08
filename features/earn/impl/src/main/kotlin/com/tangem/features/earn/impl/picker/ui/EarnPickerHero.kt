package com.tangem.features.earn.impl.picker.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import com.tangem.core.decompose.ui.stack.LocalIsStackTransitionRunning
import com.tangem.core.media.VideoSurfaceState
import com.tangem.core.media.ui.VideoSurface
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.resolveReference
import com.tangem.core.ui.res.TangemTheme
import kotlin.math.roundToInt

/**
 * The poster, the clip's own first frame over a flat `bg.tertiary` fill until that frame is known, fades out once the
 * video's first frame is on screen, and stays without a [video] and during a stack transition. Another clip is prepared off the window while the playing one stays, and
 * the hero cuts to it once it has a frame: two SurfaceViews have no defined order to fade one over the other. The
 * bottom tint always lies over it.
 * The frame keeps the design's 402 × 722 proportion, but only its top 495 count as the page's height: the title, the
 * cards and the description lie over its lower part.
 */
@Composable
internal fun EarnPickerHero(video: VideoSurfaceState?, poster: ImageBitmap?, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .layout { measurable, constraints ->
                val width = constraints.maxWidth
                val frameHeight = (width * HERO_FRAME_HEIGHT / HERO_FRAME_WIDTH).roundToInt()
                val pageHeight = (width * HERO_PAGE_HEIGHT / HERO_FRAME_WIDTH).roundToInt()
                val placeable = measurable.measure(Constraints.fixed(width, frameHeight))
                layout(width, pageHeight) { placeable.place(0, 0) }
            },
    ) {
        HeroVideo(video = video, poster = poster)
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .fillMaxHeight(HERO_TINT_HEIGHT / HERO_FRAME_HEIGHT)
                .background(
                    Brush.verticalGradient(
                        0f to Color.Transparent,
                        HERO_TINT_SOLID_FROM to TangemTheme.colors3.bg.primary,
                        1f to TangemTheme.colors3.bg.primary,
                    ),
                ),
        )
    }
}

@Composable
private fun BoxScope.HeroVideo(video: VideoSurfaceState?, poster: ImageBitmap?) {
    var displayed by remember { mutableStateOf(video) }
    val isSwitching = displayed != null && video != null && !video.isFirstFrameShown &&
        displayed?.onAvailable != video.onAvailable
    // The displayed clip keeps its latest state, and gives way the moment the next one has a frame.
    if (!isSwitching) SideEffect { displayed = video }
    val shown = if (isSwitching) displayed else video
    val incoming = video.takeIf { isSwitching }
    val isFrameShown = shown?.isFirstFrameShown == true
    val posterAlpha = remember { Animatable(initialValue = 1f) }
    // A SurfaceView ignores the alpha and the clip of a stack transition: under a fading screen it shows through the
    // poster. It is parked off the window meanwhile, still attached, so its first frame is ready when it comes back.
    val isSurfaceHidden = LocalIsStackTransitionRunning.current

    LaunchedEffect(isSurfaceHidden, isFrameShown) {
        if (!isSurfaceHidden && isFrameShown) {
            posterAlpha.animateTo(targetValue = 0f, animationSpec = tween(POSTER_REVEAL_MILLIS))
        } else {
            // A surface without a frame is a hole through the window.
            posterAlpha.snapTo(targetValue = 1f)
        }
    }

    // Keyed by clip: the incoming surface keeps its composition, and its frame, when it moves on the window.
    listOfNotNull(shown, incoming).forEach { surface ->
        key(surface.onAvailable) {
            val isParked = isSurfaceHidden || surface === incoming
            VideoSurface(state = surface, modifier = Modifier.matchParentSize().parkedOffWindow(isParked))
        }
    }
    Box(
        modifier = Modifier
            .matchParentSize()
            .graphicsLayer { alpha = posterAlpha.value }
            .background(TangemTheme.colors3.bg.tertiary),
    ) {
        if (poster != null) {
            // Cropped like the video surface, so the fade to the playing clip does not shift the picture.
            Image(
                bitmap = poster,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.matchParentSize(),
            )
        }
    }
}

/** Moves the content far above the window: an off-window SurfaceView keeps its surface but punches no hole. */
private fun Modifier.parkedOffWindow(isParked: Boolean): Modifier = layout { measurable, constraints ->
    val placeable = measurable.measure(constraints)
    layout(placeable.width, placeable.height) {
        placeable.place(x = 0, y = if (isParked) -PARKED_OFFSET_HEIGHTS * placeable.height else 0)
    }
}

@Composable
internal fun EarnPickerTitle(title: TextReference, subtitle: TextReference, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = PAGE_MARGIN, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            text = title.resolveReference(),
            style = TangemTheme.typography3.heading.medium,
            color = TangemTheme.colors3.text.primary,
        )
        Text(
            text = subtitle.resolveReference(),
            style = TangemTheme.typography3.subheading.medium,
            color = TangemTheme.colors3.text.secondary,
        )
    }
}

internal val PAGE_MARGIN = 24.dp

private const val POSTER_REVEAL_MILLIS = 250
private const val PARKED_OFFSET_HEIGHTS = 10

private const val HERO_FRAME_WIDTH = 402f
private const val HERO_FRAME_HEIGHT = 722f

private const val HERO_PAGE_HEIGHT = 495f
private const val HERO_TINT_HEIGHT = 264f
private const val HERO_TINT_SOLID_FROM = 0.5f