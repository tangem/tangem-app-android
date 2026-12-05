package com.tangem.features.polymarket.impl.common.feed.model.converter

import com.google.common.truth.Truth
import com.tangem.core.res.R
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.stringReference
import com.tangem.core.ui.extensions.wrappedList
import com.tangem.domain.polymarket.model.PolymarketDisplayMode
import com.tangem.domain.polymarket.model.PolymarketEvent
import com.tangem.domain.polymarket.model.PolymarketLiveQuote
import com.tangem.domain.polymarket.model.PolymarketMarket
import com.tangem.domain.polymarket.model.PolymarketOutcome
import com.tangem.features.polymarket.impl.createPolymarketEvent
import com.tangem.features.polymarket.impl.createPolymarketMarket
import com.tangem.features.polymarket.impl.createPolymarketOutcome
import com.tangem.features.polymarket.impl.crypto.model.createCryptoEvent
import com.tangem.features.polymarket.impl.crypto.model.duringCryptoWindow
import com.tangem.features.polymarket.impl.common.feed.ui.state.PolymarketEventRowUM
import com.tangem.features.polymarket.impl.common.feed.ui.state.PolymarketOutcomeUM
import com.tangem.test.core.ProvideTestModels
import com.tangem.utils.StringsSigns.DASH_SIGN
import kotlinx.collections.immutable.persistentListOf
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import java.math.BigDecimal

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class PolymarketEventUMConverterTest {

    private val clickedEvents = mutableListOf<PolymarketEvent>()
    private val clickedOutcomes = mutableListOf<Triple<String, String, String>>()

    private val converter = PolymarketEventUMConverter(
        onEventClick = { clickedEvents += it },
        onOutcomeClick = { eventId, marketId, assetId -> clickedOutcomes += Triple(eventId, marketId, assetId) },
        isPhaseTwoEnabled = false,
        isSportsEnabled = false,
    )

    // The class is PER_CLASS, so the recorded clicks would leak between tests.
    @BeforeEach
    fun resetRecordedClicks() {
        clickedEvents.clear()
        clickedOutcomes.clear()
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class RowTitle {

        @ParameterizedTest
        @ProvideTestModels
        fun convertRowTitle(model: RowTitleModel) {
            // Arrange
            val event = createEvent(
                displayMode = model.displayMode,
                markets = listOf(createMarket(groupItemTitle = model.groupItemTitle)),
            )

            // Act
            val actual = converter.convert(event)

            // Assert
            Truth.assertThat(actual.rows.single().title).isEqualTo(model.expected)
        }

        @Test
        fun `GIVEN plain event with several markets WHEN convert THEN every row names its own question`() {
            // Arrange
            val event = createEvent(
                displayMode = PolymarketDisplayMode.PLAIN_MARKETS,
                markets = listOf(
                    createMarket(id = "market-1", title = "Will Haaland join Real Madrid?"),
                    createMarket(id = "market-2", title = "Will Vinicius stay at Real Madrid?"),
                ),
            )

            // Act
            val actual = converter.convert(event)

            // Assert
            Truth.assertThat(actual.rows.map { it.title })
                .containsExactly(
                    stringReference("Will Haaland join Real Madrid?"),
                    stringReference("Will Vinicius stay at Real Madrid?"),
                )
                .inOrder()
        }

        private fun provideTestModels(): List<RowTitleModel> = listOf(
            // A grouped event competes markets against each other, so the group item title labels the row.
            RowTitleModel(
                displayMode = PolymarketDisplayMode.GROUPED_OUTCOMES,
                groupItemTitle = "France",
                expected = stringReference("France"),
            ),
            // An unlabelled single market is already identified by the event title.
            RowTitleModel(
                displayMode = PolymarketDisplayMode.GROUPED_OUTCOMES,
                groupItemTitle = null,
                expected = null,
            ),
            // A plain event asks a single question, already shown as the card title.
            RowTitleModel(
                displayMode = PolymarketDisplayMode.PLAIN_MARKETS,
                groupItemTitle = null,
                expected = null,
            ),
            // Even when a plain market reports a group item title, it is not what labels the row.
            RowTitleModel(
                displayMode = PolymarketDisplayMode.PLAIN_MARKETS,
                groupItemTitle = "France",
                expected = resourceReference(R.string.prediction_event_probability),
            ),
        )
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class Prices {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN missing or Match Winner group title WHEN convert THEN prices replace probability`(model: PricesModel) {
            // Arrange
            val event = createEvent(
                displayMode = model.displayMode,
                markets = listOf(
                    createMarket(
                        groupItemTitle = model.groupItemTitle,
                        outcomes = listOf(
                            createOutcome(assetId = "a", title = "Team A", probability = BigDecimal("0.725")),
                            createOutcome(assetId = "b", title = "Team B", probability = BigDecimal("0.275")),
                        ),
                    ),
                ),
            )

            // Act
            val actual = converter.convert(event).rows.single()

            // Assert
            Truth.assertThat(actual).isEqualTo(
                PolymarketEventRowUM(
                    marketId = "market-1",
                    title = null,
                    probability = null,
                    outcomes = persistentListOf(
                        PolymarketOutcomeUM(
                            assetId = "a",
                            title = stringReference("Team A"),
                            price = stringReference("72.5¢"),
                            onClick = actual.outcomes[0].onClick,
                        ),
                        PolymarketOutcomeUM(
                            assetId = "b",
                            title = stringReference("Team B"),
                            price = stringReference("27.5¢"),
                            onClick = actual.outcomes[1].onClick,
                        ),
                    ),
                ),
            )
        }

        @Test
        fun `GIVEN price layout without probability WHEN convert THEN outcome price is a dash`() {
            // Arrange
            val event = createEvent(markets = listOf(createMarket(groupItemTitle = null)))

            // Act
            val actual = converter.convert(event).rows.single().outcomes.single()

            // Assert
            Truth.assertThat(actual).isEqualTo(
                PolymarketOutcomeUM(
                    assetId = "asset-1",
                    title = stringReference("Yes"),
                    price = stringReference(DASH_SIGN),
                    onClick = actual.onClick,
                ),
            )
        }

        @Test
        fun `GIVEN only one of several markets shown with prices WHEN convert THEN its question is kept`() {
            // Arrange
            val event = createEvent(
                totalMarketsCount = 3,
                markets = listOf(createMarket(groupItemTitle = "Match Winner")),
            )

            // Act
            val actual = converter.convert(event).rows.single()

            // Assert
            Truth.assertThat(actual.title).isEqualTo(stringReference("Market question"))
        }

        private fun provideTestModels(): List<PricesModel> = PolymarketDisplayMode.entries.flatMap { displayMode ->
            listOf(null, "", " \t", "Match Winner").map { groupItemTitle ->
                PricesModel(displayMode = displayMode, groupItemTitle = groupItemTitle)
            }
        }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class HiddenMarketsCount {

        @ParameterizedTest
        @ProvideTestModels
        fun convertHiddenMarketsCount(model: HiddenCountModel) {
            // Arrange
            val event = createEvent(
                totalMarketsCount = model.totalMarketsCount,
                markets = List(model.shownMarketsCount) { createMarket(id = "market-$it") },
            )

            // Act
            val actual = converter.convert(event)

            // Assert
            Truth.assertThat(actual.hiddenMarketsCount).isEqualTo(model.expected)
        }

        private fun provideTestModels(): List<HiddenCountModel> = listOf(
            HiddenCountModel(totalMarketsCount = 6, shownMarketsCount = 2, expected = 4),
            HiddenCountModel(totalMarketsCount = 1, shownMarketsCount = 1, expected = 0),
            // The feed must never claim a negative number of hidden markets.
            HiddenCountModel(totalMarketsCount = 0, shownMarketsCount = 2, expected = 0),
        )
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class Formatting {

        // The formatted volume itself is not covered here: `compact()` relies on android.icu.text.CompactDecimalFormat,
        // which is unavailable to JVM unit tests.

        @Test
        fun `GIVEN no volume WHEN convert THEN volume is a dash`() {
            // Act
            val actual = converter.convert(createEvent(volume = null))

            // Assert
            Truth.assertThat(actual.volume).isEqualTo(stringReference(DASH_SIGN))
        }

        @Test
        fun `GIVEN probability WHEN convert THEN it is a whole percent of the first outcome`() {
            // Arrange
            val event = createEvent(
                markets = listOf(
                    createMarket(
                        outcomes = listOf(
                            createOutcome(assetId = "yes", title = "Yes", probability = BigDecimal("0.8")),
                            createOutcome(assetId = "no", title = "No", probability = BigDecimal("0.2")),
                        ),
                    ),
                ),
            )

            // Act
            val actual = converter.convert(event)

            // Assert
            Truth.assertThat(actual.rows.single().probability).isEqualTo(stringReference("80%"))
        }

        @Test
        fun `GIVEN no probability WHEN convert THEN probability is a dash`() {
            // Arrange
            val event = createEvent(
                markets = listOf(createMarket(outcomes = listOf(createOutcome(probability = null)))),
            )

            // Act
            val actual = converter.convert(event)

            // Assert
            Truth.assertThat(actual.rows.single().probability).isEqualTo(stringReference(DASH_SIGN))
        }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class Outcomes {

        @Test
        fun `GIVEN backend labels WHEN convert THEN they are used as is`() {
            // Arrange
            val event = createEvent(
                markets = listOf(
                    createMarket(
                        outcomes = listOf(
                            createOutcome(assetId = "a", title = "Neim"),
                            createOutcome(assetId = "b", title = "Todo"),
                        ),
                    ),
                ),
            )

            // Act
            val actual = converter.convert(event)

            // Assert
            Truth.assertThat(actual.rows.single().outcomes.map { it.title })
                .containsExactly(stringReference("Neim"), stringReference("Todo"))
                .inOrder()
        }

        @Test
        fun `GIVEN converted event WHEN outcome clicked THEN event market and asset ids are reported`() {
            // Arrange
            val event = createEvent(
                markets = listOf(
                    createMarket(
                        id = "market-1",
                        groupItemTitle = "Match Winner",
                        outcomes = listOf(createOutcome(assetId = "asset-1")),
                    ),
                ),
            )

            // Act
            converter.convert(event).rows.single().outcomes.single().onClick()

            // Assert
            Truth.assertThat(clickedOutcomes).containsExactly(Triple("event-1", "market-1", "asset-1"))
        }

        @Test
        fun `GIVEN soccer event WHEN card clicked THEN the event discriminator reaches navigation`() {
            // Arrange
            val event = createEvent().copy(eventType = "soccer")

            // Act
            converter.convert(event).onClick()

            // Assert
            Truth.assertThat(clickedEvents).containsExactly(event)
        }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class CryptoWindow {

        private val windowConverter = PolymarketEventUMConverter(
            onEventClick = { clickedEvents += it },
            onOutcomeClick = { eventId, marketId, assetId -> clickedOutcomes += Triple(eventId, marketId, assetId) },
            isPhaseTwoEnabled = false,
            isSportsEnabled = false,
            cryptoWindowClock = { duringCryptoWindow(index = 1) },
        )

        @Test
        fun `GIVEN no crypto clock WHEN a window event is converted THEN it is an ordinary card`() {
            // Arrange
            val event = createCryptoEvent(index = 1)

            // Act
            val actual = converter.convert(event)

            // Assert
            Truth.assertThat(actual.cryptoWindow).isNull()
            Truth.assertThat(actual.rows.single().outcomes.map { it.assetId }).containsExactly("up-1", "down-1")
        }

        @Test
        fun `GIVEN a crypto clock WHEN a window event is converted THEN the card shows its window instead of rows`() {
            // Arrange
            val event = createCryptoEvent(index = 1, title = "Bitcoin Up or Down")
            val quotes = mapOf(
                "up-1" to PolymarketLiveQuote(
                    assetId = "up-1",
                    bestAsk = BigDecimal("0.37"),
                    status = PolymarketLiveQuote.Status.LIVE,
                ),
            )

            // Act
            val actual = windowConverter.convert(event, sports = null, quotes = quotes)
            actual.onClick()

            // Assert
            Truth.assertThat(actual.title).isEqualTo(stringReference("Bitcoin Up or Down"))
            Truth.assertThat(actual.rows).isEmpty()
            Truth.assertThat(actual.hiddenMarketsCount).isEqualTo(0)
            Truth.assertThat(actual.cryptoWindow?.isLive).isTrue()
            Truth.assertThat(actual.cryptoWindow?.countdown)
                .isEqualTo(resourceReference(R.string.prediction_crypto_time_left, wrappedList("4:00")))
            Truth.assertThat(actual.cryptoWindow?.outcomes?.map { it.price })
                .containsExactly(stringReference("37¢"), stringReference("—"))
                .inOrder()
            Truth.assertThat(clickedEvents).containsExactly(event)
        }

        @Test
        fun `GIVEN a crypto clock WHEN an event without a window is converted THEN it is an ordinary card`() {
            // Arrange
            val event = createEvent()

            // Act
            val actual = windowConverter.convert(event)

            // Assert
            Truth.assertThat(actual.cryptoWindow).isNull()
            Truth.assertThat(actual.rows).hasSize(1)
        }
    }

    internal data class RowTitleModel(
        val displayMode: PolymarketDisplayMode,
        val groupItemTitle: String?,
        val expected: TextReference?,
    )

    internal data class PricesModel(val displayMode: PolymarketDisplayMode, val groupItemTitle: String?)

    internal data class HiddenCountModel(
        val totalMarketsCount: Int,
        val shownMarketsCount: Int,
        val expected: Int,
    )

    private fun createEvent(
        displayMode: PolymarketDisplayMode = PolymarketDisplayMode.GROUPED_OUTCOMES,
        volume: BigDecimal? = null,
        markets: List<PolymarketMarket> = listOf(createMarket()),
        totalMarketsCount: Int = markets.size,
    ): PolymarketEvent = createPolymarketEvent(
        volume = volume,
        isNegRisk = displayMode == PolymarketDisplayMode.GROUPED_OUTCOMES,
        displayMode = displayMode,
        markets = markets,
        totalMarketsCount = totalMarketsCount,
    )

    private fun createMarket(
        id: String = "market-1",
        title: String = "Market question",
        groupItemTitle: String? = "France",
        outcomes: List<PolymarketOutcome> = listOf(createOutcome()),
    ): PolymarketMarket = createPolymarketMarket(
        id = id,
        title = title,
        groupItemTitle = groupItemTitle,
        outcomes = outcomes,
    )

    private fun createOutcome(
        assetId: String = "asset-1",
        title: String = "Yes",
        probability: BigDecimal? = null,
    ): PolymarketOutcome = createPolymarketOutcome(
        assetId = assetId,
        title = title,
        probability = probability,
    )
}