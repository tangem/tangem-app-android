package com.tangem.feature.swap.model

import com.google.common.truth.Truth.assertThat
import com.tangem.domain.swap.models.PriceImpactWarning
import com.tangem.feature.swap.domain.models.ui.PriceImpact
import com.tangem.feature.swap.domain.models.ui.PriceImpact.AmountSignificance
import com.tangem.feature.swap.domain.models.ui.PriceImpact.Type
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import java.math.BigDecimal

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class PriceImpactFlagOffTest {

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN liquidity wording off WHEN resolving warning THEN same as before the toggle`(model: FlagOffModel) {
        // Arrange
        val priceImpact = PriceImpact(BigDecimal.ZERO, model.amountSignificance, model.type)

        // Act
        val warning = priceImpact.warningOrNull(isLiquidityWording = false)
        val isHighLoss = priceImpact.isHighLoss(isLiquidityWording = false)

        // Assert
        assertThat(warning).isEqualTo(model.expectedWarning)
        assertThat(isHighLoss).isEqualTo(model.type == Type.HIGH)
    }

    private fun provideTestModels(): List<FlagOffModel> = Type.entries.flatMap { type ->
        AmountSignificance.entries.map { significance ->
            FlagOffModel(type, significance, expectedWarning = legacyWarning(type, significance))
        }
    }

    private fun legacyWarning(type: Type, significance: AmountSignificance): PriceImpactWarning? = when {
        significance == AmountSignificance.LOW -> null
        type == Type.HIGH -> PriceImpactWarning.Severe.TRADE_TOO_LARGE
        type == Type.MEDIUM -> PriceImpactWarning.Moderate.HIGH_PRICE_IMPACT
        else -> null
    }

    data class FlagOffModel(
        val type: Type,
        val amountSignificance: AmountSignificance,
        val expectedWarning: PriceImpactWarning?,
    )
}