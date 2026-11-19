package com.tangem.features.polymarket.impl.common.feed.model.converter

import com.tangem.core.res.R
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.stringReference
import com.tangem.core.ui.extensions.wrappedList
import com.tangem.domain.polymarket.PolymarketServerClock
import com.tangem.domain.polymarket.model.PolymarketCryptoWindow
import com.tangem.domain.polymarket.model.PolymarketCryptoWindowPhase
import com.tangem.domain.polymarket.model.PolymarketEvent
import com.tangem.domain.polymarket.model.PolymarketLiveQuote
import com.tangem.features.polymarket.impl.common.buyPrice
import com.tangem.features.polymarket.impl.common.feed.ui.state.PolymarketCryptoWindowUM
import com.tangem.features.polymarket.impl.common.feed.ui.state.PolymarketOutcomeUM
import com.tangem.features.polymarket.impl.common.formatPolymarketCountdown
import com.tangem.features.polymarket.impl.common.formatPolymarketPrice
import com.tangem.features.polymarket.impl.crypto.model.PolymarketCryptoPriceFormat
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList
import java.math.BigDecimal
import java.util.concurrent.ConcurrentHashMap
import kotlin.time.Duration.Companion.milliseconds

/**
 * Converts the window of a crypto Up/Down event into what its feed card shows at the moment of the conversion.
 *
 * @property clock the backend's clock; read at a tap as well: a card drawn a moment ago can still offer a window
 * that has just closed
 * @property onOutcomeClick called with the event id, the market id and the outcome asset id
 */
internal class PolymarketCryptoWindowUMConverter(
    private val clock: PolymarketServerClock,
    private val onOutcomeClick: (eventId: String, marketId: String, assetId: String) -> Unit,
) {

    /** A refresh can come without the price the window started from; the card keeps the one it has shown. */
    private val shownPricesToBeat = ConcurrentHashMap<String, BigDecimal>()

    fun convert(
        event: PolymarketEvent,
        window: PolymarketCryptoWindow,
        quotes: Map<String, PolymarketLiveQuote>,
    ): PolymarketCryptoWindowUM {
        val nowMillis = clock.nowMillis()
        val phase = window.phaseAt(nowMillis)
        return PolymarketCryptoWindowUM(
            priceToBeat = convertPriceToBeat(event.id, window),
            isLive = phase == PolymarketCryptoWindowPhase.LIVE,
            countdown = convertCountdown(window, phase, nowMillis),
            outcomes = convertOutcomes(
                event = event,
                window = window,
                isOpen = phase != PolymarketCryptoWindowPhase.ENDED,
                quotes = quotes.takeIf { phase == PolymarketCryptoWindowPhase.LIVE }.orEmpty(),
            ),
        )
    }

    private fun convertPriceToBeat(eventId: String, window: PolymarketCryptoWindow): TextReference? {
        window.priceToBeat?.let { shownPricesToBeat[eventId] = it }
        val price = shownPricesToBeat[eventId] ?: return null
        val formatted = PolymarketCryptoPriceFormat.format(price, PolymarketCryptoPriceFormat.fractionDigits(price))
        return resourceReference(R.string.prediction_crypto_price_to_beat_value, wrappedList(formatted))
    }

    private fun convertCountdown(
        window: PolymarketCryptoWindow,
        phase: PolymarketCryptoWindowPhase,
        nowMillis: Long,
    ): TextReference? = when (phase) {
        PolymarketCryptoWindowPhase.UPCOMING -> resourceReference(
            R.string.prediction_crypto_starts_in,
            wrappedList(formatPolymarketCountdown((window.start.toEpochMilli() - nowMillis).milliseconds)),
        )
        PolymarketCryptoWindowPhase.LIVE -> resourceReference(
            R.string.prediction_crypto_time_left,
            wrappedList(formatPolymarketCountdown((window.end.toEpochMilli() - nowMillis).milliseconds)),
        )
        PolymarketCryptoWindowPhase.ENDED -> null
    }

    private fun convertOutcomes(
        event: PolymarketEvent,
        window: PolymarketCryptoWindow,
        isOpen: Boolean,
        quotes: Map<String, PolymarketLiveQuote>,
    ): ImmutableList<PolymarketOutcomeUM> {
        val market = event.markets.firstOrNull() ?: return emptyList<PolymarketOutcomeUM>().toImmutableList()
        val endMillis = window.end.toEpochMilli()
        return market.outcomes.map { outcome ->
            val price = quotes[outcome.assetId].buyPrice(restPrice = outcome.probability)
            PolymarketOutcomeUM(
                assetId = outcome.assetId,
                title = stringReference(outcome.title),
                price = stringReference(price.formatPolymarketPrice()),
                isEnabled = isOpen,
                onClick = { if (clock.nowMillis() < endMillis) onOutcomeClick(event.id, market.id, outcome.assetId) },
            )
        }.toImmutableList()
    }
}