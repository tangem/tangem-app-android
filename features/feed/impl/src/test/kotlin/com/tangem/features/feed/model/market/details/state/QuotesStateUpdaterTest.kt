package com.tangem.features.feed.model.market.details.state

import com.google.common.truth.Truth.assertThat
import com.tangem.core.ui.components.marketprice.PriceChangeType
import com.tangem.features.feed.model.market.details.formatter.getFormattedPriceChange
import com.tangem.core.ui.extensions.stringReference
import com.tangem.core.ui.event.StateEvent
import com.tangem.core.ui.event.consumedEvent
import com.tangem.domain.appcurrency.model.AppCurrency
import com.tangem.domain.markets.PriceChangeInterval
import com.tangem.domain.markets.TokenMarketInfo
import com.tangem.domain.markets.TokenQuotes
import com.tangem.features.feed.ui.market.detailed.state.MarketsTokenDetailsUM
import com.tangem.utils.Provider
import android.text.format.DateFormat
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import java.math.BigDecimal

internal class QuotesStateUpdaterTest {

    @Test
    fun `GIVEN screen opened without a price WHEN first quote arrives THEN it is not a price change`() {
        // Act
        val actual = resolvePriceChangeType(
            isPricePlaceholder = true,
            currentPrice = BigDecimal.ZERO,
            updatedPrice = BigDecimal("2000"),
        )

        // Assert
        assertThat(actual).isEqualTo(PriceChangeType.NEUTRAL)
    }

    @Test
    fun `GIVEN a known price WHEN the price rises THEN it is a price change up`() {
        // Act
        val actual = resolvePriceChangeType(
            isPricePlaceholder = false,
            currentPrice = BigDecimal("2000"),
            updatedPrice = BigDecimal("2100"),
        )

        // Assert
        assertThat(actual).isEqualTo(PriceChangeType.UP)
    }

    @Test
    fun `GIVEN a known zero price WHEN a price arrives THEN it is judged as before`() {
        // Act
        val actual = resolvePriceChangeType(
            isPricePlaceholder = false,
            currentPrice = BigDecimal.ZERO,
            updatedPrice = BigDecimal("2000"),
        )

        // Assert
        assertThat(actual).isEqualTo(getFormattedPriceChange(BigDecimal.ZERO, BigDecimal("2000")))
    }

    @Nested
    inner class UpdateQuotes {

        private val appCurrency = AppCurrency.Default
        private val placeholderQuotes = quotes(price = BigDecimal.ZERO)
        private val firstQuotes = quotes(price = BigDecimal("2000"))

        private val state = MutableStateFlow(createState(isMarkerSet = false))
        private val currentQuotes = MutableStateFlow(placeholderQuotes)
        private val currentTokenInfo = MutableStateFlow<TokenMarketInfo?>(null)
        private val hasCurrentPrice = MutableStateFlow(false)

        private val updater = QuotesStateUpdater(
            currentAppCurrency = Provider { appCurrency },
            state = state,
            currentQuotes = currentQuotes,
            lastUpdatedTimestamp = MutableStateFlow(0L),
            currentTokenInfo = currentTokenInfo,
            hasCurrentPrice = hasCurrentPrice,
            onPricePerformanceIntervalChanged = {},
        )

        @BeforeEach
        fun setUp() {
            mockkStatic(DateFormat::class)
            every { DateFormat.getBestDateTimePattern(any(), any()) } returns "MMM d"
        }

        @AfterEach
        fun tearDown() {
            unmockkStatic(DateFormat::class)
        }

        @Test
        fun `GIVEN market info failed to load WHEN first quote arrives THEN price is shown and body stays`() = runTest {
            // Arrange
            val bodyBefore = state.value.body

            // Act
            updater.updateQuotes(firstQuotes)

            // Assert
            assertThat(currentQuotes.value).isEqualTo(firstQuotes)
            assertThat(state.value.priceText).isNotEmpty()
            assertThat(state.value.body).isEqualTo(bodyBefore)
            assertThat(state.value.triggerPriceChange).isInstanceOf(StateEvent.Consumed::class.java)
            assertThat(hasCurrentPrice.value).isTrue()
        }

        @Test
        fun `GIVEN marker set before first quote WHEN quote arrives THEN it waits until the marker is cleared`() =
            runTest {
                // Arrange
                state.update { it.copy(isMarkerSet = true) }
                val priceTextBefore = state.value.priceText

                // Act
                val job = launch { updater.updateQuotes(firstQuotes) }
                advanceUntilIdle()

                // Assert
                assertThat(currentQuotes.value).isEqualTo(placeholderQuotes)
                assertThat(state.value.priceText).isEqualTo(priceTextBefore)

                // Act
                state.update { it.copy(isMarkerSet = false) }
                job.join()

                // Assert
                assertThat(currentQuotes.value).isEqualTo(firstQuotes)
                assertThat(state.value.priceText).isNotEqualTo(priceTextBefore)
            }

        @Test
        fun `GIVEN price becomes known while marker is set WHEN marker cleared THEN the quote is judged as a price change`() =
            runTest {
                // Arrange
                state.update { it.copy(isMarkerSet = true) }
                val job = launch { updater.updateQuotes(quotes(price = BigDecimal("2200"))) }
                advanceUntilIdle()

                // Act
                currentQuotes.value = firstQuotes
                hasCurrentPrice.value = true
                state.update { it.copy(isMarkerSet = false) }
                job.join()

                // Assert
                assertThat(state.value.triggerPriceChange).isInstanceOf(StateEvent.Triggered::class.java)
            }

        @Test
        fun `GIVEN price became known from market info WHEN first quote arrives THEN it is judged as a price change`() =
            runTest {
                // Arrange
                hasCurrentPrice.value = true
                currentQuotes.value = firstQuotes

                // Act
                updater.updateQuotes(quotes(price = BigDecimal("2200")))

                // Assert
                assertThat(state.value.triggerPriceChange).isInstanceOf(StateEvent.Triggered::class.java)
            }

        private fun quotes(price: BigDecimal) = TokenQuotes(
            currentPrice = price,
            h24ChangePercent = null,
            weekChangePercent = null,
            monthChangePercent = null,
            m3ChangePercent = null,
            m6ChangePercent = null,
            yearChangePercent = null,
            allTimeChangePercent = null,
        )

        private fun createState(isMarkerSet: Boolean) = MarketsTokenDetailsUM(
            tokenName = "Ethereum",
            symbol = "ETH",
            priceText = "",
            priceAnnotated = stringReference(""),
            iconUrl = null,
            dateTimeText = stringReference(""),
            priceChangePercentText = null,
            priceChangeType = PriceChangeType.NEUTRAL,
            selectedInterval = PriceChangeInterval.H24,
            isMarkerSet = isMarkerSet,
            chartState = mockk(relaxed = true),
            onSelectedIntervalChange = {},
            bottomSheetConfig = mockk(relaxed = true),
            triggerPriceChange = consumedEvent(),
            body = MarketsTokenDetailsUM.Body.Nothing,
            shouldShowPriceSubtitle = false,
            onShouldShowPriceSubtitleChange = {},
            relatedNews = mockk(relaxed = true),
            onShareClick = {},
            isAddToPortfolioButtonVisible = false,
            isAddToPortfolioButtonEnabled = true,
            onAddToPortfolioClick = {},
        )
    }
}