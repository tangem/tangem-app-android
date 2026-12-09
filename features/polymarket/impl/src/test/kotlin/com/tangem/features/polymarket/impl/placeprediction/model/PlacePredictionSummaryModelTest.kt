package com.tangem.features.polymarket.impl.placeprediction.model

import arrow.core.Either
import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.core.ui.R
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.message.DialogMessage
import com.tangem.domain.feedback.models.FeedbackEmailType
import com.tangem.domain.feedback.models.WalletMetaInfo
import com.tangem.domain.models.network.Network
import com.tangem.domain.polymarket.PolymarketCollateralCurrencyFactory
import com.tangem.domain.polymarket.interactor.PredictionSignRequest
import com.tangem.domain.polymarket.model.PolymarketAuthError
import com.tangem.domain.polymarket.model.PolymarketBalanceAllowance
import com.tangem.domain.polymarket.model.PolymarketEvent
import com.tangem.domain.polymarket.model.PolymarketEventError
import com.tangem.domain.polymarket.model.PolymarketMarketVersion
import com.tangem.domain.polymarket.model.PolymarketPlacedOrder
import com.tangem.domain.polymarket.model.PolymarketPositionsError
import com.tangem.domain.polymarket.model.PolymarketSigningError
import com.tangem.domain.polymarket.model.PredictionOrderFailure
import com.tangem.domain.polymarket.model.PredictionOrderQuoteRequest
import com.tangem.domain.polymarket.model.PredictionOrderSide
import com.tangem.domain.polymarket.model.PredictionOrderSigningRoute
import com.tangem.domain.polymarket.model.PredictionOrderState
import com.tangem.domain.polymarket.model.PredictionOrderStatus
import com.tangem.domain.polymarket.model.PredictionOrderValidationError
import com.tangem.domain.polymarket.model.PredictionPlaceOrderError
import com.tangem.domain.polymarket.model.PredictionQuoteStatus
import com.tangem.domain.polymarket.usecase.DelayedPredictionOrderOutcome
import com.tangem.features.polymarket.impl.common.FakeSlotHost
import com.tangem.features.polymarket.impl.common.analytics.PredictionsAnalytics
import com.tangem.features.polymarket.impl.common.analytics.PredictionsAnalyticsEvent
import com.tangem.features.polymarket.impl.navigation.PolymarketRoute
import com.tangem.features.polymarket.impl.placeprediction.PlacePredictionRoute
import com.tangem.features.polymarket.impl.placeprediction.entity.DEFAULT_SLIPPAGE_PERCENT
import com.tangem.features.polymarket.impl.placeprediction.entity.OrderSideUM
import com.tangem.features.polymarket.impl.placeprediction.entity.PlaceButtonStyleUM
import com.tangem.features.polymarket.impl.placeprediction.entity.PlaceResultUM
import com.tangem.features.polymarket.impl.placeprediction.entity.PredictionFeeSheetUM
import com.tangem.features.polymarket.impl.placeprediction.entity.PredictionNotificationUM
import com.tangem.features.polymarket.impl.placeprediction.entity.QuoteUM
import com.tangem.features.polymarket.impl.placeprediction.entity.PaymentAmountErrorUM
import com.tangem.features.polymarket.impl.placeprediction.entity.SellPositionUM
import com.tangem.features.polymarket.impl.placeprediction.entity.SharesProceedsUM
import com.tangem.features.polymarket.impl.placeprediction.entity.SlippageUM
import com.tangem.features.polymarket.impl.placeprediction.entity.SubmitUM
import com.tangem.features.polymarket.impl.placeprediction.entity.balance
import com.tangem.features.polymarket.impl.placeprediction.entity.balanceShortfall
import com.tangem.features.polymarket.impl.placeprediction.entity.isPlaceButtonEnabled
import com.tangem.features.polymarket.impl.placeprediction.entity.isReadyToPlace
import com.tangem.features.polymarket.impl.placeprediction.model.converter.PredictionFeeSheetUMConverter
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import io.mockk.verifyOrder
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import java.math.BigDecimal
import java.time.Instant


@OptIn(ExperimentalCoroutinesApi::class)
internal class PlacePredictionSummaryModelTest : PlacePredictionModelTestBase() {

    @Test
    fun `GIVEN balances shown on summary WHEN the user hides them THEN the summary is marked hidden`() = runTest {
        // Arrange
        val amountModel = createAmountModel(testScope = this)
        advanceUntilIdle()
        amountModel.onResume()
        amountModel.onAmountChange(value = "10")
        advanceTimeBy(delayTimeMillis = QUOTE_DEBOUNCE_MILLIS + 1)
        val model = createSummaryModel(testScope = this, amountModel = amountModel)
        advanceUntilIdle()
        val wasHidden = model.uiState.value.isBalanceHidden

        // Act
        isBalanceHidden.value = true
        advanceUntilIdle()

        // Assert
        assertThat(wasHidden).isFalse()
        assertThat(model.uiState.value.isBalanceHidden).isTrue()
    }

