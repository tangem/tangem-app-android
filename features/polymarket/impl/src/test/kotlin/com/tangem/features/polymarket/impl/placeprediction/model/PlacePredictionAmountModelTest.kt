package com.tangem.features.polymarket.impl.placeprediction.model

import com.tangem.core.ui.extensions.stringReference
import com.tangem.domain.polymarket.model.PolymarketGeoblock
import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.domain.polymarket.model.PolymarketEvent
import com.tangem.features.polymarket.impl.placeprediction.entity.isReadyToPlace
import com.tangem.utils.StringsSigns.DASH_SIGN
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.CompletableDeferred
import com.tangem.features.polymarket.impl.createPolymarketOutcome
import com.tangem.features.polymarket.impl.createPolymarketMarket
import com.tangem.features.polymarket.impl.createPolymarketEvent
import com.tangem.domain.models.account.PredictionAccountStatusValue
import com.tangem.domain.polymarket.model.PolymarketOnboardingError
import com.tangem.domain.polymarket.model.PolymarketPositionsError
import com.tangem.domain.polymarket.model.PolymarketAuthError
import com.tangem.domain.polymarket.model.PredictionOrderFees
import com.tangem.domain.polymarket.model.PredictionOrderQuoteError
import com.tangem.domain.polymarket.model.PredictionOrderQuoteRequest
import com.tangem.domain.polymarket.model.PredictionOrderSide
import com.tangem.domain.polymarket.model.PredictionPriceError
import com.tangem.domain.polymarket.model.PredictionQuoteStatus
import com.tangem.core.ui.utils.parseToBigDecimal
import com.tangem.features.polymarket.impl.placeprediction.PlacePredictionRoute
import com.tangem.features.polymarket.impl.placeprediction.entity.DEFAULT_SLIPPAGE_PERCENT
import com.tangem.features.polymarket.impl.placeprediction.entity.AmountCaptionUM
import com.tangem.features.polymarket.impl.placeprediction.entity.PaymentAmountErrorUM
import com.tangem.features.polymarket.impl.placeprediction.entity.AmountFractionUM
import com.tangem.features.polymarket.impl.placeprediction.entity.OrderSideUM
import com.tangem.features.polymarket.impl.placeprediction.entity.SellPositionUM
import com.tangem.features.polymarket.impl.placeprediction.entity.SharesProceedsUM
import com.tangem.features.polymarket.impl.placeprediction.entity.PredictionNotificationUM
import com.tangem.features.polymarket.impl.placeprediction.entity.TradingPermissionUM
import com.tangem.features.polymarket.impl.placeprediction.entity.QuoteUM
import io.mockk.CapturingSlot
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.slot
import io.mockk.verify
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import java.math.BigDecimal
import java.util.Locale
import kotlinx.coroutines.test.runCurrent


@OptIn(ExperimentalCoroutinesApi::class)
internal class PlacePredictionAmountModelTest : PlacePredictionModelTestBase() {

