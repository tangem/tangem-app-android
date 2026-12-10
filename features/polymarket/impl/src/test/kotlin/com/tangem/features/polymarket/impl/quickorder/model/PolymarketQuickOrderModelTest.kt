package com.tangem.features.polymarket.impl.quickorder.model

import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.core.decompose.model.Model
import com.tangem.core.decompose.model.MutableParamsContainer
import com.tangem.core.res.R
import com.tangem.core.ui.ds2.toast.TangemToast
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.wrappedList
import com.tangem.core.ui.message.DialogMessage
import com.tangem.core.ui.message.TangemToastMessage
import com.tangem.features.polymarket.impl.placeprediction.entity.PlaceButtonStyleUM
import kotlinx.coroutines.flow.MutableStateFlow
import com.tangem.domain.polymarket.PolymarketRepository
import com.tangem.domain.polymarket.PolymarketLiveQuotesRepository
import com.tangem.domain.polymarket.model.PolymarketBalanceAllowance
import com.tangem.domain.polymarket.model.PolymarketBuyBook
import com.tangem.domain.polymarket.model.PolymarketClobMarketInfo
import com.tangem.domain.feedback.models.WalletMetaInfo
import com.tangem.domain.polymarket.model.PolymarketCryptoNextWindow
import com.tangem.domain.polymarket.model.PolymarketCryptoWindow
import com.tangem.domain.polymarket.model.PolymarketEvent
import com.tangem.domain.polymarket.model.PolymarketEventError
import com.tangem.domain.polymarket.model.PolymarketSigningError
import com.tangem.domain.polymarket.model.PredictionOrderFailure
import com.tangem.domain.polymarket.model.PolymarketPlacedOrder
import com.tangem.domain.polymarket.model.PredictionOrderQuoteError
import com.tangem.domain.polymarket.model.PredictionOrderSide
import com.tangem.domain.polymarket.model.PredictionOrderState
import com.tangem.domain.polymarket.model.PredictionOrderStatus
import com.tangem.domain.polymarket.model.PredictionPlaceOrderError
import com.tangem.domain.polymarket.usecase.DelayedPredictionOrderOutcome
import com.tangem.domain.polymarket.usecase.GetPredictionLiveBuyTermsUseCase
import com.tangem.domain.polymarket.model.PolymarketCategoryIcon
import com.tangem.features.polymarket.impl.common.FakeSlotHost
import com.tangem.features.polymarket.impl.common.analytics.PredictionsAnalytics
import com.tangem.features.polymarket.impl.common.analytics.PredictionsAnalyticsEvent
import com.tangem.features.polymarket.impl.placeprediction.PlacePredictionComponent
import com.tangem.features.polymarket.impl.placeprediction.entity.isTradable
import com.tangem.features.polymarket.impl.placeprediction.entity.PaymentAmountErrorUM
import com.tangem.features.polymarket.impl.placeprediction.entity.PlaceActionUM
import com.tangem.features.polymarket.impl.placeprediction.entity.balanceShortfall
import com.tangem.features.polymarket.impl.placeprediction.entity.QuoteUM
import com.tangem.features.polymarket.impl.placeprediction.entity.SubmitUM
import com.tangem.features.polymarket.impl.placeprediction.model.PlacePredictionModelTestBase
import com.tangem.features.polymarket.impl.placeprediction.model.QUOTE_POLL_INTERVAL_MILLIS
import com.tangem.features.polymarket.impl.placeprediction.ui.isMaxPresetEnabled
import com.tangem.features.polymarket.impl.quickorder.PolymarketQuickOrderComponent
import com.tangem.features.polymarket.impl.quickorder.PolymarketQuickOrderConfig
import com.tangem.test.core.createTestingCoroutineDispatcherProvider
import com.tangem.utils.StringsSigns.DASH_SIGN
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.math.BigDecimal
import java.time.Instant
import java.util.Locale

@OptIn(ExperimentalCoroutinesApi::class)
internal class PolymarketQuickOrderModelTest : PlacePredictionModelTestBase() {

    private val marketData = mockk<PolymarketRepository>()
    private val liveQuotes = mockk<PolymarketLiveQuotesRepository>()
    private val book = MutableStateFlow<PolymarketBuyBook?>(null)

    private val defaultLocale = Locale.getDefault()
    private var dismissals = 0
    private var liveMarketClicks = 0
    private var hasLiveMarket = true
    private var clockJumpMillis = 0L

    @BeforeEach
    fun setUpWindow() {
        Locale.setDefault(Locale.US)
        book.value = PolymarketBuyBook(BigDecimal("0.42"), null)
        every { liveQuotes.observeBuyBook(ASSET_ID) } returns book
        coEvery { marketData.getClobMarketInfo(CONDITION_ID) } returns
            PolymarketClobMarketInfo(BigDecimal("0.001"), BigDecimal("0.05"), 1).right()
        dismissals = 0
        liveMarketClicks = 0
        hasLiveMarket = true
        clockJumpMillis = 0L
        every { featureToggles.isPolymarketCryptoUpDownEnabled } returns true
        coEvery { getEventUseCase(any(), eventId = EVENT_ID) } returns windowEvent().right()
        coEvery { placeOrderUseCase(any(), any(), any(), any()) } returns createPlaceResult().right()
    }

    @AfterEach
    fun restoreLocale() {
        Locale.setDefault(defaultLocale)
    }

    @Test
    fun `GIVEN a stake picked in the menu WHEN the sheet opens THEN the stake is entered and priced`() = runSheetTest {
        // Act
        val model = openSheet()

        // Assert
        val state = model.uiState.value
        assertThat(state.order.amountValue).isEqualTo("10")
        assertThat(state.order.quote).isInstanceOf(QuoteUM.Content::class.java)
        assertThat(state.order.placeAction).isEqualTo(PlaceActionUM.Ready)
        assertThat(state.eventTitle to state.isExpired).isEqualTo(EVENT_TITLE to false)
    }

    @Test
    fun `GIVEN an open sheet WHEN a second passes THEN the time left follows the backend's clock`() = runSheetTest {
        // Arrange
        val model = openSheet()
        val atOpen = model.uiState.value.countdown

        // Act
        advanceTimeBy(delayTimeMillis = 1_000)
        runCurrent()

        // Assert
        assertThat(atOpen).isEqualTo(timeLeft("0:30"))
        assertThat(model.uiState.value.countdown).isEqualTo(timeLeft("0:29"))
    }

    @Test
    fun `GIVEN an open sheet WHEN its window ends THEN it is expired AND offers the live window instead of the time left`() =
        runSheetTest {
            // Arrange
            val model = openSheet()

            // Act
            advanceTimeBy(delayTimeMillis = WINDOW_LEFT_MILLIS)
            runCurrent()

            // Assert
            val state = model.uiState.value
            assertThat(state.isExpired to state.canGoToLiveMarket).isEqualTo(true to true)
            assertThat(state.countdown).isNull()
            assertThat(state.order.placeAction).isEqualTo(PlaceActionUM.Unavailable)
        }

