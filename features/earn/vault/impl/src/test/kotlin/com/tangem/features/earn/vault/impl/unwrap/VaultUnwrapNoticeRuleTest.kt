package com.tangem.features.earn.vault.impl.unwrap

import com.google.common.truth.Truth.assertThat
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import java.math.BigDecimal

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class VaultUnwrapNoticeRuleTest {

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN owed, cheapest fee and dismissal WHEN isShown THEN expected`(model: RuleModel) {
        // Act
        val actual = VaultUnwrapNoticeRule.isShown(
            owed = model.owed,
            cheapestFee = model.cheapestFee,
            dismissedOwed = model.dismissedOwed,
        )

        // Assert
        assertThat(actual).isEqualTo(model.expected)
    }

    private fun provideTestModels() = listOf(
        RuleModel(owed = "0.005", cheapestFee = "0.001", expected = true),
        RuleModel(owed = "0.001", cheapestFee = "0.001", expected = false),
        RuleModel(owed = "0.0005", cheapestFee = "0.001", expected = false),
        RuleModel(owed = "0.005", cheapestFee = null, expected = false),
        RuleModel(owed = "0.005", cheapestFee = "0.001", dismissedOwed = "0.005", expected = false),
        RuleModel(owed = "0.005", cheapestFee = "0.001", dismissedOwed = "0.006", expected = false),
        RuleModel(owed = "0.006", cheapestFee = "0.001", dismissedOwed = "0.005", expected = true),
    )

    data class RuleModel(
        val owed: BigDecimal,
        val cheapestFee: BigDecimal?,
        val dismissedOwed: BigDecimal?,
        val expected: Boolean,
    ) {
        constructor(
            owed: String,
            cheapestFee: String?,
            dismissedOwed: String? = null,
            expected: Boolean,
        ) : this(
            owed = BigDecimal(owed),
            cheapestFee = cheapestFee?.let(::BigDecimal),
            dismissedOwed = dismissedOwed?.let(::BigDecimal),
            expected = expected,
        )
    }
}