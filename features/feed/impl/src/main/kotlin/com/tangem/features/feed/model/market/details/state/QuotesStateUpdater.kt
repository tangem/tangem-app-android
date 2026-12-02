package com.tangem.features.feed.model.market.details.state

import com.tangem.core.ui.components.marketprice.PriceChangeType
import com.tangem.core.ui.event.consumedEvent
import com.tangem.core.ui.event.triggeredEvent
import com.tangem.core.ui.format.bigdecimal.fiat
import com.tangem.core.ui.format.bigdecimal.format
import com.tangem.core.ui.format.bigdecimal.price
import com.tangem.domain.appcurrency.model.AppCurrency
import com.tangem.domain.markets.PriceChangeInterval
import com.tangem.domain.markets.TokenMarketInfo
import com.tangem.domain.markets.TokenQuotes
import com.tangem.features.feed.model.market.details.converter.PricePerformanceConverter
import com.tangem.features.feed.model.market.details.formatter.*
import com.tangem.features.feed.ui.market.detailed.state.MarketsTokenDetailsUM
import com.tangem.utils.Provider
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import org.joda.time.DateTime
import java.math.BigDecimal

internal class QuotesStateUpdater(
    private val currentAppCurrency: Provider<AppCurrency>,
    private val state: MutableStateFlow<MarketsTokenDetailsUM>,
    private val currentQuotes: MutableStateFlow<TokenQuotes>,
    private val lastUpdatedTimestamp: MutableStateFlow<Long>,
    private val currentTokenInfo: MutableStateFlow<TokenMarketInfo?>,
    private val onPricePerformanceIntervalChanged: (PriceChangeInterval) -> Unit,
    hasPlaceholderPrice: Boolean = false,
) {
    private var isPricePlaceholder = hasPlaceholderPrice

    private val pricePerformanceConverter = PricePerformanceConverter(
        currentAppCurrency,
        onIntervalChanged = onPricePerformanceIntervalChanged,
    )

    fun onPriceKnown() {
        isPricePlaceholder = false
    }

    suspend fun updateQuotes(newQuotes: TokenQuotes) {
        // wait until marker is removed
        state.first { it.isMarkerSet.not() }

        // A screen opened without a price starts on a zero placeholder: the first load is not a price change
        val triggerPriceChangeType = resolvePriceChangeType(
            isPricePlaceholder = isPricePlaceholder,
            currentPrice = currentQuotes.value.currentPrice,
            updatedPrice = newQuotes.currentPrice,
        )
        val trigger = if (triggerPriceChangeType != PriceChangeType.NEUTRAL) {
            triggeredEvent(
                data = triggerPriceChangeType,
                onConsume = {
                    state.update { it.copy(triggerPriceChange = consumedEvent()) }
                },
            )
        } else {
            consumedEvent()
        }

        val percent = newQuotes.getPercentByInterval(interval = state.value.selectedInterval)
        val priceChangeType = percent.percentChangeType()

        currentQuotes.value = newQuotes
        isPricePlaceholder = false
        lastUpdatedTimestamp.value = DateTime.now().millis

        state.update { stateToUpdate ->
            stateToUpdate.copy(
                priceText = newQuotes.currentPrice.format {
                    fiat(
                        fiatCurrencySymbol = currentAppCurrency().symbol,
                        fiatCurrencyCode = currentAppCurrency().code,
                    ).price()
                },
                priceAnnotated = newQuotes.currentPrice.toMarketsTokenDetailsPriceAnnotated(currentAppCurrency()),
                priceChangePercentText = newQuotes.getFormattedPercentByInterval(
                    interval = stateToUpdate.selectedInterval,
                ),
                priceChangeType = priceChangeType,
                triggerPriceChange = trigger,
                dateTimeText = MarketsDateTimeFormatters.getDefaultDateTimeString(
                    stateToUpdate.selectedInterval,
                    currentTimestamp = lastUpdatedTimestamp.value,
                ),
                body = stateToUpdate.body.updatePricePerformance(newQuotes.currentPrice),
            )
        }
    }

    private fun MarketsTokenDetailsUM.Body.updatePricePerformance(price: BigDecimal): MarketsTokenDetailsUM.Body {
        val currentPricePerformance = currentTokenInfo.value?.pricePerformance ?: return this

        return if (this is MarketsTokenDetailsUM.Body.Content) {
            copy(
                infoBlocks = infoBlocks.copy(
                    pricePerformance = pricePerformanceConverter.convert(currentPricePerformance, price),
                ),
            )
        } else {
            this
        }
    }
}

internal fun resolvePriceChangeType(
    isPricePlaceholder: Boolean,
    currentPrice: BigDecimal,
    updatedPrice: BigDecimal,
): PriceChangeType = if (isPricePlaceholder) {
    PriceChangeType.NEUTRAL
} else {
    getFormattedPriceChange(currentPrice = currentPrice, updatedPrice = updatedPrice)
}