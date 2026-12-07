package com.tangem.features.foryou.impl.tokensummary.entity

import androidx.compose.runtime.Immutable
import com.tangem.core.ui.extensions.TextReference
import com.tangem.features.foryou.impl.components.state.AiInsightUM

internal data class TokenSummaryUm(
    val header: TokenSummaryHeaderUM,
    val periodPicker: PeriodPickerUM,
    val aiInsight: AiInsightUM,
    val tokenSentiment: TokenSentimentUM,
    val bottomButton: BottomButtonUM,
    val priceBlock: TokenPriceUM? = null,
    val tokenSummaryButton: TokenSummaryButtonUM? = null,
    val isCardLayout: Boolean = false,
    val onInfoClick: (TokenIndicatorUM.Loaded) -> Unit,
    val onOutlookInfoClick: () -> Unit,
    val onCloseClick: () -> Unit,
)

/** The "Go to token summary" button, shown next to the main bottom button. */
@Immutable
internal data class TokenSummaryButtonUM(val text: TextReference, val onClick: () -> Unit)