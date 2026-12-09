package com.tangem.features.collectibles.impl.common.ui.rewardcard

import androidx.compose.animation.core.EaseInOut
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.imageLoader
import coil.memory.MemoryCache
import coil.request.ImageRequest
import com.tangem.core.ui.ds2.shimmers.TangemShimmer
import com.tangem.core.ui.extensions.resolveReference
import com.tangem.core.ui.haptic.TangemHapticEffect
import com.tangem.core.ui.res.LocalHapticManager
import com.tangem.core.ui.res.TangemTheme
import com.tangem.features.collectibles.impl.common.ui.CollectiblesPackImageErrorIcon
import com.tangem.features.collectibles.impl.common.ui.rewardcard.state.CardFaceErrorUM
import com.tangem.features.collectibles.impl.common.ui.rewardcard.state.CardSide
import kotlin.math.cos

private const val FLIP_DEGREES = 180f
private const val FLIP_DURATION_MS = 420

/** Undoes the mirroring of the back face drawn inside the turning layer. */
private const val BACK_FACE_COUNTER_ROTATION = 180f

private val CARD_CORNER_RADIUS = 12.dp
private val CARD_CORNER = RoundedCornerShape(CARD_CORNER_RADIUS)

private val GLARE_RADIUS = 220.dp
private const val GLARE_PEAK_ALPHA = 0.35f

// Negative cosine means the back faces the camera, for any number of turns
private fun isBackFacing(angle: Float): Boolean = cos(Math.toRadians(angle.toDouble())) < 0.0

/**
 * The card image, turning in place inside its case.
 *
 * @param angle the card's own turn, e.g. the spin it lands with
 * @param isInteractive a tap turns a card with a back face over, also before that face has loaded; a hold tilts
 * it toward the finger under a glare, except on a face that failed to load
 */
@Suppress("LongParameterList")
@Composable
internal fun CardFaces(
    angle: Float,
    cameraDistance: Float,
    frontImageUrl: String?,
    backImageUrl: String?,
    isInteractive: Boolean,
    modifier: Modifier = Modifier,
    frontPlaceholderUrl: String? = null,
    onFrontAspectLoaded: ((Float) -> Unit)? = null,
    onTap: () -> Unit = {},
) {
    val hapticManager = LocalHapticManager.current
    var turns by remember { mutableIntStateOf(0) }
    val tilt = rememberCardTiltState()
    val flipAngle by animateFloatAsState(
        targetValue = turns * FLIP_DEGREES,
        animationSpec = tween(durationMillis = FLIP_DURATION_MS, easing = EaseInOut),
        label = "cardFlip",
    )
    val shownAngle = angle + flipAngle
    var isFrontFailed by remember(frontImageUrl) { mutableStateOf(false) }
    var isBackFailed by remember(backImageUrl) { mutableStateOf(false) }
    val isShownFaceFailed = if (isBackFacing(shownAngle)) isBackFailed else isFrontFailed
    val isHoldEnabled = isInteractive && !isShownFaceFailed

    Box(
        modifier = modifier.cardGestures(
            isTapEnabled = isInteractive && backImageUrl != null,
            isHoldEnabled = isHoldEnabled,
            onTap = {
                turns++
                hapticManager.perform(TangemHapticEffect.View.SegmentTick)
                onTap()
            },
            onHold = { position, size ->
                if (!tilt.isHeld) hapticManager.perform(TangemHapticEffect.View.ContextClick)
                tilt.hold(position = position, size = size)
            },
            onHoldEnd = tilt::release,
        ),
    ) {
        TurningCard(
            shownAngle = shownAngle,
            tilt = tilt,
            cameraDistance = cameraDistance,
            frontImageUrl = frontImageUrl,
            frontPlaceholderUrl = frontPlaceholderUrl,
            backImageUrl = backImageUrl,
            onFrontAspectLoaded = onFrontAspectLoaded,
            onFrontLoadFail = { isFrontFailed = true },
            onBackLoadFail = { isBackFailed = true },
        )

        if (isHoldEnabled) {
            CardGlare(tilt = tilt, cameraDistance = cameraDistance)
        }
    }
}

