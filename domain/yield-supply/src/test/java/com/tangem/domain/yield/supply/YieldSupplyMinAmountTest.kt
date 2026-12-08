package com.tangem.domain.yield.supply

import com.google.common.truth.Truth.assertThat
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import java.math.BigDecimal

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class YieldSupplyMinAmountTest {

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN fee and decimals WHEN yieldSupplyMinAmount THEN fee with buffer over the max fee share`(
        model: MinAmountModel,
    ) {
        // Act
        val actual = yieldSupplyMinAmount(fee = model.fee, decimals = model.decimals)

        // Assert
        assertThat(actual.toPlainString()).isEqualTo(model.expected)
    }

    private fun provideTestModels() = listOf(
        MinAmountModel(fee = BigDecimal("0.001"), decimals = 18, expected = "0.03125"),
        MinAmountModel(fee = BigDecimal("0.0010"), decimals = 18, expected = "0.03125"),
        MinAmountModel(fee = BigDecimal("1"), decimals = 0, expected = "31"),
        MinAmountModel(fee = BigDecimal("0.00016"), decimals = 2, expected = "0.01"),
        MinAmountModel(fee = BigDecimal("0.000032"), decimals = 2, expected = "0"),
        MinAmountModel(fee = BigDecimal("0.0123456"), decimals = 6, expected = "0.3858"),
        MinAmountModel(fee = BigDecimal.ZERO, decimals = 18, expected = "0"),
    )

    data class MinAmountModel(val fee: BigDecimal, val decimals: Int, val expected: String)
}