    @Nested
    inner class Quotes {

        @Test
        fun `GIVEN event loads WHEN model created THEN market header filled`() = runTest {
            // Act
            val model = createAmountModel(testScope = this)
            advanceUntilIdle()

            // Assert
            assertThat(model.uiState.value.market.title).isEqualTo("Market question")
            assertThat(model.uiState.value.market.outcomeTitle).isEqualTo(stringReference("Yes"))
            assertThat(model.uiState.value.market.outcomePrice).isEqualTo("42¢")
            assertThat((model.uiState.value.order as OrderSideUM.Buy).balance).isEqualTo(BigDecimal("100"))

            model.onDestroy()
        }

        @Test
        fun `GIVEN a buy opened with an amount WHEN the amount step comes in front THEN it is entered and quoted`() =
            runTest {
                // Arrange
                val quoted = mutableListOf<String>()
                coEvery { getQuoteUseCase(any(), request = any()) } coAnswers {
                    quoted += secondArg<PredictionOrderQuoteRequest>().amount.toPlainString()
                    createQuote().right()
                }
                val model = createAmountModel(testScope = this, params = BUY_PARAMS.copy(amount = BigDecimal("50")))
                runCurrent()

                // Act
                model.onResume()
                runCurrent()
                val amount = model.uiState.value.amountValue
                model.onDestroy()

                // Assert
                assertThat(amount).isEqualTo("50")
                assertThat(quoted).containsExactly("50")
            }

        @Test
        fun `GIVEN amount entered WHEN debounce elapses THEN quote requested once`() = runTest {
            // Arrange
            val model = createAmountModel(testScope = this)
            advanceUntilIdle()
            model.onResume()

            // Act
            model.onAmountChange(value = "1")
            model.onAmountChange(value = "10")
            advanceTimeBy(delayTimeMillis = QUOTE_DEBOUNCE_MILLIS + 1)

            // Assert
            coVerify(exactly = 1) {
                getQuoteUseCase(
                    any(),
                    request = PredictionOrderQuoteRequest(
                        marketId = MARKET_ID,
                        assetId = ASSET_ID,
                        side = PredictionOrderSide.BUY,
                        amount = BigDecimal("10"),
                        slippagePercent = DEFAULT_SLIPPAGE_PERCENT,
                    ),
                )
            }
            assertThat(model.uiState.value.quote).isInstanceOf(QuoteUM.Content::class.java)

            model.onDestroy()
        }

        @Test
        fun `GIVEN a legacy asset id of a moved market WHEN the amount is entered THEN the current token is quoted`() =
            runTest {
                // Arrange
                coEvery { getEventUseCase(any(), eventId = EVENT_ID) } returns createPolymarketEvent(
                    id = EVENT_ID,
                    markets = listOf(
                        createPolymarketMarket(
                            id = MARKET_ID,
                            eventId = EVENT_ID,
                            outcomes = listOf(
                                createPolymarketOutcome(assetId = "asset-v2", title = "Yes", legacyAssetId = ASSET_ID),
                            ),
                        ),
                    ),
                ).right()
                val model = createAmountModel(testScope = this)
                advanceUntilIdle()
                model.onResume()

                // Act
                model.onAmountChange(value = "10")
                advanceTimeBy(delayTimeMillis = QUOTE_DEBOUNCE_MILLIS + 1)

                // Assert
                assertThat(model.uiState.value.market.outcomeTitle).isEqualTo(stringReference("Yes"))
                coVerify(exactly = 1) {
                    getQuoteUseCase(
                        any(),
                        request = PredictionOrderQuoteRequest(
                            marketId = MARKET_ID,
                            assetId = "asset-v2",
                            side = PredictionOrderSide.BUY,
                            amount = BigDecimal("10"),
                            slippagePercent = DEFAULT_SLIPPAGE_PERCENT,
                        ),
                    )
                }
                coVerify(exactly = 0) { getQuoteUseCase(any(), request = match { it.assetId == ASSET_ID }) }
                assertThat((model.uiState.value.quote as QuoteUM.Content).signable.assetId).isEqualTo("asset-v2")

                model.onDestroy()
            }

        @Test
        fun `GIVEN the event is still loading WHEN resumed THEN no price is polled until the market lands`() = runTest {
            // Arrange
            val event = CompletableDeferred<PolymarketEvent>()
            coEvery { getEventUseCase(any(), eventId = EVENT_ID) } coAnswers { event.await().right() }
            val model = createAmountModel(testScope = this)
            model.onResume()
            runCurrent()

            // Act
            val polledWhileLoading = runCatching {
                coVerify(exactly = 0) { getPriceUseCase(assetId = any(), side = any()) }
            }.isSuccess
            event.complete(createEvent())
            runCurrent()

            // Assert
            assertThat(polledWhileLoading).isTrue()
            coVerify(exactly = 1) { getPriceUseCase(assetId = ASSET_ID, side = PredictionOrderSide.SELL) }

            model.onDestroy()
        }

        @Test
        fun `GIVEN quote loaded WHEN poll interval elapses THEN quote requested again`() = runTest {
            // Arrange
            val model = createAmountModel(testScope = this)
            advanceUntilIdle()
            model.onResume()
            model.onAmountChange(value = "10")
            advanceTimeBy(delayTimeMillis = QUOTE_DEBOUNCE_MILLIS + 1)

            // Act
            advanceTimeBy(delayTimeMillis = QUOTE_POLL_INTERVAL_MILLIS + 1)

            // Assert
            coVerify(exactly = 2) { getQuoteUseCase(any(), request = any()) }

            model.onDestroy()
        }

        @Test
        fun `GIVEN the market takes no orders WHEN an amount is typed THEN the quote is still requested`() = runTest {
            // Arrange
            coEvery { getEventUseCase(any(), eventId = any()) } returns createEvent(isAcceptingOrders = false).right()
            val model = createAmountModel(testScope = this)
            advanceUntilIdle()
            model.onResume()

            // Act
            model.onAmountChange(value = "10")
            advanceTimeBy(delayTimeMillis = QUOTE_DEBOUNCE_MILLIS + 1)

            // Assert
            coVerify(exactly = 1) { getQuoteUseCase(any(), request = any()) }
            assertThat(model.uiState.value.notifications).contains(PredictionNotificationUM.MarketClosed)
            assertThat(model.uiState.value.isReadyToPlace).isFalse()

            model.onDestroy()
        }

        @Test
        fun `GIVEN an amount typed before the market lands WHEN it takes no orders THEN the quote is requested`() =
            runTest {
                // Arrange
                coEvery { getEventUseCase(any(), eventId = any()) } returns createEvent(isAcceptingOrders = false).right()
                val model = createAmountModel(testScope = this)
                model.onResume()

                // Act
                model.onAmountChange(value = "10")
                runCurrent()
                advanceTimeBy(delayTimeMillis = QUOTE_DEBOUNCE_MILLIS + 1)

                // Assert
                coVerify(exactly = 1) { getQuoteUseCase(any(), request = any()) }

                model.onDestroy()
            }

        @Test
        fun `GIVEN the market is closed WHEN poll interval elapses THEN quote NOT requested again`() = runTest {
            // Arrange
            val model = createAmountModel(testScope = this)
            advanceUntilIdle()
            model.onResume()
            coEvery { getQuoteUseCase(any(), request = any()) } returns
                createQuote(status = PredictionQuoteStatus.MARKET_CLOSED).right()

            // Act
            model.onAmountChange(value = "10")
            advanceTimeBy(delayTimeMillis = QUOTE_DEBOUNCE_MILLIS + 1)
            advanceTimeBy(delayTimeMillis = QUOTE_POLL_INTERVAL_MILLIS * 3)

            // Assert
            coVerify(exactly = 1) { getQuoteUseCase(any(), request = any()) }
            assertThat(model.uiState.value.quote).isEqualTo(QuoteUM.Unavailable(PredictionQuoteStatus.MARKET_CLOSED))

            model.onDestroy()
        }

        @Test
        fun `GIVEN amount cleared WHEN state updated THEN quote is Empty AND no request made`() = runTest {
            // Arrange
            val model = createAmountModel(testScope = this)
            advanceUntilIdle()
            model.onResume()
            model.onAmountChange(value = "10")
            advanceTimeBy(delayTimeMillis = QUOTE_DEBOUNCE_MILLIS + 1)

            // Act
            model.onAmountChange(value = "")
            advanceTimeBy(delayTimeMillis = QUOTE_POLL_INTERVAL_MILLIS * 2)

            // Assert
            coVerify(exactly = 1) { getQuoteUseCase(any(), request = any()) }
            assertThat(model.uiState.value.quote).isEqualTo(QuoteUM.Empty)
            assertThat(model.uiState.value.isReadyToPlace).isFalse()

            model.onDestroy()
        }

        @Test
        fun `GIVEN balance below quote total WHEN quote loaded THEN button stays disabled`() = runTest {
            // Arrange
            coEvery { getQuoteUseCase(any(), request = any()) } returns createQuote(total = BigDecimal("120")).right()
            val model = createAmountModel(testScope = this)
            advanceUntilIdle()
            model.onResume()

            // Act
            model.onAmountChange(value = "100")
            advanceTimeBy(delayTimeMillis = QUOTE_DEBOUNCE_MILLIS + 1)

            // Assert
            assertThat((model.uiState.value.order as OrderSideUM.Buy).hasSufficientBalance).isFalse()
            assertThat(model.uiState.value.isReadyToPlace).isFalse()

            model.onDestroy()
        }

        @Test
        fun `GIVEN quote fails WHEN retry clicked THEN quote requested again AND content shown`() = runTest {
            // Arrange
            coEvery { getQuoteUseCase(any(), request = any()) } returnsMany listOf(
                PredictionOrderQuoteError.Network.left(),
                createQuote().right(),
            )
            val model = createAmountModel(testScope = this)
            advanceUntilIdle()
            model.onResume()
            model.onAmountChange(value = "10")
            advanceTimeBy(delayTimeMillis = QUOTE_DEBOUNCE_MILLIS + 1)

            // Act
            assertThat(model.uiState.value.quote).isInstanceOf(QuoteUM.Error::class.java)
            model.onQuoteRetryClick()
            advanceTimeBy(delayTimeMillis = 1)

            // Assert
            assertThat(model.uiState.value.quote).isInstanceOf(QuoteUM.Content::class.java)

            model.onDestroy()
        }

        @Test
        fun `GIVEN balance unavailable WHEN model created THEN balance stays unknown AND button disabled`() = runTest {
            // Arrange
            statusFlow.value = PredictionAccountStatusValue.Error.Unavailable

            // Act
            val model = createAmountModel(testScope = this)
            advanceUntilIdle()
            model.onResume()
            model.onAmountChange(value = "10")
            advanceTimeBy(delayTimeMillis = QUOTE_DEBOUNCE_MILLIS + 1)

            // Assert
            assertThat((model.uiState.value.order as OrderSideUM.Buy).balance).isNull()
            assertThat(model.uiState.value.collateral.tokenSymbol).isEqualTo("pUSD")
            assertThat(model.uiState.value.amountCaption).isNotInstanceOf(AmountCaptionUM.Shortfall::class.java)
            assertThat(model.uiState.value.isReadyToPlace).isFalse()

            model.onDestroy()
        }

        @Test
        fun `GIVEN no liquidity WHEN quote loaded THEN figures are not shown AND button disabled`() = runTest {
            // Arrange
            coEvery { getQuoteUseCase(any(), request = any()) } returns
                createQuote(status = PredictionQuoteStatus.INSUFFICIENT_LIQUIDITY).right()
            val model = createAmountModel(testScope = this)
            advanceUntilIdle()
            model.onResume()

            // Act
            model.onAmountChange(value = "10")
            advanceTimeBy(delayTimeMillis = QUOTE_DEBOUNCE_MILLIS + 1)

            // Assert
            assertThat(model.uiState.value.quote)
                .isEqualTo(
                    QuoteUM.Unavailable(
                        status = PredictionQuoteStatus.INSUFFICIENT_LIQUIDITY,
                        expected = BigDecimal("23.8"),
                    ),
                )
            assertThat(model.uiState.value.isReadyToPlace).isFalse()

            model.onDestroy()
        }

        @Test
        fun `GIVEN no liquidity WHEN quote refresh pending THEN notification stays up`() = runTest {
            // Arrange
            val quote = createQuote(status = PredictionQuoteStatus.INSUFFICIENT_LIQUIDITY)
            coEvery { getQuoteUseCase(any(), request = any()) } returns quote.right()
            val model = createAmountModel(testScope = this)
            advanceUntilIdle()
            model.onResume()
            model.onAmountChange(value = "10")
            advanceTimeBy(delayTimeMillis = QUOTE_DEBOUNCE_MILLIS + 1)
            val unavailable = model.uiState.value
            coEvery { getQuoteUseCase(any(), request = any()) } coAnswers {
                delay(timeMillis = QUOTE_POLL_INTERVAL_MILLIS)
                quote.right()
            }

            // Act
            advanceTimeBy(delayTimeMillis = QUOTE_POLL_INTERVAL_MILLIS + 1)

            // Assert
            assertThat(model.uiState.value).isEqualTo(unavailable)
            assertThat(unavailable.notifications).contains(PredictionNotificationUM.NoLiquidity)
            coVerify(exactly = 2) { getQuoteUseCase(any(), request = any()) }

            model.onDestroy()
        }

        @Test
        fun `GIVEN quote failed WHEN quote refresh pending THEN error notification stays up`() = runTest {
            // Arrange
            coEvery { getQuoteUseCase(any(), request = any()) } returns PredictionOrderQuoteError.Network.left()
            val model = createAmountModel(testScope = this)
            advanceUntilIdle()
            model.onResume()
            model.onAmountChange(value = "10")
            advanceTimeBy(delayTimeMillis = QUOTE_DEBOUNCE_MILLIS + 1)
            val failed = model.uiState.value
            coEvery { getQuoteUseCase(any(), request = any()) } coAnswers {
                delay(timeMillis = QUOTE_POLL_INTERVAL_MILLIS)
                PredictionOrderQuoteError.Network.left()
            }

            // Act
            advanceTimeBy(delayTimeMillis = QUOTE_POLL_INTERVAL_MILLIS + 1)

            // Assert
            assertThat(model.uiState.value).isEqualTo(failed)
            assertThat(failed.notifications).contains(PredictionNotificationUM.QuoteFailed)
            coVerify(exactly = 2) { getQuoteUseCase(any(), request = any()) }

            model.onDestroy()
        }

        @Test
        fun `GIVEN below min order size WHEN quote loaded THEN figures are kept AND button disabled`() = runTest {
            // Arrange
            coEvery { getQuoteUseCase(any(), request = any()) } returns
                createQuote(status = PredictionQuoteStatus.BELOW_MIN_ORDER_SIZE).right()
            val model = createAmountModel(testScope = this)
            advanceUntilIdle()
            model.onResume()

            // Act
            model.onAmountChange(value = "10")
            advanceTimeBy(delayTimeMillis = QUOTE_DEBOUNCE_MILLIS + 1)

            // Assert
            assertThat(model.uiState.value.quote).isInstanceOf(QuoteUM.Content::class.java)
            assertThat(model.uiState.value.isReadyToPlace).isFalse()

            model.onDestroy()
        }

        @Test
        fun `GIVEN below min order amount WHEN quote loaded THEN figures are kept AND button disabled`() = runTest {
            // Arrange
            coEvery { getQuoteUseCase(any(), request = any()) } returns
                createQuote(status = PredictionQuoteStatus.BELOW_MIN_ORDER_AMOUNT).right()
            val model = createAmountModel(testScope = this)
            advanceUntilIdle()
            model.onResume()

            // Act
            model.onAmountChange(value = "10")
            advanceTimeBy(delayTimeMillis = QUOTE_DEBOUNCE_MILLIS + 1)

            // Assert
            assertThat(model.uiState.value.quote).isInstanceOf(QuoteUM.Content::class.java)
            assertThat(model.uiState.value.isReadyToPlace).isFalse()

            model.onDestroy()
        }

        @Test
        fun `GIVEN the first quote states a minimum the sum is below WHEN it arrives THEN the price is polled`() =
            runTest {
                // Arrange
                coEvery { getQuoteUseCase(any(), request = any()) } returns
                    createQuote(status = PredictionQuoteStatus.BELOW_MIN_ORDER_SIZE).right()
                val model = createAmountModel(testScope = this)
                advanceUntilIdle()
                model.onResume()

                // Act
                model.onAmountChange(value = "1")
                advanceTimeBy(delayTimeMillis = QUOTE_DEBOUNCE_MILLIS + 1)
                advanceTimeBy(delayTimeMillis = QUOTE_POLL_INTERVAL_MILLIS + 1)

                // Assert
                coVerify(exactly = 1) { getQuoteUseCase(any(), request = any()) }
                coVerify(atLeast = 1) { getPriceUseCase(assetId = ASSET_ID, side = PredictionOrderSide.SELL) }

                model.onDestroy()
            }

        @Test
        fun `GIVEN a stated minimum WHEN a smaller sum is entered THEN no quote is requested`() = runTest {
            // Arrange
            val model = createAmountModel(testScope = this)
            advanceUntilIdle()
            model.onResume()
            model.onAmountChange(value = "10")
            advanceTimeBy(delayTimeMillis = QUOTE_DEBOUNCE_MILLIS + 1)

            // Act
            model.onAmountChange(value = "1")
            advanceTimeBy(delayTimeMillis = QUOTE_DEBOUNCE_MILLIS + 1)

            // Assert
            coVerify(exactly = 1) { getQuoteUseCase(any(), request = any()) }
            assertThat(model.uiState.value.quote).isEqualTo(QuoteUM.Empty)
            assertThat(model.uiState.value.amountCaption)
                .isEqualTo(AmountCaptionUM.BelowMinimum(minAmount = BigDecimal("2.15")))
            assertThat(model.uiState.value.isReadyToPlace).isFalse()

            model.onDestroy()
        }

        @Test
        fun `GIVEN amount below one cent WHEN entered THEN quote is Empty AND no request made`() = runTest {
            // Arrange
            val model = createAmountModel(testScope = this)
            advanceUntilIdle()
            model.onResume()

            // Act
            model.onAmountChange(value = "0.001")
            advanceTimeBy(delayTimeMillis = QUOTE_POLL_INTERVAL_MILLIS)

            // Assert
            coVerify(exactly = 0) { getQuoteUseCase(any(), request = any()) }
            assertThat(model.uiState.value.quote).isEqualTo(QuoteUM.Empty)

            model.onDestroy()
        }

        @Test
        fun `GIVEN quote loaded WHEN read THEN headline is the expectation`() = runTest {
            // Arrange
            val model = createAmountModel(testScope = this)
            advanceUntilIdle()
            model.onResume()

            // Act
            model.onAmountChange(value = "10")
            advanceTimeBy(delayTimeMillis = QUOTE_DEBOUNCE_MILLIS + 1)

            // Assert
            val quote = model.uiState.value.quote as QuoteUM.Content
            assertThat(quote.expected).isEqualTo(BigDecimal("23.8"))

            model.onDestroy()
        }

        @Test
        fun `GIVEN liquidity disappears WHEN next tick arrives THEN button is gated on the latest quote`() = runTest {
            // Arrange
            coEvery { getQuoteUseCase(any(), request = any()) } returnsMany listOf(
                createQuote().right(),
                createQuote(status = PredictionQuoteStatus.INSUFFICIENT_LIQUIDITY).right(),
            )
            val model = createAmountModel(testScope = this)
            advanceUntilIdle()
            model.onResume()
            model.onAmountChange(value = "10")
            advanceTimeBy(delayTimeMillis = QUOTE_DEBOUNCE_MILLIS + 1)
            assertThat(model.uiState.value.isReadyToPlace).isTrue()

            // Act
            advanceTimeBy(delayTimeMillis = QUOTE_POLL_INTERVAL_MILLIS + 1)

            // Assert
            assertThat(model.uiState.value.quote).isInstanceOf(QuoteUM.Unavailable::class.java)
            assertThat(model.uiState.value.isReadyToPlace).isFalse()

            model.onDestroy()
        }

        @Test
        fun `GIVEN the total exceeds the balance WHEN quote loaded THEN the shortfall is named under the amount`() = runTest {
            // Arrange
            coEvery { getQuoteUseCase(any(), request = any()) } returns createQuote(total = BigDecimal("120")).right()
            val model = createAmountModel(testScope = this)
            advanceUntilIdle()
            model.onResume()

            // Act
            model.onAmountChange(value = "100")
            advanceTimeBy(delayTimeMillis = QUOTE_DEBOUNCE_MILLIS + 1)

            // Assert
            assertThat(model.uiState.value.amountCaption).isEqualTo(
                AmountCaptionUM.Shortfall(
                    error = PaymentAmountErrorUM.NotEnoughForFees,
                    payout = BigDecimal("23.8"),
                ),
            )
            assertThat(model.uiState.value.isReadyToPlace).isFalse()

            model.onDestroy()
        }

        @Test
        fun `GIVEN the screen is hidden WHEN interval elapses THEN no quote is requested`() = runTest {
            // Arrange
            val model = createAmountModel(testScope = this)
            advanceUntilIdle()
            model.onResume()
            model.onAmountChange(value = "10")
            advanceTimeBy(delayTimeMillis = QUOTE_DEBOUNCE_MILLIS + 1)

            // Act
            model.onPause()
            advanceTimeBy(delayTimeMillis = QUOTE_POLL_INTERVAL_MILLIS * 3)

            // Assert
            coVerify(exactly = 1) { getQuoteUseCase(any(), request = any()) }

            model.onDestroy()
        }

        @Test
        fun `GIVEN a priced quote WHEN the amount step is left THEN the quote is not refreshed`() = runTest {
            // Arrange
            val model = createAmountModel(testScope = this)
            advanceUntilIdle()
            model.onResume()
            model.onAmountChange(value = "10")
            advanceTimeBy(delayTimeMillis = QUOTE_DEBOUNCE_MILLIS + 1)
            val shown = model.uiState.value.quote

            // Act
            model.onPause()
            advanceTimeBy(delayTimeMillis = QUOTE_POLL_INTERVAL_MILLIS * 3)

            // Assert
            assertThat(model.uiState.value.quote).isEqualTo(shown)
            coVerify(exactly = 1) { getQuoteUseCase(any(), request = any()) }

            model.onDestroy()
        }

        @Test
        fun `GIVEN a refresh in flight WHEN the amount step is left THEN the figures shown stay AND the answer never lands`() =
            runTest {
                // Arrange
                coEvery { getQuoteUseCase(any(), request = any()) } returns createQuote().right() coAndThen {
                    delay(timeMillis = 1_000)
                    createQuote(total = BigDecimal("99")).right()
                }
                val model = createAmountModel(testScope = this)
                advanceUntilIdle()
                model.onResume()
                model.onAmountChange(value = "10")
                advanceTimeBy(delayTimeMillis = QUOTE_DEBOUNCE_MILLIS + 1)
                val shown = model.uiState.value.quote
                advanceTimeBy(delayTimeMillis = QUOTE_POLL_INTERVAL_MILLIS + 1)

                // Act
                model.onPause()
                advanceUntilIdle()

                // Assert
                assertThat(model.uiState.value.quote).isEqualTo(shown)
                coVerify(exactly = 2) { getQuoteUseCase(any(), request = any()) }

                model.onDestroy()
            }

        @Test
        fun `GIVEN the amount step was left WHEN it is shown again THEN the quote refreshes again at once`() = runTest {
            // Arrange
            val model = createAmountModel(testScope = this)
            advanceUntilIdle()
            model.onResume()
            model.onAmountChange(value = "10")
            advanceTimeBy(delayTimeMillis = QUOTE_DEBOUNCE_MILLIS + 1)
            model.onPause()
            advanceTimeBy(delayTimeMillis = QUOTE_POLL_INTERVAL_MILLIS * 3)

            // Act
            model.onResume()
            advanceTimeBy(delayTimeMillis = 1)

            // Assert
            coVerify(exactly = 2) { getQuoteUseCase(any(), request = any()) }

            model.onDestroy()
        }

        @Test
        fun `GIVEN empty amount WHEN screen shown THEN book price polls into the header`() = runTest {
            // Arrange
            coEvery { getPriceUseCase(assetId = any(), side = any()) } returns BigDecimal("0.7455").right()
            val model = createAmountModel(testScope = this)
            advanceUntilIdle()

            // Act
            model.onResume()
            advanceTimeBy(delayTimeMillis = 1)

            // Assert
            assertThat(model.uiState.value.market.outcomePrice).isEqualTo("74.6¢")
            coVerify(exactly = 1) { getPriceUseCase(assetId = ASSET_ID, side = PredictionOrderSide.SELL) }

            advanceTimeBy(delayTimeMillis = QUOTE_POLL_INTERVAL_MILLIS + 1)
            coVerify(exactly = 2) { getPriceUseCase(assetId = ASSET_ID, side = PredictionOrderSide.SELL) }

            model.onDestroy()
        }

        @Test
        fun `GIVEN closed market WHEN price polled THEN market closed banner AND polling stops`() = runTest {
            // Arrange
            coEvery { getPriceUseCase(assetId = any(), side = any()) } returns PredictionPriceError.MarketClosed.left()
            val model = createAmountModel(testScope = this)
            advanceUntilIdle()

            // Act
            model.onResume()
            advanceTimeBy(delayTimeMillis = QUOTE_POLL_INTERVAL_MILLIS * 2)

            // Assert
            val state = model.uiState.value
            assertThat(state.notifications).contains(PredictionNotificationUM.MarketClosed)
            assertThat(state.market.isPriceUnavailable).isTrue()
            coVerify(exactly = 1) { getPriceUseCase(assetId = any(), side = any()) }

            model.onDestroy()
        }

        @Test
        fun `GIVEN transport failure WHEN price polled THEN last price kept AND polling continues`() = runTest {
            // Arrange
            coEvery { getPriceUseCase(assetId = any(), side = any()) } returnsMany listOf(
                BigDecimal("0.48").right(),
                PredictionPriceError.Network.left(),
                BigDecimal("0.52").right(),
            )
            val model = createAmountModel(testScope = this)
            advanceUntilIdle()
            model.onResume()
            advanceTimeBy(delayTimeMillis = 1)

            // Act
            advanceTimeBy(delayTimeMillis = QUOTE_POLL_INTERVAL_MILLIS + 1)

            // Assert
            assertThat(model.uiState.value.market.outcomePrice).isEqualTo("48¢")
            assertThat(model.uiState.value.notifications).isEmpty()

            advanceTimeBy(delayTimeMillis = QUOTE_POLL_INTERVAL_MILLIS + 1)
            assertThat(model.uiState.value.market.outcomePrice).isEqualTo("52¢")

            model.onDestroy()
        }

        @Test
        fun `GIVEN amount entered and cleared WHEN polling THEN price loop yields to quote loop and resumes`() = runTest {
            // Arrange
            coEvery { getQuoteUseCase(any(), request = any()) } returnsMany listOf(
                createQuote().copy(averagePrice = BigDecimal("0.61")).right(),
                createQuote().copy(status = PredictionQuoteStatus.PARTIAL, averagePrice = BigDecimal("0.64")).right(),
            )
            val model = createAmountModel(testScope = this)
            advanceUntilIdle()
            model.onResume()
            advanceTimeBy(delayTimeMillis = 1)

            // Act
            model.onAmountChange(value = "10")
            advanceTimeBy(delayTimeMillis = QUOTE_DEBOUNCE_MILLIS + 1)
            assertThat(model.uiState.value.market.outcomePrice).isEqualTo("61¢")

            advanceTimeBy(delayTimeMillis = QUOTE_POLL_INTERVAL_MILLIS + 1)
            assertThat(model.uiState.value.market.outcomePrice).isEqualTo("64¢")

            // Assert
            coVerify(exactly = 1) { getPriceUseCase(assetId = any(), side = any()) }

            model.onAmountChange(value = "")
            advanceTimeBy(delayTimeMillis = QUOTE_DEBOUNCE_MILLIS + 1)
            coVerify(exactly = 2) { getPriceUseCase(assetId = any(), side = any()) }
            assertThat(model.uiState.value.market.outcomePrice).isEqualTo("48¢")

            model.onDestroy()
        }

        @Test
        fun `GIVEN a priced buy quote WHEN refresh fails and recovers THEN header price dashed and restored`() = runTest {
            // Arrange
            coEvery { getQuoteUseCase(any(), request = any()) } returnsMany listOf(
                createQuote().copy(averagePrice = BigDecimal("0.61")).right(),
                PredictionOrderQuoteError.Network.left(),
                createQuote().copy(averagePrice = BigDecimal("0.64")).right(),
            )
            val model = createAmountModel(testScope = this)
            advanceUntilIdle()
            model.onResume()
            model.onAmountChange(value = "10")
            advanceTimeBy(delayTimeMillis = QUOTE_DEBOUNCE_MILLIS + 1)
            val priced = model.uiState.value.market

            // Act
            advanceTimeBy(delayTimeMillis = QUOTE_POLL_INTERVAL_MILLIS + 1)
            val failed = model.uiState.value
            advanceTimeBy(delayTimeMillis = QUOTE_POLL_INTERVAL_MILLIS + 1)
            val restored = model.uiState.value

            // Assert
            assertThat(priced.outcomePrice).isEqualTo("61¢")
            assertThat(failed.market).isEqualTo(priced.copy(isPriceUnavailable = true))
            assertThat(failed.market.priceLabel()).isEqualTo(DASH_SIGN)
            assertThat(failed.isReadyToPlace).isFalse()
            assertThat(restored.market).isEqualTo(priced.copy(outcomePrice = "64¢"))
            assertThat(restored.market.priceLabel()).isEqualTo("64¢")

            model.onDestroy()
        }

        @Test
        fun `GIVEN first buy quote fails WHEN amount entered THEN header price dashed`() = runTest {
            // Arrange
            coEvery { getQuoteUseCase(any(), request = any()) } returns PredictionOrderQuoteError.Network.left()
            val model = createAmountModel(testScope = this)
            advanceUntilIdle()
            model.onResume()

            // Act
            model.onAmountChange(value = "10")
            advanceTimeBy(delayTimeMillis = QUOTE_DEBOUNCE_MILLIS + 1)

            // Assert
            val state = model.uiState.value
            assertThat(state.quote).isInstanceOf(QuoteUM.Error::class.java)
            assertThat(state.market.isPriceUnavailable).isTrue()
            assertThat(state.market.priceLabel()).isEqualTo(DASH_SIGN)
            assertThat(state.isReadyToPlace).isFalse()

            model.onDestroy()
        }

        @Test
        fun `GIVEN a failed buy quote dashed the price WHEN amount changed THEN header shows the last price`() = runTest {
            // Arrange
            coEvery { getQuoteUseCase(any(), request = any()) } returnsMany listOf(
                createQuote().copy(averagePrice = BigDecimal("0.61")).right(),
                PredictionOrderQuoteError.Network.left(),
            )
            val model = createAmountModel(testScope = this)
            advanceUntilIdle()
            model.onResume()
            model.onAmountChange(value = "10")
            advanceTimeBy(delayTimeMillis = QUOTE_DEBOUNCE_MILLIS + 1)
            val priced = model.uiState.value.market
            advanceTimeBy(delayTimeMillis = QUOTE_POLL_INTERVAL_MILLIS + 1)
            val failed = model.uiState.value.market

            // Act
            model.onAmountChange(value = "12")

            // Assert
            val state = model.uiState.value
            assertThat(failed.priceLabel()).isEqualTo(DASH_SIGN)
            assertThat(state.quote).isEqualTo(QuoteUM.Loading)
            assertThat(state.market).isEqualTo(priced)
            assertThat(state.market.priceLabel()).isEqualTo("61¢")

            model.onDestroy()
        }

        @Test
        fun `GIVEN a failed price request dashed the price WHEN amount changed THEN header price stays dashed`() =
            runTest {
                // Arrange
                coEvery { getPriceUseCase(assetId = any(), side = any()) } returns
                    PredictionPriceError.MarketClosed.left()
                val model = createAmountModel(testScope = this)
                advanceUntilIdle()
                model.onResume()
                advanceTimeBy(delayTimeMillis = 1)

                // Act
                model.onAmountChange(value = "10")

                // Assert
                val state = model.uiState.value
                assertThat(state.priceError).isNotNull()
                assertThat(state.market.isPriceUnavailable).isTrue()
                assertThat(state.market.priceLabel()).isEqualTo(DASH_SIGN)

                model.onDestroy()
            }

        @Test
        fun `GIVEN a priced quote WHEN liquidity disappears and returns THEN header price hidden and restored`() =
            runTest {
                // Arrange
                coEvery { getQuoteUseCase(any(), request = any()) } returnsMany listOf(
                    createQuote().copy(averagePrice = BigDecimal("0.61")).right(),
                    createQuote().copy(
                        status = PredictionQuoteStatus.INSUFFICIENT_LIQUIDITY,
                        averagePrice = BigDecimal.ZERO,
                    ).right(),
                    createQuote().copy(averagePrice = BigDecimal("0.64")).right(),
                )
                val model = createAmountModel(testScope = this)
                advanceUntilIdle()
                model.onResume()
                model.onAmountChange(value = "10")
                advanceTimeBy(delayTimeMillis = QUOTE_DEBOUNCE_MILLIS + 1)
                val priced = model.uiState.value.market

                // Act
                advanceTimeBy(delayTimeMillis = QUOTE_POLL_INTERVAL_MILLIS + 1)
                val noLiquidity = model.uiState.value.market
                advanceTimeBy(delayTimeMillis = QUOTE_POLL_INTERVAL_MILLIS + 1)
                val restored = model.uiState.value.market

                // Assert
                assertThat(noLiquidity).isEqualTo(priced.copy(isPriceUnavailable = true))
                assertThat(restored).isEqualTo(priced.copy(outcomePrice = "64¢"))

                model.onDestroy()
            }
    }

