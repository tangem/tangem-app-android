package com.tangem.features.polymarket.impl.crypto.model

import com.google.common.truth.Truth.assertThat
import com.tangem.domain.polymarket.model.PolymarketLiveQuote
import com.tangem.domain.polymarket.model.PolymarketHeldShares
import com.tangem.domain.polymarket.model.PolymarketPositionId
import com.tangem.features.polymarket.impl.createPolymarketOutcome
import com.tangem.features.polymarket.impl.crypto.model.PolymarketCryptoQuickBetOption.Buy
import com.tangem.features.polymarket.impl.crypto.model.PolymarketCryptoQuickBetOption.CashOut
import com.tangem.features.polymarket.impl.crypto.model.PolymarketCryptoQuickBetOption.Confirming
import com.tangem.features.polymarket.impl.crypto.model.PolymarketCryptoQuickBetOption.CustomAmount
import com.tangem.features.polymarket.impl.crypto.model.PolymarketCryptoQuickBetOption.Profit
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import java.math.BigDecimal

internal class PolymarketCryptoQuickBetOptionTest {

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class Of {

        @Test
        fun `GIVEN a price and no position WHEN of THEN the four stakes with their payouts and a custom one`() {
            // Act
            val actual = PolymarketCryptoQuickBetOption.of(buyPrice = BigDecimal("0.5"), bestBid = null, position = null)

            // Assert
            assertThat(actual.payouts()).containsExactly(
                "20" to "40",
                "100" to "200",
                "500" to "1000",
                "1000" to "2000",
            ).inOrder()
            assertThat(actual.last()).isEqualTo(CustomAmount)
            assertThat(actual).hasSize(5)
        }

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN a price that cannot pay out WHEN of THEN the stakes are offered without a payout`(price: String) {
            // Act
            val actual = PolymarketCryptoQuickBetOption.of(buyPrice = BigDecimal(price), bestBid = null, position = null)

            // Assert
            assertThat(actual.filterIsInstance<Buy>().map(Buy::payout)).containsExactly(null, null, null, null)
        }

        private fun provideTestModels() = listOf("0", "-0.1", "1", "1.2")

        @Test
        fun `GIVEN no price and no position WHEN of THEN nothing is offered`() {
            // Act
            val actual = PolymarketCryptoQuickBetOption.of(buyPrice = null, bestBid = BigDecimal("0.4"), position = null)

            // Assert
            assertThat(actual).isEmpty()
        }

        @Test
        fun `GIVEN a position and no price WHEN of THEN only cashing out is offered`() {
            // Act
            val actual = PolymarketCryptoQuickBetOption.of(
                buyPrice = null,
                bestBid = BigDecimal("0.6"),
                position = position(size = "10", avgPrice = "0.5"),
            )

            // Assert
            assertThat(actual).containsExactly(
                CashOut(
                    proceeds = BigDecimal("6.0"),
                    profit = Profit(amount = BigDecimal("1.00"), ratio = BigDecimal("0.2")),
                ),
            )
        }

        @Test
        fun `GIVEN a price and a position WHEN of THEN cashing out comes last`() {
            // Act
            val actual = PolymarketCryptoQuickBetOption.of(
                buyPrice = BigDecimal("0.5"),
                bestBid = BigDecimal("0.6"),
                position = position(size = "10", avgPrice = "0.5"),
            )

            // Assert
            assertThat(actual).hasSize(6)
            assertThat(actual.last()).isInstanceOf(CashOut::class.java)
        }

        @Test
        fun `GIVEN an order being confirmed WHEN of THEN that is told in place of cashing out`() {
            // Act
            val actual = PolymarketCryptoQuickBetOption.of(
                buyPrice = BigDecimal("0.5"),
                bestBid = BigDecimal("0.6"),
                position = position(size = "10", avgPrice = "0.5"),
                isConfirming = true,
            )

            // Assert
            assertThat(actual).hasSize(6)
            assertThat(actual.last()).isEqualTo(Confirming)
        }

        @Test
        fun `GIVEN an order being confirmed and neither a price nor a position WHEN of THEN only that is told`() {
            // Act
            val actual = PolymarketCryptoQuickBetOption.of(
                buyPrice = null,
                bestBid = null,
                position = null,
                isConfirming = true,
            )

            // Assert
            assertThat(actual).containsExactly(Confirming)
        }

        @Test
        fun `GIVEN nothing left of a position WHEN of THEN cashing out is not offered`() {
            // Act
            val actual = PolymarketCryptoQuickBetOption.of(
                buyPrice = null,
                bestBid = BigDecimal("0.6"),
                position = position(size = "0", avgPrice = "0.5"),
            )

            // Assert
            assertThat(actual).isEmpty()
        }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class CashingOut {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN a position and a bid WHEN of THEN the proceeds and the profit against the cost`(model: Model) {
            // Act
            val actual = PolymarketCryptoQuickBetOption.of(
                buyPrice = null,
                bestBid = model.bestBid?.toBigDecimal(),
                position = position(size = model.size, avgPrice = model.avgPrice),
            ).single() as CashOut

            // Assert
            assertThat(actual.proceeds?.toPlainString()).isEqualTo(model.proceeds)
            assertThat(actual.profit?.amount?.toPlainString()).isEqualTo(model.profit)
            assertThat(actual.profit?.ratio?.stripTrailingZeros()?.toPlainString()).isEqualTo(model.ratio)
        }

        private fun provideTestModels() = listOf(
            Model(size = "51", avgPrice = "0.5", bestBid = "0.7", proceeds = "35.7", profit = "10.20", ratio = "0.4"),
            Model(size = "20", avgPrice = "0.8", bestBid = "0.6", proceeds = "12.0", profit = "-4.00", ratio = "-0.25"),
            Model(size = "10", avgPrice = "0.5", bestBid = "0.5", proceeds = "5.0", profit = "0.00", ratio = "0"),
            Model(size = "3", avgPrice = "0.333", bestBid = "0.335", proceeds = "1.005", profit = "0.01", ratio = "0.01001001001001001"),
            Model(size = "10", avgPrice = "0.5", bestBid = null, proceeds = null, profit = null, ratio = null),
            Model(size = "10", avgPrice = "0.5", bestBid = "0", proceeds = null, profit = null, ratio = null),
            Model(size = "10", avgPrice = "0", bestBid = "0.6", proceeds = "6.0", profit = null, ratio = null),
            Model(size = "10", avgPrice = null, bestBid = "0.6", proceeds = "6.0", profit = null, ratio = null),
        )
    }