    @Nested
    inner class Submission {

        @Test
        fun `GIVEN a quote at the display bound WHEN placed THEN signing keeps the raw quote`() = runTest {
            // Arrange
            val quote = createQuote().copy(averagePrice = BigDecimal("0.9995"))
            coEvery { getQuoteUseCase(any(), request = any()) } returns quote.right()
            val amountModel = createAmountModel(testScope = this)
            advanceUntilIdle()
            amountModel.onResume()
            amountModel.onAmountChange(value = "10")
            advanceTimeBy(delayTimeMillis = QUOTE_DEBOUNCE_MILLIS + 1)
            val model = createSummaryModel(testScope = this, amountModel = amountModel)

            // Act
            model.tapPlace()
            advanceUntilIdle()

            // Assert
            assertThat(model.uiState.value.market.outcomePrice).isEqualTo("99.9¢")
            coVerify(exactly = 1) { signOrderInteractor(request = match { it.quote == quote }) }
            verify {
                router.replaceAll(
                    match<PlacePredictionRoute.Status> { it.market.outcomePrice == "99.9¢" },
                    onComplete = any(),
                )
            }

            model.onDestroy()
        }

        @Test
        fun `GIVEN submit started WHEN poll interval elapses THEN quote NOT requested`() = runTest {
            // Arrange
            val amountModel = createAmountModel(testScope = this)
            advanceUntilIdle()
            amountModel.onResume()
            amountModel.onAmountChange(value = "10")
            advanceTimeBy(delayTimeMillis = QUOTE_DEBOUNCE_MILLIS + 1)
            val model = createSummaryModel(testScope = this, amountModel = amountModel)

            // Act
            model.tapPlace()
            advanceTimeBy(delayTimeMillis = QUOTE_POLL_INTERVAL_MILLIS * 3)

            // Assert
            coVerify(exactly = 1) { getQuoteUseCase(any(), request = any()) }
            assertThat(model.uiState.value.submit).isNotEqualTo(SubmitUM.Idle)

            model.onDestroy()
        }

        @Test
        fun `GIVEN a priced quote WHEN place clicked twice THEN the order is signed once`() = runTest {
            // Arrange
            val amountModel = createAmountModel(testScope = this)
            advanceUntilIdle()
            amountModel.onResume()
            amountModel.onAmountChange(value = "10")
            advanceTimeBy(delayTimeMillis = QUOTE_DEBOUNCE_MILLIS + 1)
            val model = createSummaryModel(testScope = this, amountModel = amountModel)

            // Act
            model.tapPlace()
            model.tapPlace()
            advanceUntilIdle()

            // Assert
            coVerify(exactly = 1) { signOrderInteractor(request = any()) }
            coVerify(exactly = 1) { placeOrderUseCase(any(), any(), PolymarketMarketVersion.V1) }

            model.onDestroy()
        }

        @Test
        fun `GIVEN the order fills WHEN place clicked THEN the status step replaces the stack`() = runTest {
            // Arrange
            val amountModel = createAmountModel(testScope = this)
            advanceUntilIdle()
            amountModel.onResume()
            amountModel.onAmountChange(value = "10")
            advanceTimeBy(delayTimeMillis = QUOTE_DEBOUNCE_MILLIS + 1)
            val model = createSummaryModel(testScope = this, amountModel = amountModel)
            var submitWhilePosting: SubmitUM? = null
            coEvery { placeOrderUseCase(any(), any(), any()) } answers {
                submitWhilePosting = model.uiState.value.submit
                createPlaceResult().right()
            }

            // Act
            model.tapPlace()
            advanceUntilIdle()

            // Assert
            assertThat(submitWhilePosting).isEqualTo(SubmitUM.Posting)
            val result = (model.uiState.value.submit as SubmitUM.Result).result
            assertThat(result).isInstanceOf(PlaceResultUM.Filled::class.java)
            assertThat((result as PlaceResultUM.Filled).collateralAmount).isEqualTo(BigDecimal("10"))
            verify { router.replaceAll(any<PlacePredictionRoute.Status>(), onComplete = any()) }

            model.onDestroy()
        }

        @ParameterizedTest
        @ValueSource(strings = ["10", "23.2"])
        fun `GIVEN a buy fills WHEN place clicked THEN balance and positions refresh`(filledShares: String) = runTest {
            // Arrange
            val amountModel = createAmountModel(testScope = this)
            advanceUntilIdle()
            amountModel.onResume()
            amountModel.onAmountChange(value = "10")
            advanceTimeBy(delayTimeMillis = QUOTE_DEBOUNCE_MILLIS + 1)
            val model = createSummaryModel(testScope = this, amountModel = amountModel)

            coEvery { placeOrderUseCase(any(), any(), any()) } returns
                createPlaceResult(takingAmount = BigDecimal(filledShares)).right()

            // Act
            model.tapPlace()
            advanceUntilIdle()

            // Assert
            verify(exactly = 1) { fundingWindow.open(userWalletId = USER_WALLET_ID) }
            val order = PolymarketPlacedOrder(
                conditionId = null,
                assetId = ASSET_ID,
                side = PredictionOrderSide.BUY,
                shares = BigDecimal("23.2"),
                fill = PolymarketPlacedOrder.Fill.Confirmed(isPositionClosed = false),
            )
            verify(exactly = 1) { reportOrderUseCase(USER_WALLET_ID, order) }

            model.onDestroy()
        }

        @Test
        fun `GIVEN the exchange found no match WHEN place clicked THEN no balance window opens`() = runTest {
            // Arrange
            val amountModel = createAmountModel(testScope = this)
            advanceUntilIdle()
            amountModel.onResume()
            amountModel.onAmountChange(value = "10")
            advanceTimeBy(delayTimeMillis = QUOTE_DEBOUNCE_MILLIS + 1)
            val model = createSummaryModel(testScope = this, amountModel = amountModel)
            coEvery { placeOrderUseCase(any(), any(), any()) } returns
                PredictionPlaceOrderError.NoLiquidity(detail = "no orders found to match with FAK order").left()

            // Act
            model.tapPlace()
            advanceUntilIdle()

            // Assert
            verify(exactly = 0) { fundingWindow.open(userWalletId = any()) }
            verify(exactly = 0) { reportOrderUseCase(any(), any()) }

            model.onDestroy()
        }

        @Test
        fun `GIVEN no answer from the exchange WHEN place clicked THEN the balance window still opens`() = runTest {
            // Arrange
            val amountModel = createAmountModel(testScope = this)
            advanceUntilIdle()
            amountModel.onResume()
            amountModel.onAmountChange(value = "10")
            advanceTimeBy(delayTimeMillis = QUOTE_DEBOUNCE_MILLIS + 1)
            val model = createSummaryModel(testScope = this, amountModel = amountModel)
            coEvery { placeOrderUseCase(any(), any(), any()) } returns
                PredictionPlaceOrderError.Ambiguous(detail = "the exchange never answered", orderHash = ORDER_HASH).left()
            coEvery { awaitDelayedOrderUseCase(addresses = ADDRESSES, orderId = ORDER_HASH) } returns
                DelayedPredictionOrderOutcome.Unconfirmed

            // Act
            model.tapPlace()
            advanceUntilIdle()

            // Assert
            verify(exactly = 1) { fundingWindow.open(userWalletId = USER_WALLET_ID) }
            verify(exactly = 1) { reportOrderUseCase(USER_WALLET_ID, any()) }

            model.onDestroy()
        }

        @Test
        fun `GIVEN the signature fails WHEN place clicked THEN no balance window opens`() = runTest {
            // Arrange
            val amountModel = createAmountModel(testScope = this)
            advanceUntilIdle()
            amountModel.onResume()
            amountModel.onAmountChange(value = "10")
            advanceTimeBy(delayTimeMillis = QUOTE_DEBOUNCE_MILLIS + 1)
            val model = createSummaryModel(testScope = this, amountModel = amountModel)
            coEvery { signOrderInteractor(request = any()) } returns
                PredictionOrderFailure.Signing(error = PolymarketSigningError.UserCancelled).left()
            amountModel.onPause()

            // Act
            model.tapPlace()
            advanceUntilIdle()

            // Assert
            verify(exactly = 0) { fundingWindow.open(userWalletId = any()) }
            verify(exactly = 0) { reportOrderUseCase(any(), any()) }

            model.onDestroy()
        }

        @Test
        fun `GIVEN the user declines the signature WHEN place clicked THEN the flow returns to idle silently`() =
            runTest {
                // Arrange
                val amountModel = createAmountModel(testScope = this)
                advanceUntilIdle()
                amountModel.onResume()
                amountModel.onAmountChange(value = "10")
                advanceTimeBy(delayTimeMillis = QUOTE_DEBOUNCE_MILLIS + 1)
                val model = createSummaryModel(testScope = this, amountModel = amountModel)
                coEvery { signOrderInteractor(request = any()) } returns
                    PredictionOrderFailure.Signing(error = PolymarketSigningError.UserCancelled).left()
                amountModel.onPause()

                // Act
                model.tapPlace()
                advanceUntilIdle()

                // Assert
                assertThat(model.uiState.value.submit).isEqualTo(SubmitUM.Idle)
                verify(exactly = 0) { messageSender.send(any()) }
                coVerify(exactly = 0) { placeOrderUseCase(any(), any(), any()) }

                model.onDestroy()
            }

        @Test
        fun `GIVEN the order fails its own checks WHEN place clicked THEN nothing is posted`() = runTest {
            // Arrange
            val amountModel = createAmountModel(testScope = this)
            advanceUntilIdle()
            amountModel.onResume()
            amountModel.onAmountChange(value = "10")
            advanceTimeBy(delayTimeMillis = QUOTE_DEBOUNCE_MILLIS + 1)
            val model = createSummaryModel(testScope = this, amountModel = amountModel)
            coEvery { signOrderInteractor(request = any()) } returns
                PredictionOrderFailure.Invalid(
                    error = PredictionOrderValidationError.SignatureNotWrapped(length = 130),
                ).left()
            amountModel.onPause()

            // Act
            model.tapPlace()
            advanceUntilIdle()

            // Assert
            assertThat(model.uiState.value.submit).isEqualTo(SubmitUM.Idle)
            coVerify(exactly = 0) { placeOrderUseCase(any(), any(), any()) }
            verify { messageSender.send(any()) }

            model.onDestroy()
        }

        @Test
        fun `GIVEN the exchange found no match WHEN place clicked THEN the flow ends on the no-liquidity result`() =
            runTest {
                // Arrange
                val amountModel = createAmountModel(testScope = this)
                advanceUntilIdle()
                amountModel.onResume()
                amountModel.onAmountChange(value = "10")
                advanceTimeBy(delayTimeMillis = QUOTE_DEBOUNCE_MILLIS + 1)
                val model = createSummaryModel(testScope = this, amountModel = amountModel)
                coEvery { placeOrderUseCase(any(), any(), any()) } returns
                    PredictionPlaceOrderError.NoLiquidity(detail = "no orders found to match with FAK order").left()

                // Act
                model.tapPlace()
                advanceUntilIdle()

                // Assert
                assertThat(model.uiState.value.submit).isInstanceOf(SubmitUM.Result::class.java)
                assertThat((model.uiState.value.submit as SubmitUM.Result).result)
                    .isInstanceOf(PlaceResultUM.NotFilled::class.java)
                verify { router.replaceAll(any<PlacePredictionRoute.Status>()) }
                verify(exactly = 0) { messageSender.send(any()) }

                model.onDestroy()
            }

        @Test
        fun `GIVEN the exchange refuses the credentials WHEN place clicked THEN the flow returns to idle silently`() =
            runTest {
                // Arrange
                val amountModel = createAmountModel(testScope = this)
                advanceUntilIdle()
                amountModel.onResume()
                amountModel.onAmountChange(value = "10")
                advanceTimeBy(delayTimeMillis = QUOTE_DEBOUNCE_MILLIS + 1)
                val model = createSummaryModel(testScope = this, amountModel = amountModel)
                coEvery { placeOrderUseCase(any(), any(), any()) } returns
                    PredictionPlaceOrderError.Unauthorized(detail = "Unauthorized/Invalid api key").left()
                amountModel.onPause()

                // Act
                model.tapPlace()
                advanceUntilIdle()

                // Assert
                assertThat(model.uiState.value.submit).isEqualTo(SubmitUM.Idle)
                verify(exactly = 0) { messageSender.send(any()) }

                model.onDestroy()
            }

        @Test
        fun `GIVEN a matched order filled no shares WHEN close is tapped on the failure dialog THEN the order closes`() =
            runTest {
                // Arrange
                val amountModel = createAmountModel(testScope = this)
                advanceUntilIdle()
                amountModel.onResume()
                amountModel.onAmountChange(value = "10")
                advanceTimeBy(delayTimeMillis = QUOTE_DEBOUNCE_MILLIS + 1)
                val model = createSummaryModel(testScope = this, amountModel = amountModel)
                coEvery { placeOrderUseCase(any(), any(), any()) } returns
                    createPlaceResult(takingAmount = BigDecimal.ZERO).right()
                val dialog = slot<DialogMessage>()
                every { messageSender.send(capture(dialog)) } returns Unit
                amountModel.onPause()
                model.tapPlace()
                advanceUntilIdle()

                // Act
                dialog.captured.secondAction?.onClick()

                // Assert
                assertThat(model.uiState.value.submit).isEqualTo(SubmitUM.Idle)
                verify(exactly = 0) { router.replaceAll(any<PlacePredictionRoute.Status>()) }
                verifyOrder {
                    router.popTo(PlacePredictionRoute.Amount)
                    router.pop()
                }

                model.onDestroy()
            }

        @Test
        fun `GIVEN no answer from the exchange WHEN place clicked THEN the fill found by the order hash is the result`() =
            runTest {
                // Arrange
                val amountModel = createAmountModel(testScope = this)
                advanceUntilIdle()
                amountModel.onResume()
                amountModel.onAmountChange(value = "10")
                advanceTimeBy(delayTimeMillis = QUOTE_DEBOUNCE_MILLIS + 1)
                val model = createSummaryModel(testScope = this, amountModel = amountModel)
                coEvery { placeOrderUseCase(any(), any(), any()) } returns
                    PredictionPlaceOrderError.Ambiguous(detail = "timeout", orderHash = ORDER_HASH).left()
                var submitWhileReading: SubmitUM? = null
                coEvery { awaitDelayedOrderUseCase(addresses = ADDRESSES, orderId = ORDER_HASH) } answers {
                    submitWhileReading = model.uiState.value.submit
                    DelayedPredictionOrderOutcome.Matched(
                        order = PredictionOrderState(
                            status = PredictionOrderStatus.Matched,
                            price = BigDecimal("0.5"),
                            originalSize = BigDecimal("23.2"),
                            sizeMatched = BigDecimal("23.2"),
                        ),
                    )
                }

                // Act
                model.tapPlace()
                advanceUntilIdle()

                // Assert
                assertThat(submitWhileReading).isEqualTo(SubmitUM.AwaitingFill)
                assertThat((model.uiState.value.submit as SubmitUM.Result).result).isEqualTo(
                    PlaceResultUM.Filled(
                        placedAt = (model.uiState.value.submit as SubmitUM.Result).result.placedAt,
                        collateralAmount = BigDecimal("11.60"),
                        shares = BigDecimal("23.2"),
                        fee = BigDecimal("0.4"),
                        total = BigDecimal("12.00"),
                    ),
                )
                verify(exactly = 0) { messageSender.send(any()) }
                verify(exactly = 1) { router.replaceAll(any<PlacePredictionRoute.Status>(), onComplete = any()) }
                coVerify(exactly = 1) { placeOrderUseCase(any(), any(), any()) }

                model.onDestroy()
            }

        @Test
        fun `GIVEN the exchange refuses the order WHEN place clicked THEN summary shows the support dialog`() =
            runTest {
                // Arrange
                val amountModel = createAmountModel(testScope = this)
                advanceUntilIdle()
                amountModel.onResume()
                amountModel.onAmountChange(value = "10")
                advanceTimeBy(delayTimeMillis = QUOTE_DEBOUNCE_MILLIS + 1)
                val model = createSummaryModel(testScope = this, amountModel = amountModel)
                coEvery { placeOrderUseCase(any(), any(), any()) } returns
                    PredictionPlaceOrderError.Rejected(detail = "invalid amount").left()
                val dialog = slot<DialogMessage>()
                every { messageSender.send(capture(dialog)) } returns Unit
                val walletMetaInfo = mockk<WalletMetaInfo>()
                coEvery { getWalletMetaInfoUseCase(userWalletId = USER_WALLET_ID) } returns walletMetaInfo.right()

                // Act
                model.tapPlace()
                advanceUntilIdle()

                // Assert
                assertThat(model.uiState.value.submit).isEqualTo(SubmitUM.Idle)
                assertThat(dialog.captured.title).isEqualTo(resourceReference(R.string.common_something_went_wrong))
                assertThat(dialog.captured.message)
                    .isEqualTo(resourceReference(R.string.prediction_place_error_description))
                assertThat(dialog.captured.firstAction.title).isEqualTo(resourceReference(R.string.common_support))
                assertThat(dialog.captured.secondAction).isNotNull()
                verify(exactly = 1) { messageSender.send(any<DialogMessage>()) }
                verify(exactly = 0) { router.replaceAll(any<PlacePredictionRoute.Status>(), onComplete = any()) }
                coVerify(exactly = 1) { placeOrderUseCase(any(), any(), any()) }
                coVerify(exactly = 0) { sendFeedbackEmailUseCase(any()) }

                // Act
                dialog.captured.firstAction.onClick()
                advanceUntilIdle()

                // Assert
                coVerify(exactly = 1) {
                    sendFeedbackEmailUseCase(type = FeedbackEmailType.DirectUserRequest(walletMetaInfo = walletMetaInfo))
                }

                model.onDestroy()
            }

        @Test
        fun `GIVEN the exchange finds the balance short AND a re-read confirms it WHEN place clicked THEN summary shows the new balance without a dialog`() =
            runTest {
                // Arrange
                var balance = BigDecimal("100")
                coEvery { getBalanceInteractor(addresses = ADDRESSES) } answers {
                    PolymarketBalanceAllowance(balance = balance, allowances = emptyMap()).right()
                }
                val amountModel = createAmountModel(testScope = this)
                advanceUntilIdle()
                amountModel.onResume()
                amountModel.onAmountChange(value = "10")
                advanceTimeBy(delayTimeMillis = QUOTE_DEBOUNCE_MILLIS + 1)
                val model = createSummaryModel(testScope = this, amountModel = amountModel)
                coEvery { placeOrderUseCase(any(), any(), any()) } answers {
                    balance = BigDecimal("5")
                    PredictionPlaceOrderError.InsufficientBalance(detail = "not enough balance / allowance").left()
                }

                // Act
                model.tapPlace()
                advanceUntilIdle()

                // Assert
                assertThat(model.uiState.value.submit).isEqualTo(SubmitUM.Idle)
                assertThat(model.uiState.value.order.balance).isEqualTo(BigDecimal("5"))
                assertThat(model.uiState.value.isReadyToPlace).isFalse()
                assertThat(model.uiState.value.isPlaceButtonEnabled).isFalse()
                assertThat(model.uiState.value.balanceShortfall).isEqualTo(PaymentAmountErrorUM.NotEnoughForBet)
                verify(exactly = 0) { messageSender.send(any()) }
                verify(exactly = 1) { analyticsEventHandler.send(any<PredictionsAnalyticsEvent.OrderResult>()) }
                verify(exactly = 1) {
                    analyticsEventHandler.send(
                        PredictionsAnalyticsEvent.OrderResult(
                            order = BUY_PARAMS.analyticsOrder,
                            result = PredictionsAnalytics.OrderResult.Failed,
                            errorCode = PredictionsAnalytics.OrderErrorCode.Rejected,
                        ),
                    )
                }

                model.onDestroy()
            }

        @Test
        fun `GIVEN no answer from the exchange AND the book never shows the order WHEN the wait ends THEN the still-processing result is shown`() =
            runTest {
                // Arrange
                val amountModel = createAmountModel(testScope = this)
                advanceUntilIdle()
                amountModel.onResume()
                amountModel.onAmountChange(value = "10")
                advanceTimeBy(delayTimeMillis = QUOTE_DEBOUNCE_MILLIS + 1)
                val model = createSummaryModel(testScope = this, amountModel = amountModel)
                coEvery { placeOrderUseCase(any(), any(), any()) } returns
                    PredictionPlaceOrderError.Ambiguous(detail = "timeout", orderHash = ORDER_HASH).left()
                coEvery { awaitDelayedOrderUseCase(addresses = ADDRESSES, orderId = ORDER_HASH) } returns
                    DelayedPredictionOrderOutcome.Unconfirmed
                amountModel.onPause()

                // Act
                model.tapPlace()
                advanceUntilIdle()

                // Assert
                val submit = model.uiState.value.submit as SubmitUM.Result
                assertThat(submit.result).isEqualTo(PlaceResultUM.StillProcessing(placedAt = submit.result.placedAt))
                verify(exactly = 0) { messageSender.send(any()) }
                verify(exactly = 1) { router.replaceAll(any<PlacePredictionRoute.Status>(), onComplete = any()) }

                model.onDestroy()
            }

        @Test
        fun `GIVEN the exchange delays the order WHEN place clicked THEN the fill is read back before the result`() =
            runTest {
                // Arrange
                val amountModel = createAmountModel(testScope = this)
                advanceUntilIdle()
                amountModel.onResume()
                amountModel.onAmountChange(value = "10")
                advanceTimeBy(delayTimeMillis = QUOTE_DEBOUNCE_MILLIS + 1)
                val model = createSummaryModel(testScope = this, amountModel = amountModel)
                coEvery { placeOrderUseCase(any(), any(), any()) } returns createPlaceResult(status = "delayed").right()
                var submitWhileWaiting: SubmitUM? = null
                coEvery { awaitDelayedOrderUseCase(addresses = ADDRESSES, orderId = ORDER_ID) } answers {
                    submitWhileWaiting = model.uiState.value.submit
                    DelayedPredictionOrderOutcome.Matched(
                        order = PredictionOrderState(
                            status = PredictionOrderStatus.Matched,
                            price = BigDecimal("0.5"),
                            originalSize = BigDecimal("23.2"),
                            sizeMatched = BigDecimal("23.2"),
                        ),
                    )
                }

                // Act
                model.tapPlace()
                advanceUntilIdle()

                // Assert
                assertThat(submitWhileWaiting).isEqualTo(SubmitUM.AwaitingFill)
                assertThat((model.uiState.value.submit as SubmitUM.Result).result).isEqualTo(
                    PlaceResultUM.Filled(
                        placedAt = (model.uiState.value.submit as SubmitUM.Result).result.placedAt,
                        collateralAmount = BigDecimal("11.60"),
                        shares = BigDecimal("23.2"),
                        fee = BigDecimal("0.4"),
                        total = BigDecimal("12.00"),
                    ),
                )
                verify { router.replaceAll(any<PlacePredictionRoute.Status>(), onComplete = any()) }

                model.onDestroy()
            }

        @Test
        fun `GIVEN the book answers that a delayed order did not match WHEN the wait ends THEN a dialog returns the summary to idle`() =
            runTest {
                // Arrange
                val amountModel = createAmountModel(testScope = this)
                advanceUntilIdle()
                amountModel.onResume()
                amountModel.onAmountChange(value = "10")
                advanceTimeBy(delayTimeMillis = QUOTE_DEBOUNCE_MILLIS + 1)
                val model = createSummaryModel(testScope = this, amountModel = amountModel)
                coEvery { placeOrderUseCase(any(), any(), any()) } returns createPlaceResult(status = "delayed").right()
                coEvery { awaitDelayedOrderUseCase(addresses = ADDRESSES, orderId = ORDER_ID) } returns
                    DelayedPredictionOrderOutcome.Failed(detail = "ORDER_STATUS_CANCELED")
                amountModel.onPause()

                // Act
                model.tapPlace()
                advanceUntilIdle()

                // Assert
                assertThat(model.uiState.value.submit).isEqualTo(SubmitUM.Idle)
                verify(exactly = 1) { messageSender.send(any()) }
                verify(exactly = 0) { router.replaceAll(any<PlacePredictionRoute.Status>(), onComplete = any()) }

                model.onDestroy()
            }

        @Test
        fun `GIVEN the book cancels a delayed order without a fill WHEN the wait ends THEN the not-filled result is shown`() =
            runTest {
                // Arrange
                val amountModel = createAmountModel(testScope = this)
                advanceUntilIdle()
                amountModel.onResume()
                amountModel.onAmountChange(value = "10")
                advanceTimeBy(delayTimeMillis = QUOTE_DEBOUNCE_MILLIS + 1)
                val model = createSummaryModel(testScope = this, amountModel = amountModel)
                coEvery { placeOrderUseCase(any(), any(), any()) } returns createPlaceResult(status = "delayed").right()
                coEvery { awaitDelayedOrderUseCase(addresses = ADDRESSES, orderId = ORDER_ID) } returns
                    DelayedPredictionOrderOutcome.NotFilled
                amountModel.onPause()

                // Act
                model.tapPlace()
                advanceUntilIdle()

                // Assert
                val submit = model.uiState.value.submit as SubmitUM.Result
                assertThat(submit.result).isEqualTo(PlaceResultUM.NotFilled(placedAt = submit.result.placedAt))
                verify(exactly = 0) { messageSender.send(any()) }
                verify(exactly = 1) { router.replaceAll(any<PlacePredictionRoute.Status>(), onComplete = any()) }

                model.onDestroy()
            }

        @Test
        fun `GIVEN the reads of a delayed order run out WHEN the wait ends THEN the still-processing result is shown`() =
            runTest {
                // Arrange
                val amountModel = createAmountModel(testScope = this)
                advanceUntilIdle()
                amountModel.onResume()
                amountModel.onAmountChange(value = "10")
                advanceTimeBy(delayTimeMillis = QUOTE_DEBOUNCE_MILLIS + 1)
                val model = createSummaryModel(testScope = this, amountModel = amountModel)
                coEvery { placeOrderUseCase(any(), any(), any()) } returns createPlaceResult(status = "delayed").right()
                coEvery { awaitDelayedOrderUseCase(addresses = ADDRESSES, orderId = ORDER_ID) } returns
                    DelayedPredictionOrderOutcome.Unconfirmed
                amountModel.onPause()

                // Act
                model.tapPlace()
                advanceUntilIdle()

                // Assert
                val submit = model.uiState.value.submit as SubmitUM.Result
                assertThat(submit.result).isEqualTo(PlaceResultUM.StillProcessing(placedAt = submit.result.placedAt))
                verify(exactly = 0) { messageSender.send(any()) }
                verify(exactly = 1) { router.replaceAll(any<PlacePredictionRoute.Status>(), onComplete = any()) }
                coVerify(exactly = 1) { placeOrderUseCase(any(), any(), any()) }

                model.onDestroy()
            }

        @Test
        fun `GIVEN the fill is being read back WHEN back or close is tapped THEN the flow stays put`() = runTest {
            // Arrange
            val amountModel = createAmountModel(testScope = this)
            advanceUntilIdle()
            amountModel.onResume()
            amountModel.onAmountChange(value = "10")
            advanceTimeBy(delayTimeMillis = QUOTE_DEBOUNCE_MILLIS + 1)
            val model = createSummaryModel(testScope = this, amountModel = amountModel)
            coEvery { placeOrderUseCase(any(), any(), any()) } returns createPlaceResult(status = "delayed").right()
            coEvery { awaitDelayedOrderUseCase(addresses = ADDRESSES, orderId = ORDER_ID) } coAnswers {
                delay(timeMillis = 30_000)
                DelayedPredictionOrderOutcome.Unconfirmed
            }
            amountModel.onPause()
            model.tapPlace()
            advanceTimeBy(delayTimeMillis = 1_000)
            clearMocks(router)

            // Act
            model.onBackClick()
            model.onCloseClick()

            // Assert
            assertThat(model.isSubmitting()).isTrue()
            verify(exactly = 0) { router.pop(onComplete = any()) }
            verify(exactly = 0) { router.popTo(any<PolymarketRoute.Main>(), onComplete = any()) }
            advanceUntilIdle()
            assertThat(model.uiState.value.submit).isInstanceOf(SubmitUM.Result::class.java)

            model.onDestroy()
        }

        @Test
        fun `GIVEN the balance no longer covers the order WHEN place clicked THEN nothing is signed`() = runTest {
            // Arrange
            val amountModel = createAmountModel(testScope = this)
            advanceUntilIdle()
            amountModel.onResume()
            amountModel.onAmountChange(value = "10")
            advanceTimeBy(delayTimeMillis = QUOTE_DEBOUNCE_MILLIS + 1)
            val model = createSummaryModel(testScope = this, amountModel = amountModel)
            coEvery { getBalanceInteractor(addresses = ADDRESSES) } returns
                PolymarketBalanceAllowance(balance = BigDecimal("1"), allowances = mapOf("0xspender" to BigDecimal("1000"))).right()
            amountModel.onPause()

            // Act
            model.tapPlace()
            advanceUntilIdle()

            // Assert
            assertThat(model.uiState.value.submit).isEqualTo(SubmitUM.Idle)
            coVerify(exactly = 0) { signOrderInteractor(request = any()) }

            model.onDestroy()
        }

        @Test
        fun `GIVEN a priced quote WHEN place clicked THEN the quote that was shown is signed against its request`() = runTest {
            // Arrange
            val amountModel = createAmountModel(testScope = this)
            advanceUntilIdle()
            amountModel.onResume()
            amountModel.onAmountChange(value = "10")
            advanceTimeBy(delayTimeMillis = QUOTE_DEBOUNCE_MILLIS + 1)
            val model = createSummaryModel(testScope = this, amountModel = amountModel)
            val request = slot<PredictionSignRequest>()
            coEvery { signOrderInteractor(request = capture(request)) } returns SIGNED_ORDER.right()

            // Act
            model.tapPlace()
            advanceUntilIdle()

            // Assert
            assertThat(request.captured.quote).isEqualTo(createQuote())
            assertThat(request.captured.quoteRequest.assetId).isEqualTo(ASSET_ID)
            assertThat(request.captured.isNegRisk).isFalse()
            assertThat(request.captured.quoteRequest).isEqualTo(
                PredictionOrderQuoteRequest(
                    marketId = MARKET_ID,
                    assetId = ASSET_ID,
                    side = PredictionOrderSide.BUY,
                    amount = BigDecimal("10"),
                    slippagePercent = BigDecimal("3"),
                ),
            )

            model.onDestroy()
        }

        @Test
        fun `GIVEN the amount step is left WHEN a failed attempt returns to idle THEN the quote is not refreshed`() = runTest {
            // Arrange
            val amountModel = createAmountModel(testScope = this)
            advanceUntilIdle()
            amountModel.onResume()
            amountModel.onAmountChange(value = "10")
            advanceTimeBy(delayTimeMillis = QUOTE_DEBOUNCE_MILLIS + 1)
            val model = createSummaryModel(testScope = this, amountModel = amountModel)
            amountModel.onPause()
            coEvery { signOrderInteractor(request = any()) } returns
                PredictionOrderFailure.Signing(error = PolymarketSigningError.UserCancelled).left()

            // Act
            model.tapPlace()
            advanceTimeBy(delayTimeMillis = QUOTE_POLL_INTERVAL_MILLIS * 3)

            // Assert
            assertThat(model.uiState.value.submit).isEqualTo(SubmitUM.Idle)
            coVerify(exactly = 1) { getQuoteUseCase(any(), request = any()) }

            model.onDestroy()
        }

        @Test
        fun `GIVEN the screen is hidden WHEN an attempt returns to idle THEN nothing is polled off-screen`() = runTest {
            // Arrange
            val amountModel = createAmountModel(testScope = this)
            advanceUntilIdle()
            amountModel.onResume()
            amountModel.onAmountChange(value = "10")
            advanceTimeBy(delayTimeMillis = QUOTE_DEBOUNCE_MILLIS + 1)
            val model = createSummaryModel(testScope = this, amountModel = amountModel)
            coEvery { signOrderInteractor(request = any()) } returns
                PredictionOrderFailure.Signing(error = PolymarketSigningError.UserCancelled).left()
            amountModel.onPause()

            // Act
            model.tapPlace()
            advanceTimeBy(delayTimeMillis = QUOTE_POLL_INTERVAL_MILLIS * 3)

            // Assert
            coVerify(exactly = 1) { getQuoteUseCase(any(), request = any()) }

            model.onDestroy()
        }

        @Test
        fun `GIVEN a submission in flight WHEN close is tapped THEN the flow refuses to leave`() = runTest {
            // Arrange
            val amountModel = createAmountModel(testScope = this)
            advanceUntilIdle()
            amountModel.onResume()
            amountModel.onAmountChange(value = "10")
            advanceTimeBy(delayTimeMillis = QUOTE_DEBOUNCE_MILLIS + 1)
            val model = createSummaryModel(testScope = this, amountModel = amountModel)
            coEvery { placeOrderUseCase(any(), any(), any()) } coAnswers {
                // Act
                model.onCloseClick()
                model.onBackClick()
                createPlaceResult().right()
            }

            // Act
            model.tapPlace()
            advanceUntilIdle()

            // Assert
            verify(exactly = 0) { router.pop(onComplete = any()) }
            verify(exactly = 0) { router.popTo(route = any<PlacePredictionRoute>(), onComplete = any()) }
            assertThat(model.uiState.value.submit).isInstanceOf(SubmitUM.Result::class.java)

            model.onDestroy()
        }

        @Test
        fun `GIVEN the balance cannot be read WHEN place clicked THEN the user is told instead of nothing`() = runTest {
            // Arrange
            val amountModel = createAmountModel(testScope = this)
            advanceUntilIdle()
            amountModel.onResume()
            amountModel.onAmountChange(value = "10")
            advanceTimeBy(delayTimeMillis = QUOTE_DEBOUNCE_MILLIS + 1)
            val model = createSummaryModel(testScope = this, amountModel = amountModel)
            coEvery { getBalanceInteractor(addresses = ADDRESSES) } returns PolymarketAuthError.KeyNotFound.left()
            amountModel.onPause()

            // Act
            model.tapPlace()
            advanceUntilIdle()

            // Assert
            assertThat(model.uiState.value.submit).isEqualTo(SubmitUM.Idle)
            verify { messageSender.send(any()) }
            coVerify(exactly = 0) { signOrderInteractor(request = any()) }

            model.onDestroy()
        }

        @Test
        fun `GIVEN the market end arrives after the sell is placed WHEN the result opens THEN it shows that date`() =
            runTest {
                // Arrange
                val marketEnd = Instant.parse("2028-11-08T04:59:00Z")
                val event = CompletableDeferred<Either<PolymarketEventError, PolymarketEvent>>()
                coEvery { getEventUseCase(any(), eventId = EVENT_ID) } coAnswers { event.await() }
                coEvery { getQuoteUseCase(any(), request = any()) } returns createSellQuote().right()
                coEvery { placeOrderUseCase(any(), any(), any()) } returns createPlaceResult().right()
                val amountModel = createAmountModel(testScope = this, params = SELL_PARAMS)
                runCurrent()
                amountModel.onResume()
                advanceTimeBy(delayTimeMillis = QUOTE_DEBOUNCE_MILLIS + 1)
                val model = createSummaryModel(testScope = this, amountModel = amountModel)
                val status = slot<PlacePredictionRoute.Status>()
                every { router.replaceAll(capture(status), onComplete = any()) } returns Unit

                // Act
                model.tapPlace()
                advanceTimeBy(delayTimeMillis = RESOLUTION_DATE_WAIT_MILLIS / 2)
                event.complete(createEventEndingAt(marketEnd).right())
                runCurrent()

                // Assert
                assertThat(status.captured.market.resolutionDateMillis).isEqualTo(marketEnd.toEpochMilli())

                model.onDestroy()
            }

        @Test
        fun `GIVEN a cheap quote but too few shares WHEN place clicked THEN the shares leg decides`() = runTest {
            // Arrange
            coEvery { getQuoteUseCase(any(), request = any()) } returns
                createSellQuote(shares = BigDecimal("40")).copy(total = BigDecimal("0.5")).right()
            val amountModel = createAmountModel(testScope = this, params = SELL_PARAMS)
            advanceUntilIdle()
            amountModel.onResume()
            amountModel.onAmountChange(value = "40")
            advanceTimeBy(delayTimeMillis = QUOTE_DEBOUNCE_MILLIS + 1)
            val model = createSummaryModel(testScope = this, amountModel = amountModel)
            coEvery { positionsRepository.getPosition(addresses = ADDRESSES, id = POSITION_ID) } returns
                createPosition(size = BigDecimal("39.99")).right()
            amountModel.onPause()

            // Act
            model.tapPlace()
            advanceUntilIdle()

            // Assert
            coVerify(exactly = 0) { signOrderInteractor(request = any()) }
            coVerify(exactly = 0) { placeOrderUseCase(any(), any(), any()) }

            model.onDestroy()
        }

        @Test
        fun `GIVEN the market stopped accepting orders WHEN place clicked THEN nothing is signed AND the user is told`() =
            runTest {
                // Arrange
                coEvery { getQuoteUseCase(any(), request = any()) } returns createSellQuote().right()
                val amountModel = createAmountModel(testScope = this, params = SELL_PARAMS)
                advanceUntilIdle()
                amountModel.onResume()
                amountModel.onAmountChange(value = "12.80")
                advanceTimeBy(delayTimeMillis = QUOTE_DEBOUNCE_MILLIS + 1)
                val model = createSummaryModel(testScope = this, amountModel = amountModel)
                coEvery { positionsRepository.getPosition(addresses = ADDRESSES, id = POSITION_ID) } returns
                    createPosition().copy(isAcceptingOrders = false).right()
                amountModel.onPause()

                // Act
                model.tapPlace()
                advanceUntilIdle()

                // Assert
                assertThat(model.uiState.value.submit).isEqualTo(SubmitUM.Idle)
                assertThat(model.uiState.value.notifications).contains(PredictionNotificationUM.MarketClosed)
                verify { messageSender.send(any()) }
                coVerify(exactly = 0) { signOrderInteractor(request = any()) }

                model.onDestroy()
            }
    }