    @Test
    fun `GIVEN no live window on the screen underneath WHEN the window ends THEN the sheet has none to offer`() =
        runSheetTest {
            // Arrange
            hasLiveMarket = false
            val model = openSheet()

            // Act
            advanceTimeBy(delayTimeMillis = WINDOW_LEFT_MILLIS)
            runCurrent()

            // Assert
            val state = model.uiState.value
            assertThat(state.isExpired to state.canGoToLiveMarket).isEqualTo(true to false)
        }

    @Test
    fun `GIVEN the event of the order cannot be read WHEN the window ends THEN the sheet expires AND offers the live window`() =
        runSheetTest {
            // Arrange
            coEvery { getEventUseCase(any(), eventId = EVENT_ID) } returns PolymarketEventError.Network.left()
            val model = openSheet()
            val atOpen = model.uiState.value

            // Act
            advanceTimeBy(delayTimeMillis = WINDOW_LEFT_MILLIS)
            runCurrent()

            // Assert
            val state = model.uiState.value
            assertThat(atOpen.isExpired to atOpen.countdown).isEqualTo(false to timeLeft("0:30"))
            assertThat(state.isExpired to state.canGoToLiveMarket).isEqualTo(true to true)
            assertThat(state.countdown).isNull()
        }

    @Test
    fun `GIVEN an order with no window WHEN time passes THEN the sheet shows no time left AND keeps taking the order`() =
        runSheetTest {
            // Arrange
            coEvery { getEventUseCase(any(), eventId = EVENT_ID) } returns createEvent(conditionId = CONDITION_ID).right()
            val model = openSheet(order = BUY_PARAMS.copy(amount = BigDecimal(10)), windowEndMillis = null)

            // Act
            advanceTimeBy(delayTimeMillis = WINDOW_LEFT_MILLIS)
            runCurrent()

            // Assert
            val state = model.uiState.value
            assertThat(state.countdown).isNull()
            assertThat(state.hasWindow to state.isExpired).isEqualTo(false to false)
            assertThat(state.order.placeAction).isEqualTo(PlaceActionUM.Ready)
        }

    @Test
    fun `GIVEN an order with no window WHEN its market is closed THEN the sheet is not expired`() = runSheetTest {
        // Arrange
        coEvery { getEventUseCase(any(), eventId = EVENT_ID) } returns
            createEvent(isAcceptingOrders = false, conditionId = CONDITION_ID).right()

        // Act
        val model = openSheet(order = BUY_PARAMS.copy(amount = BigDecimal(10)), windowEndMillis = null)

        // Assert
        val state = model.uiState.value
        assertThat(state.order.isTradable()).isFalse()
        assertThat(state.isExpired).isFalse()
    }

    @Test
    fun `GIVEN an order with no window WHEN its market is closed THEN its inputs and fee breakdown are locked`() =
        runSheetTest {
            // Arrange
            coEvery { getEventUseCase(any(), eventId = EVENT_ID) } returns
                createEvent(isAcceptingOrders = false, conditionId = CONDITION_ID).right()
            val model = openSheet(order = BUY_PARAMS.copy(amount = BigDecimal(10)), windowEndMillis = null)
            val feeSlot = FakeSlotHost(model.feeSheet.navigation)

            // Act
            model.onFeeClick()
            runCurrent()

            // Assert
            assertThat(model.uiState.value.isAdjustable).isFalse()
            assertThat(feeSlot.configuration).isNull()
        }

    @Test
    fun `GIVEN an order with no window WHEN its market accepts orders THEN its inputs are adjustable`() =
        runSheetTest {
            // Arrange
            coEvery { getEventUseCase(any(), eventId = EVENT_ID) } returns createEvent(conditionId = CONDITION_ID).right()

            // Act
            val model = openSheet(order = BUY_PARAMS.copy(amount = BigDecimal(10)), windowEndMillis = null)

            // Assert
            assertThat(model.uiState.value.isAdjustable).isTrue()
        }

    @Test
    fun `GIVEN an event read without its window WHEN the window ends while the order is signed THEN nothing is sent`() =
        runSheetTest {
            // Arrange
            coEvery { getEventUseCase(any(), eventId = EVENT_ID) } returns createEvent(conditionId = CONDITION_ID).right()
            val signature = CompletableDeferred<Unit>()
            coEvery { signOrderInteractor(request = any()) } coAnswers {
                signature.await()
                SIGNED_ORDER.right()
            }
            val model = openSheet()
            model.tapPlace()
            runCurrent()

            // Act
            advanceTimeBy(delayTimeMillis = WINDOW_LEFT_MILLIS)
            signature.complete(Unit)
            runCurrent()

            // Assert
            coVerify(exactly = 1) { signOrderInteractor(request = any()) }
            coVerify(exactly = 0) { placeOrderUseCase(any(), any(), any(), any()) }
            assertThat(model.uiState.value.isExpired to dismissals).isEqualTo(true to 0)
        }

    @Test
    fun `GIVEN the backend's clock passes the end WHEN inputs are used before the order learns of it THEN it stays as it was`() =
        runSheetTest {
            // Arrange
            val model = openSheet()
            val picker = FakeSlotHost(model.slippageNavigation)
            model.onSlippageClick()
            model.slippagePicker.onSlippagePresetClick(percent = BigDecimal(10))
            val wasExpired = model.uiState.value.isExpired

            // Act
            clockJumpMillis = WINDOW_LEFT_MILLIS
            model.slippagePicker.onSlippageConfirmClick()
            model.onAmountChange(value = "25")
            model.onPresetClick(preset = model.uiState.value.presets.first())

            // Assert
            val order = model.uiState.value.order
            assertThat(wasExpired).isFalse()
            assertThat(order.slippage.percent to order.amountValue).isEqualTo(BigDecimal("3") to "10")
            assertThat(picker.configuration).isNull()
        }

    @Test
    fun `GIVEN the slippage picker open WHEN the window ends before it is confirmed THEN the order keeps its slippage`() =
        runSheetTest {
            // Arrange
            val model = openSheet()
            val picker = FakeSlotHost(model.slippageNavigation)
            model.onSlippageClick()
            model.slippagePicker.onSlippagePresetClick(percent = BigDecimal(10))
            advanceTimeBy(delayTimeMillis = WINDOW_LEFT_MILLIS)
            runCurrent()

            // Act
            model.slippagePicker.onSlippageConfirmClick()
            runCurrent()

            // Assert
            assertThat(model.uiState.value.order.slippage.percent).isEqualTo(BigDecimal("3"))
            assertThat(picker.configuration).isNull()
        }