    @Nested
    inner class OfState {

        @Test
        fun `GIVEN a live quote WHEN quickBetOptions THEN its ask prices the stakes and its bid the position`() {
            // Arrange
            val state = state(
                quotes = mapOf("up-1" to quote(bestBid = "0.4", bestAsk = "0.5")),
                positions = mapOf("up-1" to position(size = "10", avgPrice = "0.2")),
            )

            // Act
            val actual = state.quickBetOptions(assetId = "up-1")

            // Assert
            assertThat(actual.payouts().first()).isEqualTo("20" to "40")
            assertThat((actual.last() as CashOut).proceeds?.toPlainString()).isEqualTo("4.0")
        }

        @Test
        fun `GIVEN an outcome whose order is being confirmed WHEN quickBetOptions THEN only that outcome tells so`() {
            // Arrange
            val state = state(
                quotes = mapOf("up-1" to quote(bestBid = "0.4", bestAsk = "0.5")),
                positions = mapOf("up-1" to position(size = "10", avgPrice = "0.2")),
                confirming = setOf("up-1"),
            )

            // Act
            val confirming = state.quickBetOptions(assetId = "up-1")
            val other = state.quickBetOptions(assetId = "down-1")

            // Assert
            assertThat(confirming.last()).isEqualTo(Confirming)
            assertThat(other).doesNotContain(Confirming)
        }

        @Test
        fun `GIVEN no live quote WHEN quickBetOptions THEN the event's price sets the stakes and nothing the position`() {
            // Arrange
            val state = state(
                quotes = mapOf("up-1" to quote(bestBid = "0.4", bestAsk = "0.5", status = PolymarketLiveQuote.Status.STALE)),
                positions = mapOf("up-1" to position(size = "10", avgPrice = "0.2")),
            )

            // Act
            val actual = state.quickBetOptions(assetId = "up-1")

            // Assert
            assertThat(actual.payouts().first()).isEqualTo("20" to "80")
            assertThat(actual.last()).isEqualTo(CashOut(proceeds = null, profit = null))
        }

        @Test
        fun `GIVEN a live quote with no ask and no position WHEN quickBetOptions THEN nothing is offered`() {
            // Arrange
            val state = state(quotes = mapOf("up-1" to quote(bestBid = "0.4", bestAsk = null)))

            // Act
            val actual = state.quickBetOptions(assetId = "up-1")

            // Assert
            assertThat(actual).isEmpty()
        }

        @Test
        fun `GIVEN the window has ended WHEN quickBetOptions THEN nothing is offered`() {
            // Arrange
            val state = state(nowMillis = duringCryptoWindow(2))

            // Act
            val actual = state.quickBetOptions(assetId = "up-1")

            // Assert
            assertThat(actual).isEmpty()
        }

        @Test
        fun `GIVEN a market that takes no orders WHEN quickBetOptions THEN nothing is offered`() {
            // Arrange
            val state = state(isAcceptingOrders = false, positions = mapOf("up-1" to position(size = "10", avgPrice = "0.2")))

            // Act
            val actual = state.quickBetOptions(assetId = "up-1")

            // Assert
            assertThat(actual).isEmpty()
        }

        @Test
        fun `GIVEN an outcome of another window WHEN quickBetOptions THEN nothing is offered`() {
            // Act
            val actual = state().quickBetOptions(assetId = "up-2")

            // Assert
            assertThat(actual).isEmpty()
        }

        private fun state(
            nowMillis: Long = duringCryptoWindow(1),
            isAcceptingOrders: Boolean = true,
            quotes: Map<String, PolymarketLiveQuote> = emptyMap(),
            positions: Map<String, PolymarketHeldShares> = emptyMap(),
            confirming: Set<String> = emptySet(),
        ): PolymarketCryptoEventState.Content {
            val event = createCryptoEvent(
                index = 1,
                outcomes = listOf(
                    createPolymarketOutcome(assetId = "up-1", title = "Up", probability = BigDecimal("0.25")),
                    createPolymarketOutcome(assetId = "down-1", title = "Down", probability = BigDecimal("0.75")),
                ),
            )
            val shown = event.copy(markets = event.markets.map { it.copy(isAcceptingOrders = isAcceptingOrders) })
            return PolymarketCryptoEventState.Content(
                windows = requireNotNull(PolymarketCryptoWindows.of(shown)),
                nowMillis = nowMillis,
                points = emptyList(),
                isPriceUnavailable = false,
                quotes = quotes,
                positions = positions,
                confirming = confirming,
            )
        }

        private fun quote(
            bestBid: String?,
            bestAsk: String?,
            status: PolymarketLiveQuote.Status = PolymarketLiveQuote.Status.LIVE,
        ) = PolymarketLiveQuote(
            assetId = "up-1",
            bestBid = bestBid?.toBigDecimal(),
            bestAsk = bestAsk?.toBigDecimal(),
            status = status,
        )
    }

    private fun position(size: String, avgPrice: String?) = PolymarketHeldShares(
        id = PolymarketPositionId(conditionId = "condition-1", assetId = "up-1"),
        size = BigDecimal(size),
        avgPrice = avgPrice?.let(::BigDecimal),
        curPrice = null,
    )

    private fun List<PolymarketCryptoQuickBetOption>.payouts(): List<Pair<String, String?>> =
        filterIsInstance<Buy>().map { it.amount.toPlainString() to it.payout?.stripTrailingZeros()?.toPlainString() }

    data class Model(
        val size: String,
        val avgPrice: String?,
        val bestBid: String?,
        val proceeds: String?,
        val profit: String?,
        val ratio: String?,
    )
}