    @Nested
    inner class StaleQuote {

        @Test
        fun `GIVEN a summary quote older than 30 s WHEN place clicked THEN it is refused and the summary closes`() =
            runTest {
                // Arrange
                val amountModel = createAmountModel(testScope = this)
                advanceUntilIdle()
                amountModel.onResume()
                amountModel.onAmountChange(value = "10")
                advanceTimeBy(delayTimeMillis = QUOTE_DEBOUNCE_MILLIS + 1)
                val model = createSummaryModel(testScope = this, amountModel = amountModel)
                nowMillis += 30_001
                val dialog = slot<DialogMessage>()
                every { messageSender.send(capture(dialog)) } returns Unit

                // Act
                model.tapPlace()
                advanceUntilIdle()

                // Assert
                coVerify(exactly = 0) { signOrderInteractor(request = any()) }
                assertThat(dialog.captured.message)
                    .isEqualTo(resourceReference(R.string.prediction_place_price_changed_description))
                assertThat(model.uiState.value.submit).isEqualTo(SubmitUM.Idle)
                verify(exactly = 1) { router.pop(any()) }
            }
    }

    @Nested
    inner class FeeSheet {

        @Test
        fun `GIVEN a priced quote WHEN fee clicked THEN fee sheet opens with the breakdown`() = runTest {
            // Arrange
            val amountModel = createAmountModel(testScope = this)
            advanceUntilIdle()
            amountModel.onResume()
            amountModel.onAmountChange(value = "10")
            advanceTimeBy(delayTimeMillis = QUOTE_DEBOUNCE_MILLIS + 1)
            val model = createSummaryModel(testScope = this, amountModel = amountModel)
            val slot = FakeSlotHost(model.feeSheet.navigation)

            val expected = PredictionFeeSheetUMConverter.convert(
                quote = createQuote(),
                slippage = SlippageUM.of(percent = DEFAULT_SLIPPAGE_PERCENT),
                tokenSymbol = PolymarketCollateralCurrencyFactory.COLLATERAL_SYMBOL,
                heading = PredictionFeeSheetUM.Heading.Fee,
            )

            // Act
            model.onFeeClick()

            // Assert
            assertThat(slot.configuration).isEqualTo(Unit)
            assertThat(model.feeSheet.state.value).isEqualTo(expected)

            model.onDestroy()
        }

        @Test
        fun `GIVEN a submission in flight WHEN fee clicked THEN fee sheet stays closed`() = runTest {
            // Arrange
            val amountModel = createAmountModel(testScope = this)
            advanceUntilIdle()
            amountModel.onResume()
            amountModel.onAmountChange(value = "10")
            advanceTimeBy(delayTimeMillis = QUOTE_DEBOUNCE_MILLIS + 1)
            val model = createSummaryModel(testScope = this, amountModel = amountModel)
            val slot = FakeSlotHost(model.feeSheet.navigation)
            coEvery { placeOrderUseCase(any(), any(), any()) } coAnswers {
                // Act
                model.onFeeClick()
                createPlaceResult().right()
            }

            // Act
            model.tapPlace()
            advanceUntilIdle()

            // Assert
            assertThat(slot.configuration).isNull()

            model.onDestroy()
        }

        @Test
        fun `GIVEN fee sheet open WHEN order submission starts THEN fee sheet closes`() = runTest {
            // Arrange
            val amountModel = createAmountModel(testScope = this)
            advanceUntilIdle()
            amountModel.onResume()
            amountModel.onAmountChange(value = "10")
            advanceTimeBy(delayTimeMillis = QUOTE_DEBOUNCE_MILLIS + 1)
            val model = createSummaryModel(testScope = this, amountModel = amountModel)
            val slot = FakeSlotHost(model.feeSheet.navigation)
            model.onFeeClick()

            // Act
            model.tapPlace()
            advanceUntilIdle()

            // Assert
            assertThat(slot.configuration).isNull()

            model.onDestroy()
        }
    }

