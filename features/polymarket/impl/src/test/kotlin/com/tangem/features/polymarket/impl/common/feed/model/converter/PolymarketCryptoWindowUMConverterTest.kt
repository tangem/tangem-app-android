package com.tangem.features.polymarket.impl.common.feed.model.converter

import com.google.common.truth.Truth.assertThat
import com.tangem.core.res.R
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.stringReference
import com.tangem.core.ui.extensions.wrappedList
import com.tangem.domain.polymarket.model.PolymarketEvent
import com.tangem.domain.polymarket.model.PolymarketLiveQuote
import com.tangem.features.polymarket.impl.common.feed.ui.state.PolymarketCryptoWindowUM
import com.tangem.features.polymarket.impl.createPolymarketOutcome
import com.tangem.features.polymarket.impl.crypto.model.createCryptoEvent
import com.tangem.features.polymarket.impl.crypto.model.cryptoWindowStart
import com.tangem.features.polymarket.impl.crypto.model.duringCryptoWindow
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import java.math.BigDecimal

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class PolymarketCryptoWindowUMConverterTest {

    private var clockMillis = 0L
    private val clickedOutcomes = mutableListOf<Triple<String, String, String>>()
    private var converter = createConverter()

    // The converter remembers the prices it has shown, so each test starts with a fresh one.
    @BeforeEach
    fun setUp() {
        clockMillis = 0L
        clickedOutcomes.clear()
        converter = createConverter()
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class Phase {

        @ParameterizedTest
        @ProvideTestModels
        fun convertPhase(model: PhaseModel) {
            // Arrange
            val event = createCryptoEvent(index = model.windowIndex)

            // Act
            val actual = converter.convert(event, nowMillis = model.nowMillis)

            // Assert
            assertThat(actual.isLive).isEqualTo(model.expectedLive)
            assertThat(actual.countdown).isEqualTo(model.expectedCountdown)
            assertThat(actual.outcomes.map { it.isEnabled }).containsExactly(model.expectedEnabled, model.expectedEnabled)
        }

        private fun provideTestModels() = listOf(
            PhaseModel(
                windowIndex = 1,
                nowMillis = cryptoWindowStart(index = 1) - 1,
                expectedLive = false,
                expectedCountdown = resourceReference(R.string.prediction_crypto_starts_in, wrappedList("0:01")),
                expectedEnabled = true,
            ),
            PhaseModel(
                windowIndex = 20,
                nowMillis = cryptoWindowStart(index = 20) - 3_723_000,
                expectedLive = false,
                expectedCountdown = resourceReference(R.string.prediction_crypto_starts_in, wrappedList("1:02:03")),
                expectedEnabled = true,
            ),
            PhaseModel(
                windowIndex = 1,
                nowMillis = cryptoWindowStart(index = 1),
                expectedLive = true,
                expectedCountdown = resourceReference(R.string.prediction_crypto_time_left, wrappedList("5:00")),
                expectedEnabled = true,
            ),
            PhaseModel(
                windowIndex = 1,
                nowMillis = cryptoWindowStart(index = 2) - 1,
                expectedLive = true,
                expectedCountdown = resourceReference(R.string.prediction_crypto_time_left, wrappedList("0:01")),
                expectedEnabled = true,
            ),
            PhaseModel(
                windowIndex = 1,
                nowMillis = cryptoWindowStart(index = 2),
                expectedLive = false,
                expectedCountdown = null,
                expectedEnabled = false,
            ),
        )
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class PriceToBeat {

        @ParameterizedTest
        @ProvideTestModels
        fun convertPriceToBeat(model: PriceToBeatModel) {
            // Arrange
            val event = createCryptoEvent(index = 1, priceToBeat = model.priceToBeat?.let(::BigDecimal))

            // Act
            val actual = converter.convert(event, nowMillis = duringCryptoWindow(index = 1))

            // Assert
            assertThat(actual.priceToBeat).isEqualTo(model.expected)
        }

        @Test
        fun `GIVEN a shown price to beat WHEN a refresh comes without it THEN the card keeps the shown one`() {
            // Arrange
            val nowMillis = duringCryptoWindow(index = 1)
            converter.convert(createCryptoEvent(index = 1, priceToBeat = BigDecimal("97123.45")), nowMillis)

            // Act
            val refreshed = converter.convert(createCryptoEvent(index = 1), nowMillis)
            val other = converter.convert(createCryptoEvent(index = 2), nowMillis)

            // Assert
            assertThat(refreshed.priceToBeat).isEqualTo(priceToBeat("$97,123.45"))
            assertThat(other.priceToBeat).isNull()
        }

        private fun provideTestModels() = listOf(
            PriceToBeatModel(priceToBeat = "97123.456", expected = priceToBeat("$97,123.46")),
            PriceToBeatModel(priceToBeat = "0.2345", expected = priceToBeat("$0.234500")),
            PriceToBeatModel(priceToBeat = null, expected = null),
        )
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class OutcomePrice {

        @ParameterizedTest
        @ProvideTestModels
        fun convertOutcomePrice(model: OutcomePriceModel) {
            // Arrange
            val event = createCryptoEvent(
                index = 1,
                outcomes = listOf(
                    createPolymarketOutcome(assetId = "up", title = "Up", probability = model.probability?.let(::BigDecimal)),
                ),
            )

            // Act
            val actual = converter.convert(event, nowMillis = model.nowMillis, quotes = model.quotes)

            // Assert
            val outcome = actual.outcomes.single()
            assertThat(outcome.title).isEqualTo(stringReference("Up"))
            assertThat(outcome.price).isEqualTo(stringReference(model.expected))
        }

        private fun provideTestModels(): List<OutcomePriceModel> {
            val live = duringCryptoWindow(index = 1)
            val ask = PolymarketLiveQuote(assetId = "up", bestAsk = BigDecimal("0.37"), status = LIVE)
            return listOf(
                OutcomePriceModel(nowMillis = live, probability = "0.52", quotes = emptyMap(), expected = "52¢"),
                OutcomePriceModel(nowMillis = live, probability = "0.52", quotes = mapOf("up" to ask), expected = "37¢"),
                OutcomePriceModel(
                    nowMillis = live,
                    probability = "0.52",
                    quotes = mapOf("up" to ask.copy(bestAsk = null)),
                    expected = "—",
                ),
                OutcomePriceModel(nowMillis = live, probability = null, quotes = emptyMap(), expected = "—"),
                // A quote that outlives its window, or comes ahead of it, is not the window's price.
                OutcomePriceModel(
                    nowMillis = cryptoWindowStart(index = 1) - 1,
                    probability = "0.52",
                    quotes = mapOf("up" to ask),
                    expected = "52¢",
                ),
                OutcomePriceModel(
                    nowMillis = cryptoWindowStart(index = 2),
                    probability = "0.52",
                    quotes = mapOf("up" to ask),
                    expected = "52¢",
                ),
            )
        }
    }

    @Test
    fun `GIVEN an open window WHEN an outcome is tapped THEN the order is asked for that outcome`() {
        // Arrange
        val window = converter.convert(createCryptoEvent(index = 1), nowMillis = duringCryptoWindow(index = 1))
        clockMillis = cryptoWindowStart(index = 2) - 1

        // Act
        window.outcomes.last().onClick()

        // Assert
        assertThat(clickedOutcomes).containsExactly(Triple("w1", "market-1", "down-1"))
    }

    @Test
    fun `GIVEN a card drawn before the window ended WHEN an outcome is tapped after the end THEN no order is asked`() {
        // Arrange
        val window = converter.convert(createCryptoEvent(index = 1), nowMillis = duringCryptoWindow(index = 1))
        clockMillis = cryptoWindowStart(index = 2)

        // Act
        window.outcomes.first().onClick()

        // Assert
        assertThat(clickedOutcomes).isEmpty()
    }

    @Test
    fun `GIVEN a window event without markets WHEN convert THEN the card has no outcome buttons`() {
        // Arrange
        val event = createCryptoEvent(index = 1).copy(markets = emptyList())

        // Act
        val actual = converter.convert(event, nowMillis = duringCryptoWindow(index = 1))

        // Assert
        assertThat(actual.outcomes).isEmpty()
    }

    private fun createConverter() = PolymarketCryptoWindowUMConverter(
        clock = { clockMillis },
        onOutcomeClick = { eventId, marketId, assetId -> clickedOutcomes += Triple(eventId, marketId, assetId) },
    )

    private fun PolymarketCryptoWindowUMConverter.convert(
        event: PolymarketEvent,
        nowMillis: Long,
        quotes: Map<String, PolymarketLiveQuote> = emptyMap(),
    ): PolymarketCryptoWindowUM {
        clockMillis = nowMillis
        return convert(event, requireNotNull(event.cryptoWindow), quotes)
    }

    private fun priceToBeat(price: String) =
        resourceReference(R.string.prediction_crypto_price_to_beat_value, wrappedList(price))

    data class PhaseModel(
        val windowIndex: Int,
        val nowMillis: Long,
        val expectedLive: Boolean,
        val expectedCountdown: TextReference?,
        val expectedEnabled: Boolean,
    )

    data class PriceToBeatModel(val priceToBeat: String?, val expected: TextReference?)

    data class OutcomePriceModel(
        val nowMillis: Long,
        val probability: String?,
        val quotes: Map<String, PolymarketLiveQuote>,
        val expected: String,
    )

    private companion object {
        val LIVE = PolymarketLiveQuote.Status.LIVE
    }
}