    @Nested
    inner class Navigation {

        @Test
        fun `GIVEN slippage confirmed in the sheet WHEN applied THEN quote uses it immediately`() = runTest {
            // Arrange
            val model = createAmountModel(testScope = this)
            advanceUntilIdle()
            model.onAmountChange(value = "10")
            advanceTimeBy(delayTimeMillis = QUOTE_DEBOUNCE_MILLIS + 1)

            // Act
            val route = slot<PlacePredictionRoute.Slippage>()
            every { router.push(capture(route), any()) } returns Unit
            model.onSlippageClick()
            model.onPause()
            route.captured.onConfirm(BigDecimal("5"))
            model.onResume()
            advanceTimeBy(delayTimeMillis = 1)

            // Assert
            coVerify(exactly = 1) {
                getQuoteUseCase(any(), request = match { it.slippagePercent == BigDecimal("5") })
            }
            assertThat(model.uiState.value.slippage.isDefault).isFalse()

            model.onDestroy()
        }

        @Test
        fun `GIVEN a minimum raised by a wider slippage WHEN slippage narrowed back THEN the lower minimum applies`() =
            runTest {
                // Arrange
                coEvery { getQuoteUseCase(any(), request = any()) } answers {
                    val request = secondArg<PredictionOrderQuoteRequest>()
                    if (request.slippagePercent == BigDecimal("10")) {
                        createQuote(status = PredictionQuoteStatus.BELOW_MIN_ORDER_AMOUNT)
                            .copy(worstCasePrice = BigDecimal("0.82"))
                            .right()
                    } else {
                        createQuote().copy(worstCasePrice = BigDecimal("0.77")).right()
                    }
                }
                val route = slot<PlacePredictionRoute.Slippage>()
                every { router.push(capture(route), any()) } returns Unit
                val model = createAmountModel(testScope = this)
                advanceUntilIdle()
                model.onResume()
                model.onAmountChange(value = "3.85")
                advanceTimeBy(delayTimeMillis = QUOTE_DEBOUNCE_MILLIS + 1)
                applySlippage(model = model, route = route, percent = BigDecimal("10"))
                assertThat(model.uiState.value.amountCaption)
                    .isEqualTo(AmountCaptionUM.BelowMinimum(minAmount = BigDecimal("4.10")))

                // Act
                applySlippage(model = model, route = route, percent = DEFAULT_SLIPPAGE_PERCENT)

                // Assert
                assertThat(model.uiState.value.minAmount).isEqualTo(BigDecimal("3.85"))
                assertThat(model.uiState.value.amountCaption)
                    .isNotInstanceOf(AmountCaptionUM.BelowMinimum::class.java)
                assertThat(model.uiState.value.quote).isInstanceOf(QuoteUM.Content::class.java)

                model.onDestroy()
            }

        @Test
        fun `GIVEN a failed buy quote dashed the price WHEN slippage applied THEN header shows the last price`() =
            runTest {
                // Arrange
                coEvery { getQuoteUseCase(any(), request = any()) } returnsMany listOf(
                    createQuote().copy(averagePrice = BigDecimal("0.61")).right(),
                    PredictionOrderQuoteError.Network.left(),
                )
                val route = slot<PlacePredictionRoute.Slippage>()
                every { router.push(capture(route), any()) } returns Unit
                val model = createAmountModel(testScope = this)
                advanceUntilIdle()
                model.onResume()
                model.onAmountChange(value = "10")
                advanceTimeBy(delayTimeMillis = QUOTE_DEBOUNCE_MILLIS + 1)
                val priced = model.uiState.value.market
                advanceTimeBy(delayTimeMillis = QUOTE_POLL_INTERVAL_MILLIS + 1)
                val failed = model.uiState.value.market

                // Act
                model.onSlippageClick()
                model.onPause()
                route.captured.onConfirm(BigDecimal("5"))

                // Assert
                val state = model.uiState.value
                assertThat(failed.priceLabel()).isEqualTo(DASH_SIGN)
                assertThat(state.quote).isEqualTo(QuoteUM.Loading)
                assertThat(state.market).isEqualTo(priced)
                assertThat(state.market.priceLabel()).isEqualTo("61¢")

                model.onDestroy()
            }

        private fun TestScope.applySlippage(
            model: PlacePredictionAmountModel,
            route: CapturingSlot<PlacePredictionRoute.Slippage>,
            percent: BigDecimal,
        ) {
            model.onSlippageClick()
            model.onPause()
            route.captured.onConfirm(percent)
            model.onResume()
            advanceTimeBy(delayTimeMillis = 1)
        }

        @Test
        fun `GIVEN a priced amount WHEN next clicked THEN summary receives the accepted order`() = runTest {
            // Arrange
            val model = createAmountModel(testScope = this)
            advanceUntilIdle()
            model.onResume()
            model.onAmountChange(value = "10")
            advanceTimeBy(delayTimeMillis = QUOTE_DEBOUNCE_MILLIS + 1)
            val state = model.uiState.value
            val route = slot<PlacePredictionRoute.Summary>()
            every { router.push(capture(route), any()) } returns Unit

            // Act
            model.onNextClick()

            // Assert
            assertThat(route.captured.order.state).isEqualTo(state)
            assertThat(route.captured.order.quote).isEqualTo((state.quote as QuoteUM.Content).signable)

            model.onDestroy()
        }

        @Test
        fun `GIVEN the amount screen WHEN close clicked THEN stack is emptied AND flow popped`() = runTest {
            // Arrange
            val model = createAmountModel(testScope = this)
            advanceUntilIdle()

            // Act
            model.onCloseClick()

            // Assert
            verify { router.popTo(route = PlacePredictionRoute.Amount, onComplete = any()) }
            verify { router.pop(onComplete = any()) }

            model.onDestroy()
        }
    }

