package com.tangem.features.polymarket.impl.common

import com.google.common.truth.Truth.assertThat
import com.tangem.core.res.R
import com.tangem.core.ui.extensions.combinedReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.stringReference
import com.tangem.domain.polymarket.model.PolymarketPositionId
import com.tangem.domain.polymarket.model.PolymarketSoccerCard
import com.tangem.features.polymarket.impl.createPolymarketMarket
import com.tangem.features.polymarket.impl.createPolymarketOutcome
import com.tangem.features.polymarket.impl.positions.model.createPolymarketPosition
import com.tangem.features.polymarket.impl.soccer.model.soccerEvent
import com.tangem.features.polymarket.impl.soccer.model.soccerPickerCard
import com.tangem.features.polymarket.impl.soccer.model.threeWayCard
import com.tangem.features.polymarket.impl.soccer.model.twoWayCard
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource
import java.math.BigDecimal

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class PolymarketOutcomePresentationTest {

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN outcome title and signed spread line WHEN formatted THEN appends line without duplicates`(
        model: SpreadLineModel,
    ) {
        // Act
        val actual = model.title.withSpreadLine(model.line)

        // Assert
        assertThat(actual).isEqualTo(model.expected)
    }

    @Test
    fun `GIVEN spreads card with underdog on left WHEN resolved THEN uses left accent and button label`() {
        // Arrange
        val match = soccerEvent(cards = listOf(spreadsCard()))

        // Act
        val left = match.resolveOutcomePresentation(marketId = "spread-1", assetId = "hul-asset")
        val right = match.resolveOutcomePresentation(marketId = "spread-1", assetId = "not-asset")

        // Assert
        assertThat(left).isEqualTo(
            PolymarketOutcomePresentation(
                title = stringReference("HUL +1.5"),
                accent = PolymarketOutcomeAccent.Info,
            ),
        )
        assertThat(right).isEqualTo(
            PolymarketOutcomePresentation(
                title = stringReference("NOT -1.5"),
                accent = PolymarketOutcomeAccent.Error,
            ),
        )
    }

    @Test
    fun `GIVEN spreads card with favorite on left WHEN full title requested THEN uses left accent and negative line`() {
        // Arrange
        val match = soccerEvent(cards = listOf(spreadsCard(leftLine = BigDecimal("-1.5"))))

        // Act
        val left = match.resolveOutcomePresentation(
            marketId = "spread-1",
            assetId = "hul-asset",
            useShortLabel = false,
        )
        val right = match.resolveOutcomePresentation(
            marketId = "spread-1",
            assetId = "not-asset",
            useShortLabel = false,
        )

        // Assert
        assertThat(left).isEqualTo(
            PolymarketOutcomePresentation(
                title = stringReference("Hull City AFC -1.5"),
                accent = PolymarketOutcomeAccent.Info,
            ),
        )
        assertThat(right).isEqualTo(
            PolymarketOutcomePresentation(
                title = stringReference("Nottingham Forest FC +1.5"),
                accent = PolymarketOutcomeAccent.Error,
            ),
        )
    }

    @Test
    fun `GIVEN spreads card with blank button label WHEN resolved THEN falls back to full title with line`() {
        // Arrange
        val match = soccerEvent(cards = listOf(spreadsCard(leftLabel = "")))

        // Act
        val left = match.resolveOutcomePresentation(marketId = "spread-1", assetId = "hul-asset")

        // Assert
        assertThat(left).isEqualTo(
            PolymarketOutcomePresentation(
                title = stringReference("Hull City AFC +1.5"),
                accent = PolymarketOutcomeAccent.Info,
            ),
        )
    }

    @Test
    fun `GIVEN two-way card WHEN resolved THEN overrides accent from button side without line`() {
        // Arrange
        val match = soccerEvent(cards = listOf(twoWayCard()))

        // Act
        val left = match.resolveOutcomePresentation(marketId = "moneyline", assetId = "left-asset")
        val right = match.resolveOutcomePresentation(marketId = "moneyline", assetId = "right-asset")

        // Assert
        assertThat(left).isEqualTo(PolymarketOutcomePresentation(title = null, accent = PolymarketOutcomeAccent.Info))
        assertThat(right).isEqualTo(PolymarketOutcomePresentation(title = null, accent = PolymarketOutcomeAccent.Error))
    }

    @Test
    fun `GIVEN three-way or totals cards WHEN resolved THEN returns null`() {
        // Arrange
        val moneyline = threeWayCard()
        val totals = soccerPickerCard(key = PolymarketSoccerCard.Key.TOTALS)
        val match = soccerEvent(cards = listOf(moneyline, totals))

        // Act
        val moneylineResult = match.resolveOutcomePresentation(marketId = "right", assetId = "right-yes")
        val totalsResult = match.resolveOutcomePresentation(marketId = "p1", assetId = "p1-left")

        // Assert
        assertThat(moneylineResult).isNull()
        assertThat(totalsResult).isNull()
    }

    @ParameterizedTest
    @MethodSource("matchPickModels")
    fun `GIVEN match card button WHEN match pick resolved THEN uses the card button title and side accent`(
        model: MatchPickModel,
    ) {
        // Arrange
        val match = soccerEvent(cards = listOf(model.card))

        // Act
        val actual = match.resolveMatchPick(marketId = model.marketId, assetId = model.assetId)

        // Assert
        assertThat(actual).isEqualTo(model.expected)
    }

    @Test
    fun `GIVEN match card button with blank label WHEN match pick resolved THEN title is null and accent kept`() {
        // Arrange
        val card = twoWayCard().let { card ->
            val content = card.content as PolymarketSoccerCard.Content.TwoWay
            card.copy(content = PolymarketSoccerCard.Content.TwoWay(content.buttons.map { it.copy(label = " ") }))
        }
        val match = soccerEvent(cards = listOf(card))

        // Act
        val actual = match.resolveMatchPick(marketId = "moneyline", assetId = "right-asset")

        // Assert
        assertThat(actual).isEqualTo(PolymarketOutcomePresentation(title = null, accent = PolymarketOutcomeAccent.Error))
    }

    @Test
    fun `GIVEN blank bet title WHEN match pick presentation built THEN title is null and accent kept`() {
        // Act
        val actual = matchPickPresentation(title = stringReference(""), accent = PolymarketOutcomeAccent.Info)

        // Assert
        assertThat(actual).isEqualTo(PolymarketOutcomePresentation(title = null, accent = PolymarketOutcomeAccent.Info))
    }

    @Test
    fun `GIVEN spreads position held under legacy asset id WHEN resolved THEN matches card button`() {
        // Arrange
        val match = soccerEvent(cards = listOf(spreadsCard(legacyLeftAssetId = "legacy-hul")))
        val position = createPolymarketPosition().copy(
            id = PolymarketPositionId(conditionId = "cond", assetId = "legacy-hul"),
            marketId = "spread-1",
            outcome = "Hull City AFC",
            outcomeIndex = 1,
        )

        // Act
        val actual = match.resolvePositionOutcomePresentation(position)

        // Assert
        assertThat(actual).isEqualTo(
            PolymarketOutcomePresentation(
                title = stringReference("Hull City AFC +1.5"),
                accent = PolymarketOutcomeAccent.Info,
            ),
        )
    }

    @Test
    fun `GIVEN spread market without match card WHEN resolved THEN appends line by outcome index`() {
        // Arrange
        val favorite = createPolymarketOutcome(assetId = "not-asset", title = "Nottingham Forest FC")
        val underdog = createPolymarketOutcome(assetId = "hul-asset", title = "Hull City AFC")
        val market = createPolymarketMarket(
            id = "spread-1",
            sportsMarketType = "spreads",
            outcomes = listOf(favorite, underdog),
        ).copy(line = BigDecimal("-1.5"))

        // Act
        val favoriteResult = market.spreadOutcomePresentation(favorite)
        val underdogResult = market.spreadOutcomePresentation(underdog)

        // Assert
        assertThat(favoriteResult).isEqualTo(PolymarketOutcomePresentation(title = stringReference("Nottingham Forest FC -1.5")))
        assertThat(underdogResult).isEqualTo(PolymarketOutcomePresentation(title = stringReference("Hull City AFC +1.5")))
    }

    @Test
    fun `GIVEN non-spread market with line WHEN resolved THEN returns null`() {
        // Arrange
        val over = createPolymarketOutcome(assetId = "over-asset", title = "Over")
        val market = createPolymarketMarket(
            id = "totals-1",
            sportsMarketType = "totals",
            outcomes = listOf(over),
        ).copy(line = BigDecimal("2.5"))

        // Act
        val actual = market.spreadOutcomePresentation(over)

        // Assert
        assertThat(actual).isNull()
    }

    private fun spreadsCard(
        leftLine: BigDecimal = BigDecimal("1.5"),
        legacyLeftAssetId: String? = null,
        leftLabel: String = "HUL +1.5",
    ): PolymarketSoccerCard {
        val market = createPolymarketMarket(
            id = "spread-1",
            eventId = "child-spreads",
            title = "Spread: Nottingham Forest FC (-1.5)",
            sportsMarketType = "spreads",
            outcomes = listOf(
                createPolymarketOutcome(assetId = "not-asset", title = "Nottingham Forest FC"),
                createPolymarketOutcome(
                    assetId = "hul-asset",
                    title = "Hull City AFC",
                    legacyAssetId = legacyLeftAssetId,
                ),
            ),
        ).copy(line = BigDecimal("-1.5"))
        return PolymarketSoccerCard(
            key = PolymarketSoccerCard.Key.SPREADS,
            sportsMarketType = "spreads",
            markets = listOf(market),
            content = PolymarketSoccerCard.Content.SidePicker(
                positions = listOf(
                    PolymarketSoccerCard.Position(
                        marketId = "spread-1",
                        pickerLabel = "1.5",
                        line = leftLine,
                        isDefault = true,
                        buttons = listOf(
                            PolymarketSoccerCard.Button(
                                side = PolymarketSoccerCard.ButtonSide.LEFT,
                                label = leftLabel,
                                marketId = "spread-1",
                                assetId = "hul-asset",
                            ),
                            PolymarketSoccerCard.Button(
                                side = PolymarketSoccerCard.ButtonSide.RIGHT,
                                label = "NOT -1.5",
                                marketId = "spread-1",
                                assetId = "not-asset",
                            ),
                        ),
                    ),
                ),
            ),
        )
    }

    private fun provideTestModels() = listOf(
        SpreadLineModel(title = "Hull City AFC", line = BigDecimal("1.5"), expected = "Hull City AFC +1.5"),
        SpreadLineModel(title = "Hull City AFC", line = BigDecimal("1.50"), expected = "Hull City AFC +1.5"),
        SpreadLineModel(
            title = "Nottingham Forest FC",
            line = BigDecimal("-1.5"),
            expected = "Nottingham Forest FC -1.5",
        ),
        SpreadLineModel(title = "Team A", line = BigDecimal("-2.0"), expected = "Team A -2"),
        SpreadLineModel(title = "Team A", line = BigDecimal("0.0"), expected = "Team A 0"),
        SpreadLineModel(title = "Hull City AFC +1.5", line = BigDecimal("1.5"), expected = "Hull City AFC +1.5"),
        SpreadLineModel(title = "", line = BigDecimal("1.5"), expected = "+1.5"),
    )

    private fun matchPickModels() = listOf(
        MatchPickModel(
            card = threeWayCard(),
            marketId = "left",
            assetId = "left-yes",
            expected = PolymarketOutcomePresentation(stringReference("HOM"), PolymarketOutcomeAccent.Info),
        ),
        MatchPickModel(
            card = threeWayCard(),
            marketId = "middle",
            assetId = "middle-yes",
            expected = PolymarketOutcomePresentation(
                resourceReference(R.string.prediction_sports_draw),
                PolymarketOutcomeAccent.Neutral,
            ),
        ),
        MatchPickModel(
            card = threeWayCard(),
            marketId = "right",
            assetId = "right-yes",
            expected = PolymarketOutcomePresentation(stringReference("AWY"), PolymarketOutcomeAccent.Error),
        ),
        MatchPickModel(
            card = threeWayCard(key = PolymarketSoccerCard.Key.FIRST_TO_SCORE),
            marketId = "middle",
            assetId = "middle-yes",
            expected = PolymarketOutcomePresentation(
                resourceReference(R.string.prediction_sports_neither),
                PolymarketOutcomeAccent.Neutral,
            ),
        ),
        MatchPickModel(card = threeWayCard(), marketId = "left", assetId = "left-no", expected = null),
        MatchPickModel(
            card = twoWayCard(),
            marketId = "moneyline",
            assetId = "left-asset",
            expected = PolymarketOutcomePresentation(stringReference("HOM"), PolymarketOutcomeAccent.Info),
        ),
        MatchPickModel(
            card = twoWayCard(),
            marketId = "moneyline",
            assetId = "right-asset",
            expected = PolymarketOutcomePresentation(stringReference("AWY"), PolymarketOutcomeAccent.Error),
        ),
        MatchPickModel(
            card = soccerPickerCard(key = PolymarketSoccerCard.Key.TOTALS),
            marketId = "p2",
            assetId = "p2-left",
            expected = PolymarketOutcomePresentation(
                combinedReference(resourceReference(R.string.prediction_match_over_short), stringReference(" 2.5")),
                PolymarketOutcomeAccent.Info,
            ),
        ),
        MatchPickModel(
            card = soccerPickerCard(key = PolymarketSoccerCard.Key.TOTALS),
            marketId = "p1",
            assetId = "p1-right",
            expected = PolymarketOutcomePresentation(
                combinedReference(resourceReference(R.string.prediction_match_under_short), stringReference(" 1.5")),
                PolymarketOutcomeAccent.Error,
            ),
        ),
        MatchPickModel(
            card = buttonsCard(PolymarketSoccerCard.Content::YesNo),
            marketId = "market",
            assetId = "yes-asset",
            expected = PolymarketOutcomePresentation(
                resourceReference(R.string.common_yes),
                PolymarketOutcomeAccent.Info,
            ),
        ),
        MatchPickModel(
            card = buttonsCard(PolymarketSoccerCard.Content::YesNo),
            marketId = "market",
            assetId = "no-asset",
            expected = PolymarketOutcomePresentation(
                resourceReference(R.string.common_no),
                PolymarketOutcomeAccent.Error,
            ),
        ),
        MatchPickModel(
            card = buttonsCard(PolymarketSoccerCard.Content::Rows),
            marketId = "market",
            assetId = "yes-asset",
            expected = PolymarketOutcomePresentation(
                resourceReference(R.string.common_yes),
                PolymarketOutcomeAccent.Info,
            ),
        ),
        MatchPickModel(
            card = spreadsCard(),
            marketId = "spread-1",
            assetId = "hul-asset",
            expected = PolymarketOutcomePresentation(stringReference("HUL +1.5"), PolymarketOutcomeAccent.Info),
        ),
    )

    private fun buttonsCard(
        content: (List<PolymarketSoccerCard.Button>) -> PolymarketSoccerCard.Content,
    ): PolymarketSoccerCard = PolymarketSoccerCard(
        key = PolymarketSoccerCard.Key.BOTH_TEAMS_TO_SCORE,
        sportsMarketType = "both_teams_to_score",
        markets = listOf(
            createPolymarketMarket(
                id = "market",
                outcomes = listOf(
                    createPolymarketOutcome(assetId = "yes-asset", title = "Yes"),
                    createPolymarketOutcome(assetId = "no-asset", title = "No"),
                ),
            ),
        ),
        content = content(
            listOf(
                PolymarketSoccerCard.Button(PolymarketSoccerCard.ButtonSide.YES, "Yes", "market", "yes-asset"),
                PolymarketSoccerCard.Button(PolymarketSoccerCard.ButtonSide.NO, "No", "market", "no-asset"),
            ),
        ),
    )

    data class MatchPickModel(
        val card: PolymarketSoccerCard,
        val marketId: String,
        val assetId: String,
        val expected: PolymarketOutcomePresentation?,
    )

    data class SpreadLineModel(val title: String, val line: BigDecimal, val expected: String)
}