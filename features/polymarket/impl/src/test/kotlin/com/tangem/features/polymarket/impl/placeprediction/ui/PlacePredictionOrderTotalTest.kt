package com.tangem.features.polymarket.impl.placeprediction.ui

import com.google.common.truth.Truth.assertThat
import com.tangem.domain.polymarket.model.PredictionOrderSide
import com.tangem.domain.polymarket.model.PredictionQuoteStatus
import com.tangem.features.polymarket.impl.placeprediction.entity.OrderSideUM
import com.tangem.features.polymarket.impl.placeprediction.entity.PlacePredictionUM
import com.tangem.features.polymarket.impl.placeprediction.entity.QuoteUM
import com.tangem.features.polymarket.impl.placeprediction.entity.SellPositionUM
import com.tangem.features.polymarket.impl.placeprediction.entity.SharesProceedsUM
import com.tangem.features.polymarket.impl.placeprediction.entity.SignableQuoteUM
import com.tangem.utils.StringsSigns.DASH_SIGN
import io.mockk.mockk
import org.junit.jupiter.api.Test
import java.math.BigDecimal

internal class PlacePredictionOrderTotalTest {

    @Test
    fun `GIVEN sell while position is loading WHEN total read THEN total is loading and non-null`() {
        // Arrange
        val state = PlacePredictionUM.initial(side = PredictionOrderSide.SELL)

        // Act
        val isLoading = state.isTotalLoading()
        val total = state.totalText()

        // Assert
        assertThat(isLoading).isTrue()
        assertThat(total).isEqualTo(DASH_SIGN)
    }

    @Test
    fun `GIVEN sell with unreadable position WHEN total read THEN total is hidden and not loading`() {
        // Arrange
        val state = PlacePredictionUM.initial(side = PredictionOrderSide.SELL).copy(
            order = OrderSideUM.Sell(
                position = SellPositionUM.Unreadable,
                proceeds = SharesProceedsUM.Unavailable,
                balance = null,
            ),
        )

        // Act
        val isLoading = state.isTotalLoading()
        val total = state.totalText()

        // Assert
        assertThat(isLoading).isFalse()
        assertThat(total).isNull()
    }

    @Test
    fun `GIVEN buy with empty amount WHEN total read THEN total is hidden and not loading`() {
        // Arrange
        val state = PlacePredictionUM.initial(side = PredictionOrderSide.BUY)

        // Act
        val isLoading = state.isTotalLoading()
        val total = state.totalText()

        // Assert
        assertThat(isLoading).isFalse()
        assertThat(total).isNull()
    }

    @Test
    fun `GIVEN priced sell WHEN total read THEN formatted total is returned and not loading`() {
        // Arrange
        val state = PlacePredictionUM.initial(side = PredictionOrderSide.SELL).copy(
            order = OrderSideUM.Sell(
                position = SellPositionUM.Held(available = BigDecimal("10")),
                proceeds = SharesProceedsUM.Content(expected = BigDecimal("8.50")),
                balance = null,
            ),
            amountValue = "10",
            quote = QuoteUM.Content(
                status = PredictionQuoteStatus.FULL,
                expected = BigDecimal("8.50"),
                feeTotal = BigDecimal("0.10"),
                total = BigDecimal("8.40"),
                signable = SignableQuoteUM(quote = mockk(relaxed = true), request = mockk(), receivedAtMillis = 0),
            ),
        )

        // Act
        val isLoading = state.isTotalLoading()
        val total = state.totalText()

        // Assert
        assertThat(isLoading).isFalse()
        assertThat(total).isEqualTo("$8.40")
    }
}