    @Test
    fun `GIVEN an expired sheet WHEN its inputs are used THEN the order stays as it was`() = runSheetTest {
        // Arrange
        val model = openSheet()
        advanceTimeBy(delayTimeMillis = WINDOW_LEFT_MILLIS)
        runCurrent()
        val expired = model.uiState.value.order

        // Act
        model.onAmountChange(value = "25")
        model.onPresetClick(preset = model.uiState.value.presets.first())
        model.onMaxClick()
        model.onSlippageClick()
        model.tapPlace()
        runCurrent()

        // Assert
        assertThat(model.uiState.value.order.amountValue).isEqualTo(expired.amountValue)
        assertThat(model.slippagePicker.state.value.value).isEmpty()
        coVerify(exactly = 0) { signOrderInteractor(request = any()) }
    }

    @Test
    fun `GIVEN an order being signed WHEN the window ends before it is sent THEN nothing is sent AND the sheet stays expired`() =
        runSheetTest {
            // Arrange
            val signature = CompletableDeferred<Unit>()
            coEvery { signOrderInteractor(request = any()) } coAnswers {
                signature.await()
                SIGNED_ORDER.right()
            }
            val model = openSheet()
            model.tapPlace()
            runCurrent()

            // Act
            advanceTimeBy(delayTimeMillis = WINDOW_LEFT_MILLIS)
            signature.complete(Unit)
            runCurrent()

            // Assert
            val state = model.uiState.value
            assertThat(state.isExpired to state.order.submit).isEqualTo(true to SubmitUM.Idle)
            assertThat(dismissals).isEqualTo(0)
            coVerify(exactly = 1) { signOrderInteractor(request = any()) }
            coVerify(exactly = 0) { placeOrderUseCase(any(), any(), any(), any()) }
            verify(exactly = 0) { messageSender.send(any()) }
        }

    @Test
    fun `GIVEN an order being signed WHEN place is tapped again THEN it is signed once`() = runSheetTest {
        // Arrange
        coEvery { signOrderInteractor(request = any()) } coAnswers { awaitCancellation() }
        val model = openSheet()
        model.tapPlace()
        runCurrent()

        // Act
        model.tapPlace()
        runCurrent()

        // Assert
        coVerify(exactly = 1) { signOrderInteractor(request = any()) }
    }

    @Test
    fun `GIVEN the signature is declined WHEN place is tapped THEN the sheet stays AND its hold button starts over`() =
        runSheetTest {
            // Arrange
            coEvery { signOrderInteractor(request = any()) } returns
                PredictionOrderFailure.Signing(error = PolymarketSigningError.UserCancelled).left()
            val model = openSheet()
            val holdResetKey = model.uiState.value.order.holdResetKey

            // Act
            model.tapPlace()
            runCurrent()

            // Assert
            val order = model.uiState.value.order
            assertThat(order.submit).isEqualTo(SubmitUM.Idle)
            assertThat(order.holdResetKey).isEqualTo(holdResetKey + 1)
            assertThat(order.placeAction).isEqualTo(PlaceActionUM.Ready)
            assertThat(dismissals).isEqualTo(0)
            verify(exactly = 0) { messageSender.send(any()) }
        }

    @Test
    fun `GIVEN an expired sheet WHEN the live market is tapped THEN the screen underneath shows it AND the sheet closes`() =
        runSheetTest {
            // Arrange
            val model = openSheet()
            advanceTimeBy(delayTimeMillis = WINDOW_LEFT_MILLIS)
            runCurrent()

            // Act
            model.onLiveMarketClick()

            // Assert
            assertThat(liveMarketClicks to dismissals).isEqualTo(1 to 1)
        }

    @Test
    fun `GIVEN a purchase that fills WHEN it is placed THEN a toast names the stake AND the sheet closes`() =
        runSheetTest {
            // Arrange
            val model = openSheet()

            // Act
            model.tapPlace()
            runCurrent()

            // Assert
            verifyToast(
                label = resourceReference(R.string.prediction_quick_trade_placed, wrappedList("$10")),
                appearance = TangemToast.Appearance.Info,
            )
            assertThat(dismissals).isEqualTo(1)
            verify(exactly = 0) { router.replaceAll(any(), onComplete = any()) }
        }

    @Test
    fun `GIVEN a sale that fills WHEN it is placed THEN a toast names the proceeds AND the sheet closes`() = runSheetTest {
        // Arrange
        coEvery { getQuoteUseCase(userWalletId = any(), request = any()) } returns createSellQuote(shares = HELD).right()
        coEvery { placeOrderUseCase(any(), any(), any(), any()) } returns
            createPlaceResult(makingAmount = HELD, takingAmount = BigDecimal("11.01")).right()
        val model = openSheet(order = SELL_ORDER)

        // Act
        model.tapPlace()
        runCurrent()

        // Assert
        verifyToast(
            label = resourceReference(R.string.prediction_close_result_sold_title, wrappedList("$11.01")),
            appearance = TangemToast.Appearance.Success,
        )
        assertThat(dismissals).isEqualTo(1)
    }

    @Test
    fun `GIVEN a purchase that fills WHEN it is placed THEN a filled purchase is reported`() =
        runSheetTest {
            // Arrange
            val model = openSheet()

            // Act
            model.tapPlace()
            runCurrent()

            // Assert
            verifyReported(PredictionOrderSide.BUY, PolymarketPlacedOrder.Fill.Confirmed(isPositionClosed = false))
        }

    @Test
    fun `GIVEN a sale of the whole position that fills WHEN it is placed THEN a closing sale is reported`() =
        runSheetTest {
            // Arrange
            coEvery { getQuoteUseCase(userWalletId = any(), request = any()) } returns
                createSellQuote(shares = HELD).right()
            coEvery { placeOrderUseCase(any(), any(), any(), any()) } returns
                createPlaceResult(makingAmount = HELD, takingAmount = BigDecimal("11.01")).right()
            val model = openSheet(order = SELL_ORDER)

            // Act
            model.tapPlace()
            runCurrent()

            // Assert
            verifyReported(
                side = PredictionOrderSide.SELL,
                fill = PolymarketPlacedOrder.Fill.Confirmed(isPositionClosed = true),
                shares = HELD,
            )
        }

    @Test
    fun `GIVEN a partly filled sale WHEN placed THEN an open sale of the ordered size is reported`() =
        runSheetTest {
            // Arrange
            coEvery { getQuoteUseCase(userWalletId = any(), request = any()) } returns
                createSellQuote(shares = HELD).right()
            coEvery { placeOrderUseCase(any(), any(), any(), any()) } returns
                createPlaceResult(makingAmount = BigDecimal("20"), takingAmount = BigDecimal("5")).right()
            val model = openSheet(order = SELL_ORDER)

            // Act
            model.tapPlace()
            runCurrent()

            // Assert
            verifyReported(
                side = PredictionOrderSide.SELL,
                fill = PolymarketPlacedOrder.Fill.Confirmed(isPositionClosed = false),
                shares = HELD,
            )
        }

