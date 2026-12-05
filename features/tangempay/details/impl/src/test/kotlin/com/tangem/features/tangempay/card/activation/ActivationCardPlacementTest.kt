package com.tangem.features.tangempay.card.activation

import com.google.common.truth.Truth.assertThat
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class ActivationCardPlacementTest {

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN available room WHEN placement resolved THEN card and below card follow it`(model: PlacementModel) {
        // Act
        val actual = resolveActivationCardPlacement(
            anchoredCardTop = ANCHORED_CARD_TOP,
            maxCardTop = model.maxCardTop,
            minCardTop = MIN_CARD_TOP,
            maxCardTopWithBelowCard = model.maxCardTopWithBelowCard,
        )

        // Assert
        assertThat(actual).isEqualTo(model.expected)
    }

    private fun provideTestModels() = listOf(
        PlacementModel(
            name = "no below card, keyboard closed -> card anchored",
            maxCardTop = 400,
            maxCardTopWithBelowCard = null,
            expected = ActivationCardPlacement(cardTop = ANCHORED_CARD_TOP, isBelowCardShown = false),
        ),
        PlacementModel(
            name = "below card fits with keyboard closed -> card anchored, below card shown",
            maxCardTop = 400,
            maxCardTopWithBelowCard = 200,
            expected = ActivationCardPlacement(cardTop = ANCHORED_CARD_TOP, isBelowCardShown = true),
        ),
        PlacementModel(
            name = "keyboard open, below card still fits -> card lifted, below card shown",
            maxCardTop = 80,
            maxCardTopWithBelowCard = -50,
            expected = ActivationCardPlacement(cardTop = -50, isBelowCardShown = true),
        ),
        PlacementModel(
            name = "keyboard open, below card does not fit -> card stays at the highest allowed top, below card hidden",
            maxCardTop = 40,
            maxCardTopWithBelowCard = -150,
            expected = ActivationCardPlacement(cardTop = MIN_CARD_TOP, isBelowCardShown = false),
        ),
        PlacementModel(
            name = "tiny screen, below card does not fit -> card follows the footer bound",
            maxCardTop = -200,
            maxCardTopWithBelowCard = -400,
            expected = ActivationCardPlacement(cardTop = -200, isBelowCardShown = false),
        ),
    )

    internal data class PlacementModel(
        val name: String,
        val maxCardTop: Int,
        val maxCardTopWithBelowCard: Int?,
        val expected: ActivationCardPlacement,
    ) {
        override fun toString(): String = name
    }

    private companion object {
        const val ANCHORED_CARD_TOP = 20
        const val MIN_CARD_TOP = -90
    }
}