package com.tangem.features.polymarket.impl.details

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.arkivanov.decompose.extensions.compose.subscribeAsState
import com.arkivanov.essenty.lifecycle.doOnPause
import com.arkivanov.essenty.lifecycle.doOnResume
import com.tangem.core.decompose.context.AppComponentContext
import com.tangem.core.decompose.model.getOrCreateModel
import com.tangem.core.ui.decompose.ComposableContentComponent
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.features.polymarket.impl.common.analytics.PredictionsAnalytics
import com.tangem.features.polymarket.impl.details.model.PolymarketEventDetailsModel
import com.tangem.features.polymarket.impl.details.ui.PolymarketEventDetailsChart
import com.tangem.features.polymarket.impl.details.ui.PolymarketEventDetailsScreen
import com.tangem.features.polymarket.impl.navigation.PolymarketEventKind
import com.tangem.features.polymarket.impl.quickorder.polymarketQuickOrderSlot

/**
 * Event details screen, pushed onto the feature stack over the Discovery feed.
 *

 * factory — its model is resolved from the model map by [getOrCreateModel].
 *
 * An outcome tap opens the place-prediction flow as a route on the feature stack: its screens are full-screen,
 * and hosting them under a screen that is itself a stack entry would nest one flow inside another. The quick
 * order of a live event is the exception, a sheet hosted here.
 */
internal class PolymarketEventDetailsComponent(
    appComponentContext: AppComponentContext,
    params: Params,
) : ComposableContentComponent, AppComponentContext by appComponentContext {

    private val model: PolymarketEventDetailsModel = getOrCreateModel(params = params)

    private val quickOrderSlot = polymarketQuickOrderSlot(
        navigation = model.quickOrderNavigation,
        hasLiveMarket = { false },
        onLiveMarketClick = {},
    )

    init {
        lifecycle.doOnResume { model.onResume() }
        lifecycle.doOnPause { model.onPause() }
    }

    @Composable
    override fun Content(modifier: Modifier) {
        val state by model.uiState.collectAsStateWithLifecycle()
        val chartState by model.chartState.collectAsStateWithLifecycle()
        val quickOrder by quickOrderSlot.subscribeAsState()

        PolymarketEventDetailsScreen(
            state = state,
            onBackClick = model::onBackClick,
            modifier = modifier,
            chart = chartState?.let { snapshot ->
                { PolymarketEventDetailsChart(snapshot, onPeriodChange = model::onChartPeriodChange) }
            },
        )
        quickOrder.child?.instance?.BottomSheet()
    }

    /**
     * @property eventId event to show
     * @property userWalletId wallet the feature was opened for, carried into the place-prediction flow the
     *  screen starts.
     * @property marketId market preselected by the caller, e.g. by tapping an outcome on the feed card
     * @property assetId outcome preselected by the caller
     * @property kind what the caller knew of the event; `null` lets the screen move to the match screen once the
     *  loaded event turns out to be a match
     */
    data class Params(
        val eventId: String,
        val userWalletId: UserWalletId,
        val marketId: String? = null,
        val assetId: String? = null,
        val categoryLabel: String? = null,
        val kind: PolymarketEventKind? = null,
        val analyticsOrigin: PredictionsAnalytics.Origin = PredictionsAnalytics.Origin.Other,
        val analyticsEvent: PredictionsAnalytics.EventProperties = PredictionsAnalytics.EventProperties(id = eventId),
        val isAnalyticsOpenedReported: Boolean = false,
    )
}