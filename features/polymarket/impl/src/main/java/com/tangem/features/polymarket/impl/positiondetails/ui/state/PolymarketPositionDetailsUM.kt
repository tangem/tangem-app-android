package com.tangem.features.polymarket.impl.positiondetails.ui.state

import androidx.compose.runtime.Immutable
import com.tangem.core.ui.components.containers.pullToRefresh.PullToRefreshConfig
import com.tangem.core.ui.ds2.badge.TangemBadge
import com.tangem.core.ui.ds2.badge.TangemBadgeUM
import com.tangem.core.ui.ds2.messagebubble.TangemMessageBubble
import com.tangem.core.ui.ds2.util.TangemPriceChange
import com.tangem.core.ui.extensions.TextReference
import com.tangem.features.polymarket.impl.common.PolymarketResolutionSourceUM

@Immutable
internal data class PolymarketPositionDetailsUM(
    val content: Content,
    val onCloseClick: () -> Unit,
    val isPhaseTwoLayout: Boolean = false,
    val pullToRefreshConfig: PullToRefreshConfig = PullToRefreshConfig(isRefreshing = false, onRefresh = {}),
    val isMarketClosedSheetShown: Boolean = false,
    val onMarketClosedSheetDismiss: () -> Unit = {},
    val isBalanceHidden: Boolean = false,
) {
    @Immutable
    sealed interface Content {
        data object Loading : Content
        data object Unavailable : Content
        data class Error(val onRetry: () -> Unit) : Content

        data class Data(
            val summary: Summary,
            val event: Event?,
            val metrics: Metrics,
            val information: Information,
            val phaseTwo: PhaseTwo? = null,
            val notice: Notice? = null,
            val onClosePositionClick: (() -> Unit)? = null,
            val onBuyMoreClick: (() -> Unit)? = null,
        ) : Content
    }

    @Immutable
    data class PhaseTwo(
        val outcomeBadgeStatus: TangemBadge.Status,
        val currentValue: CurrentValue,
        val payout: Payout?,
        val priceRange: PriceRange,
        val realizedPnl: TangemPriceChange.State?,
    )

    @Immutable
    data class CurrentValue(
        val value: TextReference,
        val pnl: TangemPriceChange.State,
    )

    @Immutable
    data class Payout(
        val value: TextReference,
        val profitAmount: TextReference?,
    )

    @Immutable
    data class PriceRange(
        val minLabel: TextReference,
        val maxLabel: TextReference,
        val bought: PriceMark,
        val now: PriceMark,
    )

    @Immutable
    data class PriceMark(
        val position: Float,
        val label: TextReference,
    )

    enum class Notice { Pending, Disputed }

    enum class Pnl { Unrealized, Realized }

    @Immutable
    data class Summary(
        val title: TextReference,
        val iconUrl: String?,
        val pnl: TangemPriceChange.State,
        val currentValue: TextReference?,
        val outcomeLabel: TextReference,
        val outcomeVariant: TangemMessageBubble.Variant,
        val payout: TextReference?,
        val result: TangemBadgeUM? = null,
    )

    @Immutable
    data class Event(
        val title: TextReference,
        val iconUrl: String?,
        val volume: TextReference?,
        val onClick: (() -> Unit)? = null,
    )

    @Immutable
    data class Metrics(
        val quantity: TextReference,
        val priceChanges: TextReference,
        val unrealizedPnl: TangemPriceChange.State,
        val realizedPnl: TextReference,
    )

    @Immutable
    data class Information(
        val invested: TextReference,
        val status: TextReference,
        val endDate: TextReference?,
        val resolutionSource: PolymarketResolutionSourceUM? = null,
        val onResolutionSourceClick: (String) -> Unit = {},
    )
}