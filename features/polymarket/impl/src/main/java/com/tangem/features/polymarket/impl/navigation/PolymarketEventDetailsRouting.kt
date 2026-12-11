package com.tangem.features.polymarket.impl.navigation

import com.tangem.core.decompose.context.AppComponentContext
import com.tangem.core.ui.decompose.ComposableContentComponent
import com.tangem.domain.polymarket.model.PolymarketEvent
import com.tangem.domain.polymarket.model.PolymarketMatchSport
import com.tangem.features.polymarket.api.PolymarketFeatureToggles
import com.tangem.features.polymarket.impl.crypto.PolymarketCryptoEventComponent
import com.tangem.features.polymarket.impl.details.PolymarketEventDetailsComponent
import com.tangem.features.polymarket.impl.soccer.PolymarketSoccerComponent

private const val MATCH_TEAMS_COUNT = 2

/** Which screen an event belongs on, as far as the event itself tells. */
internal sealed interface PolymarketEventKind {
    data object Event : PolymarketEventKind

    data class Match(val sport: PolymarketMatchSport) : PolymarketEventKind
}

internal val PolymarketEvent.kind: PolymarketEventKind
    get() {
        val sport = PolymarketMatchSport.entries.find { it.value == eventType }
        return if (sport != null && teams?.size == MATCH_TEAMS_COUNT) {
            PolymarketEventKind.Match(sport)
        } else {
            PolymarketEventKind.Event
        }
    }

internal val PolymarketEvent.isSoccerMatch: Boolean
    get() = (kind as? PolymarketEventKind.Match)?.sport == PolymarketMatchSport.SOCCER

internal fun PolymarketFeatureToggles.isMatchScreenEnabled(sport: PolymarketMatchSport): Boolean = when (sport) {
    PolymarketMatchSport.SOCCER -> isPolymarketSoccerMatchEnabled
    PolymarketMatchSport.AMERICAN_FOOTBALL -> isPolymarketAmericanFootballMatchEnabled
}

internal fun PolymarketRoute.EventDetails.createEventDetailsComponent(
    context: AppComponentContext,
    toggles: PolymarketFeatureToggles,
): ComposableContentComponent {
    val match = kind as? PolymarketEventKind.Match
    return when {
        toggles.isPolymarketCryptoUpDownEnabled && isCryptoUpDown -> PolymarketCryptoEventComponent(
            context,
            PolymarketCryptoEventComponent.Params(
                eventId = eventId,
                userWalletId = userWalletId,
                categoryLabel = categoryLabel,
                analyticsOrigin = analyticsOrigin,
                analyticsEvent = analyticsEvent,
                isAnalyticsOpenedReported = isAnalyticsOpenedReported,
            ),
        )
        match != null && toggles.isMatchScreenEnabled(match.sport) -> PolymarketSoccerComponent(
            context,
            PolymarketSoccerComponent.Params(
                eventId = eventId,
                userWalletId = userWalletId,
                sport = match.sport,
                analyticsOrigin = analyticsOrigin,
                analyticsEvent = analyticsEvent.copy(
                    type = analyticsEvent.type?.takeIf(String::isNotBlank) ?: match.sport.value,
                ),
                isAnalyticsOpenedReported = isAnalyticsOpenedReported,
            ),
        )
        else -> PolymarketEventDetailsComponent(
            context,
            PolymarketEventDetailsComponent.Params(
                eventId = eventId,
                userWalletId = userWalletId,
                marketId = marketId,
                assetId = assetId,
                categoryLabel = categoryLabel,
                kind = kind,
                analyticsOrigin = analyticsOrigin,
                analyticsEvent = analyticsEvent,
                isAnalyticsOpenedReported = isAnalyticsOpenedReported,
            ),
        )
    }
}