    @Nested
    inner class TradingAllowance {

        @Test
        fun `GIVEN the region cannot be read WHEN the screen opens THEN the unknown region is explained`() = runTest {
            // Arrange
            coEvery { checkGeoblockUseCase() } returns PolymarketOnboardingError.Network.left()

            // Act
            val model = createAmountModel(testScope = this)
            advanceUntilIdle()

            // Assert
            assertThat(model.uiState.value.tradingPermission).isEqualTo(TradingPermissionUM.Unknown)
            assertThat(model.uiState.value.notifications).doesNotContain(PredictionNotificationUM.RegionRestricted)
            assertThat(model.uiState.value.notifications).contains(PredictionNotificationUM.RegionUnknown)
            assertThat(model.uiState.value.isReadyToPlace).isFalse()
            model.onDestroy()
        }

        @ParameterizedTest
        @EnumSource(PolymarketGeoblock::class, names = ["UNRECOGNIZED_RESPONSE", "NO_RESPONSE"])
        fun `GIVEN an inconclusive geoblock WHEN the screen opens THEN the unknown region is explained`(
            geoblock: PolymarketGeoblock,
        ) = runTest {
            // Arrange
            coEvery { checkGeoblockUseCase() } returns geoblock.right()

            // Act
            val model = createAmountModel(testScope = this)
            advanceUntilIdle()

            // Assert
            assertThat(model.uiState.value.tradingPermission).isEqualTo(TradingPermissionUM.Unknown)
            assertThat(model.uiState.value.notifications).doesNotContain(PredictionNotificationUM.RegionRestricted)
            assertThat(model.uiState.value.notifications).contains(PredictionNotificationUM.RegionUnknown)
            assertThat(model.uiState.value.isReadyToPlace).isFalse()
            model.onDestroy()
        }

        @Test
        fun `GIVEN the region check is in flight WHEN the screen opens THEN nothing is announced`() = runTest {
            // Arrange
            coEvery { checkGeoblockUseCase() } coAnswers { awaitCancellation() }

            // Act
            val model = createAmountModel(testScope = this)
            runCurrent()

            // Assert
            assertThat(model.uiState.value.tradingPermission).isEqualTo(TradingPermissionUM.Checking)
            assertThat(model.uiState.value.notifications).doesNotContain(PredictionNotificationUM.RegionUnknown)
            assertThat(model.uiState.value.notifications).doesNotContain(PredictionNotificationUM.RegionRestricted)
            assertThat(model.uiState.value.isReadyToPlace).isFalse()
            model.onDestroy()
        }

        @Test
        fun `GIVEN the region could not be read WHEN retry is tapped THEN it is read again while checking`() = runTest {
            // Arrange
            var calls = 0
            coEvery { checkGeoblockUseCase() } coAnswers {
                if (++calls == 1) PolymarketOnboardingError.Network.left() else awaitCancellation()
            }
            val model = createAmountModel(testScope = this)
            advanceUntilIdle()

            // Act
            model.onQuoteRetryClick()
            runCurrent()

            // Assert
            coVerify(exactly = 2) { checkGeoblockUseCase() }
            assertThat(model.uiState.value.tradingPermission).isEqualTo(TradingPermissionUM.Checking)
            assertThat(model.uiState.value.notifications).doesNotContain(PredictionNotificationUM.RegionUnknown)
            assertThat(model.uiState.value.isReadyToPlace).isFalse()
            model.onDestroy()
        }

        @Test
        fun `GIVEN the region could not be read WHEN retry succeeds THEN the notice is gone`() = runTest {
            // Arrange
            coEvery { checkGeoblockUseCase() } returns PolymarketOnboardingError.Network.left()
            val model = createAmountModel(testScope = this)
            advanceUntilIdle()
            coEvery { checkGeoblockUseCase() } returns PolymarketGeoblock.ALLOWED.right()

            // Act
            model.onQuoteRetryClick()
            advanceUntilIdle()

            // Assert
            assertThat(model.uiState.value.tradingPermission).isEqualTo(TradingPermissionUM.Allowed)
            assertThat(model.uiState.value.notifications).doesNotContain(PredictionNotificationUM.RegionUnknown)
            model.onDestroy()
        }

        @Test
        fun `GIVEN a region re-check in flight WHEN retry is tapped twice THEN it is read once more`() = runTest {
            // Arrange
            var calls = 0
            coEvery { checkGeoblockUseCase() } coAnswers {
                if (++calls == 1) PolymarketOnboardingError.Network.left() else awaitCancellation()
            }
            val model = createAmountModel(testScope = this)
            advanceUntilIdle()

            // Act
            model.onQuoteRetryClick()
            runCurrent()
            model.onQuoteRetryClick()
            runCurrent()

            // Assert
            coVerify(exactly = 2) { checkGeoblockUseCase() }
            model.onDestroy()
        }

        @Test
        fun `GIVEN a region re-check in flight WHEN the screen is shown again THEN it is read once more`() = runTest {
            // Arrange
            var calls = 0
            coEvery { checkGeoblockUseCase() } coAnswers {
                if (++calls == 1) PolymarketOnboardingError.Network.left() else awaitCancellation()
            }
            val model = createAmountModel(testScope = this)
            advanceUntilIdle()

            // Act
            model.onQuoteRetryClick()
            runCurrent()
            model.onResume()
            runCurrent()

            // Assert
            coVerify(exactly = 2) { checkGeoblockUseCase() }
            model.onDestroy()
        }

        @Test
        fun `GIVEN the region was read WHEN retry is tapped THEN it is not read again`() = runTest {
            // Arrange
            val model = createAmountModel(testScope = this)
            advanceUntilIdle()

            // Act
            model.onQuoteRetryClick()
            runCurrent()

            // Assert
            coVerify(exactly = 1) { checkGeoblockUseCase() }
            model.onDestroy()
        }

        @Test
        fun `GIVEN the region could not be read WHEN the screen is shown again THEN it is checking meanwhile`() =
            runTest {
                // Arrange
                var calls = 0
                coEvery { checkGeoblockUseCase() } coAnswers {
                    if (++calls == 1) PolymarketOnboardingError.Network.left() else awaitCancellation()
                }
                val model = createAmountModel(testScope = this)
                advanceUntilIdle()

                // Act
                model.onResume()
                runCurrent()

                // Assert
                assertThat(model.uiState.value.tradingPermission).isEqualTo(TradingPermissionUM.Checking)
                assertThat(model.uiState.value.notifications).doesNotContain(PredictionNotificationUM.RegionUnknown)
                model.onDestroy()
            }

        @Test
        fun `GIVEN the region could not be read WHEN the screen is shown again THEN it is read again`() = runTest {
            // Arrange
            coEvery { checkGeoblockUseCase() } returns PolymarketOnboardingError.Network.left()
            val model = createAmountModel(testScope = this)
            advanceUntilIdle()

            // Act
            model.onResume()
            runCurrent()

            // Assert
            coVerify(exactly = 2) { checkGeoblockUseCase() }
            model.onDestroy()
        }

        @Test
        fun `GIVEN the region was read WHEN the screen is shown again THEN it is not read again`() = runTest {
            // Arrange
            val model = createAmountModel(testScope = this)
            advanceUntilIdle()

            // Act
            model.onResume()
            runCurrent()

            // Assert
            coVerify(exactly = 1) { checkGeoblockUseCase() }
            model.onDestroy()
        }
    }