    @Test
    fun `GIVEN an unanswered sale WHEN placed THEN a sale of unknown fill is reported`() =
        runSheetTest {
            // Arrange
            coEvery { getQuoteUseCase(userWalletId = any(), request = any()) } returns
                createSellQuote(shares = HELD).right()
            coEvery { placeOrderUseCase(any(), any(), any(), any()) } returns
                PredictionPlaceOrderError.Ambiguous(detail = "timeout", orderHash = ORDER_HASH).left()
            coEvery { awaitDelayedOrderUseCase(addresses = ADDRESSES, orderId = ORDER_HASH, route = any()) } returns
                DelayedPredictionOrderOutcome.Unconfirmed
            val model = openSheet(order = SELL_ORDER)

            // Act
            model.tapPlace()
            runCurrent()

            // Assert
            verifyReported(PredictionOrderSide.SELL, PolymarketPlacedOrder.Fill.Unconfirmed, HELD)
        }

    @Test
    fun `GIVEN no answer from the exchange WHEN it is placed THEN an order of unknown fill is reported`() =
        runSheetTest {
            // Arrange
            coEvery { placeOrderUseCase(any(), any(), any(), any()) } returns
                PredictionPlaceOrderError.Ambiguous(detail = "timeout", orderHash = ORDER_HASH).left()
            coEvery { awaitDelayedOrderUseCase(addresses = ADDRESSES, orderId = ORDER_HASH, route = any()) } returns
                DelayedPredictionOrderOutcome.Unconfirmed
            val model = openSheet()

            // Act
            model.tapPlace()
            runCurrent()

            // Assert
            verifyReported(PredictionOrderSide.BUY, PolymarketPlacedOrder.Fill.Unconfirmed)
        }

    @Test
    fun `GIVEN the signature is declined WHEN place is tapped THEN nothing is reported`() =
        runSheetTest {
            // Arrange
            coEvery { signOrderInteractor(request = any()) } returns
                PredictionOrderFailure.Signing(error = PolymarketSigningError.UserCancelled).left()
            val model = openSheet()

            // Act
            model.tapPlace()
            runCurrent()

            // Assert
            verify(exactly = 0) { reportOrderUseCase(any(), any()) }
        }

    @Test
    fun `GIVEN an order the exchange finds no match for WHEN it is placed THEN nothing is reported`() =
        runSheetTest {
            // Arrange
            coEvery { placeOrderUseCase(any(), any(), any(), any()) } returns
                PredictionPlaceOrderError.NoLiquidity(detail = "no orders found to match with FAK order").left()
            val model = openSheet()

            // Act
            model.tapPlace()
            runCurrent()

            // Assert
            verify(exactly = 0) { reportOrderUseCase(any(), any()) }
        }

    @Test
    fun `GIVEN an order the exchange finds no match for WHEN it is placed THEN a toast says so AND the sheet can place again`() =
        runSheetTest {
            // Arrange
            coEvery { placeOrderUseCase(any(), any(), any(), any()) } returns
                PredictionPlaceOrderError.NoLiquidity(detail = "no orders found to match with FAK order").left()
            val model = openSheet()

            // Act
            model.tapPlace()
            runCurrent()
            val afterNoFill = model.uiState.value
            model.tapPlace()
            runCurrent()

            // Assert
            verifyToast(
                label = resourceReference(R.string.prediction_place_result_no_fill_title),
                appearance = TangemToast.Appearance.Error,
                times = 2,
            )
            assertThat(afterNoFill.order.submit).isEqualTo(SubmitUM.Idle)
            assertThat(afterNoFill.order.placeAction).isEqualTo(PlaceActionUM.Ready)
            assertThat(afterNoFill.isStillProcessing).isFalse()
            assertThat(dismissals).isEqualTo(0)
            coVerify(exactly = 2) { signOrderInteractor(request = any()) }
        }

    @Test
    fun `GIVEN the exchange finds the balance short AND a re-read confirms it WHEN a purchase is placed THEN the sheet returns to idle without a dialog`() =
        runSheetTest {
            // Arrange
            var balance = BigDecimal("100")
            coEvery { getBalanceInteractor(addresses = ADDRESSES) } answers {
                PolymarketBalanceAllowance(balance = balance, allowances = mapOf("0xspender" to BigDecimal("1000")))
                    .right()
            }
            coEvery { placeOrderUseCase(any(), any(), any(), any()) } answers {
                balance = BigDecimal("5")
                PredictionPlaceOrderError.InsufficientBalance(detail = "not enough balance / allowance").left()
            }
            val model = openSheet()
            val submittedQuote = (model.uiState.value.order.quote as QuoteUM.Content).signable.quote
            val holdResetKey = model.uiState.value.order.holdResetKey

            // Act
            model.tapPlace()
            runCurrent()

            // Assert
            val order = model.uiState.value.order
            assertThat(order.submit).isEqualTo(SubmitUM.Idle)
            assertThat(order.holdResetKey).isEqualTo(holdResetKey + 1)
            assertThat(order.placeAction).isEqualTo(PlaceActionUM.Unavailable)
            assertThat(order.balanceShortfall).isEqualTo(PaymentAmountErrorUM.NotEnoughForBet)
            assertThat(model.uiState.value.isStillProcessing).isFalse()
            assertThat(dismissals).isEqualTo(0)
            verify(exactly = 0) { messageSender.send(any()) }
            verify(exactly = 1) { analyticsEventHandler.send(any<PredictionsAnalyticsEvent.OrderResult>()) }
            verify(exactly = 1) {
                analyticsEventHandler.send(
                    PredictionsAnalyticsEvent.OrderResult(
                        order = BUY_ORDER.analyticsOrder,
                        result = PredictionsAnalytics.OrderResult.Failed,
                        errorCode = PredictionsAnalytics.OrderErrorCode.Rejected,
                        amounts = PredictionsAnalytics.OrderAmounts.from(
                            quote = submittedQuote,
                            action = BUY_ORDER.analyticsOrder.action,
                        ),
                    ),
                )
            }
        }

    @Test
    fun `GIVEN an order the book does not settle in time WHEN it is placed THEN the sheet says so itself AND asks for no more prices`() =
        runSheetTest {
            // Arrange
            coEvery { placeOrderUseCase(any(), any(), any(), any()) } returns
                createPlaceResult(status = "delayed").right()
            coEvery { awaitDelayedOrderUseCase(addresses = ADDRESSES, orderId = ORDER_ID) } returns
                DelayedPredictionOrderOutcome.Unconfirmed
            val model = openSheet()

            // Act
            model.tapPlace()
            runCurrent()
            model.onPause()
            model.onResume()
            advanceTimeBy(delayTimeMillis = 2 * QUOTE_POLL_INTERVAL_MILLIS)
            runCurrent()

            // Assert
            val state = model.uiState.value
            assertThat(state.isStillProcessing).isTrue()
            assertThat(state.countdown).isNull()
            assertThat(dismissals).isEqualTo(0)
            verify(exactly = 0) { messageSender.send(any()) }
            coVerify(exactly = 1) { getQuoteUseCase(userWalletId = any(), request = any()) }
        }