    @Nested
    inner class SellValidation {

        @Test
        fun `GIVEN a delayed sale WHEN its fill stays unknown THEN the window opens without awaiting funds`() =
            runTest {
                // Arrange
                coEvery { getQuoteUseCase(any(), request = any()) } returns createSellQuote().right()
                val amountModel = createAmountModel(testScope = this, params = SELL_PARAMS)
                advanceUntilIdle()
                amountModel.onResume()
                amountModel.onAmountChange(value = "12.80")
                advanceTimeBy(delayTimeMillis = QUOTE_DEBOUNCE_MILLIS + 1)
                val model = createSummaryModel(testScope = this, amountModel = amountModel)
                coEvery { placeOrderUseCase(any(), any(), any()) } returns createPlaceResult(status = "delayed").right()
                coEvery { awaitDelayedOrderUseCase(addresses = ADDRESSES, orderId = ORDER_ID) } returns
                    DelayedPredictionOrderOutcome.Unconfirmed
                amountModel.onPause()

                // Act
                model.tapPlace()
                advanceUntilIdle()

                // Assert
                val submit = model.uiState.value.submit as SubmitUM.Result
                assertThat(submit.result).isEqualTo(PlaceResultUM.StillProcessing(placedAt = submit.result.placedAt))
                verify(exactly = 1) { fundingWindow.open(userWalletId = USER_WALLET_ID) }
                verify(exactly = 0) { fundingWindow.openForDeposit(userWalletId = any()) }

                model.onDestroy()
            }

        @Test
        fun `GIVEN a partial sale below the minimum order size WHEN quoted THEN it is priced AND signed`() =
            runTest {
                // Arrange
                coEvery { getQuoteUseCase(any(), request = any()) } returns
                    createSellQuote(shares = BigDecimal("3")).copy(status = PredictionQuoteStatus.BELOW_MIN_ORDER_SIZE).right()
                val amountModel = createAmountModel(testScope = this, params = SELL_PARAMS)
                advanceUntilIdle()
                amountModel.onResume()
                amountModel.onAmountChange(value = "3")
                advanceTimeBy(delayTimeMillis = QUOTE_DEBOUNCE_MILLIS + 1)
                val model = createSummaryModel(testScope = this, amountModel = amountModel)

                // Act
                val quoted = model.uiState.value
                model.tapPlace()
                advanceUntilIdle()

                // Assert
                assertThat(quoted.isReadyToPlace).isTrue()
                assertThat(quoted.market.outcomePrice).isEqualTo("42¢")
                coVerify(exactly = 1) { signOrderInteractor(request = any()) }

                model.onDestroy()
            }

        @ParameterizedTest
        @ValueSource(strings = ["10", "12.8"])
        fun `GIVEN a priced sell WHEN place clicked THEN the position is re-read and invalidated`(filledShares: String) =
            runTest {
                // Arrange
                coEvery { getQuoteUseCase(any(), request = any()) } returns createSellQuote().right()
                val amountModel = createAmountModel(testScope = this, params = SELL_PARAMS)
                advanceUntilIdle()
                amountModel.onResume()
                amountModel.onAmountChange(value = "12.80")
                advanceTimeBy(delayTimeMillis = QUOTE_DEBOUNCE_MILLIS + 1)
                val model = createSummaryModel(testScope = this, amountModel = amountModel)
                val request = slot<PredictionSignRequest>()
                coEvery { signOrderInteractor(request = capture(request)) } returns SIGNED_ORDER.right()
                coEvery { placeOrderUseCase(any(), any(), any()) } returns
                    createPlaceResult(makingAmount = BigDecimal(filledShares)).right()

                clearMocks(positionsRepository, getBalanceInteractor, answers = false)

                // Act
                model.tapPlace()
                advanceUntilIdle()

                // Assert
                coVerify(exactly = 1) { positionsRepository.getPosition(addresses = ADDRESSES, id = POSITION_ID) }
                coVerify(exactly = 0) { getBalanceInteractor(addresses = any()) }
                assertThat(request.captured.quoteRequest.side).isEqualTo(PredictionOrderSide.SELL)
                assertThat(request.captured.quote).isEqualTo(createSellQuote())
                verify(exactly = 1) { reportOrderUseCase(USER_WALLET_ID, any()) }

                model.onDestroy()
            }

        @Test
        fun `GIVEN the position shrank below the quoted shares WHEN place clicked THEN nothing is signed AND the user is told`() =
            runTest {
                // Arrange
                coEvery { getQuoteUseCase(any(), request = any()) } returns createSellQuote(shares = BigDecimal("12.8")).right()
                val amountModel = createAmountModel(testScope = this, params = SELL_PARAMS)
                advanceUntilIdle()
                amountModel.onResume()
                amountModel.onAmountChange(value = "12.80")
                advanceTimeBy(delayTimeMillis = QUOTE_DEBOUNCE_MILLIS + 1)
                val model = createSummaryModel(testScope = this, amountModel = amountModel)
                coEvery { positionsRepository.getPosition(addresses = ADDRESSES, id = POSITION_ID) } returns
                    createPosition(size = BigDecimal("12.799")).right()
                amountModel.onPause()

                // Act
                model.tapPlace()
                advanceUntilIdle()

                // Assert
                assertThat(model.uiState.value.submit).isEqualTo(SubmitUM.Idle)
                assertThat((model.uiState.value.order as OrderSideUM.Sell).position)
                    .isEqualTo(SellPositionUM.Held(available = BigDecimal("12.799")))
                assertThat(model.uiState.value.amountValue).isEqualTo("12.80")
                assertThat(model.uiState.value.isReadyToPlace).isFalse()
                verify { messageSender.send(any()) }
                coVerify(exactly = 0) { signOrderInteractor(request = any()) }

                model.onDestroy()
            }

        @Test
        fun `GIVEN the position is gone WHEN place clicked THEN nothing is signed AND the user is told`() = runTest {
            // Arrange
            coEvery { getQuoteUseCase(any(), request = any()) } returns createSellQuote().right()
            val amountModel = createAmountModel(testScope = this, params = SELL_PARAMS)
            advanceUntilIdle()
            amountModel.onResume()
            amountModel.onAmountChange(value = "12.80")
            advanceTimeBy(delayTimeMillis = QUOTE_DEBOUNCE_MILLIS + 1)
            val model = createSummaryModel(testScope = this, amountModel = amountModel)
            coEvery { positionsRepository.getPosition(addresses = ADDRESSES, id = POSITION_ID) } returns null.right()
            amountModel.onPause()

            // Act
            model.tapPlace()
            advanceUntilIdle()

            // Assert
            assertThat(model.uiState.value.submit).isEqualTo(SubmitUM.Idle)
            assertThat((model.uiState.value.order as OrderSideUM.Sell).position).isEqualTo(SellPositionUM.NotHeld)
            assertThat(model.uiState.value.isReadyToPlace).isFalse()
            verify { messageSender.send(any()) }
            coVerify(exactly = 0) { signOrderInteractor(request = any()) }

            model.onDestroy()
        }

        @Test
        fun `GIVEN the position is gone WHEN place clicked again THEN the position is not read again`() = runTest {
            // Arrange
            coEvery { getQuoteUseCase(userWalletId = any(), request = any()) } returns createSellQuote().right()
            val amountModel = createAmountModel(testScope = this, params = SELL_PARAMS)
            advanceUntilIdle()
            amountModel.onResume()
            amountModel.onAmountChange(value = "12.80")
            advanceTimeBy(delayTimeMillis = QUOTE_DEBOUNCE_MILLIS + 1)
            val model = createSummaryModel(testScope = this, amountModel = amountModel)
            coEvery { positionsRepository.getPosition(addresses = ADDRESSES, id = POSITION_ID) } returns null.right()
            amountModel.onPause()
            model.tapPlace()
            advanceUntilIdle()
            clearMocks(positionsRepository, answers = false)

            // Act
            model.tapPlace()
            advanceUntilIdle()

            // Assert
            coVerify(exactly = 0) { positionsRepository.getPosition(addresses = any(), id = any()) }
            coVerify(exactly = 0) { signOrderInteractor(request = any()) }

            model.onDestroy()
        }

        @Test
        fun `GIVEN the position cannot be re-read WHEN place clicked THEN the user is told instead of nothing`() = runTest {
            // Arrange
            coEvery { getQuoteUseCase(any(), request = any()) } returns createSellQuote().right()
            val amountModel = createAmountModel(testScope = this, params = SELL_PARAMS)
            advanceUntilIdle()
            amountModel.onResume()
            amountModel.onAmountChange(value = "12.80")
            advanceTimeBy(delayTimeMillis = QUOTE_DEBOUNCE_MILLIS + 1)
            val model = createSummaryModel(testScope = this, amountModel = amountModel)
            coEvery { positionsRepository.getPosition(addresses = ADDRESSES, id = POSITION_ID) } returns
                PolymarketPositionsError.Network.left()
            amountModel.onPause()

            // Act
            model.tapPlace()
            advanceUntilIdle()

            // Assert
            assertThat(model.uiState.value.submit).isEqualTo(SubmitUM.Idle)
            verify { messageSender.send(any()) }
            coVerify(exactly = 0) { signOrderInteractor(request = any()) }

            model.onDestroy()
        }

        @Test
        fun `GIVEN a priced sell WHEN the position turns out to be gone THEN the stale proceeds go with it`() =
            runTest {
                // Arrange
                coEvery { getQuoteUseCase(any(), request = any()) } returns createSellQuote().right()
                val amountModel = createAmountModel(testScope = this, params = SELL_PARAMS)
                advanceUntilIdle()
                amountModel.onResume()
                amountModel.onAmountChange(value = "12.80")
                advanceTimeBy(delayTimeMillis = QUOTE_DEBOUNCE_MILLIS + 1)
                val model = createSummaryModel(testScope = this, amountModel = amountModel)
                coEvery { positionsRepository.getPosition(addresses = ADDRESSES, id = POSITION_ID) } returns null.right()
                amountModel.onPause()

                // Act
                model.tapPlace()
                advanceUntilIdle()

                // Assert
                assertThat(model.uiState.value.quote).isEqualTo(QuoteUM.Empty)
                assertThat((model.uiState.value.order as OrderSideUM.Sell).proceeds)
                    .isEqualTo(SharesProceedsUM.Unavailable)

                model.onDestroy()
            }
    }

