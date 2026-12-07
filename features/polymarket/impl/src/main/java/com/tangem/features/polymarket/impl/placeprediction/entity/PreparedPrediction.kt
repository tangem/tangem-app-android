package com.tangem.features.polymarket.impl.placeprediction.entity

import com.tangem.domain.polymarket.model.PolymarketPositionId
import com.tangem.domain.polymarket.model.PredictionOrderSide
import com.tangem.features.polymarket.impl.common.formatPolymarketPrice
import com.tangem.features.polymarket.impl.placeprediction.PlacePredictionComponent
import com.tangem.features.polymarket.impl.placeprediction.PlacePredictionRoute
import java.math.BigDecimal

/**
 * The conditions accepted on Amount, shared by the summary display and the signing request.
 *
 * @property closesAtMillis end of the order's crypto Up/Down window by the backend's clock: the order is neither
 *  signed nor sent from that moment on
 */
internal data class PreparedPrediction(
    val params: PlacePredictionComponent.Params,
    val state: PlacePredictionUM,
    val isNegRisk: Boolean,
    val positionId: PolymarketPositionId?,
    val closesAtMillis: Long?,
    val awaitLiveResolutionDateMillis: suspend () -> Long?,
) {

    val quote: SignableQuoteUM = requireNotNull((state.quote as? QuoteUM.Content)?.signable)

    init {
        require(state.isReadyToPlace)
    }
}

internal suspend fun PreparedPrediction.toStatusRoute(
    result: PlaceResultUM,
    current: PlacePredictionUM,
): PlacePredictionRoute.Status {
    val shouldReturnToMain =
        (params as? PlacePredictionComponent.Params.Sell)?.shouldReturnToMainOnFullClose == true
    return PlacePredictionRoute.Status(
        result = result,
        market = state.market.withExecutionPriceOf(result = result, side = params.side).copy(
            resolutionDateMillis = state.market.resolutionDateMillis ?: awaitLiveResolutionDateMillis(),
        ),
        side = params.side,
        userWalletId = params.userWalletId,
        positionId = positionId,
        shouldReturnToMainOnClose = shouldReturnToMain && current.closesPosition(result = result),
    )
}

internal fun PlacePredictionUM.closesPosition(result: PlaceResultUM): Boolean {
    val held = ((order as? OrderSideUM.Sell)?.position as? SellPositionUM.Held)?.available ?: return false
    val sold = when (result) {
        is PlaceResultUM.Filled -> result.shares
        is PlaceResultUM.PartiallyFilled -> result.shares
        is PlaceResultUM.NotFilled,
        is PlaceResultUM.StillProcessing,
        -> null
    } ?: return false
    return held - sold < DUST_SHARES
}

internal fun MarketHeaderUM.withExecutionPriceOf(result: PlaceResultUM, side: PredictionOrderSide): MarketHeaderUM {
    if (side != PredictionOrderSide.SELL) return this
    val executionPrice = when (result) {
        is PlaceResultUM.Filled -> result.executionPrice
        is PlaceResultUM.PartiallyFilled -> result.executionPrice
        is PlaceResultUM.NotFilled,
        is PlaceResultUM.StillProcessing,
        -> null
    } ?: return copy(isPriceUnavailable = true, entryPrice = null)
    return copy(outcomePrice = executionPrice.formatPolymarketPrice(), isPriceUnavailable = false)
}

private val DUST_SHARES = BigDecimal("0.01")