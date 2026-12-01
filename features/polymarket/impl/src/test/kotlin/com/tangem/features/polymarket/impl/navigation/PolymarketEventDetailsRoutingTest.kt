package com.tangem.features.polymarket.impl.navigation

import com.google.common.truth.Truth.assertThat
import com.tangem.domain.polymarket.model.PolymarketMatchSport
import com.tangem.domain.polymarket.model.PolymarketTeam
import com.tangem.features.polymarket.api.PolymarketFeatureToggles
import com.tangem.features.polymarket.impl.createPolymarketEvent
import com.tangem.features.polymarket.impl.createSoccerMatchTeams
import com.tangem.test.core.ProvideTestModels
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class PolymarketEventDetailsRoutingTest {

    private val toggles: PolymarketFeatureToggles = mockk()

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN event type and teams WHEN kind read THEN only a supported sport with two teams is a match`(
        model: KindModel,
    ) {
        // Arrange
        val event = createPolymarketEvent().copy(eventType = model.eventType, teams = model.teams)

        // Act
        val actual = event.kind

        // Assert
        assertThat(actual).isEqualTo(model.expected)
    }

    @ParameterizedTest
    @MethodSource("provideToggleModels")
    fun `GIVEN toggles WHEN match screen checked THEN each sport follows its own toggle`(model: ToggleModel) {
        // Arrange
        every { toggles.isPolymarketSoccerMatchEnabled } returns model.isSoccerOn
        every { toggles.isPolymarketAmericanFootballMatchEnabled } returns model.isFootballOn

        // Act
        val actual = toggles.isMatchScreenEnabled(model.sport)

        // Assert
        assertThat(actual).isEqualTo(model.expected)
    }

    private fun provideTestModels() = listOf(
        KindModel("soccer", createSoccerMatchTeams(), PolymarketEventKind.Match(PolymarketMatchSport.SOCCER)),
        KindModel(
            "american_football",
            createSoccerMatchTeams(),
            PolymarketEventKind.Match(PolymarketMatchSport.AMERICAN_FOOTBALL),
        ),
        KindModel("soccer", null, PolymarketEventKind.Event),
        KindModel("soccer", emptyList(), PolymarketEventKind.Event),
        KindModel("american_football", createSoccerMatchTeams().take(1), PolymarketEventKind.Event),
        KindModel("hockey", createSoccerMatchTeams(), PolymarketEventKind.Event),
        KindModel(null, createSoccerMatchTeams(), PolymarketEventKind.Event),
    )

    private fun provideToggleModels() = listOf(
        ToggleModel(PolymarketMatchSport.SOCCER, isSoccerOn = true, isFootballOn = false, expected = true),
        ToggleModel(PolymarketMatchSport.SOCCER, isSoccerOn = false, isFootballOn = true, expected = false),
        ToggleModel(PolymarketMatchSport.AMERICAN_FOOTBALL, isSoccerOn = false, isFootballOn = true, expected = true),
        ToggleModel(PolymarketMatchSport.AMERICAN_FOOTBALL, isSoccerOn = true, isFootballOn = false, expected = false),
    )

    data class KindModel(val eventType: String?, val teams: List<PolymarketTeam>?, val expected: PolymarketEventKind)

    data class ToggleModel(
        val sport: PolymarketMatchSport,
        val isSoccerOn: Boolean,
        val isFootballOn: Boolean,
        val expected: Boolean,
    )
}