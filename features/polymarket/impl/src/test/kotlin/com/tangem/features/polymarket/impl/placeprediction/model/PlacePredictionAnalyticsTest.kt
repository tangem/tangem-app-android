package com.tangem.features.polymarket.impl.placeprediction.model

import arrow.core.left
import arrow.core.right
import com.tangem.core.decompose.model.Model
import com.tangem.domain.polymarket.model.PolymarketCategoryIcon
import com.tangem.domain.polymarket.model.PolymarketCryptoNextWindow
import com.tangem.domain.polymarket.model.PolymarketCryptoWindow
import com.tangem.domain.polymarket.model.PolymarketSessionKeyError
import com.tangem.domain.polymarket.model.PolymarketSigningError
import com.tangem.domain.polymarket.model.PredictionOrderFailure
import com.tangem.domain.polymarket.model.PredictionOrderSigningRoute
import com.tangem.domain.polymarket.model.PredictionOrderState
import com.tangem.domain.polymarket.model.PredictionOrderStatus
import com.tangem.domain.polymarket.model.PredictionPlaceOrderError
import com.tangem.domain.polymarket.usecase.DelayedPredictionOrderOutcome
import com.tangem.features.polymarket.impl.common.analytics.PredictionsAnalytics
import com.tangem.features.polymarket.impl.common.analytics.PredictionsAnalyticsEvent
import com.tangem.features.polymarket.impl.navigation.PolymarketRoute
import com.tangem.features.polymarket.impl.placeprediction.PlacePredictionComponent
import com.tangem.features.polymarket.impl.placeprediction.entity.PlaceButtonStyleUM
import io.mockk.coEvery
import io.mockk.every
import io.mockk.verify
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.MethodSource
import java.math.BigDecimal
import java.time.Instant

@OptIn(ExperimentalCoroutinesApi::class)
internal class PlacePredictionAnalyticsTest : PlacePredictionModelTestBase() {

    @Nested
    inner class ScreenOpened {

        @Test
        fun `GIVEN order model opened WHEN resumed repeatedly THEN OrderScreenOpened is sent once`() = runAnalyticsTest {
            // Arrange
            val origin = PredictionsAnalytics.Origin.discovery(
                PredictionsAnalytics.Category.from(PolymarketCategoryIcon.CRYPTO),
            )
            val params = BUY_PARAMS.copy(orderOrigin = origin)

            // Act
            val model = createOrderModel(testScope = this, params = params)
            model.onResume()
            runCurrent()
            model.onPause()
            model.onResume()
            runCurrent()

            // Assert
            verify(exactly = 1) {
                analyticsEventHandler.send(PredictionsAnalyticsEvent.OrderScreenOpened(order = params.analyticsOrder))
            }
        }

        @Test
        fun `GIVEN amount model opened WHEN resumed repeatedly THEN OrderScreenOpened is sent once`() =
            runAnalyticsTest {
                // Arrange
                val params = SELL_PARAMS.copy(orderOrigin = PredictionsAnalytics.Origin.PositionDetails)

                // Act
                val model = createAmountModel(testScope = this, params = params)
                model.onResume()
                runCurrent()
                model.onPause()
                model.onResume()
                runCurrent()

                // Assert
                verify(exactly = 1) {
                    analyticsEventHandler.send(
                        PredictionsAnalyticsEvent.OrderScreenOpened(order = params.analyticsOrder),
                    )
                }
            }
    }

