package com.tangem.tap.routing.transitions

import android.os.Build
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.spring
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import com.arkivanov.decompose.ExperimentalDecomposeApi
import com.arkivanov.decompose.extensions.compose.stack.animation.Direction
import com.tangem.core.decompose.ui.stack.animation.StackAnimationScope
import com.tangem.core.decompose.ui.stack.animation.StackAnimator
import com.tangem.core.ui.res.TangemTheme
import kotlin.math.PI
import kotlin.math.pow

/**
 * A screen that comes into focus in place over the screen it opens from: it fades in from a slight blur and scale
 * while the screen behind blurs and darkens. Going back plays the same motion in reverse.
 *
 * The focused screen is transparent: the screen it opened from stays composed under it, live and blurred.
 */
@OptIn(ExperimentalDecomposeApi::class)
internal object FocusTransition {

    fun front(): StackAnimator = FocusFrontAnimator()

    fun back(): StackAnimator = FocusBackAnimator()
}

@Suppress("MagicNumber")
@OptIn(ExperimentalDecomposeApi::class)
private class FocusFrontAnimator : StackAnimator {

    @Composable
    override fun StackAnimationScope.animate(direction: Direction): Modifier {
        val progress = animateProgress(
            direction = direction,
            openSpec = designSpring(durationSeconds = 0.45),
            closeSpec = designSpring(durationSeconds = 0.3),
        )

        return Modifier.graphicsLayer {
            val p = progress.value
            val scale = lerp(start = 1.03F, stop = 1F, fraction = p)
            scaleX = scale
            scaleY = scale
            alpha = smoothstep(edge0 = 0.1F, edge1 = 0.8F, x = p)
            blur(radiusDp = (1F - smoothstep(edge0 = 0.1F, edge1 = 1F, x = p)) * 10F)
        }
    }
}

@Suppress("MagicNumber")
@OptIn(ExperimentalDecomposeApi::class)
private class FocusBackAnimator : StackAnimator {

    @Composable
    override fun StackAnimationScope.animate(direction: Direction): Modifier {
        val progress = animateProgress(
            direction = direction,
            openSpec = designSpring(durationSeconds = 0.34),
            closeSpec = designSpring(durationSeconds = 0.36),
        )
        val scrimColor = TangemTheme.colors3.bg.primary
        // BlurEffect needs API 31; without the blur the screen behind would read through the focused screen.
        val scrimAlpha = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) 0.6F else 0.95F

        return Modifier
            .graphicsLayer { blur(radiusDp = progress.value * 22F) }
            .drawWithContent {
                drawContent()
                drawRect(color = scrimColor, alpha = progress.value * scrimAlpha)
            }
    }
}

/** How far the front screen of the transition is shown: 0 before it opens or after it closes, 1 when it is open. */
@OptIn(ExperimentalDecomposeApi::class)
@Composable
private fun StackAnimationScope.animateProgress(
    direction: Direction,
    openSpec: SpringSpec<Float>,
    closeSpec: SpringSpec<Float>,
): State<Float> {
    val isOpening = direction == Direction.ENTER_FRONT || direction == Direction.EXIT_BACK
    return transition.animateFloat(
        transitionSpec = { if (isOpening) openSpec else closeSpec },
        label = "FocusTransition",
    ) { state ->
        val isFrontVisible = when (direction) {
            Direction.ENTER_FRONT, Direction.EXIT_FRONT -> state == EnterExitState.Visible
            Direction.ENTER_BACK, Direction.EXIT_BACK -> state != EnterExitState.Visible
        }
        if (isFrontVisible) 1F else 0F
    }
}

private fun GraphicsLayerScope.blur(radiusDp: Float) {
    if (radiusDp > 0F) {
        val radiusPx = radiusDp.dp.toPx()
        renderEffect = BlurEffect(radiusX = radiusPx, radiusY = radiusPx, edgeTreatment = TileMode.Clamp)
        clip = true
    } else {
        renderEffect = null
    }
}

private fun lerp(start: Float, stop: Float, fraction: Float): Float = start + (stop - start) * fraction

@Suppress("MagicNumber") // Hermite smoothstep: 3t² − 2t³
private fun smoothstep(edge0: Float, edge1: Float, x: Float): Float {
    val t = ((x - edge0) / (edge1 - edge0)).coerceIn(minimumValue = 0F, maximumValue = 1F)
    return t * t * (3 - 2 * t)
}

/**
 * Design specs give springs as iOS-style (duration, bounce); for a unit mass that is
 * stiffness = (2π / duration)², dampingRatio = 1 − bounce.
 */
private fun designSpring(durationSeconds: Double): SpringSpec<Float> = spring(
    dampingRatio = 1F,
    stiffness = (2 * PI / durationSeconds).pow(2).toFloat(),
    visibilityThreshold = 0.001F,
)