    @Nested
    inner class SigningRoute {

        @Test
        fun `GIVEN session keys turned off WHEN placed THEN the owner key signs and the router is never asked`() =
            runTest {
                // Arrange
                val model = createSummaryModel(testScope = this, amountModel = pricedAmountModel())

                // Act
                model.tapPlace()
                advanceUntilIdle()

                // Assert
                coVerify(exactly = 0) { signingRouter.route(any()) }
                coVerify(exactly = 1) {
                    signOrderInteractor(request = match { it.route == PredictionOrderSigningRoute.Owner })
                }
                coVerify(exactly = 1) {
                    placeOrderUseCase(any(), any(), PolymarketMarketVersion.V1, PredictionOrderSigningRoute.Owner)
                }

                model.onDestroy()
            }

        @Test
        fun `GIVEN session keys turned on WHEN a delayed order is placed on the plain button THEN the router's route signs and reads it back`() =
            runTest {
                // Arrange
                every { featureToggles.isPolymarketFastOrdersEnabled } returns true
                coEvery { signingRouter.route(ADDRESSES) } returns SESSION_ROUTE
                coEvery { placeOrderUseCase(any(), any(), any(), SESSION_ROUTE) } returns
                    createPlaceResult(status = "delayed").right()
                coEvery { awaitDelayedOrderUseCase(addresses = ADDRESSES, orderId = ORDER_ID, route = SESSION_ROUTE) } returns
                    DelayedPredictionOrderOutcome.Unconfirmed
                val model = createSummaryModel(testScope = this, amountModel = pricedAmountModel())

                // Act
                model.onPlaceClick(confirmedWith = PlaceButtonStyleUM.PLAIN)
                advanceUntilIdle()

                // Assert
                coVerify(exactly = 1) { signOrderInteractor(request = match { it.route == SESSION_ROUTE }) }
                coVerify(exactly = 1) {
                    awaitDelayedOrderUseCase(addresses = ADDRESSES, orderId = ORDER_ID, route = SESSION_ROUTE)
                }
                coVerify(exactly = 0) { placeOrderUseCase(any(), any(), any(), PredictionOrderSigningRoute.Owner) }

                model.onDestroy()
            }

        private fun TestScope.pricedAmountModel(): PlacePredictionAmountModel {
            val amountModel = createAmountModel(testScope = this)
            advanceUntilIdle()
            amountModel.onResume()
            amountModel.onAmountChange(value = "10")
            advanceTimeBy(delayTimeMillis = QUOTE_DEBOUNCE_MILLIS + 1)
            return amountModel
        }
    }

