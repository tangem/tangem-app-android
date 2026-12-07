package com.tangem.features.polymarket.impl.placeprediction.model

import com.google.common.truth.Truth.assertThat
import com.tangem.core.ui.extensions.stringReference
import com.tangem.domain.polymarket.model.PredictionQuoteStatus
import com.tangem.features.polymarket.impl.placeprediction.entity.AmountCaptionUM
import com.tangem.features.polymarket.impl.placeprediction.entity.CollateralUM
import com.tangem.features.polymarket.impl.placeprediction.entity.MarketHeaderUM
import com.tangem.features.polymarket.impl.placeprediction.entity.PaymentAmountErrorUM
import com.tangem.features.polymarket.impl.placeprediction.entity.OrderSideUM
import com.tangem.features.polymarket.impl.placeprediction.entity.PlaceActionUM
import com.tangem.features.polymarket.impl.placeprediction.entity.PlacePredictionUM
import com.tangem.features.polymarket.impl.placeprediction.entity.PredictionNotificationUM
import com.tangem.features.polymarket.impl.placeprediction.entity.PriceErrorUM
import com.tangem.features.polymarket.impl.placeprediction.entity.QuoteErrorUM
import com.tangem.features.polymarket.impl.placeprediction.entity.QuoteUM
import com.tangem.features.polymarket.impl.placeprediction.entity.SellPositionUM
import com.tangem.features.polymarket.impl.placeprediction.entity.SharesProceedsUM
import com.tangem.features.polymarket.impl.placeprediction.entity.SignableQuoteUM
import com.tangem.features.polymarket.impl.placeprediction.entity.SlippageUM
import com.tangem.features.polymarket.impl.placeprediction.entity.SubmitUM
import com.tangem.features.polymarket.impl.placeprediction.entity.TradingPermissionUM
import com.tangem.features.polymarket.impl.placeprediction.entity.isReadyToPlace
import com.tangem.test.core.ProvideTestModels
import io.mockk.mockk
import kotlinx.collections.immutable.persistentListOf
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import java.math.BigDecimal

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class PlacePredictionNotificationsFactoryTest {

    @ParameterizedTest
    @ProvideTestModels
    fun build(model: GateModel) {
        // Arrange
        val state = createState(
            quote = model.quote,
            balance = model.balance,
            tradingPermission = model.tradingPermission,
            submit = model.submit,
        )

        // Act
        val actual = state.recomputeGate()

        // Assert
        assertThat(actual.notifications).containsExactlyElementsIn(model.expectedNotifications)
        assertThat(actual.isReadyToPlace).isEqualTo(model.expectedButtonEnabled)
    }

    internal data class GateModel(
        val quote: QuoteUM,
        val balance: BigDecimal? = BigDecimal("100"),
        val tradingPermission: TradingPermissionUM = TradingPermissionUM.Allowed,
        val submit: SubmitUM = SubmitUM.Idle,
        val expectedNotifications: List<PredictionNotificationUM>,
        val expectedButtonEnabled: Boolean,
    )

    private fun provideTestModels() = listOf(
        GateModel(
            quote = createQuote(status = PredictionQuoteStatus.FULL),
            expectedNotifications = emptyList(),
            expectedButtonEnabled = true,
        ),
        GateModel(
            quote = createQuote(status = PredictionQuoteStatus.PARTIAL),
            expectedNotifications = listOf(PredictionNotificationUM.PartialFill),
            expectedButtonEnabled = true,
        ),
        GateModel(
            quote = QuoteUM.Unavailable(status = PredictionQuoteStatus.INSUFFICIENT_LIQUIDITY),
            expectedNotifications = listOf(PredictionNotificationUM.NoLiquidity),
            expectedButtonEnabled = false,
        ),
        GateModel(
            quote = createQuote(status = PredictionQuoteStatus.BELOW_MIN_ORDER_SIZE),
            expectedNotifications = listOf(PredictionNotificationUM.BelowMinOrder),
            expectedButtonEnabled = false,
        ),
        GateModel(
            quote = createQuote(status = PredictionQuoteStatus.BELOW_MIN_ORDER_AMOUNT),
            expectedNotifications = emptyList(),
            expectedButtonEnabled = false,
        ),
        GateModel(
            quote = QuoteUM.Unavailable(status = PredictionQuoteStatus.MARKET_CLOSED),
            expectedNotifications = listOf(PredictionNotificationUM.MarketClosed),
            expectedButtonEnabled = false,
        ),
        GateModel(
            quote = QuoteUM.Error(reason = QuoteErrorUM.Network),
            expectedNotifications = listOf(PredictionNotificationUM.QuoteFailed),
            expectedButtonEnabled = false,
        ),
        GateModel(
            quote = QuoteUM.Empty,
            expectedNotifications = emptyList(),
            expectedButtonEnabled = false,
        ),
        GateModel(
            quote = QuoteUM.Loading,
            expectedNotifications = emptyList(),
            expectedButtonEnabled = false,
        ),
        GateModel(
            quote = createQuote(status = PredictionQuoteStatus.FULL),
            balance = BigDecimal("1"),
            expectedNotifications = emptyList(),
            expectedButtonEnabled = false,
        ),
        GateModel(
            quote = createQuote(status = PredictionQuoteStatus.FULL, total = BigDecimal("100")),
            expectedNotifications = emptyList(),
            expectedButtonEnabled = true,
        ),
        GateModel(
            quote = createQuote(status = PredictionQuoteStatus.FULL),
            balance = null,
            expectedNotifications = emptyList(),
            expectedButtonEnabled = false,
        ),
        GateModel(
            quote = createQuote(status = PredictionQuoteStatus.FULL),
            tradingPermission = TradingPermissionUM.Restricted,
            expectedNotifications = listOf(PredictionNotificationUM.RegionRestricted),
            expectedButtonEnabled = false,
        ),
        GateModel(
            quote = createQuote(status = PredictionQuoteStatus.FULL),
            tradingPermission = TradingPermissionUM.Unknown,
            expectedNotifications = listOf(PredictionNotificationUM.RegionUnknown),
            expectedButtonEnabled = false,
        ),
        GateModel(
            quote = createQuote(status = PredictionQuoteStatus.FULL),
            tradingPermission = TradingPermissionUM.Checking,
            expectedNotifications = emptyList(),
            expectedButtonEnabled = false,
        ),
        GateModel(
            quote = createQuote(status = PredictionQuoteStatus.FULL),
            submit = SubmitUM.Signing,
            expectedNotifications = emptyList(),
            expectedButtonEnabled = false,
        ),
    )

    @Test
    fun `GIVEN the region is not known yet WHEN notifications are built THEN no restriction is announced`() {
        // Arrange
        val state = createState(tradingPermission = TradingPermissionUM.Checking, quote = createQuote())

        // Act
        val actual = state.recomputeGate()

        // Assert
        assertThat(actual.notifications).doesNotContain(PredictionNotificationUM.RegionRestricted)
        assertThat(actual.notifications).doesNotContain(PredictionNotificationUM.RegionUnknown)
        assertThat(actual.isReadyToPlace).isFalse()
    }

    @Test
    fun `GIVEN a quote costing more than the balance WHEN the gate runs THEN sufficiency is derived from it`() {
        // Arrange — the flag is never assigned by a caller, so a stale true must not survive the recompute
        val state = createState(balance = BigDecimal("5"), quote = createQuote(total = BigDecimal("10.1")))

        // Act
        val actual = state.recomputeGate()

        // Assert
        assertThat((actual.order as OrderSideUM.Buy).hasSufficientBalance).isFalse()
        assertThat(actual.amountCaption)
            .isEqualTo(AmountCaptionUM.Shortfall(error = PaymentAmountErrorUM.NotEnoughForBet, payout = QUOTE_PAYOUT))
    }

    @Test
    fun `GIVEN the bet fits but its fees do not WHEN the gate runs THEN the shortfall is blamed on the fees`() {
        // Arrange — 10 entered against a balance of 10, and the quote charges 0.4 on top
        val state = createState(balance = BigDecimal("10"), quote = createQuote(total = BigDecimal("10.4")))

        // Act
        val actual = state.recomputeGate()

        // Assert
        assertThat(actual.amountCaption)
            .isEqualTo(AmountCaptionUM.Shortfall(error = PaymentAmountErrorUM.NotEnoughForFees, payout = QUOTE_PAYOUT))
        assertThat(actual.isReadyToPlace).isFalse()
    }

    @Test
    fun `GIVEN the balance falls short before a quote arrives WHEN the gate runs THEN the shortfall has no payout`() {
        // Arrange
        val state = createState(balance = BigDecimal("5"), quote = QuoteUM.Loading)

        // Act
        val actual = state.recomputeGate()

        // Assert
        assertThat(actual.amountCaption)
            .isEqualTo(AmountCaptionUM.Shortfall(error = PaymentAmountErrorUM.NotEnoughForBet, payout = null))
    }

    @Test
    fun `GIVEN the balance covers the bet and its fees WHEN the gate runs THEN the payout is shown`() {
        // Arrange
        val state = createState(balance = BigDecimal("50"), quote = createQuote(total = BigDecimal("10.4")))

        // Act
        val actual = state.recomputeGate()

        // Assert
        assertThat(actual.amountCaption).isEqualTo(AmountCaptionUM.ToWin(payout = QUOTE_PAYOUT))
        assertThat(actual.isReadyToPlace).isTrue()
    }

    @Test
    fun `GIVEN the sum is below the exchange minimum WHEN the gate runs THEN the minimum is stated AND the button is off`() {
        // Arrange
        val state = createState(amountValue = "1", minAmount = BigDecimal("4.5"), quote = createQuote())

        // Act
        val actual = state.recomputeGate()

        // Assert
        assertThat(actual.amountCaption).isEqualTo(AmountCaptionUM.BelowMinimum(minAmount = BigDecimal("4.5")))
        assertThat(actual.isReadyToPlace).isFalse()
    }

    @Test
    fun `GIVEN a buy below the share minimum under the stated minimum WHEN the gate runs THEN only the caption explains it`() {
        // Arrange
        val state = createState(
            amountValue = "1",
            minAmount = BigDecimal("4.5"),
            quote = createQuote(status = PredictionQuoteStatus.BELOW_MIN_ORDER_SIZE),
        )

        // Act
        val actual = state.recomputeGate()

        // Assert
        assertThat(actual.notifications).doesNotContain(PredictionNotificationUM.BelowMinOrder)
        assertThat(actual.amountCaption).isEqualTo(AmountCaptionUM.BelowMinimum(minAmount = BigDecimal("4.5")))
        assertThat(actual.isReadyToPlace).isFalse()
    }

    @Test
    fun `GIVEN a sell below the share minimum WHEN the gate runs THEN no notification is shown AND it stays placeable`() {
        // Arrange
        val state = createState(
            amountValue = "3",
            quote = createQuote(status = PredictionQuoteStatus.BELOW_MIN_ORDER_SIZE),
            order = OrderSideUM.Sell(
                position = SellPositionUM.Held(available = BigDecimal("51.23")),
                proceeds = SharesProceedsUM.Unavailable,
                balance = null,
            ),
        )

        // Act
        val actual = state.recomputeGate()

        // Assert
        assertThat(actual.notifications).isEmpty()
        assertThat(actual.isReadyToPlace).isTrue()
    }

    @Test
    fun `GIVEN the balance falls short of a sum below the minimum WHEN the gate runs THEN the balance is blamed first`() {
        // Arrange
        val state = createState(
            amountValue = "1",
            minAmount = BigDecimal("4.5"),
            balance = BigDecimal("0.5"),
            quote = createQuote(),
        )

        // Act
        val actual = state.recomputeGate()

        // Assert
        assertThat(actual.amountCaption)
            .isEqualTo(AmountCaptionUM.Shortfall(error = PaymentAmountErrorUM.NotEnoughForBet, payout = QUOTE_PAYOUT))
        assertThat(actual.isReadyToPlace).isFalse()
    }

    @Test
    fun `GIVEN the balance is not read yet WHEN the gate runs THEN the user is not told it is insufficient`() {
        // Arrange — a balance nobody answered for must not be reported as an empty one
        val state = createState(balance = null, quote = createQuote())

        // Act
        val actual = state.recomputeGate()

        // Assert
        assertThat(actual.amountCaption).isEqualTo(AmountCaptionUM.ToWin(payout = QUOTE_PAYOUT))
        assertThat((actual.order as OrderSideUM.Buy).hasSufficientBalance).isFalse()
        assertThat(actual.isReadyToPlace).isFalse()
    }

    @Test
    fun `GIVEN a closed-market price error WHEN the gate runs THEN the market closed banner blocks`() {
        // Arrange
        val state = createState(priceError = PriceErrorUM.MarketClosed)

        // Act
        val actual = state.recomputeGate()

        // Assert
        assertThat(actual.notifications).containsExactly(PredictionNotificationUM.MarketClosed)
        assertThat(actual.isReadyToPlace).isFalse()
    }

    @Test
    fun `GIVEN an unknown price error WHEN the gate runs THEN the generic price banner blocks`() {
        // Arrange
        val state = createState(priceError = PriceErrorUM.Unknown)

        // Act
        val actual = state.recomputeGate()

        // Assert
        assertThat(actual.notifications).containsExactly(PredictionNotificationUM.PriceFailed)
        assertThat(actual.isReadyToPlace).isFalse()
    }

    @Test
    fun `GIVEN market closed by both price and quote WHEN the gate runs THEN the banner appears once`() {
        // Arrange
        val state = createState(
            quote = QuoteUM.Unavailable(status = PredictionQuoteStatus.MARKET_CLOSED),
            priceError = PriceErrorUM.MarketClosed,
        )

        // Act
        val actual = state.recomputeGate()

        // Assert
        assertThat(actual.notifications).containsExactly(PredictionNotificationUM.MarketClosed)
    }

    @Test
    fun `GIVEN the market takes no orders WHEN the gate runs THEN it is closed before any quote`() {
        // Arrange
        val state = createState(quote = QuoteUM.Empty, isMarketAcceptingOrders = false)

        // Act
        val actual = state.recomputeGate()

        // Assert
        assertThat(actual.notifications).containsExactly(PredictionNotificationUM.MarketClosed)
        assertThat(actual.isReadyToPlace).isFalse()
    }

    @Test
    fun `GIVEN the quote also reports the market closed WHEN the gate runs THEN it is reported once`() {
        // Arrange
        val state = createState(
            quote = QuoteUM.Unavailable(status = PredictionQuoteStatus.MARKET_CLOSED),
            isMarketAcceptingOrders = false,
        )

        // Act
        val actual = state.recomputeGate()

        // Assert
        assertThat(actual.notifications).containsExactly(PredictionNotificationUM.MarketClosed)
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class Sell {

        @ParameterizedTest
        @ProvideTestModels
        fun gate(model: SellGateModel) {
            // Arrange
            val state = createState(
                amountValue = model.amountValue,
                quote = model.quote,
                order = OrderSideUM.Sell(
                    position = SellPositionUM.Held(available = BigDecimal(model.available)),
                    proceeds = SharesProceedsUM.Unavailable,
                    balance = null,
                ),
            )

            // Act
            val actual = state.recomputeGate()

            // Assert
            assertThat(actual.isReadyToPlace).isEqualTo(model.expectedButtonEnabled)
            assertThat((actual.order as OrderSideUM.Sell).proceeds).isEqualTo(model.expectedProceeds)
            assertThat(actual.amountCaption).isNull()
        }

        private fun provideTestModels() = listOf(
            SellGateModel(
                amountValue = "12.80",
                quote = createQuote(),
                expectedProceeds = SharesProceedsUM.Content(expected = BigDecimal("23.8")),
                expectedButtonEnabled = true,
            ),
            SellGateModel(
                amountValue = "51.23",
                quote = createQuote(),
                expectedProceeds = SharesProceedsUM.Content(expected = BigDecimal("23.8")),
                expectedButtonEnabled = true,
            ),
            SellGateModel(
                amountValue = "51.24",
                quote = createQuote(),
                expectedProceeds = SharesProceedsUM.Content(expected = BigDecimal("23.8")),
                expectedButtonEnabled = false,
            ),
            SellGateModel(
                amountValue = "",
                quote = QuoteUM.Empty,
                expectedProceeds = SharesProceedsUM.Unavailable,
                expectedButtonEnabled = false,
            ),
            SellGateModel(
                amountValue = "0",
                quote = QuoteUM.Empty,
                expectedProceeds = SharesProceedsUM.Unavailable,
                expectedButtonEnabled = false,
            ),
            SellGateModel(
                amountValue = "12.80",
                quote = QuoteUM.Loading,
                expectedProceeds = SharesProceedsUM.Loading,
                expectedButtonEnabled = false,
            ),
            SellGateModel(
                amountValue = "3",
                quote = createQuote(status = PredictionQuoteStatus.BELOW_MIN_ORDER_SIZE),
                expectedProceeds = SharesProceedsUM.Content(expected = BigDecimal("23.8")),
                expectedButtonEnabled = true,
            ),
            SellGateModel(
                amountValue = "12.80",
                quote = QuoteUM.Unavailable(status = PredictionQuoteStatus.INSUFFICIENT_LIQUIDITY),
                expectedProceeds = SharesProceedsUM.Unavailable,
                expectedButtonEnabled = false,
            ),
            SellGateModel(
                amountValue = "12.80",
                quote = QuoteUM.Unavailable(
                    status = PredictionQuoteStatus.INSUFFICIENT_LIQUIDITY,
                    expected = BigDecimal("23.8"),
                ),
                expectedProceeds = SharesProceedsUM.Content(expected = BigDecimal("23.8")),
                expectedButtonEnabled = false,
            ),
            SellGateModel(
                amountValue = "12.80",
                quote = QuoteUM.Unavailable(
                    status = PredictionQuoteStatus.INSUFFICIENT_LIQUIDITY,
                    expected = BigDecimal.ZERO,
                ),
                expectedProceeds = SharesProceedsUM.Content(expected = BigDecimal.ZERO),
                expectedButtonEnabled = false,
            ),
            SellGateModel(
                amountValue = "12.80",
                quote = createQuote(status = PredictionQuoteStatus.PARTIAL),
                expectedProceeds = SharesProceedsUM.Content(expected = BigDecimal("23.8")),
                expectedButtonEnabled = true,
            ),
            SellGateModel(
                amountValue = "12.80",
                quote = QuoteUM.Error(reason = QuoteErrorUM.Network),
                expectedProceeds = SharesProceedsUM.Unavailable,
                expectedButtonEnabled = false,
            ),
        )
    }

    internal data class SellGateModel(
        val amountValue: String,
        val quote: QuoteUM,
        val available: String = "51.23",
        val expectedProceeds: SharesProceedsUM,
        val expectedButtonEnabled: Boolean,
    )

    @Test
    fun `GIVEN an unreadable position WHEN the gate runs THEN the user is told AND the button stays shut`() {
        // Arrange
        val state = createState(
            amountValue = "12.80",
            quote = createQuote(),
            order = OrderSideUM.Sell(
                position = SellPositionUM.Unreadable,
                proceeds = SharesProceedsUM.Unavailable,
                balance = null,
            ),
        )

        // Act
        val actual = state.recomputeGate()

        // Assert
        assertThat(actual.notifications).containsExactly(PredictionNotificationUM.PositionUnavailable)
        assertThat(actual.isReadyToPlace).isFalse()
    }

    @Test
    fun `GIVEN a sell with no collateral balance WHEN the gate runs THEN no shortfall is claimed`() {
        // Arrange
        val state = createState(
            amountValue = "12.80",
            quote = createQuote(total = BigDecimal("1000")),
            order = OrderSideUM.Sell(
                position = SellPositionUM.Held(available = BigDecimal("51.23")),
                proceeds = SharesProceedsUM.Unavailable,
                balance = null,
            ),
        )

        // Act
        val actual = state.recomputeGate()

        // Assert
        assertThat(actual.isReadyToPlace).isTrue()
        assertThat(actual.notifications).isEmpty()
    }

    @Nested
    inner class WhileQuoting {

        @Test
        fun `GIVEN a covered amount awaiting its quote WHEN the gate runs THEN it stays blocked`() {
            // Arrange
            val state = createState(balance = BigDecimal("100"), quote = QuoteUM.Loading)

            // Act
            val actual = state.recomputeGate()

            // Assert
            assertThat(actual.placeAction).isEqualTo(PlaceActionUM.Unavailable)
        }

        @Test
        fun `GIVEN a sell within the held shares awaiting its quote WHEN the gate runs THEN it stays blocked`() {
            // Arrange
            val state = createState(
                amountValue = "5",
                quote = QuoteUM.Loading,
                order = OrderSideUM.Sell(
                    position = SellPositionUM.Held(available = BigDecimal("10")),
                    proceeds = SharesProceedsUM.Unavailable,
                    balance = null,
                ),
            )

            // Act
            val actual = state.recomputeGate()

            // Assert
            assertThat(actual.placeAction).isEqualTo(PlaceActionUM.Unavailable)
        }

        @Test
        fun `GIVEN a quote that has arrived WHEN the gate runs THEN it is ready to place`() {
            // Arrange
            val state = createState(balance = BigDecimal("100"), quote = createQuote())

            // Act
            val actual = state.recomputeGate()

            // Assert
            assertThat(actual.placeAction).isEqualTo(PlaceActionUM.Ready)
        }

        @Test
        fun `GIVEN no amount is priced WHEN the gate runs THEN it stays blocked`() {
            // Arrange
            val state = createState(balance = BigDecimal("100"), quote = QuoteUM.Empty)

            // Act
            val actual = state.recomputeGate()

            // Assert
            assertThat(actual.placeAction).isEqualTo(PlaceActionUM.Unavailable)
        }

        @Test
        fun `GIVEN a sell with awaiting funds WHEN the gate runs THEN awaiting funds notification is not shown`() {
            // Arrange
            val state = createState(
                amountValue = "10",
                quote = createQuote(),
                order = OrderSideUM.Sell(
                    position = SellPositionUM.Held(available = BigDecimal("51.23")),
                    proceeds = SharesProceedsUM.Unavailable,
                    balance = null,
                ),
            ).copy(isAwaitingFunds = true)

            // Act
            val actual = state.recomputeGate()

            // Assert
            assertThat(actual.notifications).doesNotContain(PredictionNotificationUM.AwaitingFunds)
        }

        @Test
        fun `GIVEN a sell while position is loading WHEN the gate runs THEN proceeds is loading and button is disabled`() {
            // Arrange
            val state = createState(
                amountValue = "",
                quote = QuoteUM.Empty,
                order = OrderSideUM.Sell(
                    position = SellPositionUM.Loading,
                    proceeds = SharesProceedsUM.Unavailable,
                    balance = null,
                ),
            )

            // Act
            val actual = state.recomputeGate()

            // Assert
            assertThat((actual.order as OrderSideUM.Sell).proceeds).isEqualTo(SharesProceedsUM.Loading)
            assertThat(actual.notifications).isEmpty()
            assertThat(actual.placeAction).isEqualTo(PlaceActionUM.Unavailable)
        }
    }

    private fun createState(
        quote: QuoteUM = QuoteUM.Empty,
        balance: BigDecimal? = BigDecimal("100"),
        tradingPermission: TradingPermissionUM = TradingPermissionUM.Allowed,
        submit: SubmitUM = SubmitUM.Idle,
        amountValue: String = "10",
        minAmount: BigDecimal? = null,
        priceError: PriceErrorUM? = null,
        isMarketAcceptingOrders: Boolean = true,
        order: OrderSideUM? = null,
    ): PlacePredictionUM = PlacePredictionUM(
        priceError = priceError,
        market = MarketHeaderUM(
            title = "Will it rain?",
            imageUrl = null,
            outcomeTitle = stringReference("Yes"),
            outcomePrice = "42¢",
            resolutionDateMillis = null,
        ),
        collateral = CollateralUM(tokenSymbol = "USDC"),
        order = order ?: OrderSideUM.Buy(balance = balance, hasSufficientBalance = false),
        amountValue = amountValue,
        slippage = SlippageUM(percent = BigDecimal("3"), isDefault = true),
        minAmount = minAmount,
        quote = quote,
        isMarketAcceptingOrders = isMarketAcceptingOrders,
        tradingPermission = tradingPermission,
        notifications = persistentListOf(),
        submit = submit,
        placeAction = PlaceActionUM.Unavailable,
    )

    private fun createQuote(
        status: PredictionQuoteStatus = PredictionQuoteStatus.FULL,
        expected: BigDecimal = BigDecimal("23.8"),
        feeTotal: BigDecimal = BigDecimal("0.1"),
        total: BigDecimal = BigDecimal("10.1"),
    ): QuoteUM.Content = QuoteUM.Content(
        status = status,
        expected = expected,
        feeTotal = feeTotal,
        total = total,
        signable = SignableQuoteUM(quote = mockk(relaxed = true), request = mockk(), receivedAtMillis = 0),
    )

    private companion object {
        val QUOTE_PAYOUT: BigDecimal = BigDecimal("23.8")
    }
}