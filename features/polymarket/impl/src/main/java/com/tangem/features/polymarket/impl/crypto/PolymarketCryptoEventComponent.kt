package com.tangem.features.polymarket.impl.crypto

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
import com.tangem.features.polymarket.impl.crypto.model.PolymarketCryptoEventModel
import com.tangem.features.polymarket.impl.crypto.ui.PolymarketCryptoEventScreen
import com.tangem.features.polymarket.impl.quickorder.polymarketQuickOrderSlot

internal class PolymarketCryptoEventComponent(
    appComponentContext: AppComponentContext,
    params: Params,
) : ComposableContentComponent, AppComponentContext by appComponentContext {

    private val model: PolymarketCryptoEventModel = getOrCreateModel(params)

    private val quickOrderSlot = polymarketQuickOrderSlot(
        navigation = model.quickOrderNavigation,
        hasLiveMarket = model::hasLiveMarket,
        onLiveMarketClick = model::onGoToLiveClick,
    )

    init {
        lifecycle.doOnResume { model.onResume() }
        lifecycle.doOnPause { model.onPause() }
    }

    @Composable
    override fun Content(modifier: Modifier) {
        val state by model.uiState.collectAsStateWithLifecycle()
        val quickOrder by quickOrderSlot.subscribeAsState()

        PolymarketCryptoEventScreen(
            modifier = modifier,
            state = state,
            chartSetup = model.chartSetup,
            onBackClick = model::onBackClick,
            onRetryClick = model::onRetryClick,
            onGoToLiveClick = model::onGoToLiveClick,
            onOutcomeClick = model::onOutcomeClick,
            onQuickBetClick = model::onQuickBetClick,
            onQuickBetDismiss = model::onQuickBetDismiss,
            onReadMoreClick = model::onReadMoreClick,
            onResolutionSourceClick = model::onResolutionSourceClick,
        )

        quickOrder.child?.instance?.BottomSheet()
    }

    data class Params(
        val eventId: String,
        val userWalletId: UserWalletId,
        val categoryLabel: String?,
        val analyticsOrigin: PredictionsAnalytics.Origin = PredictionsAnalytics.Origin.Other,
        val analyticsEvent: PredictionsAnalytics.EventProperties = PredictionsAnalytics.EventProperties(id = eventId),
        val isAnalyticsOpenedReported: Boolean = false,
    )
}