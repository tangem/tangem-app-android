package com.tangem.features.tokenreceive.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.IntrinsicMeasurable
import androidx.compose.ui.layout.IntrinsicMeasureScope
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasurePolicy
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.node.LayoutModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Constraints
import com.tangem.core.ui.ds2.modal.reportMeasuredHeight

@Composable
internal fun IntrinsicFreeBox(isFullHeight: Boolean, content: @Composable () -> Unit) {
    Layout(
        content = content,
        modifier = if (isFullHeight) Modifier.windowHeightIntrinsics() else Modifier.reportMeasuredHeight(),
        measurePolicy = IntrinsicFreeMeasurePolicy,
    )
}

@Composable
private fun Modifier.windowHeightIntrinsics(): Modifier {
    return this then WindowHeightIntrinsicsElement(height = LocalWindowInfo.current.containerSize.height)
}

private data class WindowHeightIntrinsicsElement(val height: Int) : ModifierNodeElement<WindowHeightIntrinsicsNode>() {

    override fun create() = WindowHeightIntrinsicsNode(height)

    override fun update(node: WindowHeightIntrinsicsNode) {
        node.height = height
    }
}

private class WindowHeightIntrinsicsNode(var height: Int) : LayoutModifierNode, Modifier.Node() {

    override fun MeasureScope.measure(measurable: Measurable, constraints: Constraints): MeasureResult {
        val placeable = measurable.measure(constraints)
        return layout(placeable.width, placeable.height) { placeable.placeRelative(0, 0) }
    }

    override fun IntrinsicMeasureScope.minIntrinsicHeight(measurable: IntrinsicMeasurable, width: Int): Int = height

    override fun IntrinsicMeasureScope.maxIntrinsicHeight(measurable: IntrinsicMeasurable, width: Int): Int = height
}

private object IntrinsicFreeMeasurePolicy : MeasurePolicy {

    override fun MeasureScope.measure(measurables: List<Measurable>, constraints: Constraints): MeasureResult {
        val placeables = measurables.map { it.measure(constraints) }
        val width = placeables.maxOfOrNull { it.width } ?: constraints.minWidth
        val height = placeables.maxOfOrNull { it.height } ?: constraints.minHeight
        return layout(width, height) {
            placeables.forEach { it.placeRelative(x = 0, y = 0) }
        }
    }

    override fun IntrinsicMeasureScope.minIntrinsicWidth(measurables: List<IntrinsicMeasurable>, height: Int) = 0

    override fun IntrinsicMeasureScope.maxIntrinsicWidth(measurables: List<IntrinsicMeasurable>, height: Int) = 0

    override fun IntrinsicMeasureScope.minIntrinsicHeight(measurables: List<IntrinsicMeasurable>, width: Int) = 0

    override fun IntrinsicMeasureScope.maxIntrinsicHeight(measurables: List<IntrinsicMeasurable>, width: Int) = 0
}