    @Nested
    inner class SellQuotes {

        @Test
        fun `GIVEN insufficient sell liquidity WHEN quote received THEN proceeds shown AND closing disabled`() = runTest {
            // Arrange
            coEvery { getQuoteUseCase(any(), request = any()) } returns
                createSellQuote().copy(status = PredictionQuoteStatus.INSUFFICIENT_LIQUIDITY).right()
            val model = createAmountModel(testScope = this, params = SELL_PARAMS)
            advanceUntilIdle()

            // Act
            model.onResume()
            runCurrent()

            // Assert
            val state = model.uiState.value
            assertThat((state.order as OrderSideUM.Sell).proceeds)
                .isEqualTo(SharesProceedsUM.Content(expected = BigDecimal("11.01")))
            assertThat(state.quote).isInstanceOf(QuoteUM.Unavailable::class.java)
            assertThat(state.notifications).contains(PredictionNotificationUM.NoLiquidity)
            assertThat(state.isReadyToPlace).isFalse()

            model.onDestroy()
        }

        @Test
        fun `GIVEN sell proceeds without liquidity WHEN quote refresh pending THEN displayed state retained`() = runTest {
            // Arrange
            val quote = createSellQuote().copy(status = PredictionQuoteStatus.INSUFFICIENT_LIQUIDITY)
            coEvery { getQuoteUseCase(any(), request = any()) } returns quote.right()
            val model = createAmountModel(testScope = this, params = SELL_PARAMS)
            advanceUntilIdle()
            model.onResume()
            runCurrent()
            coEvery { getQuoteUseCase(any(), request = any()) } coAnswers {
                delay(timeMillis = QUOTE_POLL_INTERVAL_MILLIS)
                quote.right()
            }

            // Act
            advanceTimeBy(delayTimeMillis = QUOTE_POLL_INTERVAL_MILLIS + 1)

            // Assert
            val state = model.uiState.value
            assertThat((state.order as OrderSideUM.Sell).proceeds)
                .isEqualTo(SharesProceedsUM.Content(expected = BigDecimal("11.01")))
            assertThat(state.notifications).contains(PredictionNotificationUM.NoLiquidity)
            assertThat(state.isReadyToPlace).isFalse()
            coVerify(exactly = 2) { getQuoteUseCase(any(), request = any()) }

            model.onDestroy()
        }

        @Test
        fun `GIVEN first sell quote fails WHEN screen shown THEN current price unavailable AND entry price kept`() =
            runTest {
                // Arrange
                coEvery { getQuoteUseCase(any(), request = any()) } returns
                    PredictionOrderQuoteError.Unknown(httpCode = 500, detail = "Quote failed").left()
                val model = createAmountModel(testScope = this, params = SELL_PARAMS)
                advanceUntilIdle()
                val initialMarket = model.uiState.value.market

                // Act
                model.onResume()
                runCurrent()

                // Assert
                val state = model.uiState.value
                assertThat(state.market).isEqualTo(initialMarket.copy(isPriceUnavailable = true))
                assertThat((state.order as OrderSideUM.Sell).proceeds).isEqualTo(SharesProceedsUM.Unavailable)
                assertThat(state.isReadyToPlace).isFalse()

                model.onDestroy()
            }

        @Test
        fun `GIVEN priced sell quote WHEN refresh fails and recovers THEN current price hidden and restored`() = runTest {
            // Arrange
            coEvery { getQuoteUseCase(any(), request = any()) } returnsMany listOf(
                createSellQuote().copy(averagePrice = BigDecimal("0.61")).right(),
                PredictionOrderQuoteError.Network.left(),
                createSellQuote().copy(averagePrice = BigDecimal("0.64")).right(),
            )
            val model = createAmountModel(testScope = this, params = SELL_PARAMS)
            advanceUntilIdle()
            val initialMarket = model.uiState.value.market

            // Act
            model.onResume()
            runCurrent()
            val priced = model.uiState.value
            advanceTimeBy(delayTimeMillis = QUOTE_POLL_INTERVAL_MILLIS + 1)
            val failed = model.uiState.value
            advanceTimeBy(delayTimeMillis = QUOTE_POLL_INTERVAL_MILLIS + 1)
            val restored = model.uiState.value

            // Assert
            assertThat(priced.market).isEqualTo(initialMarket.copy(outcomePrice = "61¢"))
            assertThat(failed.market).isEqualTo(priced.market.copy(isPriceUnavailable = true))
            assertThat((failed.order as OrderSideUM.Sell).proceeds).isEqualTo(SharesProceedsUM.Unavailable)
            assertThat(failed.isReadyToPlace).isFalse()
            assertThat(restored.market).isEqualTo(priced.market.copy(outcomePrice = "64¢"))
            assertThat(restored.isReadyToPlace).isTrue()

            model.onDestroy()
        }
    }