    @Nested
    inner class AddFunds {

        @Test
        fun `GIVEN order model WHEN Add Funds clicked idle THEN sends ButtonAddFunds`() = runAnalyticsTest {
            // Arrange
            val model = createQuotedOrderModel()

            // Act
            model.onAddFundsClick()
            runCurrent()

            // Assert
            verify(exactly = 1) {
                analyticsEventHandler.send(PredictionsAnalyticsEvent.ButtonAddFunds())
            }
        }

        @Test
        fun `GIVEN order model submitting WHEN Add Funds clicked THEN ButtonAddFunds is not sent`() = runAnalyticsTest {
            // Arrange
            val gate = CompletableDeferred<Unit>()
            coEvery { signOrderInteractor(request = any()) } coAnswers {
                gate.await()
                SIGNED_ORDER.right()
            }
            val model = createQuotedOrderModel()
            model.tapPlace()
            runCurrent()

            // Act
            model.onAddFundsClick()
            runCurrent()

            // Assert
            verify(exactly = 0) {
                analyticsEventHandler.send(ofType(PredictionsAnalyticsEvent.ButtonAddFunds::class))
            }
            gate.complete(Unit)
            runCurrent()
        }

        @Test
        fun `GIVEN amount model WHEN Add Funds clicked THEN sends ButtonAddFunds`() = runAnalyticsTest {
            // Arrange
            val model = createAmountModel(testScope = this)
            model.onResume()
            runCurrent()

            // Act
            model.onAddFundsClick()
            runCurrent()

            // Assert
            verify(exactly = 1) {
                analyticsEventHandler.send(PredictionsAnalyticsEvent.ButtonAddFunds())
            }
        }
    }

