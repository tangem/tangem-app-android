package com.tangem.features.foryou.impl.tokensummary.model.transformer

import com.tangem.domain.markets.CoinIndicators
import com.tangem.features.foryou.impl.entity.forYouPeriodPickerItems
import com.tangem.features.foryou.model.ForYouPeriod
import com.tangem.features.foryou.impl.tokensummary.entity.PeriodPickerUM
import com.tangem.features.foryou.impl.tokensummary.entity.TokenSummaryUm
import com.tangem.features.foryou.impl.tokensummary.model.converter.TokenSentimentConverter
import com.tangem.utils.transformer.Transformer

internal class SetTokenSentimentTransformer(
    private val coinIndicators: CoinIndicators?,
    private val periodId: String?,
    private val isOutlookStatesEnabled: Boolean,
    private val isRequestPending: Boolean = false,
    private val isPickerRequired: Boolean = false,
    private val onPeriodClick: (ForYouPeriod) -> Unit = {},
) : Transformer<TokenSummaryUm> {

    private val converter = TokenSentimentConverter(
        timeframe = ForYouPeriod.fromId(periodId).timeframe,
        isOutlookStatesEnabled = isOutlookStatesEnabled,
    )

    override fun transform(prevState: TokenSummaryUm): TokenSummaryUm {
        return prevState.copy(
            periodPicker = when {
                isPickerRequired -> PeriodPickerUM.Content(
                    forYouPeriodPickerItems(selected = ForYouPeriod.fromId(periodId), onClick = onPeriodClick),
                )
                coinIndicators?.readings?.all { it.value == null } == true -> PeriodPickerUM.Empty
                else -> prevState.periodPicker
            },
            tokenSentiment = if (coinIndicators != null) {
                converter.convert(coinIndicators)
            } else {
                converter.convertNoResponse(isRequestPending)
            },
        )
    }
}