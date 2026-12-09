package com.tangem.features.feed.components.v2.blocks.order

import com.tangem.core.ui.ds2.shtorka.ShtorkaExpansion
import com.tangem.features.feed.components.v2.blocks.analytics.FeedProductCardsByBlockKey
import com.tangem.features.feed.components.v2.blocks.analytics.shownProductCards

/**
 * Product card block keys in session order: the fixed product order shifted to start right after the card the
 * previous session showed first, so every session leads with another card (1-2-3-4-5, then 2-3-4-5-1, …).
 * The host drops hidden cards afterwards, which skips their turn.
 *
 * @param previousFirst block key of the card the previous session showed first; `null` on the first session
 */
internal fun rotatedProductCardKeys(previousFirst: String?): List<String> {
    val keys = FeedProductCardsByBlockKey.keys.toList()
    val start = keys.indexOf(previousFirst) + 1

    return keys.drop(start) + keys.take(start)
}

/**
 * The product card the row leads with, once the user actually sees product cards (the same rule as the "Product
 * Card Shown" event); `null` while they don't.
 *
 * @param visibleBlockKeys keys of the visible blocks in row order
 * @param blockKeysOnScreen keys of the blocks in the viewport
 */
internal fun leadingProductCardOnceSeen(
    visibleBlockKeys: List<String>,
    blockKeysOnScreen: Set<String>,
    expansion: ShtorkaExpansion,
): String? {
    if (shownProductCards(blockKeysOnScreen = blockKeysOnScreen, expansion = expansion).isEmpty()) return null

    return visibleBlockKeys.firstOrNull { it in FeedProductCardsByBlockKey }
}