package com.tangem.features.polymarket.impl.placeprediction.model.transformers

import com.google.common.truth.Truth.assertThat
import com.tangem.domain.polymarket.model.PredictionOrderSide
import com.tangem.domain.polymarket.model.PredictionQuoteStatus
import com.tangem.features.polymarket.impl.placeprediction.entity.PlacePredictionUM
import com.tangem.features.polymarket.impl.placeprediction.entity.PriceErrorUM
import com.tangem.features.polymarket.impl.placeprediction.entity.QuoteErrorUM
import com.tangem.features.polymarket.impl.placeprediction.entity.QuoteUM
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class SetAmountTransformerTest {

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN a dashed header price WHEN amount changed THEN only a quote's dash over a known price clears`(
        model: DashModel,
    ) {
        // Arrange
        val initial = PlacePredictionUM.initial(side = PredictionOrderSide.BUY)
        val state = initial.copy(
            market = initial.market.copy(outcomePrice = model.outcomePrice, isPriceUnavailable = true),
            quote = model.quote,
            priceError = model.priceError,
        )

        // Act
        val actual = SetAmountTransformer(value = "12").transform(state)

        // Assert
        assertThat(actual.market.isPriceUnavailable).isEqualTo(model.isDashExpected)
        assertThat(actual.market.outcomePrice).isEqualTo(model.outcomePrice)
    }

    internal data class DashModel(
        val quote: QuoteUM,
        val outcomePrice: String? = "61¢",
        val priceError: PriceErrorUM? = null,
        val isDashExpected: Boolean,
    )

    private fun provideTestModels() = listOf(
        DashModel(quote = QuoteUM.Error(QuoteErrorUM.Network), isDashExpected = false),
        DashModel(
            quote = QuoteUM.Unavailable(PredictionQuoteStatus.INSUFFICIENT_LIQUIDITY),
            isDashExpected = false,
        ),
        DashModel(quote = QuoteUM.Error(QuoteErrorUM.Network), outcomePrice = null, isDashExpected = true),
        DashModel(
            quote = QuoteUM.Error(QuoteErrorUM.Network),
            priceError = PriceErrorUM.MarketClosed,
            isDashExpected = true,
        ),
        DashModel(quote = QuoteUM.Loading, isDashExpected = true),
        DashModel(quote = QuoteUM.Empty, isDashExpected = true),
        DashModel(quote = QuoteUM.Unavailable(PredictionQuoteStatus.MARKET_CLOSED), isDashExpected = true),
    )
}