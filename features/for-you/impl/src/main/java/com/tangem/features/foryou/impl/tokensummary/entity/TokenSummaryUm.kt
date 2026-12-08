package com.tangem.features.foryou.impl.tokensummary.entity

import com.tangem.features.foryou.impl.components.state.AiInsightUM

internal data class TokenSummaryUm(
    val header: TokenSummaryHeaderUM,
    val periodPicker: PeriodPickerUM,
    val aiInsight: AiInsightUM,
    val tokenSentiment: TokenSentimentUM,
    val bottomButton: BottomButtonUM,
    val priceBlock: TokenPriceUM? = null,
    val isCardLayout: Boolean = false,
    val onInfoClick: (TokenIndicatorUM.Loaded) -> Unit,
    val onOutlookInfoClick: () -> Unit,
    val onCloseClick: () -> Unit,
)