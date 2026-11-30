package com.tangem.features.polymarket.impl.soccer.model

import com.google.common.truth.Truth.assertThat
import com.tangem.domain.polymarket.model.PolymarketSoccerCard
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource

internal class PolymarketMatchTitlesTest {

    @ParameterizedTest
    @EnumSource(PolymarketSoccerCard.Key::class)
    fun `GIVEN any card key WHEN titled with a team THEN a title exists`(key: PolymarketSoccerCard.Key) {
        // Act
        val actual = PolymarketMatchTitles.card(key, teamName = "Bears")

        // Assert
        assertThat(actual).isNotNull()
    }

    @ParameterizedTest
    @EnumSource(PolymarketSoccerCard.Key::class)
    fun `GIVEN any card key WHEN titled without a team THEN only team-scoped cards lack a title`(
        key: PolymarketSoccerCard.Key,
    ) {
        // Act
        val actual = PolymarketMatchTitles.card(key, teamName = null)

        // Assert
        assertThat(actual == null).isEqualTo(key.isTeamScoped)
    }
}