    @Test
    fun `GIVEN an order sent without an answer WHEN the book does not show it in time THEN the sheet says it is still processing`() =
        runSheetTest {
            // Arrange
            coEvery { placeOrderUseCase(any(), any(), any(), any()) } returns
                PredictionPlaceOrderError.Ambiguous(detail = "timeout", orderHash = ORDER_HASH).left()
            coEvery { awaitDelayedOrderUseCase(addresses = ADDRESSES, orderId = ORDER_HASH, route = any()) } returns
                DelayedPredictionOrderOutcome.Unconfirmed
            val model = openSheet()

            // Act
            model.tapPlace()
            runCurrent()

            // Assert
            assertThat(model.uiState.value.isStillProcessing).isTrue()
            assertThat(dismissals).isEqualTo(0)
            verify(exactly = 0) { messageSender.send(any()) }
            coVerify(exactly = 1) { placeOrderUseCase(any(), any(), any(), any()) }
        }

    @Test
    fun `GIVEN an order sent without an answer WHEN the book shows it filled THEN a toast names the stake AND the sheet closes`() =
        runSheetTest {
            // Arrange
            coEvery { placeOrderUseCase(any(), any(), any(), any()) } returns
                PredictionPlaceOrderError.Ambiguous(detail = "timeout", orderHash = ORDER_HASH).left()
            coEvery { awaitDelayedOrderUseCase(addresses = ADDRESSES, orderId = ORDER_HASH, route = any()) } returns
                DelayedPredictionOrderOutcome.Matched(
                    order = PredictionOrderState(
                        status = PredictionOrderStatus.Matched,
                        price = BigDecimal("0.5"),
                        originalSize = BigDecimal("20"),
                        sizeMatched = BigDecimal("20"),
                    ),
                )
            val model = openSheet()

            // Act
            model.tapPlace()
            runCurrent()

            // Assert
            verifyToast(
                label = resourceReference(R.string.prediction_quick_trade_placed, wrappedList("$10")),
                appearance = TangemToast.Appearance.Info,
            )
            assertThat(dismissals).isEqualTo(1)
        }

    @Test
    fun `GIVEN an order accepted with no word of its fill WHEN it is placed THEN the sheet says it is still processing`() =
        runSheetTest {
            // Arrange
            coEvery { placeOrderUseCase(any(), any(), any(), any()) } returns
                createPlaceResult(status = "live").right()
            val model = openSheet()

            // Act
            model.tapPlace()
            runCurrent()

            // Assert
            assertThat(model.uiState.value.isStillProcessing).isTrue()
            assertThat(dismissals).isEqualTo(0)
            verify(exactly = 0) { messageSender.send(any()) }
        }

    @Test
    fun `GIVEN no answer from the exchange WHEN it is placed THEN the sheet says it is still processing`() =
        runSheetTest {
            // Arrange
            coEvery { placeOrderUseCase(any(), any(), any(), any()) } returns
                PredictionPlaceOrderError.Ambiguous(detail = "timeout", orderHash = ORDER_HASH).left()
            coEvery { awaitDelayedOrderUseCase(addresses = ADDRESSES, orderId = ORDER_HASH, route = any()) } returns
                DelayedPredictionOrderOutcome.Unconfirmed
            val model = openSheet()

            // Act
            model.tapPlace()
            runCurrent()

            // Assert
            assertThat(model.uiState.value.isStillProcessing).isTrue()
            assertThat(dismissals).isEqualTo(0)
            verify(exactly = 0) { messageSender.send(any()) }
            verify(exactly = 1) { fundingWindow.open(userWalletId = USER_WALLET_ID) }
            verify(exactly = 1) { reportOrderUseCase(USER_WALLET_ID, any()) }
        }

    @Test
    fun `GIVEN an order being signed WHEN the screen pauses and resumes THEN prices wait for the result`() = runSheetTest {
        // Arrange
        val signature = CompletableDeferred<Unit>()
        coEvery { signOrderInteractor(request = any()) } coAnswers {
            signature.await()
            PredictionOrderFailure.Signing(error = PolymarketSigningError.UserCancelled).left()
        }
        val model = openSheet()
        model.tapPlace()
        runCurrent()

        // Act
        model.onPause()
        model.onResume()
        advanceTimeBy(delayTimeMillis = 2 * QUOTE_POLL_INTERVAL_MILLIS)
        runCurrent()
        coVerify(exactly = 1) { getQuoteUseCase(userWalletId = any(), request = any()) }
        signature.complete(Unit)
        runCurrent()

        // Assert
        coVerify(exactly = 1) { getQuoteUseCase(userWalletId = any(), request = any()) }
        assertThat(model.uiState.value.order.submit).isEqualTo(SubmitUM.Idle)
    }

    @Test
    fun `GIVEN support asked after a broken fill WHEN another order is being signed by then THEN the sheet stays`() =
        runSheetTest {
            // Arrange
            coEvery { placeOrderUseCase(any(), any(), any(), any()) } returns
                createPlaceResult(takingAmount = BigDecimal.ZERO).right()
            val dialog = slot<DialogMessage>()
            every { messageSender.send(capture(dialog)) } returns Unit
            val walletInfo = CompletableDeferred<Unit>()
            coEvery { getWalletMetaInfoUseCase(userWalletId = USER_WALLET_ID) } coAnswers {
                walletInfo.await()
                mockk<WalletMetaInfo>().right()
            }
            val model = openSheet()
            model.tapPlace()
            runCurrent()
            dialog.captured.firstAction.onClick()
            runCurrent()
            coEvery { signOrderInteractor(request = any()) } coAnswers { awaitCancellation() }
            advanceTimeBy(delayTimeMillis = QUOTE_POLL_INTERVAL_MILLIS)
            runCurrent()
            model.tapPlace()
            runCurrent()

            // Act
            walletInfo.complete(Unit)
            runCurrent()

            // Assert
            coVerify(exactly = 1) { sendFeedbackEmailUseCase(any()) }
            assertThat(model.isSubmitting()).isTrue()
            assertThat(dismissals).isEqualTo(0)
        }

    @Test
    fun `GIVEN a broken fill WHEN close is tapped on its dialog THEN the sheet closes`() = runSheetTest {
        // Arrange
        coEvery { placeOrderUseCase(any(), any(), any(), any()) } returns
            createPlaceResult(takingAmount = BigDecimal.ZERO).right()
        val dialog = slot<DialogMessage>()
        every { messageSender.send(capture(dialog)) } returns Unit
        val model = openSheet()
        model.tapPlace()
        runCurrent()

        // Act
        dialog.captured.secondAction?.onClick()

        // Assert
        assertThat(dialog.captured.isDismissable).isFalse()
        assertThat(dismissals).isEqualTo(1)
    }