    @Nested
    inner class LiveMarket {

        @Test
        fun `GIVEN order model with category WHEN live market clicked THEN EventDetails preserves analyticsCategory`() =
            runAnalyticsTest {
                // Arrange
                val category = PredictionsAnalytics.Category.from(PolymarketCategoryIcon.CRYPTO)
                val params = setupCryptoWindow(category = category)
                val model = createOrderModel(testScope = this, params = params)
                model.onResume()
                runCurrent()
                advanceTimeBy(delayTimeMillis = WINDOW_MILLIS)
                runCurrent()

                // Act
                model.onLiveMarketClick()
                runCurrent()

                // Assert
                verify(exactly = 1) {
                    router.replaceCurrent(
                        PolymarketRoute.EventDetails(
                            eventId = NEXT_EVENT_ID,
                            userWalletId = USER_WALLET_ID,
                            analyticsOrigin = PredictionsAnalytics.Origin(
                                source = PredictionsAnalytics.Source.Other,
                                category = category,
                            ),
                            analyticsEvent = PredictionsAnalytics.EventProperties(
                                id = NEXT_EVENT_ID,
                                slug = null,
                                type = "crypto_up_down",
                            ),
                        ),
                        any(),
                    )
                }
            }

        @Test
        fun `GIVEN amount model with category WHEN live market clicked THEN EventDetails preserves category`() =
            runAnalyticsTest {
                // Arrange
                val category = PredictionsAnalytics.Category.from(PolymarketCategoryIcon.CRYPTO)
                val params = setupCryptoWindow(category = category)
                val model = createAmountModel(testScope = this, params = params)
                model.onResume()
                runCurrent()
                advanceTimeBy(delayTimeMillis = WINDOW_MILLIS)
                runCurrent()

                // Act
                model.onLiveMarketClick()
                runCurrent()

                // Assert
                verify(exactly = 1) {
                    router.replaceCurrent(
                        PolymarketRoute.EventDetails(
                            eventId = NEXT_EVENT_ID,
                            userWalletId = USER_WALLET_ID,
                            analyticsOrigin = PredictionsAnalytics.Origin(
                                source = PredictionsAnalytics.Source.Other,
                                category = category,
                            ),
                            analyticsEvent = PredictionsAnalytics.EventProperties(
                                id = NEXT_EVENT_ID,
                                slug = null,
                                type = "crypto_up_down",
                            ),
                        ),
                        any(),
                    )
                }
            }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class OrderResult {

        @Test
        fun `GIVEN order model with stale quote WHEN place clicked THEN sends OrderResult Failed QuoteExpired`() =
            runAnalyticsTest {
                // Arrange
                val params = BUY_PARAMS.copy(orderOrigin = PredictionsAnalytics.Origin.Search)
                val model = createQuotedOrderModel(params = params)

                // Act
                nowMillis += QUOTE_STALE_AGE_MILLIS
                model.tapPlace()
                runCurrent()

                // Assert
                verifyOrderResult(
                    order = params.analyticsOrder,
                    result = PredictionsAnalytics.OrderResult.Failed,
                    errorCode = PredictionsAnalytics.OrderErrorCode.QuoteExpired,
                )
            }

        @Test
        fun `GIVEN summary model with stale quote WHEN place clicked THEN sends OrderResult Failed QuoteExpired`() =
            runAnalyticsTest {
                // Arrange
                val params = BUY_PARAMS.copy(
                    orderOrigin = PredictionsAnalytics.Origin.discovery(
                        PredictionsAnalytics.Category.from(PolymarketCategoryIcon.SPORTS),
                    ),
                )
                val amountModel = createAmountModel(testScope = this, params = params)
                amountModel.onResume()
                runCurrent()
                amountModel.onAmountChange("10")
                advanceTimeBy(delayTimeMillis = QUOTE_DEBOUNCE_MILLIS + 1)
                val summaryModel = createSummaryModel(testScope = this, amountModel = amountModel)
                summaryModel.onResume()
                runCurrent()

                // Act
                nowMillis += QUOTE_STALE_AGE_MILLIS
                summaryModel.tapPlace()
                runCurrent()

                // Assert
                verifyOrderResult(
                    order = params.analyticsOrder,
                    result = PredictionsAnalytics.OrderResult.Failed,
                    errorCode = PredictionsAnalytics.OrderErrorCode.QuoteExpired,
                )
            }

        @Test
        fun `GIVEN filled order WHEN placed THEN sends OrderResult Filled with amounts`() = runAnalyticsTest {
            // Arrange
            val params = BUY_PARAMS.copy(
                orderOrigin = PredictionsAnalytics.Origin.discovery(
                    PredictionsAnalytics.Category.from(PolymarketCategoryIcon.FINANCE),
                ),
            )
            val model = createQuotedOrderModel(params = params)

            // Act
            model.tapPlace()
            runCurrent()

            // Assert
            verifyOrderResult(
                order = params.analyticsOrder,
                result = PredictionsAnalytics.OrderResult.Filled,
                amounts = EXPECTED_OPEN_AMOUNTS,
            )
        }

        @Test
        fun `GIVEN filled sell order WHEN placed THEN sends OrderResult Filled with Amount USD only`() =
            runAnalyticsTest {
                // Arrange
                coEvery { getQuoteUseCase(any(), request = any()) } returns createSellQuote().right()
                coEvery { placeOrderUseCase(any(), any(), any()) } returns createPlaceResult(
                    makingAmount = BigDecimal("12.8"),
                    takingAmount = BigDecimal("10.48"),
                ).right()
                val params = SELL_PARAMS.copy(
                    analyticsEvent = PredictionsAnalytics.EventProperties(
                        id = EVENT_ID,
                        slug = "event-slug",
                        type = "politics",
                    ),
                )
                val model = createQuotedOrderModel(params = params)

                // Act
                model.tapPlace()
                runCurrent()

                // Assert
                verifyOrderResult(
                    order = params.analyticsOrder,
                    result = PredictionsAnalytics.OrderResult.Filled,
                    amounts = PredictionsAnalytics.OrderAmounts(
                        amountUsd = BigDecimal("10.48"),
                        toWinUsd = null,
                    ),
                )
            }

        @Test
        fun `GIVEN partially filled order WHEN placed THEN sends OrderResult PartiallyFilled with amounts`() =
            runAnalyticsTest {
                // Arrange
                coEvery { placeOrderUseCase(any(), any(), any()) } returns createPlaceResult(
                    makingAmount = BigDecimal("5"),
                    takingAmount = BigDecimal("11.6"),
                ).right()
                val model = createQuotedOrderModel()

                // Act
                model.tapPlace()
                runCurrent()

                // Assert
                verifyOrderResult(
                    result = PredictionsAnalytics.OrderResult.PartiallyFilled,
                    amounts = EXPECTED_OPEN_AMOUNTS,
                )
            }

        @Test
        fun `GIVEN anomalous order result WHEN placed THEN sends OrderResult Failed Unknown without amounts`() =
            runAnalyticsTest {
                // Arrange
                coEvery { placeOrderUseCase(any(), any(), any()) } returns
                    createPlaceResult(takingAmount = BigDecimal.ZERO).right()
                val model = createQuotedOrderModel()

                // Act
                model.tapPlace()
                runCurrent()

                // Assert
                verifyOrderResult(
                    result = PredictionsAnalytics.OrderResult.Failed,
                    errorCode = PredictionsAnalytics.OrderErrorCode.Unknown,
                )
            }

        @Test
        fun `GIVEN NoLiquidity place error WHEN placed THEN sends OrderResult NotFilled with amounts`() =
            runAnalyticsTest {
                // Arrange
                coEvery { placeOrderUseCase(any(), any(), any()) } returns
                    PredictionPlaceOrderError.NoLiquidity(detail = null).left()
                val model = createQuotedOrderModel()

                // Act
                model.tapPlace()
                runCurrent()

                // Assert
                verifyOrderResult(
                    result = PredictionsAnalytics.OrderResult.NotFilled,
                    amounts = EXPECTED_OPEN_AMOUNTS,
                )
            }

        @Test
        fun `GIVEN unanswered order WHEN delayed lookup is unconfirmed THEN sends OrderResult Processing with amounts`() =
            runAnalyticsTest {
                // Arrange
                coEvery { placeOrderUseCase(any(), any(), any()) } returns
                    PredictionPlaceOrderError.Ambiguous(detail = "502", orderHash = ORDER_HASH).left()
                coEvery { awaitDelayedOrderUseCase(any(), any(), any()) } returns
                    DelayedPredictionOrderOutcome.Unconfirmed
                val model = createQuotedOrderModel()

                // Act
                model.tapPlace()
                runCurrent()

                // Assert
                verifyOrderResult(
                    result = PredictionsAnalytics.OrderResult.Processing,
                    amounts = EXPECTED_OPEN_AMOUNTS,
                )
            }

        @ParameterizedTest
        @MethodSource("delayedOutcomes")
        fun `GIVEN delayed order WHEN outcome resolved THEN sends expected OrderResult`(
            delayed: DelayedPredictionOrderOutcome,
            expectedResult: PredictionsAnalytics.OrderResult,
            expectedErrorCode: PredictionsAnalytics.OrderErrorCode?,
            expectedAmounts: PredictionsAnalytics.OrderAmounts?,
        ) = runAnalyticsTest {
            // Arrange
            coEvery { placeOrderUseCase(any(), any(), any()) } returns createPlaceResult(
                status = "delayed",
                makingAmount = null,
                takingAmount = null,
            ).right()
            coEvery { awaitDelayedOrderUseCase(any(), any(), any()) } returns delayed
            val model = createQuotedOrderModel()

            // Act
            model.tapPlace()
            runCurrent()

            // Assert
            verifyOrderResult(
                result = expectedResult,
                errorCode = expectedErrorCode,
                amounts = expectedAmounts,
            )
        }

        @Test
        fun `GIVEN unanswered order WHEN delayed lookup matches THEN sends OrderResult Filled with amounts`() =
            runAnalyticsTest {
                // Arrange
                coEvery { placeOrderUseCase(any(), any(), any()) } returns
                    PredictionPlaceOrderError.Ambiguous(detail = "timeout", orderHash = ORDER_HASH).left()
                coEvery { awaitDelayedOrderUseCase(any(), any(), any()) } returns DelayedPredictionOrderOutcome.Matched(
                    order = PredictionOrderState(
                        status = PredictionOrderStatus.Matched,
                        price = BigDecimal("0.42"),
                        originalSize = BigDecimal("23.2"),
                        sizeMatched = BigDecimal("23.2"),
                    ),
                )
                val model = createQuotedOrderModel()

                // Act
                model.tapPlace()
                runCurrent()

                // Assert
                verifyOrderResult(
                    result = PredictionsAnalytics.OrderResult.Filled,
                    amounts = EXPECTED_OPEN_AMOUNTS,
                )
            }

        @ParameterizedTest
        @MethodSource("signingFailures")
        fun `GIVEN signing failure WHEN placed THEN sends expected OrderResult once`(
            failure: PredictionOrderFailure,
            expectedResult: PredictionsAnalytics.OrderResult,
            expectedErrorCode: PredictionsAnalytics.OrderErrorCode?,
        ) = runAnalyticsTest {
            // Arrange
            coEvery { signOrderInteractor(request = any()) } returns failure.left()
            val model = createQuotedOrderModel()

            // Act
            model.tapPlace()
            runCurrent()

            // Assert
            verifyOrderResult(result = expectedResult, errorCode = expectedErrorCode)
        }

        @ParameterizedTest
        @MethodSource("placeErrors")
        fun `GIVEN place error WHEN placed THEN sends expected OrderResult once`(
            error: PredictionPlaceOrderError,
            expectedErrorCode: PredictionsAnalytics.OrderErrorCode,
            expectedAmounts: PredictionsAnalytics.OrderAmounts?,
        ) = runAnalyticsTest {
            // Arrange
            coEvery { placeOrderUseCase(any(), any(), any()) } returns error.left()
            val model = createQuotedOrderModel()

            // Act
            model.tapPlace()
            runCurrent()

            // Assert
            verifyOrderResult(
                result = PredictionsAnalytics.OrderResult.Failed,
                errorCode = expectedErrorCode,
                amounts = expectedAmounts,
            )
        }

        @Test
        fun `GIVEN crypto window closes before submit WHEN placed THEN sends OrderResult Failed Unknown`() =
            runAnalyticsTest {
                // Arrange
                val params = setupCryptoWindow(
                    category = PredictionsAnalytics.Category.from(PolymarketCategoryIcon.CRYPTO),
                )
                val model = createQuotedOrderModel(params = params)

                // Act
                serverNowMillis = { START_MILLIS + WINDOW_MILLIS + 1 }
                model.tapPlace()
                runCurrent()

                // Assert
                verifyOrderResult(
                    order = params.analyticsOrder,
                    result = PredictionsAnalytics.OrderResult.Failed,
                    errorCode = PredictionsAnalytics.OrderErrorCode.Unknown,
                )
            }

        @Test
        fun `GIVEN missing stored addresses WHEN placed THEN sends OrderResult Failed Unknown`() = runAnalyticsTest {
            // Arrange
            val model = createQuotedOrderModel()
            coEvery { deriveAddressesUseCase.stored(userWalletId = USER_WALLET_ID) } returns null

            // Act
            model.tapPlace()
            runCurrent()

            // Assert
            verifyOrderResult(
                result = PredictionsAnalytics.OrderResult.Failed,
                errorCode = PredictionsAnalytics.OrderErrorCode.Unknown,
            )
        }

        @Test
        fun `GIVEN session key lost on submit WHEN fallback triggers THEN OrderResult is not sent`() = runAnalyticsTest {
            // Arrange
            every { featureToggles.isPolymarketFastOrdersEnabled } returns true
            sessionKeyWindow.value = SIGNING_WINDOW
            coEvery {
                confirmPreparedSigning(prepared = PREPARED_SIGNING, addresses = ADDRESSES)
            } returns null
            val model = createQuotedOrderModel()

            // Act
            model.tapPlace()
            runCurrent()

            // Assert
            verify(exactly = 0) {
                analyticsEventHandler.send(ofType(PredictionsAnalyticsEvent.OrderResult::class))
            }
        }

        @Test
        fun `GIVEN stale plain button without fast orders WHEN tapped THEN OrderResult is not sent`() =
            runAnalyticsTest {
                // Arrange
                every { featureToggles.isPolymarketFastOrdersEnabled } returns false
                val model = createQuotedOrderModel()

                // Act
                model.onPlaceClick(confirmedWith = PlaceButtonStyleUM.PLAIN)
                runCurrent()

                // Assert
                verify(exactly = 0) {
                    analyticsEventHandler.send(ofType(PredictionsAnalyticsEvent.OrderResult::class))
                }
            }

        private fun delayedOutcomes(): List<Arguments> = listOf(
            Arguments.of(
                DelayedPredictionOrderOutcome.Matched(
                    order = PredictionOrderState(
                        status = PredictionOrderStatus.Matched,
                        price = BigDecimal("0.42"),
                        originalSize = BigDecimal("23.2"),
                        sizeMatched = BigDecimal("23.2"),
                    ),
                ),
                PredictionsAnalytics.OrderResult.Filled,
                null,
                EXPECTED_OPEN_AMOUNTS,
            ),
            Arguments.of(
                DelayedPredictionOrderOutcome.Matched(
                    order = PredictionOrderState(
                        status = PredictionOrderStatus.Matched,
                        price = BigDecimal("0.42"),
                        originalSize = BigDecimal("23.2"),
                        sizeMatched = BigDecimal("11.6"),
                    ),
                ),
                PredictionsAnalytics.OrderResult.PartiallyFilled,
                null,
                EXPECTED_OPEN_AMOUNTS,
            ),
            Arguments.of(
                DelayedPredictionOrderOutcome.NotFilled,
                PredictionsAnalytics.OrderResult.NotFilled,
                null,
                EXPECTED_OPEN_AMOUNTS,
            ),
            Arguments.of(
                DelayedPredictionOrderOutcome.Unconfirmed,
                PredictionsAnalytics.OrderResult.Processing,
                null,
                EXPECTED_OPEN_AMOUNTS,
            ),
            Arguments.of(
                DelayedPredictionOrderOutcome.Failed(detail = "canceled"),
                PredictionsAnalytics.OrderResult.Failed,
                PredictionsAnalytics.OrderErrorCode.Unknown,
                null,
            ),
        )

        private fun signingFailures(): List<Arguments> = listOf(
            Arguments.of(
                PredictionOrderFailure.Signing(PolymarketSigningError.UserCancelled),
                PredictionsAnalytics.OrderResult.Canceled,
                null,
            ),
            Arguments.of(
                PredictionOrderFailure.Signing(
                    PolymarketSigningError.SessionKey(
                        PolymarketSessionKeyError.SigningFailed(PolymarketSigningError.UserCancelled),
                    ),
                ),
                PredictionsAnalytics.OrderResult.Canceled,
                null,
            ),
            Arguments.of(
                PredictionOrderFailure.Signing(PolymarketSigningError.CardError),
                PredictionsAnalytics.OrderResult.Failed,
                PredictionsAnalytics.OrderErrorCode.NotSent,
            ),
        )

        private fun placeErrors(): List<Arguments> = listOf(
            Arguments.of(
                PredictionPlaceOrderError.Rejected(detail = "invalid"),
                PredictionsAnalytics.OrderErrorCode.Rejected,
                EXPECTED_OPEN_AMOUNTS,
            ),
            Arguments.of(
                PredictionPlaceOrderError.NotSent(detail = "timeout"),
                PredictionsAnalytics.OrderErrorCode.NotSent,
                null,
            ),
            Arguments.of(
                PredictionPlaceOrderError.NoConnection,
                PredictionsAnalytics.OrderErrorCode.NotSent,
                null,
            ),
            Arguments.of(
                PredictionPlaceOrderError.Unauthorized(detail = null),
                PredictionsAnalytics.OrderErrorCode.Unknown,
                null,
            ),
            Arguments.of(
                PredictionPlaceOrderError.SessionKeyRefused(httpCode = 400, reason = "bad sig"),
                PredictionsAnalytics.OrderErrorCode.Unknown,
                null,
            ),
            Arguments.of(
                PredictionPlaceOrderError.MarketClosed,
                PredictionsAnalytics.OrderErrorCode.Unknown,
                null,
            ),
            Arguments.of(
                PredictionPlaceOrderError.InsufficientBalance(detail = "not enough balance / allowance"),
                PredictionsAnalytics.OrderErrorCode.Rejected,
                EXPECTED_OPEN_AMOUNTS,
            ),
        )
    }

    private fun verifyOrderResult(
        order: PredictionsAnalytics.Order = BUY_PARAMS.analyticsOrder,
        result: PredictionsAnalytics.OrderResult,
        errorCode: PredictionsAnalytics.OrderErrorCode? = null,
        amounts: PredictionsAnalytics.OrderAmounts? = null,
    ) {
        verify(exactly = 1) {
            analyticsEventHandler.send(
                PredictionsAnalyticsEvent.OrderResult(
                    order = order,
                    result = result,
                    errorCode = errorCode,
                    amounts = amounts,
                ),
            )
        }
    }

    private fun TestScope.setupCryptoWindow(category: PredictionsAnalytics.Category): PlacePredictionComponent.Params {
        every { featureToggles.isPolymarketCryptoUpDownEnabled } returns true
        serverNowMillis = { START_MILLIS + testScheduler.currentTime }
        coEvery { getEventUseCase(any(), eventId = EVENT_ID) } returns createEvent().copy(
            cryptoWindow = PolymarketCryptoWindow(
                start = Instant.ofEpochMilli(START_MILLIS),
                end = Instant.ofEpochMilli(START_MILLIS + WINDOW_MILLIS),
                priceFeed = null,
                priceToBeat = null,
                finalPrice = null,
                nextWindows = listOf(
                    PolymarketCryptoNextWindow(
                        eventId = NEXT_EVENT_ID,
                        start = Instant.ofEpochMilli(START_MILLIS + WINDOW_MILLIS),
                        end = Instant.ofEpochMilli(START_MILLIS + 2 * WINDOW_MILLIS),
                    ),
                ),
                liveEventId = EVENT_ID,
            ),
        ).right()
        return BUY_PARAMS.copy(
            closesAtMillis = START_MILLIS + WINDOW_MILLIS,
            orderOrigin = PredictionsAnalytics.Origin.eventDetails(category),
            analyticsEvent = PredictionsAnalytics.EventProperties(
                id = EVENT_ID,
                slug = "btc-up-or-down",
                type = "crypto_up_down",
            ),
        )
    }

    private fun runAnalyticsTest(block: suspend TestScope.() -> Unit) = runTest {
        try {
            block()
        } finally {
            models.forEach(Model::onDestroy)
            models.clear()
        }
    }

    private fun TestScope.createQuotedOrderModel(
        params: PlacePredictionComponent.Params = BUY_PARAMS,
    ): PlacePredictionOrderModel {
        val model = createOrderModel(testScope = this, params = params)
        model.onResume()
        runCurrent()
        if (params is PlacePredictionComponent.Params.Buy) model.onAmountChange("10")
        advanceTimeBy(delayTimeMillis = QUOTE_DEBOUNCE_MILLIS + 1)
        return model
    }

    private companion object {
        const val NEXT_EVENT_ID = "next-event"
        const val WINDOW_MILLIS = 300_000L
        const val QUOTE_STALE_AGE_MILLIS = 30_001L
        val EXPECTED_OPEN_AMOUNTS = PredictionsAnalytics.OrderAmounts(
            amountUsd = BigDecimal("10.4"),
            toWinUsd = BigDecimal("23.8"),
        )
    }
}