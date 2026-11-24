package com.tangem.core.ui.ds2.surface

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.graphics.Brush
import com.tangem.core.ui.res.TangemTheme

private const val MID_START_STOP = 0.4f
private const val MID_END_STOP = 0.6f

/**
 * Gradient of the design-system material stroke (`material.border`) for a flat surface that should still
 * carry the material's shine, e.g. `Modifier.border(width = 1.dp, brush = materialStrokeBrush(), shape = …)`.
 */
@Composable
@ReadOnlyComposable
fun materialStrokeBrush(): Brush {
    val materialBorder = TangemTheme.colors3.material.border
    return Brush.linearGradient(
        0f to materialBorder.start,
        MID_START_STOP to materialBorder.mid,
        MID_END_STOP to materialBorder.mid,
        1f to materialBorder.end,
    )
}