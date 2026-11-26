package com.tangem.feature.swap.model

import com.google.common.truth.Truth.assertThat
import com.tangem.feature.swap.domain.models.ui.PriceImpact
import com.tangem.feature.swap.domain.models.ui.PriceImpact.AmountSignificance
import com.tangem.feature.swap.domain.models.ui.PriceImpact.Type
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import java.math.BigDecimal

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class PriceImpactHighLossTest {

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN price impact WHEN checking high loss THEN red only where the wording keeps it`(model: HighLossModel) {
        // Arrange
        val priceImpact = PriceImpact(
            value = BigDecimal.ZERO,
            amountSignificance = model.amountSignificance,
            type = model.type,
        )

        // Act
        val actual = priceImpact.isHighLoss(isLiquidityWording = model.isLiquidityWording)

        // Assert
        assertThat(actual).isEqualTo(model.expected)
    }

    private fun provideTestModels() = listOf(
        HighLossModel(Type.HIGH, AmountSignificance.HIGH, isLiquidityWording = false, expected = true),
        HighLossModel(Type.HIGH, AmountSignificance.MEDIUM, isLiquidityWording = false, expected = true),
        HighLossModel(Type.HIGH, AmountSignificance.LOW, isLiquidityWording = false, expected = true),
        HighLossModel(Type.HIGH, AmountSignificance.HIGH, isLiquidityWording = true, expected = true),
        HighLossModel(Type.HIGH, AmountSignificance.MEDIUM, isLiquidityWording = true, expected = false),
        HighLossModel(Type.HIGH, AmountSignificance.LOW, isLiquidityWording = true, expected = false),
        HighLossModel(Type.MEDIUM, AmountSignificance.HIGH, isLiquidityWording = true, expected = false),
        HighLossModel(Type.MEDIUM, AmountSignificance.HIGH, isLiquidityWording = false, expected = false),
        HighLossModel(Type.LOW, AmountSignificance.HIGH, isLiquidityWording = false, expected = false),
    )

    data class HighLossModel(
        val type: Type,
        val amountSignificance: AmountSignificance,
        val isLiquidityWording: Boolean,
        val expected: Boolean,
    )
}