    @Test
    fun `GIVEN an order still processing WHEN close is tapped THEN the sheet closes`() = runSheetTest {
        // Arrange
        coEvery { placeOrderUseCase(any(), any(), any(), any()) } returns
            createPlaceResult(status = "delayed").right()
        coEvery { awaitDelayedOrderUseCase(addresses = ADDRESSES, orderId = ORDER_ID) } returns
            DelayedPredictionOrderOutcome.Unconfirmed
        val model = openSheet()
        model.tapPlace()
        runCurrent()

        // Act
        model.onCloseClick()

        // Assert
        assertThat(dismissals).isEqualTo(1)
    }

    @Test
    fun `GIVEN an order being signed WHEN close and the live market are tapped THEN the sheet stays`() = runSheetTest {
        // Arrange
        coEvery { signOrderInteractor(request = any()) } coAnswers { awaitCancellation() }
        val model = openSheet()
        model.tapPlace()
        runCurrent()

        // Act
        model.onCloseClick()
        model.onLiveMarketClick()
        model.onSlippageClick()

        // Assert
        assertThat(model.isSubmitting()).isTrue()
        assertThat(dismissals to liveMarketClicks).isEqualTo(0 to 0)
        assertThat(model.slippagePicker.state.value.value).isEmpty()
    }

    @Test
    fun `GIVEN an open sheet WHEN close is tapped THEN the sheet closes`() = runSheetTest {
        // Arrange
        val model = openSheet()

        // Act
        model.onCloseClick()

        // Assert
        assertThat(dismissals).isEqualTo(1)
    }

    @Test
    fun `GIVEN the slippage picker WHEN another slippage is confirmed THEN the order is priced with it AND the picker closes`() =
        runSheetTest {
            // Arrange
            val model = openSheet()
            val picker = FakeSlotHost(model.slippageNavigation)

            // Act
            model.onSlippageClick()
            val opened = picker.configuration to model.slippagePicker.state.value.value
            model.slippagePicker.onSlippagePresetClick(percent = BigDecimal(10))
            model.slippagePicker.onSlippageConfirmClick()
            runCurrent()

            // Assert
            assertThat(opened).isEqualTo(Unit to "3")
            assertThat(picker.configuration).isNull()
            assertThat(model.uiState.value.order.slippage.percent).isEqualTo(BigDecimal(10))
            coVerify(exactly = 0) {
                getQuoteUseCase(userWalletId = any(), request = match { it.slippagePercent == BigDecimal(10) })
            }
        }

    @Test
    fun `GIVEN an open sheet WHEN a preset is tapped THEN its amount replaces the stake`() = runSheetTest {
        // Arrange
        val model = openSheet()
        val preset = model.uiState.value.presets.first()

        // Act
        model.onPresetClick(preset = preset)
        runCurrent()

        // Assert
        assertThat(model.uiState.value.presets.map { it.label })
            .containsExactly("$20", "$100", "$500", "$1,000")
            .inOrder()
        assertThat(preset.label).isEqualTo("$20")
        assertThat(model.uiState.value.order.amountValue).isEqualTo("20")
    }

    @Test
    fun `GIVEN a zero balance WHEN max availability is read and clicked in sheet THEN max is disabled and ignored`() =
        runSheetTest {
            // Arrange
            statusFlow.value = activeStatus(balance = BigDecimal.ZERO)
            val model = openSheet(order = BUY_ORDER.copy(amount = null))

            // Act
            val isEnabled = model.uiState.value.order.isMaxPresetEnabled()
            model.onMaxClick()
            runCurrent()

            // Assert
            assertThat(isEnabled).isFalse()
            assertThat(model.uiState.value.order.amountValue).isEmpty()
        }

    @Test
    fun `GIVEN a one-cent balance WHEN max is clicked in sheet THEN enters zero and clears quote`() =
        runSheetTest {
            // Arrange
            statusFlow.value = activeStatus(balance = BigDecimal("0.01"))
            val model = openSheet()

            // Act
            val isEnabled = model.uiState.value.order.isMaxPresetEnabled()
            model.onMaxClick()
            runCurrent()

            // Assert
            assertThat(isEnabled).isTrue()
            assertThat(model.uiState.value.order.amountValue).isEqualTo("0")
            assertThat(model.uiState.value.order.quote).isEqualTo(QuoteUM.Empty)
        }

    @Test
    fun `GIVEN a sale WHEN the sheet opens THEN it has no presets of a purchase`() = runSheetTest {
        // Arrange
        coEvery { getQuoteUseCase(userWalletId = any(), request = any()) } returns createSellQuote(shares = HELD).right()

        // Act
        val model = openSheet(order = SELL_ORDER)

        // Assert
        assertThat(model.uiState.value.presets).isEmpty()
    }

    @Test
    fun `GIVEN an open sale sheet WHEN balances get hidden THEN its order is marked hidden`() = runSheetTest {
        // Arrange
        coEvery { getQuoteUseCase(userWalletId = any(), request = any()) } returns createSellQuote(shares = HELD).right()
        val model = openSheet(order = SELL_ORDER)
        val wasHidden = model.uiState.value.order.isBalanceHidden

        // Act
        isBalanceHidden.value = true
        runCurrent()

        // Assert
        assertThat(wasHidden).isFalse()
        assertThat(model.uiState.value.order.isBalanceHidden).isTrue()
    }

    @Test
    fun `GIVEN a prepared session key signing WHEN the plain button is tapped THEN the prepared signing is confirmed`() =
        runSheetTest {
            // Arrange
            every { featureToggles.isPolymarketFastOrdersEnabled } returns true
            sessionKeyWindow.value = SIGNING_WINDOW
            coEvery {
                confirmPreparedSigning(prepared = PREPARED_SIGNING, addresses = ADDRESSES)
            } returns SESSION_ROUTE
            val model = openSheet()

            // Act
            model.tapPlace()
            runCurrent()

            // Assert
            assertThat(model.uiState.value.order.placeButtonStyle).isEqualTo(PlaceButtonStyleUM.PLAIN)
            coVerify(exactly = 1) {
                confirmPreparedSigning(prepared = PREPARED_SIGNING, addresses = ADDRESSES)
            }
            coVerify(exactly = 0) { getSigningRoute(addresses = any()) }
        }

    @Test
    fun `GIVEN the signing window closed WHEN the plain button is tapped THEN no prepared signing is passed`() =
        runSheetTest {
            // Arrange
            every { featureToggles.isPolymarketFastOrdersEnabled } returns true
            sessionKeyWindow.value = SIGNING_WINDOW
            coEvery { getSigningRoute(addresses = ADDRESSES) } returns SESSION_ROUTE
            val model = openSheet()
            sessionKeyWindow.value = null
            runCurrent()

            // Act
            model.onPlaceClick(
                confirmedWith = PlaceButtonStyleUM.PLAIN,
                displayedQuote = model.uiState.value.order.quote,
            )
            runCurrent()

            // Assert
            coVerify(exactly = 0) { confirmPreparedSigning(prepared = any(), addresses = any()) }
            coVerify(exactly = 1) { getSigningRoute(addresses = ADDRESSES) }
        }

