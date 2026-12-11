package com.tangem.features.polymarket.impl.soccer.model

import com.tangem.core.res.R
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.combinedReference
import com.tangem.core.ui.extensions.pluralReference
import com.tangem.core.ui.extensions.stringReference
import com.tangem.core.ui.extensions.wrappedList
import com.tangem.domain.polymarket.model.PolymarketSoccerEvent
import com.tangem.domain.polymarket.model.PolymarketSoccerTab
import com.tangem.features.polymarket.impl.common.positions.PolymarketHeldOutcomes
import com.tangem.features.polymarket.impl.soccer.ui.state.PolymarketSoccerUM
import kotlinx.collections.immutable.toImmutableList

internal object PolymarketSoccerMyBets {
    fun convert(event: PolymarketSoccerEvent, held: PolymarketHeldOutcomes): PolymarketSoccerUM.MyBets? {
        val shownAssetIds = mutableSetOf<String>()
        val groups = event.tabs.flatMap { tab ->
            tab.cards.mapNotNull { card ->
                val cardTitle = PolymarketSoccerCardConverter.title(event, card) ?: return@mapNotNull null
                val bets = PolymarketSoccerCardConverter.bets(card, held).filter { shownAssetIds.add(it.assetId) }
                if (bets.isEmpty()) return@mapNotNull null
                PolymarketSoccerUM.MyBets.Group(
                    id = card.id(tab.key),
                    title = title(tab.key, cardTitle),
                    bets = bets.toImmutableList(),
                )
            }
        }
        val count = groups.sumOf { it.bets.size }
        if (count == 0) return null
        return PolymarketSoccerUM.MyBets(
            groups = groups.toImmutableList(),
            buttonText = pluralReference(R.plurals.prediction_match_see_my_positions, count, wrappedList(count)),
            isSheetShown = false,
        )
    }

    private fun title(tab: PolymarketSoccerTab.Key, cardTitle: TextReference): TextReference = when (tab) {
        PolymarketSoccerTab.Key.FIRST_HALF, PolymarketSoccerTab.Key.SECOND_HALF ->
            combinedReference(PolymarketMatchTitles.tab(tab), stringReference(" · "), cardTitle)
        PolymarketSoccerTab.Key.GAME_LINES, PolymarketSoccerTab.Key.EXACT_SCORE, PolymarketSoccerTab.Key.TEAM_TOTALS,
        PolymarketSoccerTab.Key.EXACT_MARGIN, PolymarketSoccerTab.Key.GAME_PROPS,
        -> cardTitle
    }
}