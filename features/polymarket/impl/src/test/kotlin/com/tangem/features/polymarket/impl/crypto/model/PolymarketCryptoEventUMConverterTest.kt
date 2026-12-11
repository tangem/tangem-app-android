package com.tangem.features.polymarket.impl.crypto.model

import com.google.common.truth.Truth.assertThat
import com.tangem.core.res.R
import com.tangem.core.ui.ds2.tabnavigation.TangemTabItemUM
import com.tangem.core.ui.ds2.util.TangemPriceChange
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.stringReference
import com.tangem.core.ui.extensions.wrappedList
import com.tangem.domain.polymarket.model.PolymarketCryptoPriceFeed
import com.tangem.domain.polymarket.model.PolymarketCryptoPricePoint
import com.tangem.domain.polymarket.model.PolymarketEvent
import com.tangem.domain.polymarket.model.PolymarketHeldShares
import com.tangem.domain.polymarket.model.PolymarketLiveQuote
import com.tangem.domain.polymarket.model.PolymarketPositionId
import com.tangem.features.polymarket.impl.common.PolymarketOutcomeAccent
import com.tangem.features.polymarket.impl.common.ui.cryptochart.PolymarketCryptoChart
import com.tangem.features.polymarket.impl.createPolymarketOutcome
import com.tangem.features.polymarket.impl.crypto.ui.state.PolymarketCryptoBodyUM
import com.tangem.features.polymarket.impl.crypto.ui.state.PolymarketCryptoFooterUM
import com.tangem.features.polymarket.impl.crypto.ui.state.PolymarketCryptoOutcomeUM
import com.tangem.features.polymarket.impl.crypto.ui.state.PolymarketCryptoPriceUM
import com.tangem.features.polymarket.impl.crypto.ui.state.PolymarketCryptoQuickBetUM
import com.tangem.features.polymarket.impl.crypto.ui.state.PolymarketCryptoResultUM
import com.tangem.test.core.ProvideTestModels
import kotlinx.collections.immutable.persistentListOf
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import java.math.BigDecimal
import java.time.Instant

internal class PolymarketCryptoEventUMConverterTest {

    private val clicked = mutableListOf<String>()

    private val clockFormat = object : PolymarketCryptoClockFormat {
        override fun clock(atMillis: Long, nowMillis: Long) = "at ${atMillis / SECOND}"
        override fun day(atMillis: Long) = "day ${atMillis / SECOND}"
        override fun seconds(atMillis: Long) = error("The converter writes no chart times")
    }

