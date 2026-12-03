package com.tangem.features.polymarket.impl.soccer.ui

import com.google.common.truth.Truth.assertThat
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class PolymarketOutcomeWidthsTest {

    @Test
    fun `GIVEN no contents WHEN distribute THEN no widths`() {
        // Act
        val actual = PolymarketOutcomeWidths.distribute(available = 300, contentWidths = emptyList())

        // Assert
        assertThat(actual).isEmpty()
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN contents and available width WHEN distribute THEN widths follow the layout rule`(model: Model) {
        // Act
        val actual = PolymarketOutcomeWidths.distribute(
            available = model.available,
            contentWidths = model.contentWidths,
        )

        // Assert
        assertThat(actual).containsExactlyElementsIn(model.expected).inOrder()
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN non negative available width WHEN distribute THEN widths sum to available`(model: Model) {
        // Act
        val actual = PolymarketOutcomeWidths.distribute(
            available = model.available,
            contentWidths = model.contentWidths,
        )

        // Assert
        assertThat(actual.sum()).isEqualTo(model.available)
    }

    private fun provideTestModels() = listOf(
        Model(available = 301, contentWidths = listOf(50, 60, 70), expected = listOf(101, 100, 100)),
        Model(available = 300, contentWidths = listOf(100, 100, 100), expected = listOf(100, 100, 100)),
        Model(available = 330, contentWidths = listOf(115, 83, 70), expected = listOf(115, 108, 107)),
        Model(available = 100, contentWidths = listOf(50, 30, 20), expected = listOf(50, 30, 20)),
        Model(available = 100, contentWidths = listOf(80, 60, 40), expected = listOf(45, 33, 22)),
        Model(available = 0, contentWidths = listOf(10, 20), expected = listOf(0, 0)),
    )

    @Test
    fun `GIVEN negative available width WHEN distribute THEN every width is zero`() {
        // Act
        val actual = PolymarketOutcomeWidths.distribute(available = -5, contentWidths = listOf(10, 20, 30))

        // Assert
        assertThat(actual).containsExactly(0, 0, 0).inOrder()
    }

    data class Model(val available: Int, val contentWidths: List<Int>, val expected: List<Int>)
}