    @Nested
    inner class PositionReads {

        @Test
        fun `GIVEN sell params WHEN model created THEN the position fills the screen AND the event is read once for its end date`() = runTest {
            // Act
            val model = createAmountModel(testScope = this, params = SELL_PARAMS)
            advanceUntilIdle()

            // Assert
            val order = model.uiState.value.order as OrderSideUM.Sell
            assertThat(order.position).isEqualTo(SellPositionUM.Held(available = BigDecimal("51.234567")))
            assertThat(order.balance).isEqualTo(BigDecimal("100"))
            assertThat(model.uiState.value.market.title).isEqualTo("Will the event happen?")
            assertThat(model.uiState.value.market.outcomeTitle).isEqualTo(stringReference("Yes"))
            assertThat(model.uiState.value.market.entryPrice).isEqualTo("35.6¢")
            assertThat(model.uiState.value.collateral.tokenSymbol).isEqualTo("pUSD")
            coVerify(exactly = 1) { getEventUseCase(any(), eventId = EVENT_ID) }

            model.onDestroy()
        }

        @Test
        fun `GIVEN a position below a cent WHEN screen shown THEN the whole position is quoted`() = runTest {
            // Arrange
            coEvery { positionsRepository.getPosition(addresses = any(), id = any()) } returns
                createPosition(size = BigDecimal("0.005")).right()
            val model = createAmountModel(testScope = this, params = SELL_PARAMS)
            advanceUntilIdle()

            // Act
            model.onResume()
            runCurrent()

            // Assert
            coVerify(exactly = 1) {
                getQuoteUseCase(any(), request = match { it.side == PredictionOrderSide.SELL && it.amount == BigDecimal("0.005") })
            }

            model.onDestroy()
        }

        @Test
        fun `GIVEN a held position WHEN model created THEN the whole position is selected`() = runTest {
            // Act
            val model = createAmountModel(testScope = this, params = SELL_PARAMS)
            advanceUntilIdle()

            // Assert
            assertThat(model.uiState.value.amountValue).isEqualTo("51.234567")

            model.onDestroy()
        }

        @Test
        fun `GIVEN shares selected WHEN debounce elapses THEN a sell quote is requested for them`() = runTest {
            // Arrange
            coEvery { getQuoteUseCase(any(), request = any()) } returns createSellQuote().right()
            val model = createAmountModel(testScope = this, params = SELL_PARAMS)
            advanceUntilIdle()
            model.onResume()

            // Act
            model.onAmountChange(value = "12.80")
            advanceTimeBy(delayTimeMillis = QUOTE_DEBOUNCE_MILLIS + 1)

            // Assert
            coVerify(exactly = 1) {
                getQuoteUseCase(
                    any(),
                    request = PredictionOrderQuoteRequest(
                        marketId = MARKET_ID,
                        assetId = ASSET_ID,
                        side = PredictionOrderSide.SELL,
                        amount = BigDecimal("12.80"),
                        slippagePercent = model.uiState.value.slippage.percent,
                    ),
                )
            }
            val order = model.uiState.value.order as OrderSideUM.Sell
            assertThat(order.proceeds).isEqualTo(
                SharesProceedsUM.Content(expected = BigDecimal("11.01")),
            )
            assertThat(model.uiState.value.isReadyToPlace).isTrue()

            model.onDestroy()
        }

        @Test
        fun `GIVEN the position cannot be read WHEN model created THEN nothing is sellable`() = runTest {
            // Arrange
            coEvery { positionsRepository.getPosition(addresses = ADDRESSES, id = POSITION_ID) } returns null.right()

            // Act
            val model = createAmountModel(testScope = this, params = SELL_PARAMS)
            advanceUntilIdle()
            model.onResume()
            model.onAmountChange(value = "1")
            advanceTimeBy(delayTimeMillis = QUOTE_DEBOUNCE_MILLIS + 1)

            // Assert
            assertThat((model.uiState.value.order as OrderSideUM.Sell).position).isEqualTo(SellPositionUM.NotHeld)
            assertThat(model.uiState.value.isReadyToPlace).isFalse()
            assertThat(model.uiState.value.notifications)
                .contains(PredictionNotificationUM.PositionUnavailable)

            model.onDestroy()
        }

        @Test
        fun `GIVEN an unreadable position WHEN the screen is shown again THEN the position is read again`() = runTest {
            // Arrange
            coEvery { positionsRepository.getPosition(addresses = ADDRESSES, id = POSITION_ID) } returns
                PolymarketPositionsError.Network.left()
            val model = createAmountModel(testScope = this, params = SELL_PARAMS)
            advanceUntilIdle()
            coEvery { positionsRepository.getPosition(addresses = ADDRESSES, id = POSITION_ID) } returns
                createPosition().right()

            // Act
            model.onResume()
            runCurrent()
            model.onPause()

            // Assert
            val order = model.uiState.value.order as OrderSideUM.Sell
            assertThat(order.position).isEqualTo(SellPositionUM.Held(available = BigDecimal("51.234567")))
            assertThat(model.uiState.value.notifications)
                .doesNotContain(PredictionNotificationUM.PositionUnavailable)

            model.onDestroy()
        }

        @Test
        fun `GIVEN an unreadable position WHEN retry clicked THEN the position is read again`() = runTest {
            // Arrange
            coEvery { positionsRepository.getPosition(addresses = ADDRESSES, id = POSITION_ID) } returns
                PolymarketPositionsError.Network.left()
            val model = createAmountModel(testScope = this, params = SELL_PARAMS)
            advanceUntilIdle()
            coEvery { positionsRepository.getPosition(addresses = ADDRESSES, id = POSITION_ID) } returns
                createPosition().right()

            // Act
            model.onQuoteRetryClick()
            advanceUntilIdle()

            // Assert
            assertThat((model.uiState.value.order as OrderSideUM.Sell).position)
                .isEqualTo(SellPositionUM.Held(available = BigDecimal("51.234567")))

            model.onDestroy()
        }

        @Test
        fun `GIVEN the position cannot be read WHEN screen shown THEN no price is polled`() = runTest {
            // Arrange
            coEvery { positionsRepository.getPosition(addresses = ADDRESSES, id = POSITION_ID) } returns
                PolymarketPositionsError.Network.left()
            val model = createAmountModel(testScope = this, params = SELL_PARAMS)
            advanceUntilIdle()

            // Act
            model.onResume()
            advanceTimeBy(delayTimeMillis = QUOTE_DEBOUNCE_MILLIS + 1)

            // Assert
            coVerify(exactly = 0) { getPriceUseCase(assetId = any(), side = any()) }
            coVerify(exactly = 0) { getQuoteUseCase(any(), request = any()) }
            assertThat(model.uiState.value.notifications)
                .contains(PredictionNotificationUM.PositionUnavailable)

            model.onDestroy()
        }

        @Test
        fun `GIVEN no stored addresses WHEN model created THEN the user is told instead of nothing`() = runTest {
            // Arrange
            coEvery { deriveAddressesUseCase.stored(userWalletId = USER_WALLET_ID) } returns null

            // Act
            val model = createAmountModel(testScope = this, params = SELL_PARAMS)
            advanceUntilIdle()
            model.onResume()
            advanceTimeBy(delayTimeMillis = QUOTE_DEBOUNCE_MILLIS + 1)

            // Assert
            assertThat(model.uiState.value.notifications)
                .contains(PredictionNotificationUM.PositionUnavailable)
            assertThat(model.uiState.value.isReadyToPlace).isFalse()
            coVerify(exactly = 0) { getPriceUseCase(assetId = any(), side = any()) }

            model.onDestroy()
        }
    }

