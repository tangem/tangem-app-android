package com.tangem.features.polymarket.impl.soccer.model

import com.google.common.truth.Truth.assertThat
import com.tangem.core.res.R
import com.tangem.core.ui.extensions.combinedReference
import com.tangem.core.ui.extensions.pluralReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.stringReference
import com.tangem.core.ui.extensions.wrappedList
import com.tangem.domain.polymarket.model.PolymarketSoccerCard
import com.tangem.domain.polymarket.model.PolymarketSoccerTab
import com.tangem.features.polymarket.impl.common.positions.PolymarketHeldOutcomes
import org.junit.jupiter.api.Test

internal class PolymarketSoccerMyBetsTest {
    @Test
    fun `GIVEN bets on several tabs WHEN converted THEN groups follow tab and card order`() {
        // Arrange
        val event = soccerEvent(emptyList()).copy(tabs = listOf(
            PolymarketSoccerTab(PolymarketSoccerTab.Key.GAME_LINES, listOf(twoWayCard(), soccerPickerCard())),
            PolymarketSoccerTab(PolymarketSoccerTab.Key.EXACT_SCORE, listOf(threeWayCard(PolymarketSoccerCard.Key.RESULT))),
        ))
        val held = PolymarketHeldOutcomes(confirming = setOf("middle-yes", "p2-left", "left-asset"))

        // Act
        val actual = PolymarketSoccerMyBets.convert(event, held)

        // Assert
        assertThat(actual?.groups?.map { it.id to it.bets.map { bet -> bet.assetId } }).containsExactly(
            "game_lines/moneyline" to listOf("left-asset"),
            "game_lines/spreads" to listOf("p2-left"),
            "exact_score/result" to listOf("middle-yes"),
        ).inOrder()
    }

    @Test
    fun `GIVEN the same asset on two cards WHEN converted THEN it is listed once under the first`() {
        // Arrange
        val event = soccerEvent(emptyList()).copy(tabs = listOf(
            PolymarketSoccerTab(PolymarketSoccerTab.Key.GAME_LINES, listOf(twoWayCard())),
            PolymarketSoccerTab(
                PolymarketSoccerTab.Key.FIRST_HALF,
                listOf(twoWayCard(PolymarketSoccerCard.Key.FIRST_HALF_MONEYLINE)),
            ),
        ))
        val held = PolymarketHeldOutcomes(confirming = setOf("left-asset"))

        // Act
        val actual = PolymarketSoccerMyBets.convert(event, held)

        // Assert
        assertThat(actual?.groups?.map { it.id to it.bets.map { bet -> bet.assetId } })
            .containsExactly("game_lines/moneyline" to listOf("left-asset"))
    }

    @Test
    fun `GIVEN a held outcome on a non-selected picker line WHEN converted THEN it is listed`() {
        // Arrange
        val event = soccerEvent(listOf(soccerPickerCard(defaultMarketId = "p2")))
        val held = PolymarketHeldOutcomes(confirming = setOf("p1-right"))

        // Act
        val actual = PolymarketSoccerMyBets.convert(event, held)

        // Assert
        assertThat(actual?.groups?.single()?.bets?.map { it.assetId }).containsExactly("p1-right")
    }

    @Test
    fun `GIVEN a bet on a first-half card WHEN converted THEN its title is prefixed with the tab title`() {
        // Arrange
        val event = soccerEvent(emptyList()).copy(tabs = listOf(
            PolymarketSoccerTab(
                PolymarketSoccerTab.Key.FIRST_HALF,
                listOf(twoWayCard(PolymarketSoccerCard.Key.FIRST_HALF_MONEYLINE)),
            ),
        ))
        val held = PolymarketHeldOutcomes(confirming = setOf("left-asset"))

        // Act
        val actual = PolymarketSoccerMyBets.convert(event, held)

        // Assert
        assertThat(actual?.groups?.single()?.title).isEqualTo(
            combinedReference(
                resourceReference(R.string.prediction_match_tab_first_half),
                stringReference(" · "),
                resourceReference(R.string.prediction_match_card_first_half_moneyline),
            ),
        )
    }

    @Test
    fun `GIVEN a bet on a game lines card WHEN converted THEN its title is the card title`() {
        // Arrange
        val event = soccerEvent(listOf(twoWayCard()))
        val held = PolymarketHeldOutcomes(confirming = setOf("left-asset"))

        // Act
        val actual = PolymarketSoccerMyBets.convert(event, held)

        // Assert
        assertThat(actual?.groups?.single()?.title)
            .isEqualTo(resourceReference(R.string.prediction_match_card_moneyline))
    }

    @Test
    fun `GIVEN a bet on a card without a title WHEN converted THEN the card is skipped`() {
        // Arrange
        val event = soccerEvent(listOf(
            soccerPickerCard(key = PolymarketSoccerCard.Key.TEAM_TOTALS, teamSide = null),
            twoWayCard(),
        ))
        val held = PolymarketHeldOutcomes(confirming = setOf("p2-left", "left-asset"))

        // Act
        val actual = PolymarketSoccerMyBets.convert(event, held)

        // Assert
        assertThat(actual?.groups?.map { it.id }).containsExactly("game_lines/moneyline")
    }

    @Test
    fun `GIVEN nothing held WHEN converted THEN there are no bets`() {
        // Arrange
        val event = soccerEvent(listOf(twoWayCard(), threeWayCard()))

        // Act
        val actual = PolymarketSoccerMyBets.convert(event, PolymarketHeldOutcomes())

        // Assert
        assertThat(actual).isNull()
    }

    @Test
    fun `GIVEN three bets WHEN converted THEN the button counts three and the sheet is closed`() {
        // Arrange
        val event = soccerEvent(emptyList()).copy(tabs = listOf(
            PolymarketSoccerTab(PolymarketSoccerTab.Key.GAME_LINES, listOf(twoWayCard())),
            PolymarketSoccerTab(PolymarketSoccerTab.Key.EXACT_SCORE, listOf(threeWayCard(PolymarketSoccerCard.Key.RESULT))),
        ))
        val held = PolymarketHeldOutcomes(confirming = setOf("left-asset", "right-asset", "middle-yes"))

        // Act
        val actual = PolymarketSoccerMyBets.convert(event, held)

        // Assert
        assertThat(actual?.buttonText)
            .isEqualTo(pluralReference(R.plurals.prediction_match_see_my_positions, 3, wrappedList(3)))
        assertThat(actual?.isSheetShown).isFalse()
    }
}