    private val converter = converter()

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class Header {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN window WHEN the clock moves THEN the phase and the countdown follow it`(model: PhaseModel) {
            // Act
            val actual = converter.convert(state(nowMillis = model.nowMillis), isDescriptionExpanded = false)

            // Assert
            assertThat(Triple(actual.isLive, actual.isEnded, actual.countdown)).isEqualTo(
                Triple(model.isLive, model.isEnded, model.countdown),
            )
        }

        private fun provideTestModels() = listOf(
            PhaseModel(
                nowMillis = duringCryptoWindow(0),
                isLive = false,
                isEnded = false,
                countdown = resourceReference(R.string.prediction_crypto_starts_in, wrappedList("4:00")),
            ),
            PhaseModel(
                nowMillis = duringCryptoWindow(1),
                isLive = true,
                isEnded = false,
                countdown = resourceReference(R.string.prediction_crypto_time_left, wrappedList("4:00")),
            ),
            PhaseModel(nowMillis = cryptoWindowStart(2), isLive = false, isEnded = true, countdown = null),
        )

        @Test
        fun `GIVEN event opened from a category WHEN convert THEN its title and the category are shown`() {
            // Arrange
            val event = createCryptoEvent(index = 1, title = "Bitcoin Up or Down").copy(
                iconUrl = "https://icon",
                description = " ",
            )

            // Act
            val actual = converter(categoryLabel = "Crypto").convert(state(event), isDescriptionExpanded = true)

            // Assert
            assertThat(
                listOf(actual.title, actual.iconUrl, actual.categoryLabel, actual.description, actual.isDescriptionExpanded),
            ).containsExactly(stringReference("Bitcoin Up or Down"), "https://icon", stringReference("Crypto"), null, true)
                .inOrder()
        }

        @Test
        fun `GIVEN live window with stale price WHEN convert THEN Live badge is hidden, price stays, and chart freezes at last point`() {
            // Arrange
            val event = createCryptoEvent(index = 1, priceToBeat = BigDecimal("100"), priceFeed = FEED)
            val nowMillis = duringCryptoWindow(1)
            val points = listOf(point(nowMillis - 12_000, "101"), point(nowMillis - 11_000, "102.5"))

            // Act
            val actual = converter.convert(
                state(event, nowMillis, points, isPriceStale = true),
                isDescriptionExpanded = false,
            )

            // Assert
            assertThat(actual.isLive).isFalse()
            assertThat(actual.currentPrice).isEqualTo(value("$102.500"))
            assertThat(actual.priceMove).isEqualTo(move("$2.500", TangemPriceChange.Direction.Up))
            val chart = actual.body as PolymarketCryptoBodyUM.Chart
            assertThat(chart.points).hasSize(2)
            assertThat(chart.freezeAtMillis).isEqualTo(nowMillis - 11_000)
        }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class Prices {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN window and prices WHEN convert THEN both prices and the move between them are stated`(
            model: PricesModel,
        ) {
            // Arrange
            val event = createCryptoEvent(
                index = 1,
                priceToBeat = model.priceToBeat?.toBigDecimal(),
                finalPrice = model.finalPrice?.toBigDecimal(),
            )
            val nowMillis = model.nowMillis
            val points = model.pointsAgo.map { (agoMillis, price) -> point(nowMillis - agoMillis, price) }

            // Act
            val actual = converter.convert(
                state(event, nowMillis, points, isPriceUnavailable = model.isPriceUnavailable),
                isDescriptionExpanded = false,
            )

            // Assert
            assertThat(Triple(actual.priceToBeat, actual.currentPrice, actual.priceMove)).isEqualTo(
                Triple(model.expectedToBeat, model.expectedCurrent, model.expectedMove),
            )
        }

        @Suppress("LongMethod")
        private fun provideTestModels() = listOf(
            PricesModel(
                nowMillis = duringCryptoWindow(0),
                pointsAgo = listOf(3_000L to "101"),
                expectedToBeat = PolymarketCryptoPriceUM.Note(
                    resourceReference(R.string.prediction_crypto_starts_at, wrappedList("at 300")),
                ),
                expectedCurrent = value("$101.000"),
                expectedMove = null,
            ),
            PricesModel(
                priceToBeat = "100",
                pointsAgo = listOf(5_000L to "101", 2_500L to "102", 1_000L to "103"),
                expectedToBeat = value("$100.000"),
                expectedCurrent = value("$102.000"),
                expectedMove = move("$2.000", TangemPriceChange.Direction.Up),
            ),
            PricesModel(
                priceToBeat = "100",
                pointsAgo = listOf(2_000L to "99", 1_000L to "98"),
                expectedToBeat = value("$100.000"),
                expectedCurrent = value("$99.000"),
                expectedMove = move("$1.000", TangemPriceChange.Direction.Down),
            ),
            PricesModel(
                priceToBeat = "100",
                pointsAgo = listOf(4_000L to "100.0"),
                expectedToBeat = value("$100.000"),
                expectedCurrent = value("$100.000"),
                expectedMove = move("$0.000", TangemPriceChange.Direction.Neutral),
            ),
            PricesModel(
                pointsAgo = listOf(4_000L to "78541"),
                expectedToBeat = value(DASH),
                expectedCurrent = value("$78,541.00"),
                expectedMove = null,
            ),
            PricesModel(
                priceToBeat = "100",
                expectedToBeat = value("$100.000"),
                expectedCurrent = PolymarketCryptoPriceUM.Loading,
                expectedMove = null,
            ),
            PricesModel(
                priceToBeat = "100",
                isPriceUnavailable = true,
                expectedToBeat = value("$100.000"),
                expectedCurrent = value(DASH),
                expectedMove = null,
            ),
            PricesModel(
                nowMillis = cryptoWindowStart(2),
                priceToBeat = "100",
                finalPrice = "98.5",
                pointsAgo = listOf(4_000L to "97"),
                expectedToBeat = value("$100.000"),
                expectedCurrent = value("$98.500"),
                expectedMove = move("$1.500", TangemPriceChange.Direction.Down),
            ),
            PricesModel(
                nowMillis = cryptoWindowStart(2),
                priceToBeat = "100",
                pointsAgo = listOf(4_000L to "97"),
                expectedToBeat = value("$100.000"),
                expectedCurrent = value(DASH),
                expectedMove = null,
            ),
        )

        @Test
        fun `GIVEN window without prices of its own WHEN it follows another THEN it keeps that window's precision`() {
            // Arrange
            val first = createCryptoEvent(index = 1, priceToBeat = BigDecimal("0.254718"))
            val next = createCryptoEvent(index = 2)

            // Act
            val shown = listOf(converter(), converter().also { it.convert(state(first), isDescriptionExpanded = false) })
                .map { it.convert(state(next), isDescriptionExpanded = false).isPriceMoveBelowTitle }

            // Assert
            assertThat(shown).containsExactly(false, true).inOrder()
        }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class Body {

        @Test
        fun `GIVEN live window with a feed WHEN convert THEN the chart carries its points, target and end`() {
            // Arrange
            val event = createCryptoEvent(index = 1, priceToBeat = BigDecimal("100"), priceFeed = FEED)
            val nowMillis = duringCryptoWindow(1)
            val points = listOf(point(nowMillis - 2_000, "101"), point(nowMillis - 1_000, "102.5"))

            // Act
            val actual = converter.convert(state(event, nowMillis, points), isDescriptionExpanded = false).body

            // Assert
            assertThat(actual).isEqualTo(
                PolymarketCryptoBodyUM.Chart(
                    chartId = "crypto_prices:btcusd:binance:null",
                    points = persistentListOf(
                        PolymarketCryptoChart.Point(timestampMillis = nowMillis - 2_000, price = 101.0),
                        PolymarketCryptoChart.Point(timestampMillis = nowMillis - 1_000, price = 102.5),
                    ),
                    targetPrice = 100.0,
                    targetLabel = resourceReference(R.string.prediction_crypto_target, wrappedList("$100.000")),
                    freezeAtMillis = cryptoWindowStart(2),
                    minimumPriceSpan = 100.0 * 0.0003,
                ),
            )
        }

        @Test
        fun `GIVEN no price to beat WHEN convert THEN the chart's least span follows the latest price`() {
            // Arrange
            val nowMillis = duringCryptoWindow(1)
            val points = listOf(point(nowMillis - 2_000, "101"), point(nowMillis - 1_000, "102.5"))

            // Act
            val actual = converter.convert(state(nowMillis = nowMillis, points = points), isDescriptionExpanded = false)

            // Assert
            assertThat((actual.body as PolymarketCryptoBodyUM.Chart).minimumPriceSpan).isEqualTo(102.5 * 0.0003)
        }

        @Test
        fun `GIVEN window with no feed and no price to beat WHEN convert THEN the chart has no target`() {
            // Act
            val actual = converter.convert(state(), isDescriptionExpanded = false).body

            // Assert
            assertThat(actual).isEqualTo(
                PolymarketCryptoBodyUM.Chart(
                    chartId = cryptoWindowId(1),
                    points = persistentListOf(),
                    targetPrice = null,
                    targetLabel = TextReference.EMPTY,
                    freezeAtMillis = cryptoWindowStart(2),
                    minimumPriceSpan = 0.0,
                ),
            )
        }

        @Test
        fun `GIVEN no live price and nothing drawn WHEN the window has not ended THEN the place stays empty`() {
            // Act
            val actual = converter.convert(state(isPriceUnavailable = true), isDescriptionExpanded = false).body

            // Assert
            assertThat(actual).isEqualTo(PolymarketCryptoBodyUM.None)
        }

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN ended window WHEN convert THEN its result stands where the chart left room for it`(
            model: ResultModel,
        ) {
            // Arrange
            val event = createCryptoEvent(index = 1, priceToBeat = BigDecimal("100"), finalPrice = model.finalPrice)
            val nowMillis = cryptoWindowStart(2)
            val points = if (model.hasPoints) listOf(point(nowMillis - 9_000, "101")) else emptyList()

            // Act
            val actual = converter.convert(state(event, nowMillis, points), isDescriptionExpanded = false)

            // Assert
            val shownResult = (actual.body as? PolymarketCryptoBodyUM.Result)?.result
            assertThat(shownResult to actual.footer.result).isEqualTo(model.inBody to model.inFooter)
        }

        private fun provideTestModels() = listOf(
            ResultModel(
                finalPrice = BigDecimal("105"),
                hasPoints = false,
                inBody = PolymarketCryptoResultUM(title = WON_UP, accent = PolymarketOutcomeAccent.Info),
                inFooter = null,
            ),
            ResultModel(
                finalPrice = BigDecimal("95"),
                hasPoints = false,
                inBody = PolymarketCryptoResultUM(title = WON_DOWN, accent = PolymarketOutcomeAccent.Error),
                inFooter = null,
            ),
            ResultModel(
                finalPrice = null,
                hasPoints = false,
                inBody = PolymarketCryptoResultUM(title = DETERMINING, accent = null),
                inFooter = null,
            ),
            ResultModel(finalPrice = BigDecimal("105"), hasPoints = true, inBody = null, inFooter = WON_UP),
            ResultModel(finalPrice = null, hasPoints = true, inBody = null, inFooter = DETERMINING),
        )

        @Test
        fun `GIVEN the same list of prices WHEN converted again THEN the chart gets the very same points`() {
            // Arrange
            val nowMillis = duringCryptoWindow(1)
            val points = listOf(point(nowMillis - 2_000, "101"))
            val later = listOf(point(nowMillis - 2_000, "101"))

            // Act
            val chartPoints = listOf(points, points, later).mapIndexed { second, source ->
                val body = converter.convert(state(nowMillis = nowMillis + second * SECOND, points = source), false).body
                (body as PolymarketCryptoBodyUM.Chart).points
            }

            // Assert
            assertThat(chartPoints[1]).isSameInstanceAs(chartPoints[0])
            assertThat(chartPoints[2]).isNotSameInstanceAs(chartPoints[0])
        }

        @Test
        fun `GIVEN prices out of order or below zero WHEN convert THEN the chart is spared them`() {
            // Arrange
            val nowMillis = duringCryptoWindow(1)
            val points = listOf(
                point(nowMillis - 3_000, "101"),
                point(nowMillis - 3_000, "102"),
                point(nowMillis - 4_000, "103"),
                point(nowMillis - 2_000, "-1"),
                point(nowMillis - 1_000, "104"),
            )

            // Act
            val body = converter.convert(state(nowMillis = nowMillis, points = points), isDescriptionExpanded = false).body

            // Assert
            assertThat((body as PolymarketCryptoBodyUM.Chart).points).containsExactly(
                PolymarketCryptoChart.Point(timestampMillis = nowMillis - 3_000, price = 101.0),
                PolymarketCryptoChart.Point(timestampMillis = nowMillis - 1_000, price = 104.0),
            ).inOrder()
        }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class Tabs {

        @Test
        fun `GIVEN series WHEN convert THEN the live window and the next four are tabs named by their end`() {
            // Act
            val actual = converter.convert(state(), isDescriptionExpanded = false).tabs.map { it.describe() }

            // Assert
            assertThat(actual).containsExactly(
                TabModel(id = "w1", label = "at 600", isLive = true, isSelected = true),
                TabModel(id = "w2", label = "at 900", isLive = false, isSelected = false),
                TabModel(id = "w3", label = "at 1200", isLive = false, isSelected = false),
                TabModel(id = "w4", label = "at 1500", isLive = false, isSelected = false),
                TabModel(id = "w5", label = "at 1800", isLive = false, isSelected = false),
            ).inOrder()
        }

        @Test
        fun `GIVEN lone window WHEN convert THEN there are no tabs`() {
            // Act
            val actual = converter.convert(state(createCryptoEvent(index = 1, following = 0)), false).tabs

            // Assert
            assertThat(actual).isEmpty()
        }

        @Test
        fun `GIVEN windows a day long WHEN convert THEN tabs are named by the day they end on`() {
            // Arrange
            val event = createCryptoEvent(index = 1, following = 1).let { event ->
                val window = requireNotNull(event.cryptoWindow)
                val end = window.start.plusMillis(DAY)
                event.copy(
                    cryptoWindow = window.copy(
                        end = end,
                        nextWindows = window.nextWindows.map { it.copy(start = end, end = end.plusMillis(DAY)) },
                    ),
                )
            }

            // Act
            val actual = converter.convert(state(event), isDescriptionExpanded = false).tabs.map { it.describe().label }

            // Assert
            assertThat(actual).containsExactly("day 86700", "day 173100").inOrder()
        }

        @Test
        fun `GIVEN tabs shown WHEN a second passes THEN they stay the same list until the choice changes`() {
            // Arrange
            val nowMillis = duringCryptoWindow(1)
            val windows = requireNotNull(PolymarketCryptoWindows.of(createCryptoEvent(index = 1)))
            val chosen = windows.select(eventId = "w2", nowMillis = nowMillis)

            // Act
            val shown = listOf(windows to 0L, windows to SECOND, chosen to 2 * SECOND).map { (state, passed) ->
                converter.convert(state(nowMillis = nowMillis + passed, windows = state), false).tabs
            }

            // Assert
            assertThat(shown[1]).isSameInstanceAs(shown[0])
            assertThat(shown[2].map { it.describe().isSelected }).containsExactly(false, true, false, false, false).inOrder()
        }

        @Test
        fun `GIVEN tabs WHEN one is tapped THEN its window is asked for`() {
            // Arrange
            val tabs = converter.convert(state(), isDescriptionExpanded = false).tabs

            // Act
            (tabs[2] as TangemTabItemUM.Content).onClick()

            // Assert
            assertThat(clicked).containsExactly("w3")
        }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class Footer {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN outcome WHEN convert THEN its button states the price to buy at and is on when it can be bought`(
            model: OutcomeModel,
        ) {
            // Arrange
            val event = createCryptoEvent(
                index = 1,
                outcomes = listOf(
                    createPolymarketOutcome(assetId = "up", title = "Up", probability = model.probability),
                    createPolymarketOutcome(assetId = "down", title = "Down", probability = BigDecimal("0.48")),
                ),
            ).let { event ->
                event.copy(markets = event.markets.map { it.copy(isAcceptingOrders = model.isAcceptingOrders) })
            }
            val quotes = listOfNotNull(model.quote).associateBy(PolymarketLiveQuote::assetId)

            // Act
            val actual = converter.convert(state(event, quotes = quotes), isDescriptionExpanded = false).footer.outcomes

            // Assert
            assertThat(actual).containsExactly(
                PolymarketCryptoOutcomeUM(
                    assetId = "up",
                    title = stringReference("Up"),
                    price = stringReference(model.expectedPrice),
                    accent = PolymarketOutcomeAccent.Info,
                    isEnabled = model.isEnabled,
                ),
                PolymarketCryptoOutcomeUM(
                    assetId = "down",
                    title = stringReference("Down"),
                    price = stringReference("48¢"),
                    accent = PolymarketOutcomeAccent.Error,
                    isEnabled = model.isAcceptingOrders,
                ),
            ).inOrder()
        }

        private fun provideTestModels() = listOf(
            OutcomeModel(probability = BigDecimal("0.5"), quote = null, expectedPrice = "50¢", isEnabled = true),
            OutcomeModel(
                probability = BigDecimal("0.5"),
                quote = quote(bestAsk = BigDecimal("0.53"), status = PolymarketLiveQuote.Status.LIVE),
                expectedPrice = "53¢",
                isEnabled = true,
            ),
            OutcomeModel(
                probability = BigDecimal("0.5"),
                quote = quote(bestAsk = BigDecimal("0.53"), status = PolymarketLiveQuote.Status.STALE),
                expectedPrice = "50¢",
                isEnabled = true,
            ),
            OutcomeModel(
                probability = BigDecimal("0.5"),
                quote = quote(bestAsk = null, status = PolymarketLiveQuote.Status.LIVE),
                expectedPrice = DASH,
                isEnabled = false,
            ),
            OutcomeModel(probability = null, quote = null, expectedPrice = DASH, isEnabled = false),
            OutcomeModel(
                probability = BigDecimal("0.5"),
                quote = null,
                expectedPrice = "50¢",
                isEnabled = false,
                isAcceptingOrders = false,
            ),
        )

        @Test
        fun `GIVEN the menu of an outcome is open WHEN convert THEN that outcome alone carries what it offers`() {
            // Arrange
            val event = createCryptoEvent(
                index = 1,
                outcomes = listOf(
                    createPolymarketOutcome(assetId = "up", title = "Up", probability = BigDecimal("0.5")),
                    createPolymarketOutcome(assetId = "down", title = "Down", probability = BigDecimal("0.5")),
                ),
            )

            // Act
            val actual = converter
                .convert(state(event), isDescriptionExpanded = false, quickBetAssetId = "down")
                .footer.outcomes

            // Assert
            assertThat(actual.map(PolymarketCryptoOutcomeUM::isEnabled)).containsExactly(true, false).inOrder()
            assertThat(actual.map { it.quickBet?.map(PolymarketCryptoQuickBetUM::title) }).containsExactly(
                null,
                listOf(
                    stringReference("$20"),
                    stringReference("$100"),
                    stringReference("$500"),
                    stringReference("$1,000"),
                    resourceReference(R.string.prediction_crypto_custom_amount),
                ),
            ).inOrder()
        }

        @Test
        fun `GIVEN a held outcome that cannot be bought WHEN convert THEN its button is on and offers to cash out`() {
            // Arrange
            val event = createCryptoEvent(index = 1, outcomes = listOf(createPolymarketOutcome(assetId = "up", title = "Up")))
            val state = state(event).copy(positions = mapOf("up" to heldShares(size = BigDecimal("10"))))

            // Act
            val actual = converter.convert(state, isDescriptionExpanded = false, quickBetAssetId = "up").footer.outcomes

            // Assert
            assertThat(converter.convert(state, isDescriptionExpanded = false).footer.outcomes.single().isEnabled).isTrue()
            assertThat(actual.single().quickBet?.map(PolymarketCryptoQuickBetUM::action))
                .containsExactly(PolymarketCryptoQuickBetUM.Action.CashOut)
        }

        @Test
        fun `GIVEN the menu of an outcome with nothing to offer WHEN convert THEN no menu is drawn`() {
            // Act
            val actual = converter
                .convert(state(), isDescriptionExpanded = false, quickBetAssetId = "up-1")
                .footer.outcomes

            // Assert
            assertThat(actual.mapNotNull(PolymarketCryptoOutcomeUM::quickBet)).isEmpty()
        }

        @Test
        fun `GIVEN ended window WHEN convert THEN nothing is offered to buy`() {
            // Act
            val actual = converter.convert(state(nowMillis = cryptoWindowStart(2)), isDescriptionExpanded = false).footer

            // Assert
            assertThat(actual.outcomes).isEmpty()
        }

        @Test
        fun `GIVEN another window is live WHEN convert THEN the way to it is offered and waits once taken`() {
            // Arrange
            val nowMillis = duringCryptoWindow(1)
            val upcoming = requireNotNull(PolymarketCryptoWindows.of(createCryptoEvent(index = 2, liveEventId = "w1")))
            val live = requireNotNull(PolymarketCryptoWindows.of(createCryptoEvent(index = 1)))

            // Act
            val links = listOf(live, upcoming, upcoming.goToLive(nowMillis)).map { windows ->
                converter().convert(state(nowMillis = nowMillis, windows = windows), false).footer.liveLink
            }

            // Assert
            assertThat(links).containsExactly(
                PolymarketCryptoFooterUM.LiveLink.Hidden,
                PolymarketCryptoFooterUM.LiveLink.Shown,
                PolymarketCryptoFooterUM.LiveLink.Loading,
            ).inOrder()
        }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class Prediction {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN what the user holds of an outcome WHEN convert THEN only a stake marks its button`(
            model: PredictionModel,
        ) {
            // Arrange
            val event = createCryptoEvent(
                index = 1,
                outcomes = listOf(
                    createPolymarketOutcome(assetId = "up", title = "Up"),
                    createPolymarketOutcome(assetId = "down", title = "Down"),
                ),
            )
            val state = state(event).copy(
                positions = listOfNotNull(model.heldShares)
                    .associate { "up" to heldShares(size = it) },
                confirming = if (model.isConfirming) setOf("up") else emptySet(),
            )

            // Act
            val actual = converter.convert(state, isDescriptionExpanded = false).footer.outcomes

            // Assert
            assertThat(actual.map(PolymarketCryptoOutcomeUM::hasPrediction))
                .containsExactly(model.expected, false)
                .inOrder()
        }

        private fun provideTestModels() = listOf(
            PredictionModel(heldShares = null, isConfirming = false, expected = false),
            PredictionModel(heldShares = BigDecimal("5"), isConfirming = false, expected = true),
            PredictionModel(heldShares = BigDecimal.ZERO, isConfirming = false, expected = false),
            PredictionModel(heldShares = null, isConfirming = true, expected = true),
            PredictionModel(heldShares = BigDecimal.ZERO, isConfirming = true, expected = true),
        )
    }

    private fun converter(categoryLabel: String? = null) = PolymarketCryptoEventUMConverter(
        categoryLabel = categoryLabel,
        clockFormat = clockFormat,
        onTabClick = { clicked += it },
    )

    private fun state(
        event: PolymarketEvent = createCryptoEvent(index = 1),
        nowMillis: Long = duringCryptoWindow(1),
        points: List<PolymarketCryptoPricePoint> = emptyList(),
        isPriceUnavailable: Boolean = false,
        isPriceStale: Boolean = false,
        quotes: Map<String, PolymarketLiveQuote> = emptyMap(),
        windows: PolymarketCryptoWindows = requireNotNull(PolymarketCryptoWindows.of(event)),
    ) = PolymarketCryptoEventState.Content(
        windows = windows,
        nowMillis = nowMillis,
        points = points,
        isPriceUnavailable = isPriceUnavailable,
        isPriceStale = isPriceStale,
        quotes = quotes,
    )

    private fun TangemTabItemUM.describe(): TabModel {
        val tab = this as TangemTabItemUM.Content
        return TabModel(
            id = tab.id,
            label = (tab.label as TextReference.Str).value,
            isLive = tab.counter == resourceReference(R.string.prediction_event_live),
            isSelected = tab.isSelected,
        )
    }

    data class PhaseModel(val nowMillis: Long, val isLive: Boolean, val isEnded: Boolean, val countdown: TextReference?)

    data class PredictionModel(val heldShares: BigDecimal?, val isConfirming: Boolean, val expected: Boolean)

    data class PricesModel(
        val nowMillis: Long = duringCryptoWindow(1),
        val priceToBeat: String? = null,
        val finalPrice: String? = null,
        val pointsAgo: List<Pair<Long, String>> = emptyList(),
        val isPriceUnavailable: Boolean = false,
        val expectedToBeat: PolymarketCryptoPriceUM,
        val expectedCurrent: PolymarketCryptoPriceUM,
        val expectedMove: TangemPriceChange.State?,
    )

    data class ResultModel(
        val finalPrice: BigDecimal?,
        val hasPoints: Boolean,
        val inBody: PolymarketCryptoResultUM?,
        val inFooter: TextReference?,
    )

    data class TabModel(val id: String, val label: String, val isLive: Boolean, val isSelected: Boolean)

    data class OutcomeModel(
        val probability: BigDecimal?,
        val quote: PolymarketLiveQuote?,
        val expectedPrice: String,
        val isEnabled: Boolean,
        val isAcceptingOrders: Boolean = true,
    )

    private companion object {
        const val SECOND = 1_000L
        const val DAY = 86_400_000L
        const val DASH = "—"
        val FEED = PolymarketCryptoPriceFeed(
            channel = "crypto_prices",
            symbol = "btcusd",
            provider = "binance",
            windowSeconds = null,
        )
        val WON_UP = resourceReference(R.string.prediction_crypto_outcome_won, wrappedList("Up"))
        val WON_DOWN = resourceReference(R.string.prediction_crypto_outcome_won, wrappedList("Down"))
        val DETERMINING = resourceReference(R.string.prediction_crypto_determining_winner)

        fun value(text: String) = PolymarketCryptoPriceUM.Value(stringReference(text))

        fun move(amount: String, direction: TangemPriceChange.Direction) =
            TangemPriceChange.State(value = stringReference(amount), direction = direction)

        fun point(timestampMillis: Long, price: String) =
            PolymarketCryptoPricePoint(timestampMillis = timestampMillis, price = BigDecimal(price))

        fun quote(bestAsk: BigDecimal?, status: PolymarketLiveQuote.Status) =
            PolymarketLiveQuote(assetId = "up", bestAsk = bestAsk, status = status)
    }

    private fun heldShares(size: BigDecimal) = PolymarketHeldShares(
        id = PolymarketPositionId(conditionId = "condition", assetId = "up"),
        size = size,
        avgPrice = BigDecimal("0.4"),
        curPrice = BigDecimal("0.5"),
    )
}