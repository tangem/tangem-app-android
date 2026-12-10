package com.tangem.features.polymarket.impl.navigation

import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.core.navigation.Route
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.polymarket.model.PolymarketCategory
import com.tangem.domain.polymarket.model.PolymarketMarket
import com.tangem.domain.polymarket.model.PolymarketPositionId
import com.tangem.domain.polymarket.model.PolymarketPosition
import com.tangem.domain.polymarket.model.PolymarketPositionsTab
import com.tangem.features.polymarket.impl.common.PolymarketOutcomePresentation
import com.tangem.features.polymarket.impl.common.analytics.PredictionsAnalytics
import com.tangem.features.polymarket.impl.fasttrading.PolymarketFastTradingActivationComponent

/**
 * Internal navigation routes for the Polymarket feature stack.
 *
 * Used as the `childStack` configuration inside [com.tangem.features.polymarket.impl.DefaultPolymarketComponent].
 * `serializer = null` is used in the stack, so no `@Serializable` is required here.
 */
internal sealed interface PolymarketRoute : Route {

    /** The prerequisite for the gate: a known wallet. */
    data object Entry : PolymarketRoute

    /** The entry gate, in whichever way the feature was opened. */
    sealed interface Gate : PolymarketRoute

    /**
     * The entry gate's Welcome shown before any wallet is chosen — the wallet is picked from it.
     *
     * @property source reported as the `Source` of the screen-opened event
     */
    data class Welcome(val source: AnalyticsParam.ScreensSources) : Gate

    /**
     * Entry gate for [userWalletId] — the wallet [Entry] settled, which may differ from the one the feature was
     * opened with.
     */
    data class Onboarding(val userWalletId: UserWalletId) : Gate

    /**
     * Discovery feed — reached once [Onboarding] resolves the entry decision.
     *
     * @property userWalletId the wallet the entry gate resolved, carried on the route rather than taken from
     *  the feature params because the gate may resolve a *different* wallet than the one the feature was
     *  opened with — the user can choose among several eligible wallets.
     */
    data class Main(val userWalletId: UserWalletId) : PolymarketRoute

    data object OnboardingStory : PolymarketRoute

    data class Category(
        val userWalletId: UserWalletId,
        val category: PolymarketCategory,
        val subcategoryId: Int? = null,
    ) : PolymarketRoute

    data class History(val userWalletId: UserWalletId) : PolymarketRoute

    sealed interface FastTrading : PolymarketRoute

    data class FastTradingSettings(val userWalletId: UserWalletId) : FastTrading

    data class FastTradingActivation(
        val userWalletId: UserWalletId,
        val action: PolymarketFastTradingActivationComponent.Action,
    ) : FastTrading

    sealed interface Trade : PolymarketRoute

    data class Positions(val userWalletId: UserWalletId, val initialTab: PolymarketPositionsTab) : PolymarketRoute

    data class PositionDetails(val userWalletId: UserWalletId, val positionId: PolymarketPositionId) : PolymarketRoute

    data class PositionResult(val userWalletId: UserWalletId, val position: PolymarketPosition.Open) : PolymarketRoute

    /**
     * Details of a single prediction event.
     *
     * @property eventId event to show
     * @property userWalletId the wallet this event belongs to, carried on the route rather than taken from
     *  the feature params for the same reason as [Main.userWalletId] — the entry gate may have resolved a
     *  different wallet than the one the feature was opened with.
     * @property marketId market preselected by the caller, e.g. by tapping an outcome on the feed card
     * @property assetId outcome preselected by the caller
     * @property kind what the caller knew of the event; `null` leaves it to the event screen, which moves to the
     *  match screen once the loaded event turns out to be a match
     * @property isCryptoUpDown the caller already knows the event to be a crypto Up/Down one, so its own screen
     *  opens at once; otherwise the ordinary screen finds it out when the event is loaded
     */
    data class EventDetails(
        val eventId: String,
        val userWalletId: UserWalletId,
        val marketId: String? = null,
        val assetId: String? = null,
        val categoryLabel: String? = null,
        val kind: PolymarketEventKind? = null,
        val isCryptoUpDown: Boolean = false,
        val analyticsOrigin: PredictionsAnalytics.Origin = PredictionsAnalytics.Origin.Other,
        val analyticsEvent: PredictionsAnalytics.EventProperties = PredictionsAnalytics.EventProperties(id = eventId),
        val isAnalyticsOpenedReported: Boolean = false,
    ) : PolymarketRoute

    /**
     * Place-prediction flow, a step of this stack like the screens around it.
     *
     * Carries no access mode: a route cannot know whether trading is allowed — the region is the only
     * producer of that answer, and the flow reads it itself before it lets an order be placed.
     *
     * @property market the market as the opening screen has loaded it; the flow then requests no event. A match
     *  hands over its loaded markets directly because child events and sport-specific markets (e.g. NFL spreads
     *  and totals) are absent from `GET /events/{id}`
     */
    data class PlacePrediction(
        val userWalletId: UserWalletId,
        val eventId: String,
        val marketId: String,
        val assetId: String,
        val market: PolymarketMarket? = null,
        val outcomePresentation: PolymarketOutcomePresentation? = null,
        val orderOrigin: PredictionsAnalytics.Origin =
            PredictionsAnalytics.Origin.eventDetails(PredictionsAnalytics.Category.None),
        val analyticsEvent: PredictionsAnalytics.EventProperties = PredictionsAnalytics.EventProperties(id = eventId),
    ) : Trade

    /**
     * Sell of a held position, served by the same flow as [PlacePrediction] with the side fixed to a sell.
     *
     * @property marketId the market the position's outcome belongs to — a position whose market lookup failed
     *  has none and cannot be quoted, so such a row must not build this route
     * @property closesAtMillis end of the position's crypto Up/Down window, when the screen that opens the sale
     *  has read it: the sale then has its deadline before it asks for the first price
     * @property shouldReturnToMainOnFullClose whether closing the entire position should pop to [Main] instead of
     *  returning to the caller (used by [PositionDetails], which no longer has a position to show)
     */
    data class ClosePosition(
        val userWalletId: UserWalletId,
        val positionId: PolymarketPositionId,
        val marketId: String,
        val closesAtMillis: Long? = null,
        val outcomePresentation: PolymarketOutcomePresentation? = null,
        val orderOrigin: PredictionsAnalytics.Origin = PredictionsAnalytics.Origin.PositionDetails,
        val analyticsEvent: PredictionsAnalytics.EventProperties = PredictionsAnalytics.EventProperties.Empty,
        val shouldReturnToMainOnFullClose: Boolean = false,
    ) : Trade

    /**
     * Full-text search over discoverable events.
     *
     * @property userWalletId the wallet the feature runs for, carried for the same reason as
     *  [Main.userWalletId] — a tapped result opens [EventDetails], which needs it
     */
    data class Search(val userWalletId: UserWalletId) : PolymarketRoute
}

internal val List<PolymarketRoute>.settledUserWalletId: UserWalletId?
    get() = when (val root = firstOrNull()) {
        is PolymarketRoute.Onboarding -> root.userWalletId
        is PolymarketRoute.Main -> root.userWalletId
        else -> null
    }