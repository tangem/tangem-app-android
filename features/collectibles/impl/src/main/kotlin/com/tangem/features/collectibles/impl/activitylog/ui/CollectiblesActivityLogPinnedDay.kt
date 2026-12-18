package com.tangem.features.collectibles.impl.activitylog.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import com.tangem.core.ui.components.haze.hazeSourceTangem
import com.tangem.core.ui.ds2.fade.TangemFade
import com.tangem.features.collectibles.impl.activitylog.ui.state.CollectiblesActivityLogUM.ActivityItemUM
import kotlinx.collections.immutable.ImmutableList
import kotlin.math.roundToInt

/**
 * The frost under the top bar and the current day pinned below it. The frost fades in once the list scrolls and
 * drops out at once at the top, where the list's own heading takes over. The next day's heading, drawn sharp over
 * the frost, pushes the pinned one up and fades it out; the frost stays in place.
 *
 * @param items the list on screen; `null` while it is loading or failed, then only the bar's frost is drawn
 */
@Composable
internal fun CollectiblesActivityLogPinnedDay(
    items: ImmutableList<ActivityItemUM>?,
    listState: LazyListState,
    topBarHeight: Dp,
    modifier: Modifier = Modifier,
) {
    val barBottomPx = with(LocalDensity.current) { topBarHeight.toPx() }
    val pinnedIndex by remember(items, listState, barBottomPx) {
        derivedStateOf { items?.let { listState.pinnedDayIndex(items = it, barBottomPx = barBottomPx) } }
    }
    val firstDayIndex = remember(items) { items?.indexOfFirst { it is ActivityItemUM.DayHeader }?.takeIf { it >= 0 } }
    val shownIndex = pinnedIndex ?: firstDayIndex
    val pinnedDay = shownIndex?.let { index -> items?.getOrNull(index) as? ActivityItemUM.DayHeader }
    var bandHeightPx by remember { mutableIntStateOf(0) }
    val pushOffset = {
        val index = shownIndex
        if (items == null || index == null) {
            0f
        } else {
            listState.pushOffset(
                items = items,
                pinnedIndex = index,
                barBottomPx = barBottomPx,
                bandHeightPx = bandHeightPx,
            )
        }
    }
    val isContentUnderFrost by remember(listState) {
        derivedStateOf { listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 0 }
    }
    val frostAlpha = remember(isContentUnderFrost) { Animatable(initialValue = 0f) }
    LaunchedEffect(isContentUnderFrost) {
        if (isContentUnderFrost) {
            frostAlpha.animateTo(targetValue = 1f)
        }
    }

    Box(modifier = modifier.fillMaxWidth()) {
        ActivityLogFrost(
            heightPx = { if (pinnedDay == null) barBottomPx else barBottomPx + bandHeightPx },
            alpha = { frostAlpha.value },
        )

        if (pinnedDay != null) {
            DayHeading(
                title = pinnedDay.title,
                modifier = Modifier
                    .padding(top = topBarHeight)
                    .onSizeChanged { size -> bandHeightPx = size.height }
                    .graphicsLayer {
                        val offset = pushOffset()
                        translationY = offset
                        alpha = when {
                            !isContentUnderFrost -> 0f
                            bandHeightPx > 0 -> (1f + offset / bandHeightPx).coerceIn(0f, 1f)
                            else -> 1f
                        }
                    },
            )
            IncomingDay(
                items = items,
                listState = listState,
                afterIndex = shownIndex,
                topBarHeight = topBarHeight,
                bandHeightPx = bandHeightPx,
                isShown = isContentUnderFrost,
            )
        }
    }
}

@Composable
private fun ActivityLogFrost(heightPx: () -> Float, alpha: () -> Float) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .layout { measurable, constraints ->
                val height = heightPx().roundToInt().coerceAtLeast(0)
                val placeable = measurable.measure(constraints.copy(minHeight = height, maxHeight = height))
                layout(placeable.width, height) { placeable.place(x = 0, y = 0) }
            }
            .graphicsLayer { this.alpha = alpha() }
            .hazeSourceTangem(zIndex = 1f),
    ) {
        TangemFade(
            position = TangemFade.Position.Top,
            variant = TangemFade.Variant.Hard,
            blur = true,
            modifier = Modifier.fillMaxSize(),
        )
    }
}

@Suppress("LongParameterList")
@Composable
private fun IncomingDay(
    items: List<ActivityItemUM>?,
    listState: LazyListState,
    afterIndex: Int?,
    topBarHeight: Dp,
    bandHeightPx: Int,
    isShown: Boolean,
) {
    val barBottomPx = with(LocalDensity.current) { topBarHeight.toPx() }
    val incomingIndex by remember(items, listState, afterIndex, barBottomPx, bandHeightPx) {
        derivedStateOf {
            if (items == null || afterIndex == null) return@derivedStateOf null
            listState.nextDay(items = items, afterIndex = afterIndex)
                ?.takeIf { nextDay -> nextDay.top < barBottomPx + bandHeightPx }
                ?.index
        }
    }
    val incomingDay = incomingIndex?.let { index -> items?.getOrNull(index) as? ActivityItemUM.DayHeader } ?: return
    if (!isShown) return

    DayHeading(
        title = incomingDay.title,
        modifier = Modifier
            .padding(top = topBarHeight)
            .graphicsLayer {
                val top = listState.nextDay(items = items.orEmpty(), afterIndex = afterIndex ?: -1)?.top
                translationY = (top ?: barBottomPx) - barBottomPx
            },
    )
}

private class NextDay(val index: Int, val top: Float)

private fun LazyListState.nextDay(items: List<ActivityItemUM>, afterIndex: Int): NextDay? {
    val info = layoutInfo
    val item = info.visibleItemsInfo.firstOrNull { item ->
        item.index > afterIndex && items.getOrNull(item.index) is ActivityItemUM.DayHeader
    } ?: return null
    return NextDay(index = item.index, top = (item.offset - info.viewportStartOffset).toFloat())
}

private fun LazyListState.pinnedDayIndex(items: List<ActivityItemUM>, barBottomPx: Float): Int? {
    val info = layoutInfo
    val crossing = info.visibleItemsInfo.firstOrNull { item ->
        item.offset - info.viewportStartOffset + item.size > barBottomPx
    } ?: return null
    val isCrossingUnderBar = crossing.offset - info.viewportStartOffset < barBottomPx
    val lastPassedIndex = if (isCrossingUnderBar) crossing.index else crossing.index - 1
    return (lastPassedIndex downTo 0).firstOrNull { index -> items.getOrNull(index) is ActivityItemUM.DayHeader }
}

private fun LazyListState.pushOffset(
    items: List<ActivityItemUM>,
    pinnedIndex: Int,
    barBottomPx: Float,
    bandHeightPx: Int,
): Float {
    val nextDayTop = nextDay(items = items, afterIndex = pinnedIndex)?.top ?: return 0f
    return (nextDayTop - barBottomPx - bandHeightPx).coerceAtMost(0f)
}