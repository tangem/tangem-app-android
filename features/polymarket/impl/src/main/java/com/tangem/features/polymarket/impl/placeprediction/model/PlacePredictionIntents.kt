package com.tangem.features.polymarket.impl.placeprediction.model

import com.tangem.features.polymarket.impl.placeprediction.entity.AmountPresetUM
import com.tangem.features.polymarket.impl.placeprediction.entity.PlaceButtonStyleUM
import java.math.BigDecimal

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