    private fun TestScope.openSheet(
        order: PlacePredictionComponent.Params = BUY_ORDER,
        windowEndMillis: Long? = WINDOW_END_MILLIS,
    ): PolymarketQuickOrderModel {
        val startMillis = WINDOW_END_MILLIS - WINDOW_LEFT_MILLIS
        serverNowMillis = { startMillis + testScheduler.currentTime + clockJumpMillis }
        val dispatchers = createTestingCoroutineDispatcherProvider()
        val model = PolymarketQuickOrderModel(
            paramsContainer = MutableParamsContainer(
                value = PolymarketQuickOrderComponent.Params(
                    config = PolymarketQuickOrderConfig(
                        order = order,
                        eventTitle = EVENT_TITLE,
                        windowEndMillis = windowEndMillis,
                    ),
                    onDismiss = { dismissals++ },
                    hasLiveMarket = { hasLiveMarket },
                    onLiveMarketClick = { liveMarketClicks++ },
                ),
            ),
            dispatchers = dispatchers,
            urlOpener = urlOpener,
            messageSender = messageSender,
            clock = { serverNowMillis() },
            quoteEngineFactory = createQuoteEngineFactory(dispatchers = dispatchers),
            orderSubmitterFactory = createOrderSubmitterFactory(testScope = this, dispatchers = dispatchers),
            signingFactory = createSigningFactory(dispatchers = dispatchers),
            liveBuyPricing = PolymarketQuickBuyPricing(
                liveQuotes = liveQuotes,
                getLiveBuyTerms = GetPredictionLiveBuyTermsUseCase(repository = marketData, getQuote = getQuoteUseCase),
            ) { nowMillis },
            quoteFreshness = createQuoteFreshness(),
            analyticsEventHandler = analyticsEventHandler,
        ).also(models::add)
        runCurrent()
        model.onResume()
        runCurrent()
        return model
    }

    @Test
    fun `GIVEN an empty quick buy WHEN the book changes THEN price follows without polling price or terms`() = runSheetTest {
        // Arrange
        val model = openSheet(order = BUY_ORDER.copy(amount = null))

        // Act
        book.value = PolymarketBuyBook(BigDecimal("0.63"), null)
        advanceTimeBy(10_000)
        runCurrent()

        // Assert
        assertThat(model.uiState.value.order.market.outcomePrice).isEqualTo("63¢")
        coVerify(exactly = 0) { getPriceUseCase(any(), any()) }
        coVerify(exactly = 0) { getQuoteUseCase(any(), any()) }
    }

    @Test
    fun `GIVEN a quick buy WHEN its quote fails THEN the header price is a dash`() = runSheetTest {
        // Arrange
        coEvery { getQuoteUseCase(userWalletId = any(), request = any()) } returns
            PredictionOrderQuoteError.Network.left()

        // Act
        val model = openSheet()

        // Assert
        val order = model.uiState.value.order
        assertThat(order.quote).isInstanceOf(QuoteUM.Error::class.java)
        assertThat(order.market.isPriceUnavailable).isTrue()
        assertThat(order.market.priceLabel()).isEqualTo(DASH_SIGN)
    }

    @Test
    fun `GIVEN quick buy terms failed WHEN amount changed THEN terms reload and the best ask replaces the dash`() =
        runSheetTest {
            // Arrange
            coEvery { getQuoteUseCase(userWalletId = any(), request = any()) } returnsMany listOf(
                PredictionOrderQuoteError.Network.left(),
                createQuote().right(),
            )
            val model = openSheet()
            val failed = model.uiState.value.order

            // Act
            model.onAmountChange("12")
            advanceTimeBy(10_000)
            runCurrent()

            // Assert
            val order = model.uiState.value.order
            assertThat(failed.market.priceLabel()).isEqualTo(DASH_SIGN)
            assertThat(order.quote).isInstanceOf(QuoteUM.Content::class.java)
            assertThat(order.market.priceLabel()).isEqualTo("42¢")
            coVerify(exactly = 2) { getQuoteUseCase(any(), any()) }
        }

    @Test
    fun `GIVEN a quick buy WHEN the book and amount change THEN only the user's latest quote can be signed`() = runSheetTest {
        // Arrange
        val model = openSheet()
        val previous = model.uiState.value.order.quote
        fun quote() = (model.uiState.value.order.quote as QuoteUM.Content).signable.quote

        // Act
        model.onAmountChange("12")
        book.value = PolymarketBuyBook(BigDecimal("0.60"), null)
        advanceTimeBy(10_000)
        runCurrent()

        // Assert
        assertThat(quote().notional).isEqualToIgnoringScale(BigDecimal("12"))
        assertThat(quote().averagePrice).isEqualToIgnoringScale(BigDecimal("0.60"))
        coVerify(exactly = 1) { getQuoteUseCase(any(), match { it.amount == BigDecimal("100") }) }
        coVerify(exactly = 0) { getPriceUseCase(any(), any()) }

        model.onPlaceClick(model.uiState.value.order.placeButtonStyle, displayedQuote = previous)
        runCurrent()
        coVerify(exactly = 0) { signOrderInteractor(any()) }

        book.value = null
        runCurrent()
        assertThat(model.uiState.value.order.placeAction).isEqualTo(PlaceActionUM.Unavailable)
        model.tapPlace()
        coVerify(exactly = 0) { signOrderInteractor(any()) }
        book.value = PolymarketBuyBook(BigDecimal("0.55"), null)
        runCurrent()
        val displayed = quote()
        assertThat(displayed.averagePrice).isEqualToIgnoringScale(BigDecimal("0.55"))
        model.tapPlace()
        runCurrent()
        coVerify(exactly = 1) {
            signOrderInteractor(match {
                it.quoteRequest.assetId == ASSET_ID && it.quoteRequest.amount.compareTo(BigDecimal("12")) == 0 &&
                    it.quote == displayed
            })
        }
    }

    @Test
    fun `GIVEN a new tick size WHEN asks move off the old grid THEN terms refresh once`() = runSheetTest {
        // Arrange
        coEvery { marketData.getClobMarketInfo(CONDITION_ID) } returnsMany listOf(
            PolymarketClobMarketInfo(BigDecimal("0.01"), BigDecimal.ZERO, 1).right(),
            PolymarketClobMarketInfo(BigDecimal("0.001"), BigDecimal.ZERO, 1).right(),
        )
        val model = openSheet()

        // Act
        book.value = PolymarketBuyBook(BigDecimal("0.421"), null)
        runCurrent()
        book.value = PolymarketBuyBook(BigDecimal("0.422"), null)
        runCurrent()

        // Assert
        val quote = (model.uiState.value.order.quote as QuoteUM.Content).signable.quote
        assertThat(quote.tickSize).isEqualToIgnoringScale(BigDecimal("0.001"))
        assertThat(quote.averagePrice).isEqualToIgnoringScale(BigDecimal("0.422"))
        coVerify(exactly = 2) { marketData.getClobMarketInfo(CONDITION_ID) }
        coVerify(exactly = 2) { getQuoteUseCase(any(), any()) }
    }

