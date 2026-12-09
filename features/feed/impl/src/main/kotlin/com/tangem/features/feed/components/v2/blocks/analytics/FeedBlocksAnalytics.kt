package com.tangem.features.feed.components.v2.blocks.analytics

import androidx.compose.runtime.Stable
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.core.ui.ds2.shtorka.ShtorkaExpansion
import com.tangem.domain.wallets.analytics.WalletSettingsAnalyticEvents
import kotlinx.coroutines.flow.StateFlow

@Stable
internal class FeedBlocksAnalytics(
    private val analyticsEventHandler: AnalyticsEventHandler,
    val shtorkaExpansion: StateFlow<ShtorkaExpansion>,
) {

    fun onProductCardShown(productCard: ProductCard) {
        analyticsEventHandler.send(
            FeedBlocksAnalyticsEvent.ProductCardShown(
                productCard = productCard,
                shtorkaState = shtorkaState(),
            ),
        )
    }

    /** Reports the tap on the product card of [blockKey] before [open] navigates away from the feed. */
    fun onProductCardClick(blockKey: String, open: () -> Unit) {
        FeedProductCardsByBlockKey[blockKey]?.let { productCard ->
            analyticsEventHandler.send(
                FeedBlocksAnalyticsEvent.ProductCardClicked(
                    productCard = productCard,
                    shtorkaState = shtorkaState(),
                ),
            )
        }
        open()
    }

    fun onForYouClicked() {
        analyticsEventHandler.send(FeedBlocksAnalyticsEvent.ForYouClicked(shtorkaState = shtorkaState()))
    }

    fun onAddAccountClicked() {
        analyticsEventHandler.send(
            WalletSettingsAnalyticEvents.ButtonAddAccount(
                source = AnalyticsParam.ScreensSources.Markets,
                shtorkaState = addAccountShtorkaState(),
            ),
        )
    }

    private fun shtorkaState(): FeedBlocksAnalyticsEvent.ShtorkaState = when (shtorkaExpansion.value) {
        ShtorkaExpansion.PILL -> FeedBlocksAnalyticsEvent.ShtorkaState.Collapsed
        ShtorkaExpansion.PARTIAL -> FeedBlocksAnalyticsEvent.ShtorkaState.Half
        ShtorkaExpansion.FULL -> FeedBlocksAnalyticsEvent.ShtorkaState.Full
    }

    private fun addAccountShtorkaState(): WalletSettingsAnalyticEvents.ButtonAddAccount.ShtorkaState =
        when (shtorkaExpansion.value) {
            ShtorkaExpansion.PILL -> WalletSettingsAnalyticEvents.ButtonAddAccount.ShtorkaState.Collapsed
            ShtorkaExpansion.PARTIAL -> WalletSettingsAnalyticEvents.ButtonAddAccount.ShtorkaState.Half
            ShtorkaExpansion.FULL -> WalletSettingsAnalyticEvents.ButtonAddAccount.ShtorkaState.Full
        }
}