package com.tangem.features.polymarket.impl.positiondetails.model

import com.google.common.truth.Truth.assertThat
import com.tangem.core.res.R
import com.tangem.core.ui.ds2.badge.TangemBadge
import com.tangem.core.ui.ds2.messagebubble.TangemMessageBubble
import com.tangem.core.ui.ds2.util.TangemPriceChange
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.stringReference
import com.tangem.core.ui.extensions.wrappedList
import com.tangem.domain.polymarket.model.PolymarketPositionId
import com.tangem.domain.polymarket.model.PolymarketPositionResult
import com.tangem.domain.polymarket.model.PolymarketResolutionStatus
import com.tangem.features.polymarket.impl.createPolymarketEvent
import com.tangem.features.polymarket.impl.createPolymarketMarket
import com.tangem.features.polymarket.impl.createPolymarketOutcome
import com.tangem.features.polymarket.impl.positiondetails.ui.state.PolymarketPositionDetailsUM
import com.tangem.features.polymarket.impl.positiondetails.ui.state.PolymarketPositionDetailsUM.Notice
import com.tangem.features.polymarket.impl.positions.model.createPolymarketPosition
import com.tangem.features.polymarket.impl.soccer.model.soccerEvent
import com.tangem.features.polymarket.impl.soccer.model.soccerPickerCard
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import java.math.BigDecimal
import java.time.LocalDate

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class PolymarketPositionDetailsConverterTest {
    private val converter = PolymarketPositionDetailsConverter()

    @Test
    fun `GIVEN remaining loss and realized profit WHEN converted THEN keeps both results and share precision`() {
        // Arrange
        val position = createPolymarketPosition()

        // Act
        val actual = converter.convert(PolymarketPositionDetailsConverter.Input(position = position))

        // Assert
        assertThat(actual.summary.pnl).isEqualTo(
            TangemPriceChange.State(
                resourceReference(R.string.common_crypto_fiat_format, wrappedList("0.28%", "$0.03")),
                TangemPriceChange.Direction.Down,
            ),
        )
        assertThat(actual.metrics).isEqualTo(
            PolymarketPositionDetailsUM.Metrics(
                quantity = stringReference("28.08"),
                priceChanges = stringReference("35.6¢ → 35.5¢"),
                unrealizedPnl = TangemPriceChange.State(stringReference("-$0.03"), TangemPriceChange.Direction.Down),
                realizedPnl = stringReference("+$12.00"),
            ),
        )
        assertThat(actual.information).isEqualTo(
            PolymarketPositionDetailsUM.Information(
                invested = stringReference("$10.00"),
                status = resourceReference(R.string.prediction_positions_open),
                endDate = stringReference("Apr 30, 2027"),
            ),
        )
        assertThat(actual.summary.payout).isEqualTo(stringReference("$28.09"))
        assertThat(actual.summary.currentValue).isEqualTo(stringReference("$9.97"))
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN resolution state and past end date WHEN converted THEN uses backend state`(case: StatusCase) {
        // Arrange
        val position = createPolymarketPosition(resolutionStatus = case.status, result = case.result).copy(
            endDate = LocalDate.of(2000, 1, 1),
            avgPrice = BigDecimal("0.0004"),
            curPrice = BigDecimal("0.9995"),
        )

        // Act
        val actual = converter.convert(PolymarketPositionDetailsConverter.Input(position = position))

        // Assert
        assertThat(actual.notice).isEqualTo(case.notice)
        assertThat(actual.information.status).isEqualTo(resourceReference(case.label))
        assertThat(position.isMarketTradable).isEqualTo(case.isTradable)
        assertThat(actual.metrics.priceChanges).isEqualTo(stringReference(case.expectedPriceChanges))
    }

    @ParameterizedTest
    @EnumSource(PolymarketPositionResult::class)
    fun `GIVEN settlement result WHEN converted THEN no payout estimate`(result: PolymarketPositionResult) {
        // Arrange
        val position = createPolymarketPosition(result = result)

        // Act
        val actual = converter.convert(PolymarketPositionDetailsConverter.Input(position = position))

        // Assert
        assertThat(actual.summary.payout).isNull()
    }

    @Test
    fun `GIVEN redeemable position WHEN converted THEN no payout estimate`() {
        // Arrange
        val position = createPolymarketPosition().copy(isRedeemable = true)

        // Act
        val actual = converter.convert(PolymarketPositionDetailsConverter.Input(position = position))

        // Assert
        assertThat(actual.summary.payout).isNull()
    }

    @Test
    fun `GIVEN open market that refuses orders WHEN checked THEN it is not tradable`() {
        // Arrange
        val position = createPolymarketPosition().copy(isAcceptingOrders = false)

        // Act
        val actual = position.isMarketTradable

        // Assert
        assertThat(actual).isFalse()
    }

    @Test
    fun `GIVEN missing metadata and tiny pnl WHEN converted THEN omits metadata without negative zero`() {
        // Arrange
        val position = createPolymarketPosition(cashPnl = BigDecimal("-0.001"), realizedPnl = BigDecimal("0.001"))
            .copy(eventId = null, eventTitle = null, endDate = null)

        // Act
        val actual = converter.convert(PolymarketPositionDetailsConverter.Input(position = position))

        // Assert
        assertThat(actual.event).isNull()
        assertThat(actual.information.endDate).isNull()
        assertThat(actual.metrics.unrealizedPnl).isEqualTo(
            TangemPriceChange.State(stringReference("$0.00"), TangemPriceChange.Direction.Neutral),
        )
        assertThat(actual.metrics.realizedPnl).isEqualTo(stringReference("<$0.01"))
    }

    @Test
    fun `GIVEN a child market position and its match WHEN converted THEN event card and empty header icon use the match`() {
        // Arrange
        val position = createPolymarketPosition().copy(
            parentEventId = "main",
            eventTitle = "Hull City AFC vs. Nottingham Forest FC - More Markets",
            iconUrl = "",
        )
        val match = soccerEvent(cards = emptyList()).copy(
            title = "Hull City AFC vs. Nottingham Forest FC",
            iconUrl = "",
            imageUrl = null,
            league = soccerEvent(cards = emptyList()).league.copy(imageUrl = "https://example.com/epl.png"),
        )

        // Act
        val actual = converter.convert(PolymarketPositionDetailsConverter.Input(position = position, match = match))

        // Assert
        assertThat(actual.summary.iconUrl).isEqualTo("https://example.com/epl.png")
        assertThat(actual.event?.title).isEqualTo(stringReference("Hull City AFC vs. Nottingham Forest FC"))
        assertThat(actual.event?.iconUrl).isEqualTo("https://example.com/epl.png")
    }

    @Test
    fun `GIVEN a child market position before match loads WHEN converted THEN event card falls back to position icon`() {
        // Arrange
        val position = createPolymarketPosition().copy(
            parentEventId = "main",
            eventTitle = "Hull City AFC vs. Nottingham Forest FC - More Markets",
            iconUrl = "https://example.com/epl.png",
        )

        // Act
        val actual = converter.convert(PolymarketPositionDetailsConverter.Input(position = position))

        // Assert
        assertThat(actual.event?.iconUrl).isEqualTo("https://example.com/epl.png")
    }

    @Test
    fun `GIVEN a spreads child position with match loaded WHEN converted THEN chip matches card color and line`() {
        // Arrange
        val rawCard = soccerPickerCard()
        val spreadsCard = rawCard.copy(
            markets = rawCard.markets.map { market ->
                market.copy(
                    outcomes = listOf(
                        createPolymarketOutcome(assetId = "${market.id}-right", title = "Nottingham Forest FC"),
                        createPolymarketOutcome(assetId = "${market.id}-left", title = "Hull City AFC"),
                    ),
                )
            },
        )
        val match = soccerEvent(cards = listOf(spreadsCard))
        val position = createPolymarketPosition().copy(
            id = PolymarketPositionId(conditionId = "cond", assetId = "p1-left"),
            marketId = "p1",
            parentEventId = "main",
            outcome = "Hull City AFC",
            outcomeIndex = 1,
        )

        // Act
        val actual = converter.convert(PolymarketPositionDetailsConverter.Input(position = position, match = match))

        // Assert
        assertThat(actual.summary.outcomeLabel).isEqualTo(stringReference("Hull City AFC +1.5"))
        assertThat(actual.summary.outcomeVariant).isEqualTo(TangemMessageBubble.Variant.Info)
    }

    @Test
    fun `GIVEN a spreads position with event loaded WHEN converted THEN appends signed spread line`() {
        // Arrange
        val favorite = createPolymarketOutcome(assetId = "fav", title = "Nottingham Forest FC")
        val underdog = createPolymarketOutcome(assetId = "dog", title = "Hull City AFC")
        val market = createPolymarketMarket(
            id = "spread-market",
            eventId = "event",
            sportsMarketType = "spreads",
            outcomes = listOf(favorite, underdog),
        ).copy(line = BigDecimal("-1.5"))
        val event = createPolymarketEvent(id = "event", markets = listOf(market))
        val position = createPolymarketPosition().copy(
            id = PolymarketPositionId(conditionId = "cond", assetId = "dog"),
            eventId = "event",
            marketId = "spread-market",
            outcome = "Hull City AFC",
            outcomeIndex = 1,
        )

        // Act
        val actual = converter.convert(PolymarketPositionDetailsConverter.Input(position = position, event = event))

        // Assert
        assertThat(actual.summary.outcomeLabel).isEqualTo(stringReference("Hull City AFC +1.5"))
    }

    @Test
    fun `GIVEN active position with realized profit WHEN converted THEN phase two maps tiles and price range`() {
        // Arrange
        val position = createPolymarketPosition(
            cashPnl = BigDecimal("87.50"),
            realizedPnl = BigDecimal("12.00"),
        ).copy(
            currentValue = BigDecimal("887.50"),
            initialValue = BigDecimal("800.00"),
            size = BigDecimal("1250.00"),
            percentPnl = BigDecimal("10.94"),
            avgPrice = BigDecimal("0.50"),
            curPrice = BigDecimal("0.5804"),
        )

        // Act
        val actual = requireNotNull(converter.convert(PolymarketPositionDetailsConverter.Input(position)).phaseTwo)

        // Assert
        assertThat(actual).isEqualTo(
            PolymarketPositionDetailsUM.PhaseTwo(
                outcomeBadgeStatus = TangemBadge.Status.Info,
                currentValue = PolymarketPositionDetailsUM.CurrentValue(
                    value = stringReference("$887.50"),
                    pnl = TangemPriceChange.State(
                        value = resourceReference(R.string.common_crypto_fiat_format, wrappedList("10.94%", "$87.50")),
                        direction = TangemPriceChange.Direction.Up,
                    ),
                ),
                payout = PolymarketPositionDetailsUM.Payout(
                    value = stringReference("$1,250.00"),
                    profit = resourceReference(R.string.prediction_positions_profit_amount, wrappedList("+$450.00")),
                ),
                priceRange = PolymarketPositionDetailsUM.PriceRange(
                    minLabel = stringReference("0%"),
                    maxLabel = stringReference("100%"),
                    bought = PolymarketPositionDetailsUM.PriceMark(position = 0.5f, label = stringReference("50%")),
                    now = PolymarketPositionDetailsUM.PriceMark(position = 0.5804f, label = stringReference("58.04%")),
                ),
                realizedPnl = TangemPriceChange.State(stringReference("+$12.00"), TangemPriceChange.Direction.Up),
            ),
        )
    }

    @Test
    fun `GIVEN dust pnl and settled position WHEN converted THEN phase two hides payout and realized tile`() {
        // Arrange
        val position = createPolymarketPosition(
            resolutionStatus = PolymarketResolutionStatus.RESOLVED,
            result = PolymarketPositionResult.WON,
            cashPnl = BigDecimal("-0.001"),
            realizedPnl = BigDecimal("0.001"),
        ).copy(
            avgPrice = BigDecimal("-0.10"),
            curPrice = BigDecimal("1.20"),
        )

        // Act
        val actual = requireNotNull(converter.convert(PolymarketPositionDetailsConverter.Input(position)).phaseTwo)

        // Assert
        assertThat(actual.currentValue.pnl).isEqualTo(
            TangemPriceChange.State(stringReference("0%"), TangemPriceChange.Direction.Neutral),
        )
        assertThat(actual.payout).isNull()
        assertThat(actual.realizedPnl).isNull()
        assertThat(actual.priceRange.bought).isEqualTo(
            PolymarketPositionDetailsUM.PriceMark(position = 0f, label = stringReference("0%")),
        )
        assertThat(actual.priceRange.now).isEqualTo(
            PolymarketPositionDetailsUM.PriceMark(position = 1f, label = stringReference("100%")),
        )
    }

    @Test
    fun `GIVEN negative pnl and non-positive payout profit WHEN converted THEN hides profit badge and keeps Down`() {
        // Arrange
        val position = createPolymarketPosition(
            cashPnl = BigDecimal("-87.50"),
            realizedPnl = BigDecimal("-5.00"),
        ).copy(
            percentPnl = BigDecimal("-10.94"),
            size = BigDecimal("100.00"),
            initialValue = BigDecimal("100.00"),
            avgPrice = BigDecimal("0.50001"),
            curPrice = BigDecimal("0.50004"),
        )

        // Act
        val actual = requireNotNull(converter.convert(PolymarketPositionDetailsConverter.Input(position)).phaseTwo)

        // Assert
        assertThat(actual.currentValue.pnl).isEqualTo(
            TangemPriceChange.State(
                value = resourceReference(R.string.common_crypto_fiat_format, wrappedList("10.94%", "$87.50")),
                direction = TangemPriceChange.Direction.Down,
            ),
        )
        assertThat(actual.payout).isEqualTo(
            PolymarketPositionDetailsUM.Payout(value = stringReference("$100.00"), profit = null),
        )
        assertThat(actual.realizedPnl).isEqualTo(
            TangemPriceChange.State(stringReference("-$5.00"), TangemPriceChange.Direction.Down),
        )
        assertThat(actual.priceRange.bought).isEqualTo(actual.priceRange.now)
        assertThat(actual.priceRange.now).isEqualTo(
            PolymarketPositionDetailsUM.PriceMark(position = 0.5f, label = stringReference("50%")),
        )
    }

    @Test
    fun `GIVEN half-cent cashPnl WHEN converted THEN phase two rounds consistently with unrealized pnl`() {
        // Arrange
        val position = createPolymarketPosition(cashPnl = BigDecimal("0.005")).copy(
            percentPnl = BigDecimal("0.05"),
            isRedeemable = true,
        )

        // Act
        val actual = requireNotNull(converter.convert(PolymarketPositionDetailsConverter.Input(position)).phaseTwo)

        // Assert
        assertThat(actual.currentValue.pnl).isEqualTo(
            TangemPriceChange.State(
                value = resourceReference(R.string.common_crypto_fiat_format, wrappedList("0.05%", "$0.01")),
                direction = TangemPriceChange.Direction.Up,
            ),
        )
        assertThat(actual.payout).isNull()
    }

    private fun provideTestModels() = listOf(
        StatusCase(PolymarketResolutionStatus.OPEN, null, R.string.prediction_positions_open, isTradable = true),
        StatusCase(
            PolymarketResolutionStatus.PENDING_RESOLUTION,
            Notice.Pending,
            R.string.prediction_positions_pending,
        ),
        StatusCase(PolymarketResolutionStatus.PROPOSED, Notice.Pending, R.string.prediction_positions_pending),
        StatusCase(PolymarketResolutionStatus.DISPUTED, Notice.Disputed, R.string.prediction_positions_disputed),
        StatusCase(PolymarketResolutionStatus.UNKNOWN, null, R.string.prediction_positions_pending),
        StatusCase(
            PolymarketResolutionStatus.RESOLVED,
            null,
            R.string.prediction_positions_unknown,
            expectedPriceChanges = "0¢ → 100¢",
        ),
        StatusCase(
            PolymarketResolutionStatus.RESOLVED,
            null,
            R.string.prediction_positions_unknown,
            result = PolymarketPositionResult.UNKNOWN,
            expectedPriceChanges = "0¢ → 100¢",
        ),
        StatusCase(
            PolymarketResolutionStatus.RESOLVED,
            null,
            R.string.prediction_positions_won,
            result = PolymarketPositionResult.WON,
            expectedPriceChanges = "0¢ → 100¢",
        ),
        StatusCase(
            PolymarketResolutionStatus.RESOLVED,
            null,
            R.string.prediction_positions_lost,
            result = PolymarketPositionResult.LOST,
            expectedPriceChanges = "0¢ → 100¢",
        ),
        StatusCase(
            PolymarketResolutionStatus.RESOLVED,
            null,
            R.string.prediction_positions_split,
            result = PolymarketPositionResult.SPLIT,
            expectedPriceChanges = "0¢ → 100¢",
        ),
    )

    data class StatusCase(
        val status: PolymarketResolutionStatus,
        val notice: Notice?,
        val label: Int,
        val isTradable: Boolean = false,
        val result: PolymarketPositionResult? = null,
        val expectedPriceChanges: String = "0.1¢ → 99.9¢",
    )
}