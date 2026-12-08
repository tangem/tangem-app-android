package com.tangem.feature.wallet.presentation.wallet.ui.utils

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.mapSaver
import com.tangem.utils.extensions.mapNotNullValues

/**
 * Saver for [LazyListState] map, where key is page index, and value is [LazyListState] of this page.
 */
internal fun lazyListStateMapSaver(pageCount: Int): Saver<MutableMap<Int, LazyListState>, Any> {
    return mapSaver(
        save = { map ->
            map.mapKeys { it.key.toString() }
                .mapValues { listState ->
                    listState.value.firstVisibleItemIndex to listState.value.firstVisibleItemScrollOffset
                }
        },
        restore = { restoredMap ->
            @Suppress("UNCHECKED_CAST")
            val typedMap = restoredMap as? Map<String, Pair<Int, Int>> ?: return@mapSaver null

            typedMap.mapKeys { it.key.toInt() }
                .mapNotNullValues { (_, value) ->
                    val (index, offset) = value
                    LazyListState(index, offset)
                }
                .toMutableMap()
                .apply {
                    repeat(pageCount) { putIfAbsent(it, LazyListState()) }
                }
        },
    )
}