@Suppress("LongParameterList")
@Composable
private fun BoxScope.TurningCard(
    shownAngle: Float,
    tilt: CardTiltState,
    cameraDistance: Float,
    frontImageUrl: String?,
    frontPlaceholderUrl: String?,
    backImageUrl: String?,
    onFrontAspectLoaded: ((Float) -> Unit)?,
    onFrontLoadFail: () -> Unit,
    onBackLoadFail: () -> Unit,
) {
    Box(
        modifier = Modifier
            .matchParentSize()
            .graphicsLayer {
                rotationX = tilt.rotationX
                rotationY = shownAngle + tilt.rotationY
                this.cameraDistance = cameraDistance
            }
            .clip(CARD_CORNER),
    ) {
        if (isBackFacing(shownAngle)) {
            CardFace(
                imageUrl = backImageUrl,
                error = CardFaceErrorUM.create(side = CardSide.Back, hasOtherSide = frontImageUrl != null),
                onLoadFail = onBackLoadFail,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { rotationY = BACK_FACE_COUNTER_ROTATION },
            )
        } else {
            CardFace(
                imageUrl = frontImageUrl,
                error = CardFaceErrorUM.create(side = CardSide.Front, hasOtherSide = backImageUrl != null),
                onLoadFail = onFrontLoadFail,
                placeholderUrl = frontPlaceholderUrl,
                onAspectLoaded = onFrontAspectLoaded,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

/** The light under the finger, tilting with the card but never turned over with it. */
@Composable
private fun BoxScope.CardGlare(tilt: CardTiltState, cameraDistance: Float) {
    Box(
        modifier = Modifier
            .matchParentSize()
            .graphicsLayer {
                rotationX = tilt.rotationX
                rotationY = tilt.rotationY
                alpha = tilt.glare
                this.cameraDistance = cameraDistance
            }
            .clip(CARD_CORNER)
            .drawBehind {
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(Color.White.copy(alpha = GLARE_PEAK_ALPHA), Color.Transparent),
                        center = tilt.touch,
                        radius = GLARE_RADIUS.toPx(),
                    ),
                )
            },
    )
}

/**
 * A face whose image is missing or still on its way shimmers in its place, unless the image at [placeholderUrl] is
 * already in the memory cache: then that one stands in until the face loads. A face that failed to load says so.
 */
@Composable
private fun CardFace(
    imageUrl: String?,
    error: CardFaceErrorUM,
    onLoadFail: () -> Unit,
    modifier: Modifier = Modifier,
    placeholderUrl: String? = null,
    onAspectLoaded: ((Float) -> Unit)? = null,
) {
    var isLoading by remember(imageUrl) { mutableStateOf(true) }
    var isFailed by remember(imageUrl) { mutableStateOf(false) }
    val context = LocalContext.current
    val request = remember(imageUrl, placeholderUrl, context) {
        ImageRequest.Builder(context)
            .data(imageUrl)
            .placeholderMemoryCacheKey(placeholderUrl?.let(MemoryCache::Key))
            .build()
    }

    Box(modifier = modifier) {
        if (imageUrl != null) {
            fun reportAspect(painter: Painter) {
                val size = painter.intrinsicSize
                if (onAspectLoaded != null && size.width > 0f && size.height > 0f) {
                    onAspectLoaded(size.height / size.width)
                }
            }

            AsyncImage(
                model = request,
                contentDescription = null,
                contentScale = ContentScale.Fit,
                onLoading = { loading ->
                    val placeholder = loading.painter
                    isLoading = placeholder == null
                    placeholder?.let(::reportAspect)
                },
                onSuccess = { success ->
                    isLoading = false
                    reportAspect(success.painter)
                },
                onError = {
                    isLoading = false
                    isFailed = true
                    onLoadFail()
                },
                modifier = Modifier.matchParentSize(),
            )
        }
        when {
            isFailed -> CardFaceError(error = error, modifier = Modifier.matchParentSize())
            imageUrl == null || isLoading -> {
                TangemShimmer(modifier = Modifier.matchParentSize(), radius = CARD_CORNER_RADIUS)
            }
        }
    }
}

@Composable
private fun CardFaceError(error: CardFaceErrorUM, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .background(color = TangemTheme.colors3.bg.transparent.primary, shape = CARD_CORNER)
            .border(width = 1.dp, color = TangemTheme.colors3.border.primary, shape = CARD_CORNER)
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        CollectiblesPackImageErrorIcon()
        Spacer(modifier = Modifier.height(12.dp))
        Text(
            text = error.message.resolveReference(),
            style = TangemTheme.typography3.caption.medium,
            color = TangemTheme.colors3.text.secondary,
            textAlign = TextAlign.Center,
        )
        error.flipHint?.let { hint ->
            Text(
                text = hint.resolveReference(),
                style = TangemTheme.typography3.caption.medium,
                color = TangemTheme.colors3.text.tertiary,
                textAlign = TextAlign.Center,
            )
        }
    }
}

/** The front face's height to width once it has loaded; null until then or without a front face. */
@Composable
internal fun rememberCardAspect(frontImageUrl: String?): Float? {
    val context = LocalContext.current
    val aspect by produceState<Float?>(initialValue = null, frontImageUrl) {
        val frontUrl = frontImageUrl ?: return@produceState
        val front = context.imageLoader.execute(ImageRequest.Builder(context).data(frontUrl).build()).drawable
        if (front != null && front.intrinsicWidth > 0 && front.intrinsicHeight > 0) {
            value = front.intrinsicHeight.toFloat() / front.intrinsicWidth
        }
    }
    return aspect
}