    @Test
    fun `GIVEN quick order opened WHEN resumed again THEN OrderScreenOpened is sent once with origin and side`() =
        runSheetTest {
            // Arrange
            val origin = PredictionsAnalytics.Origin.eventDetails(
                PredictionsAnalytics.Category.from(PolymarketCategoryIcon.CRYPTO),
            )
            val order = BUY_ORDER.copy(orderOrigin = origin)

            // Act
            val model = openSheet(order = order)
            model.onPause()
            model.onResume()
            runCurrent()

            // Assert
            verify(exactly = 1) {
                analyticsEventHandler.send(
                    PredictionsAnalyticsEvent.OrderScreenOpened(
                        order = PredictionsAnalytics.Order(
                            action = PredictionsAnalytics.OrderAction.Open,
                            origin = origin,
                            event = order.analyticsEvent,
                        ),
                    ),
                )
            }
        }

    @Test
    fun `GIVEN quick sell order opened WHEN resumed again THEN OrderScreenOpened is sent once with Close action`() =
        runSheetTest {
            // Arrange
            val origin = PredictionsAnalytics.Origin.eventDetails(
                PredictionsAnalytics.Category.from(PolymarketCategoryIcon.CRYPTO),
            )
            val order = SELL_ORDER.copy(orderOrigin = origin)
            coEvery { getQuoteUseCase(userWalletId = any(), request = any()) } returns
                createSellQuote(shares = HELD).right()

            // Act
            val model = openSheet(order = order)
            model.onPause()
            model.onResume()
            runCurrent()

            // Assert
            verify(exactly = 1) {
                analyticsEventHandler.send(
                    PredictionsAnalyticsEvent.OrderScreenOpened(
                        order = PredictionsAnalytics.Order(
                            action = PredictionsAnalytics.OrderAction.Close,
                            origin = origin,
                            event = order.analyticsEvent,
                        ),
                    ),
                )
            }
        }

    @Test
    fun `GIVEN quick sell order WHEN stale quote tapped THEN sends OrderResult Failed QuoteExpired`() = runSheetTest {
        // Arrange
        val origin = PredictionsAnalytics.Origin.eventDetails(
            PredictionsAnalytics.Category.from(PolymarketCategoryIcon.CRYPTO),
        )
        val order = SELL_ORDER.copy(orderOrigin = origin)
        coEvery { getQuoteUseCase(userWalletId = any(), request = any()) } returns createSellQuote(shares = HELD).right()
        val model = openSheet(order = order)

        // Act
        nowMillis += QUOTE_STALE_AGE_MILLIS
        model.tapPlace()
        runCurrent()

        // Assert
        verify(exactly = 1) {
            analyticsEventHandler.send(
                PredictionsAnalyticsEvent.OrderResult(
                    order = order.analyticsOrder,
                    result = PredictionsAnalytics.OrderResult.Failed,
                    errorCode = PredictionsAnalytics.OrderErrorCode.QuoteExpired,
                ),
            )
        }
    }

    @Test
    fun `GIVEN quick buy order WHEN placed and filled THEN sends OrderResult Filled with amounts`() = runSheetTest {
        // Arrange
        val origin = PredictionsAnalytics.Origin.eventDetails(
            PredictionsAnalytics.Category.from(PolymarketCategoryIcon.SPORTS),
        )
        val order = BUY_ORDER.copy(orderOrigin = origin)
        val model = openSheet(order = order)
        val submittedQuote = (model.uiState.value.order.quote as QuoteUM.Content).signable.quote

        // Act
        model.tapPlace()
        runCurrent()

        // Assert
        verify(exactly = 1) {
            analyticsEventHandler.send(
                PredictionsAnalyticsEvent.OrderResult(
                    order = order.analyticsOrder,
                    result = PredictionsAnalytics.OrderResult.Filled,
                    amounts = PredictionsAnalytics.OrderAmounts.from(
                        quote = submittedQuote,
                        action = order.analyticsOrder.action,
                    ),
                ),
            )
        }
    }

    private fun PolymarketQuickOrderModel.tapPlace() =
        onPlaceClick(confirmedWith = uiState.value.order.placeButtonStyle, displayedQuote = uiState.value.order.quote)

    private fun verifyToast(label: TextReference, appearance: TangemToast.Appearance, times: Int = 1) {
        verify(exactly = times) {
            messageSender.send(match<TangemToastMessage> { it.label == label && it.appearance == appearance })
        }
    }

    private fun timeLeft(time: String): TextReference =
        resourceReference(R.string.prediction_crypto_time_left, wrappedList(time))

    private fun windowEvent(
        nextWindows: List<PolymarketCryptoNextWindow> = listOf(
            PolymarketCryptoNextWindow(
                eventId = "event-next",
                start = Instant.ofEpochMilli(WINDOW_END_MILLIS),
                end = Instant.ofEpochMilli(WINDOW_END_MILLIS + WINDOW_MILLIS),
            ),
        ),
        liveEventId: String? = EVENT_ID,
    ): PolymarketEvent = createEvent(conditionId = CONDITION_ID).copy(
        cryptoWindow = PolymarketCryptoWindow(
            start = Instant.ofEpochMilli(WINDOW_END_MILLIS - WINDOW_MILLIS),
            end = Instant.ofEpochMilli(WINDOW_END_MILLIS),
            priceFeed = null,
            priceToBeat = null,
            finalPrice = null,
            nextWindows = nextWindows,
            liveEventId = liveEventId,
        ),
    )

    private fun runSheetTest(block: suspend TestScope.() -> Unit) = runTest {
        try {
            block()
        } finally {
            models.forEach(Model::onDestroy)
            models.clear()
        }
    }

    private fun verifyReported(
        side: PredictionOrderSide,
        fill: PolymarketPlacedOrder.Fill,
        shares: BigDecimal = BigDecimal("23.14814"),
    ) {
        val order = PolymarketPlacedOrder(
            conditionId = CONDITION_ID,
            assetId = ASSET_ID,
            side = side,
            shares = shares,
            fill = fill,
        )
        verify(exactly = 1) { reportOrderUseCase(USER_WALLET_ID, order) }
    }

    private companion object {
        const val EVENT_TITLE = "Bitcoin Up or Down"
        const val WINDOW_MILLIS = 300_000L
        const val WINDOW_END_MILLIS = 1_800_000_300_000L
        const val WINDOW_LEFT_MILLIS = 30_000L
        const val QUOTE_STALE_AGE_MILLIS = 30_001L
        val HELD = BigDecimal("51.234567")
        val BUY_ORDER = BUY_PARAMS.copy(amount = BigDecimal(10), closesAtMillis = WINDOW_END_MILLIS)
        val SELL_ORDER = SELL_PARAMS.copy(closesAtMillis = WINDOW_END_MILLIS)
    }
}