    @Nested
    inner class Fractions {

        private val defaultLocale = Locale.getDefault()

        @BeforeEach
        fun pinLocale() {
            Locale.setDefault(Locale.US)
        }

        @AfterEach
        fun restoreLocale() {
            Locale.setDefault(defaultLocale)
        }

        @Test
        fun `GIVEN a balance WHEN a fraction is tapped THEN its share is entered AND quoted at once`() = runTest {
            // Arrange
            val model = createAmountModel(testScope = this)
            advanceUntilIdle()
            model.onResume()
            runCurrent()

            // Act
            model.onFractionClick(fraction = AmountFractionUM.Half)
            runCurrent()

            // Assert
            assertThat(model.uiState.value.amountValue).isEqualTo("50")
            coVerify(exactly = 1) {
                getQuoteUseCase(
                    any(),
                    request = PredictionOrderQuoteRequest(
                        marketId = MARKET_ID,
                        assetId = ASSET_ID,
                        side = PredictionOrderSide.BUY,
                        amount = BigDecimal("50"),
                        slippagePercent = DEFAULT_SLIPPAGE_PERCENT,
                    ),
                )
            }

            model.onDestroy()
        }

        @Test
        fun `GIVEN a priced quote with steep fees WHEN Max is tapped again once quoted THEN the fees still fit into the balance`() =
            runTest {
                // Arrange
                coEvery { getQuoteUseCase(any(), request = any()) } returns createQuote().copy(
                    fees = PredictionOrderFees(market = BigDecimal("2"), builder = BigDecimal.ZERO, total = BigDecimal("2")),
                ).right()
                val model = createAmountModel(testScope = this)
                advanceUntilIdle()
                model.onResume()
                model.onAmountChange(value = "10")
                advanceTimeBy(delayTimeMillis = QUOTE_DEBOUNCE_MILLIS + 1)

                // Act
                model.onFractionClick(fraction = AmountFractionUM.Max)
                val afterFirstTap = model.uiState.value.amountValue
                runCurrent()
                model.onFractionClick(fraction = AmountFractionUM.Max)

                // Assert
                assertThat(afterFirstTap).isEqualTo("83.33")
                assertThat(model.uiState.value.amountValue).isEqualTo("83.33")

                model.onDestroy()
            }

        @Test
        fun `GIVEN a German locale WHEN Max is tapped THEN the amount is written with the locale separator`() =
            runTest {
                // Arrange
                Locale.setDefault(Locale.GERMANY)
                coEvery { getQuoteUseCase(any(), request = any()) } returns createQuote().copy(
                    fees = PredictionOrderFees(market = BigDecimal("2"), builder = BigDecimal.ZERO, total = BigDecimal("2")),
                ).right()
                val model = createAmountModel(testScope = this)
                advanceUntilIdle()
                model.onResume()
                model.onAmountChange(value = "10")
                advanceTimeBy(delayTimeMillis = QUOTE_DEBOUNCE_MILLIS + 1)

                // Act
                model.onFractionClick(fraction = AmountFractionUM.Max)
                runCurrent()

                // Assert
                assertThat(model.uiState.value.amountValue).isEqualTo("83,33")
                assertThat(model.uiState.value.amountValue.parseToBigDecimal(decimals = 2))
                    .isEqualTo(BigDecimal("83.33"))
                coVerify(exactly = 1) {
                    getQuoteUseCase(any(), request = match { it.amount.compareTo(BigDecimal("83.33")) == 0 })
                }

                model.onDestroy()
            }

        @Test
        fun `GIVEN a fraction entered WHEN the user types THEN only the fraction is marked as picked`() = runTest {
            // Arrange
            val model = createAmountModel(testScope = this)
            advanceUntilIdle()
            model.onResume()
            runCurrent()

            // Act
            model.onFractionClick(fraction = AmountFractionUM.Quarter)
            val picked = model.uiState.value.isAmountFromFraction
            model.onAmountChange(value = "25.5")

            // Assert
            assertThat(picked).isTrue()
            assertThat(model.uiState.value.isAmountFromFraction).isFalse()

            model.onDestroy()
        }

        @Test
        fun `GIVEN no balance WHEN a fraction is tapped THEN nothing is entered AND nothing quoted`() = runTest {
            // Arrange
            statusFlow.value = PredictionAccountStatusValue.Error.Unavailable
            val model = createAmountModel(testScope = this)
            advanceUntilIdle()
            model.onResume()
            runCurrent()

            // Act
            model.onFractionClick(fraction = AmountFractionUM.Max)
            runCurrent()

            // Assert
            assertThat(model.uiState.value.amountValue).isEmpty()
            coVerify(exactly = 0) { getQuoteUseCase(any(), request = any()) }

            model.onDestroy()
        }
    }
}