package com.tangem.features.polymarket.impl.soccer.model

import com.tangem.core.ui.ds2.tabnavigation.TangemTabItemUM
import com.tangem.core.ui.extensions.stringReference
import com.tangem.domain.polymarket.model.PolymarketSoccerEvent
import com.tangem.domain.polymarket.model.PolymarketSoccerTab
import com.tangem.domain.polymarket.model.PolymarketSportsState
import com.tangem.features.polymarket.impl.common.PolymarketEventFormatting
import com.tangem.features.polymarket.impl.common.formatPolymarketVolume
import com.tangem.features.polymarket.impl.common.positions.PolymarketHeldOutcomes
import com.tangem.features.polymarket.impl.common.toResolutionSourceUM
import com.tangem.features.polymarket.impl.soccer.ui.state.PolymarketSoccerUM
import kotlinx.collections.immutable.toImmutableList
import java.time.ZoneId

internal class PolymarketSoccerConverter(private val onTabClick: (PolymarketSoccerTab.Key) -> Unit) {
    private val cards = PolymarketSoccerCardConverter

    fun convert(
        event: PolymarketSoccerEvent,
        selection: PolymarketSoccerSelection,
        held: PolymarketHeldOutcomes = PolymarketHeldOutcomes(),
        isMyBetsEnabled: Boolean = false,
        isMyBetsShown: Boolean = false,
        game: PolymarketSportsState.Game? = null,
        zone: ZoneId = ZoneId.systemDefault(),
    ): PolymarketSoccerUM.Content {
        return PolymarketSoccerUM.Content(
            title = stringReference(event.title),
            league = stringReference(event.league.name),
            kickoff = null,
            volume = stringReference(event.volume.formatPolymarketVolume()),
            change24h = PolymarketEventFormatting.transformChange24h(event.volume, event.volume24h),
            sports = event.sportsUM(game = null),
            tabs = event.tabs.map { tab ->
                TangemTabItemUM.Content(
                    id = tab.key.value,
                    label = PolymarketMatchTitles.tab(tab.key),
                    isSelected = tab.key == selection.tab,
                    onClick = { onTabClick(tab.key) },
                )
            }.toImmutableList(),
            cards = event.tabs.find { it.key == selection.tab }?.let { tab ->
                tab.cards.mapNotNull { card ->
                    cards.convert(
                        event = event,
                        tab = tab.key,
                        card = card,
                        selectedMarketId = selection.positions[card.id(tab.key)],
                        held = held,
                    )
                }
            }.orEmpty().distinctBy { it.id }.toImmutableList(),
            description = event.description.takeIf(String::isNotBlank)?.let(::stringReference),
            isDescriptionExpanded = false,
            resolutionDate = stringReference(PolymarketEventFormatting.formatEasternDate(event.endDate)),
            marketOpenedDate = stringReference(PolymarketEventFormatting.formatEasternDate(event.startDate)),
            resolutionSource = event.resolutionSource.toResolutionSourceUM(),
            myBets = if (isMyBetsEnabled) {
                PolymarketSoccerMyBets.convert(event, held)?.copy(isSheetShown = isMyBetsShown)
            } else {
                null
            },
        ).withGame(event = event, game = game, zone = zone)
    }
}