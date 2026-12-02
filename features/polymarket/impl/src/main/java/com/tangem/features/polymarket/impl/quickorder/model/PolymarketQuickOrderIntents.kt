package com.tangem.features.polymarket.impl.quickorder.model

import com.tangem.features.polymarket.impl.placeprediction.entity.AmountPresetUM
import com.tangem.features.polymarket.impl.placeprediction.entity.QuoteUM
import com.tangem.features.polymarket.impl.placeprediction.entity.PlaceButtonStyleUM

internal interface PolymarketQuickOrderIntents {

    fun onAmountChange(value: String)

    fun onPresetClick(preset: AmountPresetUM)

    fun onMaxClick()

    fun onSlippageClick()

    fun onFeeClick()

    fun onQuoteRetryClick()

    fun onPlaceClick(confirmedWith: PlaceButtonStyleUM, displayedQuote: QuoteUM)

    fun onLiveMarketClick()

    fun onPolymarketTermsClick()

    fun onTangemTermsClick()

    fun onCloseClick()
}