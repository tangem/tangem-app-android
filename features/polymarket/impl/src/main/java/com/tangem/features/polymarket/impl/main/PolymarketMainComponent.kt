package com.tangem.features.polymarket.impl.main

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.arkivanov.essenty.lifecycle.doOnPause
import com.arkivanov.essenty.lifecycle.doOnResume
import com.arkivanov.decompose.extensions.compose.subscribeAsState
import com.tangem.core.decompose.context.AppComponentContext
import com.tangem.core.decompose.context.child
import com.tangem.core.decompose.model.getOrCreateModel
import com.tangem.core.ui.decompose.ComposableContentComponent
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.features.polymarket.impl.common.analytics.PredictionsEntrySourceConsumer
import com.tangem.features.polymarket.impl.main.addfunds.polymarketFundingSheetSlot
import com.tangem.features.polymarket.impl.main.model.PolymarketMainModel
import com.tangem.features.polymarket.impl.main.model.PolymarketMainParams
import com.tangem.features.polymarket.impl.main.ui.PolymarketMainScreen
import com.tangem.features.polymarket.impl.quickorder.polymarketQuickOrderSlot
import com.tangem.features.tokenreceive.TokenReceiveComponent

/**
 * Discovery feed screen.
 *

 * factory — its model is resolved from the model map by [getOrCreateModel].
 *
 * @param userWalletId wallet the feature was opened for; the model reads it back out of its params container,
 *  so it must be handed over here.
 *  container, so it must be handed over here.
 */
internal class PolymarketMainComponent(
    appComponentContext: AppComponentContext,
    private val userWalletId: UserWalletId,
    private val tokenReceiveComponentFactory: TokenReceiveComponent.Factory,
    entrySourceConsumer: PredictionsEntrySourceConsumer = PredictionsEntrySourceConsumer.None,
) : ComposableContentComponent, AppComponentContext by appComponentContext {

    private val model: PolymarketMainModel = getOrCreateModel(
        params = PolymarketMainParams(
            userWalletId = userWalletId,
            entrySourceConsumer = entrySourceConsumer,
        ),
    )

    private val positionsPreview = PolymarketPositionsPreviewComponent(
        context = child(key = PolymarketPositionsPreviewComponent.KEY),
        params = PolymarketPositionsPreviewComponent.Params(
            userWalletId = userWalletId,
            blocksRefresh = model.blocksRefresh,
        ),
    )

    private val fundingSheetSlot = polymarketFundingSheetSlot(
        navigation = model.fundingSheetNavigation,
        callback = model,
        tokenReceiveComponentFactory = tokenReceiveComponentFactory,
    )

    private val quickOrderSlot = polymarketQuickOrderSlot(
        navigation = model.quickOrderNavigation,
        hasLiveMarket = { false },
        onLiveMarketClick = {},
    )

    init {
        // Both an app sent to the background and an event opened on top of the feed pause the component, and
        // neither is a moment to keep refreshing what nobody is looking at.
        lifecycle.doOnResume { model.onResume() }
        lifecycle.doOnPause { model.onPause() }
    }

    @Composable
    override fun Content(modifier: Modifier) {
        val state by model.uiState.collectAsStateWithLifecycle()
        val fundingSheet by fundingSheetSlot.subscribeAsState()
        val quickOrder by quickOrderSlot.subscribeAsState()

        PolymarketMainScreen(
            state = state,
            positions = { positionsModifier -> positionsPreview.Content(modifier = positionsModifier) },
            onBackClick = model::onBackClick,
            onSearchClick = model::onSearchClick,
            onHowItWorksClick = model::onHowItWorksClick,
            onHistoryClick = model::onHistoryClick,
            onSupportChatClick = model::onSupportChatClick,
            onFastTradingSettingsClick = model::onFastTradingSettingsClick,
            onLoadMore = model::onLoadMore,
            onVisibleEventsChange = model::onVisibleEventsChange,
            onScrollIdle = model::onScrollIdle,
            onScrollPositionRestore = model::onScrollPositionRestore,
            modifier = modifier,
        )

        fundingSheet.child?.instance?.BottomSheet()
        quickOrder.child?.instance?.BottomSheet()
    }
}