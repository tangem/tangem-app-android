package com.tangem.features.swap.v2.impl.amount.entity

import com.google.common.truth.Truth.assertThat
import com.tangem.core.ui.extensions.TextReference
import com.tangem.domain.swap.models.PriceImpactWarning
import com.tangem.features.swap.v2.impl.amount.entity.PriceImpact.AmountSignificance
import com.tangem.features.swap.v2.impl.amount.entity.PriceImpact.Type
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class PriceImpactFlagOffTest {

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN liquidity wording off WHEN resolving warning THEN same as before the toggle`(model: FlagOffModel) {
        // Arrange
        val priceImpact = PriceImpact(
            value = TextReference.EMPTY,
            amountSignificance = model.amountSignificance,
            type = model.type,
        )

        // Act
        val warning = priceImpact.warningOrNull(isLiquidityWording = false)

        // Assert
        assertThat(warning).isEqualTo(model.expectedWarning)
        assertThat(priceImpact.isHighLoss).isEqualTo(model.type == Type.HIGH)
        assertThat(priceImpact.shouldDisableButton())
            .isEqualTo(model.type == Type.HIGH && model.amountSignificance == AmountSignificance.HIGH)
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