package com.tangem.features.feed.components.v2.blocks.analytics

import com.tangem.core.ui.ds2.shtorka.ShtorkaExpansion
import com.tangem.features.feed.components.v2.blocks.CollectiblesBlockComponent
import com.tangem.features.feed.components.v2.blocks.EarnBlockComponent
import com.tangem.features.feed.components.v2.blocks.PredictionsBlockComponent
import com.tangem.features.feed.components.v2.blocks.ReferralBlockComponent
import com.tangem.features.feed.components.v2.blocks.TangemPayBlockComponent

/**
 * Which top blocks are product cards, and the card each one reports. Kept in one table rather than on
 * the blocks, so a block can't drop out of the product card events unnoticed.
 */
internal val FeedProductCardsByBlockKey: Map<String, ProductCard> = mapOf(
    TangemPayBlockComponent.KEY to ProductCard.TangemPay,
    EarnBlockComponent.KEY to ProductCard.Earn,
    PredictionsBlockComponent.KEY to ProductCard.Predict,
    CollectiblesBlockComponent.KEY to ProductCard.Collectibles,
    ReferralBlockComponent.KEY to ProductCard.ReferAFriend,
)

/** A card counts as shown while it is in the row's viewport and the sheet is open past the pill. */
internal fun shownProductCards(blockKeysOnScreen: Set<String>, expansion: ShtorkaExpansion): List<ProductCard> {
    if (expansion == ShtorkaExpansion.PILL) return emptyList()

    return FeedProductCardsByBlockKey.filterKeys { it in blockKeysOnScreen }.values.toList()
}