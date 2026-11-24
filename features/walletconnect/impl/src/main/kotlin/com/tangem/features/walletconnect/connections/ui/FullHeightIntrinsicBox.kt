package com.tangem.features.walletconnect.connections.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.IntrinsicMeasurable
import androidx.compose.ui.layout.IntrinsicMeasureScope
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasurePolicy
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Constraints

/**
 * `TangemModal` sizes its card from intrinsic height and rejects lazy lists. This box answers intrinsics itself
 * (window height, like the token receive modal), so a `LazyColumn` fits and the card opens at full height.
 */
@Composable
internal fun FullHeightIntrinsicBox(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val windowHeight = LocalWindowInfo.current.containerSize.height
    val measurePolicy = remember(windowHeight) { FullHeightIntrinsicMeasurePolicy(windowHeight) }
    Layout(content = content, modifier = modifier, measurePolicy = measurePolicy)
}

private class FullHeightIntrinsicMeasurePolicy(private val windowHeight: Int) : MeasurePolicy {

    override fun MeasureScope.measure(measurables: List<Measurable>, constraints: Constraints): MeasureResult {
        val placeables = measurables.map { it.measure(constraints) }
        val width = placeables.maxOfOrNull { it.width } ?: constraints.minWidth
        val height = placeables.maxOfOrNull { it.height } ?: constraints.minHeight
        return layout(width, height) { placeables.forEach { it.placeRelative(x = 0, y = 0) } }
    }

    override fun IntrinsicMeasureScope.minIntrinsicWidth(measurables: List<IntrinsicMeasurable>, height: Int) = 0

    override fun IntrinsicMeasureScope.maxIntrinsicWidth(measurables: List<IntrinsicMeasurable>, height: Int) = 0

    override fun IntrinsicMeasureScope.minIntrinsicHeight(measurables: List<IntrinsicMeasurable>, width: Int) =
        windowHeight

    override fun IntrinsicMeasureScope.maxIntrinsicHeight(measurables: List<IntrinsicMeasurable>, width: Int) =
        windowHeight
}