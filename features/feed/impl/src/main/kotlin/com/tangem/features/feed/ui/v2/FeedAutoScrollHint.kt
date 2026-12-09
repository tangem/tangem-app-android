package com.tangem.features.feed.ui.v2

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import com.tangem.features.feed.components.v2.blocks.analytics.FeedProductCardsByBlockKey
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlin.time.Duration.Companion.seconds

/** Idle time before the hint moves, and between its steps. */
private val AutoScrollHintStep = 3.seconds

/**
 * Shows the row can be swiped: after idling it steps through the product cards one by one, then returns to the
 * start and stops. Leaving [isAllowed] mid-lap stops it for good, as [use] spends the session's hint as it starts;
 * the row then snaps back to the start, unless [isTouched] — the user has the row in hand.
 *
 * @param itemKeys keys of the row's items in order (a column of small blocks is keyed by its first block)
 */
@Composable
internal fun FeedAutoScrollHint(
    listState: LazyListState,
    itemKeys: List<String>,
    isAllowed: Boolean,
    isTouched: Boolean,
    use: () -> Boolean,
) {
    // Read as the lap goes: cards that appear or hide mid-lap change the steps left, not the lap itself
    val currentItemKeys by rememberUpdatedState(itemKeys)
    val isTouchedNow by rememberUpdatedState(isTouched)

    fun canRun() = hasAutoScrollHint(currentItemKeys) && listState.canScrollForward

    LaunchedEffect(listState, isAllowed && !isTouched) {
        if (!isAllowed || isTouched) return@LaunchedEffect

        do {
            snapshotFlow { canRun() }.first { it }
            delay(AutoScrollHintStep)
        } while (!canRun())
        if (!use()) return@LaunchedEffect

        val visited = mutableSetOf<String>()
        var isLapDone = false
        try {
            var card = nextAutoScrollHintCard(itemKeys = currentItemKeys, visited = visited)
            while (card != null) {
                visited += card
                listState.animateScrollToItem(index = currentItemKeys.indexOf(card))
                delay(AutoScrollHintStep)
                card = nextAutoScrollHintCard(itemKeys = currentItemKeys, visited = visited)
            }
            if (visited.isNotEmpty()) listState.animateScrollToItem(index = 0)
            isLapDone = true
        } finally {
            if (!isLapDone && visited.isNotEmpty() && !isTouchedNow) {
                withContext(NonCancellable) { listState.scrollToItem(index = 0) }
            }
        }
    }
}

internal fun hasAutoScrollHint(itemKeys: List<String>): Boolean =
    itemKeys.count { it in FeedProductCardsByBlockKey } > 1

/**
 * The first product card past the furthest one visited that hasn't been visited yet, `null` once the lap is done.
 * The first card is never a step: the row starts on it.
 */
internal fun nextAutoScrollHintCard(itemKeys: List<String>, visited: Set<String>): String? {
    val productCards = itemKeys.filter { it in FeedProductCardsByBlockKey }
    val furthestVisited = maxOf(productCards.indexOfLast { it in visited }, 0)

    return productCards.withIndex().firstOrNull { (index, key) -> index > furthestVisited && key !in visited }?.value
}