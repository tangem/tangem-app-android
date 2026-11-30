package com.tangem.features.polymarket.impl.quickorder.model

import arrow.core.left
import arrow.core.right
import com.tangem.domain.polymarket.PolymarketLiveQuotesRepository
import com.tangem.domain.polymarket.PolymarketRepository
import com.tangem.domain.polymarket.model.PolymarketMarket
import com.tangem.domain.polymarket.model.PolymarketMarketVersion
import com.tangem.domain.polymarket.model.PolymarketBuyBook
import com.tangem.domain.polymarket.model.PolymarketLiveBuyTerms
import com.tangem.domain.polymarket.model.PredictionOrderQuoteError
import com.tangem.domain.polymarket.model.PredictionOrderQuoteRequest
import com.tangem.domain.polymarket.model.PredictionQuoteStatus
import com.tangem.domain.polymarket.usecase.GetPredictionOrderQuoteUseCase
import com.tangem.features.polymarket.impl.placeprediction.PlacePredictionComponent
import com.tangem.features.polymarket.impl.placeprediction.entity.PlacePredictionUM
import com.tangem.features.polymarket.impl.placeprediction.entity.QuoteUM
import com.tangem.features.polymarket.impl.placeprediction.entity.enteredAmount
import com.tangem.features.polymarket.impl.placeprediction.model.recomputeGate
import com.tangem.features.polymarket.impl.placeprediction.model.transformers.SetOutcomePriceTransformer
import com.tangem.features.polymarket.impl.placeprediction.model.transformers.SetQuoteResultTransformer
import com.tangem.utils.time.CurrentTimeProvider
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.math.BigDecimal
import javax.inject.Inject

/** Scoped to one quick order. Only market terms survive a pause; each subscription starts with a fresh book. */
internal class PolymarketQuickBuyPricing @Inject constructor(
    private val repository: PolymarketRepository,
    private val liveQuotes: PolymarketLiveQuotesRepository,
    private val getQuote: GetPredictionOrderQuoteUseCase,
    private val clock: CurrentTimeProvider,
) {
    private var cachedTerms: PolymarketLiveBuyTerms? = null
    private var discardedTick: BigDecimal? = null

    suspend fun follow(
        params: PlacePredictionComponent.Params.Buy,
        assetId: String,
        market: PolymarketMarket,
        ui: MutableStateFlow<PlacePredictionUM>,
        onUnauthorized: () -> Unit,
    ) = coroutineScope {
        val inputs = ui.map { Input(it.enteredAmount(), it.slippage.percent) }.distinctUntilChanged()
        val terms = MutableStateFlow<Terms>(cachedTerms?.let(Terms::Ready) ?: Terms.Needed)
        val books = liveQuotes.observeBuyBook(assetId).onStart { emit(null) }
        combine(flow = inputs, flow2 = books, flow3 = terms, transform = ::Update).collect { (input, book, current) ->
            if (current != terms.value) return@collect
            if (current is Terms.Ready && shouldReload(current.value, book)) {
                cachedTerms = null
                terms.value = Terms.Needed
                ui.update { waiting(it, book, input) }
            } else {
                val request = input.amount?.let { amount ->
                    PredictionOrderQuoteRequest(
                        marketId = params.marketId,
                        assetId = assetId,
                        side = params.side,
                        amount = amount,
                        slippagePercent = input.slippage,
                    )
                }
                ui.update { state ->
                    if (input != Input(state.enteredAmount(), state.slippage.percent)) {
                        state
                    } else {
                        render(state = state, input = input, book = book, terms = current, request = request)
                    }
                }
                if (request != null && terms.value == Terms.Needed) {
                    terms.value = Terms.Loading
                    launch {
                        val loaded = load(params, market, request)
                        if (loaded is Terms.Ready) cachedTerms = loaded.value
                        terms.value = loaded
                        if (loaded is Terms.Failed && loaded.error == PredictionOrderQuoteError.WalletNotAuthorized) {
                            onUnauthorized()
                        }
                    }
                }
            }
        }
    }

    private fun shouldReload(terms: PolymarketLiveBuyTerms, book: PolymarketBuyBook?): Boolean {
        val ask = book?.bestAsk ?: return false
        if (discardedTick == terms.tickSize || ask.remainder(terms.tickSize).signum() == 0) return false
        discardedTick = terms.tickSize
        return true
    }

    private suspend fun load(
        params: PlacePredictionComponent.Params.Buy,
        market: PolymarketMarket,
        request: PredictionOrderQuoteRequest,
    ): Terms {
        val error = PredictionOrderQuoteError.Unknown(null, "Missing or unusable buy terms")
        val conditionId = market.conditionId ?: return Terms.Failed(error)
        if (market.version == PolymarketMarketVersion.UNKNOWN) return Terms.Failed(error)
        val info = repository.getClobMarketInfo(conditionId).fold({ return Terms.Failed(it) }, { it })
        val reference = request.copy(amount = maxOf(request.amount, REFERENCE_AMOUNT))
        val quote = getQuote(params.userWalletId, reference).fold({ return Terms.Failed(it) }, { it })
        if (quote.status == PredictionQuoteStatus.MARKET_CLOSED) return Terms.Closed
        if (quote.version != market.version) return Terms.Failed(error)
        return PolymarketLiveBuyTerms.from(quote, info)?.let(Terms::Ready) ?: Terms.Failed(error)
    }

    private fun render(
        state: PlacePredictionUM,
        input: Input,
        book: PolymarketBuyBook?,
        terms: Terms,
        request: PredictionOrderQuoteRequest?,
    ): PlacePredictionUM {
        if (book != null && request != null && terms is Terms.Ready) {
            val quote = terms.value.quote(book, request.amount, input.slippage)
            if (quote == null) {
                return waiting(state, book, input).copy(
                    quote = QuoteUM.Unavailable(PredictionQuoteStatus.INSUFFICIENT_LIQUIDITY),
                ).recomputeGate()
            }
            val pricedState = if (quote.isPlaceable) state else waiting(state, book, input)
            return SetQuoteResultTransformer(
                result = quote.right(),
                request = request,
                receivedAtMillis = clock.nowMillis(),
                isLiveBookQuote = true,
            ).transform(pricedState)
        }

        val waiting = waiting(state, book, input)
        return when {
            terms is Terms.Closed ->
                waiting.copy(quote = QuoteUM.Unavailable(PredictionQuoteStatus.MARKET_CLOSED)).recomputeGate()
            terms is Terms.Failed && request != null ->
                SetQuoteResultTransformer(terms.error.left(), request, clock.nowMillis()).transform(waiting)
            else -> waiting
        }
    }

    private fun waiting(state: PlacePredictionUM, book: PolymarketBuyBook?, input: Input): PlacePredictionUM {
        val updated = state.copy(
            quote = if (input.amount == null) QuoteUM.Empty else QuoteUM.Loading,
            market = state.market.copy(isPriceUnavailable = book?.bestAsk == null),
        )
        return book?.bestAsk?.let { SetOutcomePriceTransformer(it).transform(updated) } ?: updated.recomputeGate()
    }

    private data class Input(val amount: BigDecimal?, val slippage: BigDecimal)
    private data class Update(val input: Input, val book: PolymarketBuyBook?, val terms: Terms)
    private sealed interface Terms {
        data object Needed : Terms
        data object Loading : Terms
        data object Closed : Terms
        data class Failed(val error: PredictionOrderQuoteError) : Terms
        data class Ready(val value: PolymarketLiveBuyTerms) : Terms
    }

    private companion object {
        val REFERENCE_AMOUNT = BigDecimal("100")
    }
}