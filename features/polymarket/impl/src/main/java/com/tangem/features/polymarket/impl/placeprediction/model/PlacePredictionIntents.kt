package com.tangem.features.polymarket.impl.placeprediction.model

import com.tangem.features.polymarket.impl.placeprediction.entity.AmountFractionUM
import com.tangem.features.polymarket.impl.placeprediction.entity.AmountPresetUM
import com.tangem.features.polymarket.impl.placeprediction.entity.PlaceButtonStyleUM
import java.math.BigDecimal

internal interface PlacePredictionAmountIntents {

    fun onAmountChange(value: String)

    fun onFractionClick(fraction: AmountFractionUM)

    fun onSlippageClick()

    fun onAddFundsClick()

    fun onQuoteRetryClick()

    fun onLiveMarketClick()

    fun onNextClick()

    fun onBackClick()

    fun onCloseClick()
}

internal interface PlacePredictionSummaryIntents {

    fun onFeeClick()

    fun onQuoteRetryClick()

    fun onPlaceClick(confirmedWith: PlaceButtonStyleUM)

    fun onPolymarketTermsClick()

    fun onTangemTermsClick()

    fun onBackClick()

    fun onCloseClick()
}

internal interface PlacePredictionOrderIntents {

    fun onAmountChange(value: String)

    fun onPresetClick(preset: AmountPresetUM)

    fun onMaxClick()

    fun onSlippageClick()

    fun onFeeClick()

    fun onAddFundsClick()

    fun onQuoteRetryClick()

    fun onLiveMarketClick()

    fun onPlaceClick(confirmedWith: PlaceButtonStyleUM)

    fun onPolymarketTermsClick()

    fun onTangemTermsClick()

    fun onCloseClick()

    fun onUntradableSheetDismiss()
}

internal interface PlacePredictionSlippageIntents {

    fun onSlippageValueChange(value: String)

    fun onSlippagePresetClick(percent: BigDecimal)

    fun onSlippageConfirmClick()

    fun onBackClick()
}

internal interface PlacePredictionStatusIntents {

    fun onCloseClick()

    fun onViewPositionClick()
}