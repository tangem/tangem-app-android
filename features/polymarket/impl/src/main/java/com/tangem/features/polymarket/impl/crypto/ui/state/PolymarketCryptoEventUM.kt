package com.tangem.features.polymarket.impl.crypto.ui.state

import androidx.compose.runtime.Immutable
import com.tangem.core.ui.ds2.tabnavigation.TangemTabItemUM
import com.tangem.core.ui.ds2.util.TangemPriceChange
import com.tangem.core.ui.extensions.TextReference
import com.tangem.features.polymarket.impl.common.PolymarketOutcomeAccent
import com.tangem.features.polymarket.impl.common.PolymarketResolutionSourceUM
import com.tangem.features.polymarket.impl.common.ui.cryptochart.PolymarketCryptoChart
import com.tangem.utils.time.CurrentTimeProvider
import kotlinx.collections.immutable.ImmutableList
import java.math.BigDecimal

/** State of the crypto Up/Down event screen. */
@Immutable
internal sealed interface PolymarketCryptoEventUM {

    data object Loading : PolymarketCryptoEventUM

    data object Error : PolymarketCryptoEventUM

    /**
     * @property isLive the shown window is running
     * @property isEnded the shown window is over: the right-hand price is the final one and the tabs are dimmed
     * @property countdown time to the start or to the end of the shown window; absent once it has ended
     * @property iconUrl the event's picture, shown in the bar that appears on scroll
     * @property priceMove how far the right-hand price is from the price to beat, as a price without a sign
     * @property isPriceMoveBelowTitle the prices are too long for the move to stand next to its title
     * @property tabs the windows of the series, the same list while they and the choice are the same; empty
     *  hides the row
     */
    data class Content(
        val title: TextReference,
        val iconUrl: String?,
        val categoryLabel: TextReference?,
        val isLive: Boolean,
        val isEnded: Boolean,
        val countdown: TextReference?,
        val priceToBeat: PolymarketCryptoPriceUM,
        val currentPrice: PolymarketCryptoPriceUM,
        val priceMove: TangemPriceChange.State?,
        val isPriceMoveBelowTitle: Boolean,
        val body: PolymarketCryptoBodyUM,
        val tabs: ImmutableList<TangemTabItemUM>,
        val footer: PolymarketCryptoFooterUM,
        val description: TextReference?,
        val isDescriptionExpanded: Boolean,
        val resolutionDate: TextReference,
        val marketOpenedDate: TextReference,
        val resolutionSource: PolymarketResolutionSourceUM?,
    ) : PolymarketCryptoEventUM
}

@Immutable
internal sealed interface PolymarketCryptoPriceUM {

    data object Loading : PolymarketCryptoPriceUM

    /** A formatted price, or a dash when there is none. */
    data class Value(val text: TextReference) : PolymarketCryptoPriceUM

    /** Words in place of a price that does not exist yet, e.g. "Starts at 14:05". */
    data class Note(val text: TextReference) : PolymarketCryptoPriceUM
}

/** What stands between the prices and the window tabs. */
@Immutable
internal sealed interface PolymarketCryptoBodyUM {

    /** There is no live price and nothing has been drawn: the place stays empty. */
    data object None : PolymarketCryptoBodyUM

    /**
     * @property chartId changes when the chart has to start over instead of moving on from what it shows
     * @property points the coin's prices, oldest first; the same list instance as long as nothing changed
     * @property targetLabel the complete caption of the price-to-beat line, price included
     * @property freezeAtMillis the moment the chart stops at, for a window that has ended
     * @property minimumPriceSpan the least price difference the chart's scale spreads over its height
     */
    data class Chart(
        val chartId: String,
        val points: ImmutableList<PolymarketCryptoChart.Point>,
        val targetPrice: Double?,
        val targetLabel: TextReference,
        val freezeAtMillis: Long?,
        val minimumPriceSpan: Double,
    ) : PolymarketCryptoBodyUM

    /** The window ended with no chart on screen, so its result takes the chart's place. */
    data class Result(val result: PolymarketCryptoResultUM) : PolymarketCryptoBodyUM
}

/** @property accent colour of the winning outcome; absent while the winner is being determined */
@Immutable
internal data class PolymarketCryptoResultUM(val title: TextReference, val accent: PolymarketOutcomeAccent?)

/**
 * @property result the result in words, for an ended window whose chart is still on screen
 * @property outcomes Up and Down; empty once the window has ended
 */
@Immutable
internal data class PolymarketCryptoFooterUM(
    val result: TextReference?,
    val liveLink: LiveLink,
    val outcomes: ImmutableList<PolymarketCryptoOutcomeUM>,
) {

    val isEmpty: Boolean get() = result == null && liveLink == LiveLink.Hidden && outcomes.isEmpty()

    /** The way to the window that is live now. */
    enum class LiveLink { Hidden, Shown, Loading }
}

/**
 * @property price share price of the outcome, e.g. "53¢", or a dash when unknown
 * @property isEnabled the outcome has something to offer and its menu is not open
 * @property hasPrediction the user holds shares of the outcome, or an order for it is being confirmed
 * @property quickBet what the menu of the outcome offers; present while the menu is open
 */
@Immutable
internal data class PolymarketCryptoOutcomeUM(
    val assetId: String,
    val title: TextReference,
    val price: TextReference,
    val accent: PolymarketOutcomeAccent,
    val isEnabled: Boolean,
    val hasPrediction: Boolean = false,
    val quickBet: ImmutableList<PolymarketCryptoQuickBetUM>? = null,
)

/**
 * @property caption what the choice brings, e.g. "Win $20.00"; absent when it cannot be told
 * @property isEnabled false for a row that cannot be chosen yet, e.g. while an order is being confirmed
 */
@Immutable
internal data class PolymarketCryptoQuickBetUM(
    val action: Action,
    val title: TextReference,
    val caption: TextReference? = null,
    val isEnabled: Boolean = true,
) {

    sealed interface Action {

        /** @property amount the stake; without one it is left to be entered */
        data class Buy(val amount: BigDecimal?) : Action

        data object CashOut : Action
    }
}

/**
 * What the price chart needs besides its data: the clock it runs on and the way it writes prices and times.
 * One instance serves the screen for as long as it lives: the chart starts over when its clock is replaced.
 */
@Immutable
internal class PolymarketCryptoChartSetup(
    val timeProvider: CurrentTimeProvider,
    val formatPrice: (Double, Int) -> String,
    val formatTime: (Long) -> String,
)