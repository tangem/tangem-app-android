package com.tangem.core.ui.ds2.modal

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.IntrinsicMeasurable
import androidx.compose.ui.layout.IntrinsicMeasureScope
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.LayoutModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.node.invalidateMeasurement
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.constrainWidth

private const val UNMEASURED = -1

/**
 * Publishes the child's measured height as this node's intrinsic height.
 *
 * [com.tangem.core.ui.ds2.modal.TangemModal] sizes its card from `minIntrinsicHeight`, while every size
 * animation in Compose — `SizeTransform`, `animateContentSize`, `expandVertically` — is built on
 * `LayoutModifierNodeWithPassThroughIntrinsics` and so stays invisible to that probe, which instead sees
 * `max(outgoing, incoming)` of the target composition. That maximum is why the card used to sit still for the
 * whole fade whenever a step got shorter. This node bridges the two: the measured height is published as
 * snapshot state, so reading it in the card's measure block re-measures the card on every frame of whatever
 * animation the content is running, in both directions.
 */
fun Modifier.reportMeasuredHeight(): Modifier = this then ReportMeasuredHeightElement

private object ReportMeasuredHeightElement : ModifierNodeElement<ReportMeasuredHeightNode>() {

    override fun create() = ReportMeasuredHeightNode()

    override fun update(node: ReportMeasuredHeightNode) {
        // The node carries no parameters, so there is nothing to push into it.
    }

    override fun hashCode(): Int = "reportMeasuredHeight".hashCode()

    override fun equals(other: Any?): Boolean = other === this
}

private class ReportMeasuredHeightNode : LayoutModifierNode, Modifier.Node() {

    private var reportedHeight by mutableIntStateOf(UNMEASURED)

    override fun MeasureScope.measure(measurable: Measurable, constraints: Constraints): MeasureResult {
        // Loosened so the child reports the height its own animation is currently at, rather than the height
        // the card was forced to on the previous frame.
        val placeable = measurable.measure(constraints.copy(minHeight = 0, maxHeight = Constraints.Infinity))

        if (reportedHeight != placeable.height) {
            reportedHeight = placeable.height
        }

        return layout(
            width = constraints.constrainWidth(placeable.width),
            height = constraints.constrainHeight(placeable.height),
        ) {
            placeable.placeRelative(0, 0)
        }
    }

    override fun IntrinsicMeasureScope.minIntrinsicHeight(measurable: IntrinsicMeasurable, width: Int): Int =
        reportedHeight.takeIf { it != UNMEASURED } ?: measurable.minIntrinsicHeight(width)

    override fun IntrinsicMeasureScope.maxIntrinsicHeight(measurable: IntrinsicMeasurable, width: Int): Int =
        reportedHeight.takeIf { it != UNMEASURED } ?: measurable.maxIntrinsicHeight(width)

    // Delegated on purpose: the default implementations re-run measure() with a stand-in measurable, which
    // would publish a placeholder height.
    override fun IntrinsicMeasureScope.minIntrinsicWidth(measurable: IntrinsicMeasurable, height: Int): Int =
        measurable.minIntrinsicWidth(height)

    override fun IntrinsicMeasureScope.maxIntrinsicWidth(measurable: IntrinsicMeasurable, height: Int): Int =
        measurable.maxIntrinsicWidth(height)

    override fun onDetach() {
        reportedHeight = UNMEASURED
    }
}

/**
 * Lets content that can't answer an intrinsic query at all — a Decompose `Children` stack, a lazy list, anything
 * built on `SubcomposeLayout`, which throws when asked — sit in [com.tangem.core.ui.ds2.modal.TangemModal].
 *
 * Intrinsic queries never reach the content. Without [isFullHeight] it works as [reportMeasuredHeight]: the card
 * follows the height the content measured, and reports 0 until the first measure, so the card grows to the content on
 * the next frame. With [isFullHeight] the content reports the window height, so the card opens edge-to-edge and the
 * content fills it.
 *
 * @param isFullHeight whether the card takes the full height whatever the content measures.
 */
fun Modifier.modalHeightFromMeasure(isFullHeight: Boolean = false): Modifier =
    this then ModalHeightFromMeasureElement(isFullHeight = isFullHeight)

private data class ModalHeightFromMeasureElement(
    val isFullHeight: Boolean,
) : ModifierNodeElement<ModalHeightFromMeasureNode>() {

    override fun create() = ModalHeightFromMeasureNode(isFullHeight)

    override fun update(node: ModalHeightFromMeasureNode) {
        if (node.isFullHeight == isFullHeight) return
        node.isFullHeight = isFullHeight
        node.invalidateMeasurement()
    }
}

private class ModalHeightFromMeasureNode(
    var isFullHeight: Boolean,
) : LayoutModifierNode, CompositionLocalConsumerModifierNode, Modifier.Node() {

    private var reportedHeight by mutableIntStateOf(0)

    override fun MeasureScope.measure(measurable: Measurable, constraints: Constraints): MeasureResult {
        if (isFullHeight) {
            val placeable = measurable.measure(constraints)
            return layout(placeable.width, placeable.height) { placeable.placeRelative(0, 0) }
        }

        // Loosened for the same reason as in reportMeasuredHeight: the card's height on the previous frame must not
        // become the content's.
        val placeable = measurable.measure(constraints.copy(minHeight = 0, maxHeight = Constraints.Infinity))
        if (reportedHeight != placeable.height) {
            reportedHeight = placeable.height
        }

        return layout(
            width = constraints.constrainWidth(placeable.width),
            height = constraints.constrainHeight(placeable.height),
        ) {
            placeable.placeRelative(0, 0)
        }
    }

    override fun IntrinsicMeasureScope.minIntrinsicHeight(measurable: IntrinsicMeasurable, width: Int): Int =
        intrinsicHeight()

    override fun IntrinsicMeasureScope.maxIntrinsicHeight(measurable: IntrinsicMeasurable, width: Int): Int =
        intrinsicHeight()

    override fun IntrinsicMeasureScope.minIntrinsicWidth(measurable: IntrinsicMeasurable, height: Int): Int = 0

    override fun IntrinsicMeasureScope.maxIntrinsicWidth(measurable: IntrinsicMeasurable, height: Int): Int = 0

    override fun onDetach() {
        reportedHeight = 0
    }

    private fun intrinsicHeight(): Int =
        if (isFullHeight) currentValueOf(LocalWindowInfo).containerSize.height else reportedHeight
}