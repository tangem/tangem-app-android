@file:Suppress("MagicNumber")

package com.tangem.features.callprotection.impl.ui

import android.content.res.Configuration
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.tangem.core.ui.res.TangemTheme
import com.tangem.core.ui.res.TangemThemePreviewRedesign
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Liquid lower edge of the call protection banner: a solid lobe that gives the banner its curved bottom, and two
 * translucent ripples behind it drifting in opposite directions, so the edge never settles into a fixed shape.
 *
 * Everything is driven by one 12 s loop angle; every motion uses a whole harmonic of it, so the loop is seamless.
 * Drawn in the draw phase only — the loop never recomposes.
 *
 * @param color banner color the lobes are filled with
 * @param reveal 0..1 — how far the waves hang down; follows the banner's enter/exit
 */
@Composable
internal fun CallProtectionWaves(color: Color, reveal: () -> Float, modifier: Modifier = Modifier) {
    val loop = rememberInfiniteTransition(label = "callProtectionWaves").animateFloat(
        initialValue = 0f,
        targetValue = 2 * PI.toFloat(),
        animationSpec = infiniteRepeatable(tween(durationMillis = 12_000, easing = LinearEasing)),
        label = "callProtectionWavesLoop",
    )

    Spacer(
        modifier = modifier.drawWithCache {
            val path = Path()
            onDrawBehind { drawWaves(path = path, color = color, angle = loop.value, reveal = reveal()) }
        },
    )
}

private fun DrawScope.drawWaves(path: Path, color: Color, angle: Float, reveal: Float) {
    if (reveal <= 0f) return

    drawLobe(
        path = path,
        color = color,
        center = 0.5f + 0.24f * sin(angle),
        halfWidth = 0.30f + 0.05f * sin(2 * angle),
        depth = 1f,
        alpha = 0.40f + 0.12f * sin(angle),
        reveal = reveal,
    )
    drawLobe(
        path = path,
        color = color,
        center = 0.5f - 0.26f * sin(angle + 0.6f),
        halfWidth = 0.24f + 0.04f * cos(2 * angle),
        depth = 0.85f + 0.10f * cos(angle),
        alpha = 0.40f + 0.12f * cos(angle),
        reveal = reveal,
    )
    drawLobe(
        path = path,
        color = color,
        center = 0.5f + 0.03f * sin(angle),
        halfWidth = 0.75f,
        depth = 0.62f + 0.08f * sin(2 * angle),
        alpha = 1f,
        reveal = reveal,
    )
}

/**
 * A lobe hanging from the top edge: flat top, rounded belly — the shape of the reference Lottie's vectors.
 * [center] and [halfWidth] are fractions of the width, [depth] a fraction of the height.
 */
@Suppress("LongParameterList")
private fun DrawScope.drawLobe(
    path: Path,
    color: Color,
    center: Float,
    halfWidth: Float,
    depth: Float,
    alpha: Float,
    reveal: Float,
) {
    val centerX = center * size.width
    val halfWidthPx = halfWidth * size.width
    val bottom = depth * reveal * size.height
    // starts a pixel above the strip so no hairline shows between the banner and the waves
    val top = -1f

    path.reset()
    path.moveTo(centerX - halfWidthPx, top)
    path.cubicTo(
        x1 = centerX - halfWidthPx * 0.45f,
        y1 = top,
        x2 = centerX - halfWidthPx * 0.5f,
        y2 = bottom,
        x3 = centerX,
        y3 = bottom,
    )
    path.cubicTo(
        x1 = centerX + halfWidthPx * 0.5f,
        y1 = bottom,
        x2 = centerX + halfWidthPx * 0.45f,
        y2 = top,
        x3 = centerX + halfWidthPx,
        y3 = top,
    )
    path.close()
    drawPath(path = path, color = color, alpha = alpha)
}

@Preview(widthDp = 360)
@Preview(widthDp = 360, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun CallProtectionWavesPreview() {
    TangemThemePreviewRedesign {
        Column(modifier = Modifier.background(TangemTheme.colors3.bg.primary)) {
            Spacer(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(32.dp)
                    .background(TangemTheme.colors3.bg.status.error),
            )
            CallProtectionWaves(
                color = TangemTheme.colors3.bg.status.error,
                reveal = { 1f },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(16.dp),
            )
        }
    }
}