    @Nested
    inner class ConfirmationStyle {

        @Test
        fun `GIVEN a hot wallet WHEN the summary opens THEN the order is placed by holding the button`() = runTest {
            // Arrange
            every { getUserWalletUseCase(any()) } returns hotWallet().right()
            val amountModel = quotedAmountModel()

            // Act
            val model = createSummaryModel(testScope = this, amountModel = amountModel)

            // Assert
            assertThat(model.uiState.value.placeButtonStyle).isEqualTo(PlaceButtonStyleUM.HOLD)
        }

        @Test
        fun `GIVEN a card wallet WHEN the summary opens THEN the order is placed with the card`() = runTest {
            // Arrange
            every { getUserWalletUseCase(any()) } returns coldWallet().right()
            val amountModel = quotedAmountModel()

            // Act
            val model = createSummaryModel(testScope = this, amountModel = amountModel)

            // Assert
            assertThat(model.uiState.value.placeButtonStyle).isEqualTo(PlaceButtonStyleUM.CARD)
        }

        @Test
        fun `GIVEN a plain hot wallet tap on the summary WHEN the router picks the owner key THEN nothing is signed`() = runTest {
            // Arrange
            every { getUserWalletUseCase(any()) } returns hotWallet().right()
            every { featureToggles.isPolymarketFastOrdersEnabled } returns true
            coEvery { signingRouter.route(addresses = ADDRESSES) } returns PredictionOrderSigningRoute.Owner
            val model = createSummaryModel(testScope = this, amountModel = quotedAmountModel())

            // Act
            model.onPlaceClick(confirmedWith = PlaceButtonStyleUM.PLAIN)
            advanceUntilIdle()

            // Assert
            coVerify(exactly = 0) { signOrderInteractor(request = any()) }
            assertThat(model.uiState.value.submit).isEqualTo(SubmitUM.Idle)
            assertThat(model.uiState.value.placeButtonStyle).isEqualTo(PlaceButtonStyleUM.HOLD)
        }

        @Test
        fun `GIVEN a plain card tap on the summary WHEN the router picks the owner key THEN the card is asked for the next tap`() =
            runTest {
                // Arrange
                every { featureToggles.isPolymarketFastOrdersEnabled } returns true
                coEvery { signingRouter.route(addresses = ADDRESSES) } returns PredictionOrderSigningRoute.Owner
                val model = createSummaryModel(testScope = this, amountModel = quotedAmountModel())

                // Act
                model.onPlaceClick(confirmedWith = PlaceButtonStyleUM.PLAIN)
                advanceUntilIdle()

                // Assert
                coVerify(exactly = 0) { signOrderInteractor(request = any()) }
                assertThat(model.uiState.value.submit).isEqualTo(SubmitUM.Idle)
                assertThat(model.uiState.value.placeButtonStyle).isEqualTo(PlaceButtonStyleUM.CARD)
            }

        @Test
        fun `GIVEN the session key of a card could not sign on the summary WHEN the card is tapped THEN the card signs`() =
            runTest {
                // Arrange
                every { featureToggles.isPolymarketFastOrdersEnabled } returns true
                coEvery { signingRouter.route(addresses = ADDRESSES) } returns PredictionOrderSigningRoute.Owner
                val model = createSummaryModel(testScope = this, amountModel = quotedAmountModel())
                model.onPlaceClick(confirmedWith = PlaceButtonStyleUM.PLAIN)
                advanceUntilIdle()

                // Act
                model.onPlaceClick(confirmedWith = PlaceButtonStyleUM.CARD)
                advanceUntilIdle()

                // Assert
                coVerify(exactly = 1) {
                    signOrderInteractor(request = match { it.route == PredictionOrderSigningRoute.Owner })
                }
            }

        @Test
        fun `GIVEN a usable session key WHEN the summary resumes THEN the button is plain`() = runTest {
            // Arrange
            every { featureToggles.isPolymarketFastOrdersEnabled } returns true
            sessionKeyWindow.value = SIGNING_WINDOW
            val model = createSummaryModel(testScope = this, amountModel = quotedAmountModel())

            // Act
            model.onResume()
            runCurrent()

            // Assert
            assertThat(model.uiState.value.placeButtonStyle).isEqualTo(PlaceButtonStyleUM.PLAIN)
        }

        @Test
        fun `GIVEN a paused summary WHEN the signing window opens THEN the card is still asked`() = runTest {
            // Arrange
            every { featureToggles.isPolymarketFastOrdersEnabled } returns true
            val model = createSummaryModel(testScope = this, amountModel = quotedAmountModel())
            model.onResume()
            runCurrent()

            // Act
            model.onPause()
            sessionKeyWindow.value = SIGNING_WINDOW
            runCurrent()

            // Assert
            assertThat(model.uiState.value.placeButtonStyle).isEqualTo(PlaceButtonStyleUM.CARD)
        }

        @Test
        fun `GIVEN a plain summary button WHEN the signing window elapses THEN the card is asked`() = runTest {
            // Arrange
            every { featureToggles.isPolymarketFastOrdersEnabled } returns true
            sessionKeyWindow.value = SIGNING_WINDOW
            val model = createSummaryModel(testScope = this, amountModel = quotedAmountModel())
            model.onResume()
            runCurrent()

            // Act
            advanceTimeBy(delayTimeMillis = SIGNING_WINDOW.toMillis() - 1)
            val styleBeforeWindow = model.uiState.value.placeButtonStyle
            advanceTimeBy(delayTimeMillis = 2)

            // Assert
            assertThat(styleBeforeWindow).isEqualTo(PlaceButtonStyleUM.PLAIN)
            assertThat(model.uiState.value.placeButtonStyle).isEqualTo(PlaceButtonStyleUM.CARD)
        }

        @Test
        fun `GIVEN a plain summary button WHEN a resume lookup outlasts the signing window THEN the card is asked`() =
            runTest {
                // Arrange
                every { featureToggles.isPolymarketFastOrdersEnabled } returns true
                sessionKeyWindow.value = SIGNING_WINDOW
                val model = createSummaryModel(testScope = this, amountModel = quotedAmountModel())
                model.onResume()
                runCurrent()
                every { observeSessionKeyWindowUseCase(userWalletId = USER_WALLET_ID) } returns flow { awaitCancellation() }

                // Act
                model.onResume()
                advanceTimeBy(delayTimeMillis = SIGNING_WINDOW.toMillis() + 1)

                // Assert
                assertThat(model.uiState.value.placeButtonStyle).isEqualTo(PlaceButtonStyleUM.CARD)
            }

        @Test
        fun `GIVEN a usable session key WHEN the card button is tapped on the summary THEN only the owner signs`() =
            runTest {
                // Arrange
                every { featureToggles.isPolymarketFastOrdersEnabled } returns true
                sessionKeyWindow.value = SIGNING_WINDOW
                coEvery { signingRouter.route(addresses = ADDRESSES) } returns SESSION_ROUTE
                val model = createSummaryModel(testScope = this, amountModel = quotedAmountModel())

                // Act
                model.onPlaceClick(confirmedWith = PlaceButtonStyleUM.CARD)
                advanceUntilIdle()

                // Assert
                coVerify(exactly = 0) { signingRouter.route(any()) }
                coVerify(exactly = 1) {
                    signOrderInteractor(request = match { it.route == PredictionOrderSigningRoute.Owner })
                }
            }

        @Test
        fun `GIVEN no usable session key WHEN the summary resumes THEN the card is asked`() = runTest {
            // Arrange
            every { featureToggles.isPolymarketFastOrdersEnabled } returns true
            sessionKeyWindow.value = null
            val model = createSummaryModel(testScope = this, amountModel = quotedAmountModel())

            // Act
            model.onResume()
            advanceUntilIdle()

            // Assert
            assertThat(model.uiState.value.placeButtonStyle).isEqualTo(PlaceButtonStyleUM.CARD)
        }

        @Test
        fun `GIVEN the session key expired meanwhile WHEN the summary resumes THEN the card is asked`() = runTest {
            // Arrange
            every { featureToggles.isPolymarketFastOrdersEnabled } returns true
            every { observeSessionKeyWindowUseCase(userWalletId = USER_WALLET_ID) } returnsMany
                listOf(flowOf(SIGNING_WINDOW), flowOf(null))
            val model = createSummaryModel(testScope = this, amountModel = quotedAmountModel())
            model.onResume()
            runCurrent()
            val styleBeforeResume = model.uiState.value.placeButtonStyle

            // Act
            model.onResume()
            runCurrent()

            // Assert
            assertThat(styleBeforeResume).isEqualTo(PlaceButtonStyleUM.PLAIN)
            assertThat(model.uiState.value.placeButtonStyle).isEqualTo(PlaceButtonStyleUM.CARD)
        }

        private fun TestScope.quotedAmountModel(): PlacePredictionAmountModel {
            val amountModel = createAmountModel(testScope = this)
            advanceUntilIdle()
            amountModel.onResume()
            amountModel.onAmountChange(value = "10")
            advanceTimeBy(delayTimeMillis = QUOTE_DEBOUNCE_MILLIS + 1)
            return amountModel
        }
    }
}