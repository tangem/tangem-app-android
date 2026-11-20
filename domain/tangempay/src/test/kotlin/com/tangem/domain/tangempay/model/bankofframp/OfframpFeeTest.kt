package com.tangem.domain.tangempay.model.bankofframp

import com.google.common.truth.Truth.assertThat
import com.tangem.domain.tangempay.model.FeeCalculationType
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.junit.jupiter.params.provider.MethodSource
import java.math.BigDecimal

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class OfframpFeeTest {

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN fee WHEN amountFor transfer amount THEN fee in money with its fixed part is returned`(model: AmountForModel) {
        // Arrange
        val fee = fee(calculationType = model.calculationType, feeAmount = model.feeAmount, fixed = model.fixedAmount)

        // Act
        val actual = fee.amountFor(BigDecimal(model.transferAmount))

        // Assert
        assertThat(actual).isEqualTo(BigDecimal(model.expected))
    }

    @ParameterizedTest
    @MethodSource("provideGrossModels")
    fun `GIVEN fee WHEN grossAmountFor THEN the smallest amount leaving the net amount after the fee`(
        model: GrossModel,
    ) {
        // Arrange
        val fee = fee(calculationType = model.calculationType, feeAmount = model.feeAmount, fixed = model.fixedAmount)

        // Act
        val actual = fee.grossAmountFor(BigDecimal(model.netAmount))

        // Assert
        assertThat(actual).isEqualTo(BigDecimal(model.expected))
        assertThat(fee.netAmountFor(actual)).isAtLeast(BigDecimal(model.netAmount))
        assertThat(fee.netAmountFor(actual - BigDecimal("0.01"))).isLessThan(BigDecimal(model.netAmount))
    }

    @ParameterizedTest
    @CsvSource("100, 3.00, 6.00", "150, 2.00, 5.00")
    fun `GIVEN percentage of 100 or more WHEN grossAmountFor THEN the fee is charged on the net amount alone`(
        percentage: String,
        netAmount: String,
        expected: String,
    ) {
        // Arrange
        val fee = fee(feeAmount = percentage)

        // Act
        val actual = fee.grossAmountFor(BigDecimal(netAmount))

        // Assert
        assertThat(actual).isEqualTo(BigDecimal(expected))
    }

    @ParameterizedTest
    @MethodSource("provideNetModels")
    fun `GIVEN fee WHEN netAmountFor gross amount THEN what is left after the fee`(model: NetModel) {
        // Arrange
        val fee = fee(calculationType = model.calculationType, feeAmount = model.feeAmount, fixed = model.fixedAmount)

        // Act
        val actual = fee.netAmountFor(BigDecimal(model.grossAmount))

        // Assert
        assertThat(actual).isEqualTo(BigDecimal(model.expected))
    }

    private fun fee(
        calculationType: FeeCalculationType = FeeCalculationType.PERCENTAGE,
        feeAmount: String = "1",
        fixed: String? = null,
    ) = OfframpFee(
        name = "SPEI",
        calculationType = calculationType,
        amount = BigDecimal(feeAmount),
        currency = "USD",
        description = null,
        fixedAmount = fixed?.let(::BigDecimal),
    )

    internal data class GrossModel(
        val calculationType: FeeCalculationType,
        val feeAmount: String,
        val netAmount: String,
        val expected: String,
        val fixedAmount: String? = null,
    )

    internal data class NetModel(
        val calculationType: FeeCalculationType,
        val feeAmount: String,
        val grossAmount: String,
        val expected: String,
        val fixedAmount: String? = null,
    )

    private fun provideGrossModels() = listOf(
        GrossModel(FeeCalculationType.FIXED, feeAmount = "14.00", netAmount = "100.00", expected = "114.00"),
        GrossModel(FeeCalculationType.PERCENTAGE, "1", netAmount = "3.00", expected = "3.54", fixedAmount = "0.50"),
        GrossModel(FeeCalculationType.PERCENTAGE, "1", netAmount = "2.96", expected = "3.49", fixedAmount = "0.50"),
        GrossModel(FeeCalculationType.PERCENTAGE, "1", netAmount = "2.965", expected = "3.51", fixedAmount = "0.50"),
        GrossModel(FeeCalculationType.PERCENTAGE, "1", netAmount = "100.00", expected = "101.52", fixedAmount = "0.50"),
        GrossModel(
            FeeCalculationType.PERCENTAGE,
            feeAmount = "1",
            netAmount = "1000.00",
            expected = "1010.61",
            fixedAmount = "0.50",
        ),
        GrossModel(FeeCalculationType.PERCENTAGE, "1", netAmount = "3.00", expected = "3.03"),
        GrossModel(FeeCalculationType.PERCENTAGE, "1", netAmount = "500.00", expected = "505.05"),
        GrossModel(FeeCalculationType.PERCENTAGE, "1", netAmount = "1000.00", expected = "1010.10"),
        GrossModel(FeeCalculationType.PERCENTAGE, "0", netAmount = "250.00", expected = "250.00"),
    )

    private fun provideNetModels() = listOf(
        NetModel(FeeCalculationType.FIXED, feeAmount = "14.00", grossAmount = "114.00", expected = "100.00"),
        NetModel(FeeCalculationType.PERCENTAGE, "1", grossAmount = "3.54", expected = "3.00", fixedAmount = "0.50"),
        NetModel(FeeCalculationType.PERCENTAGE, "1", grossAmount = "9.99", expected = "9.39", fixedAmount = "0.50"),
        NetModel(FeeCalculationType.PERCENTAGE, "1", grossAmount = "1010.10", expected = "1000.00"),
    )

    internal data class AmountForModel(
        val calculationType: FeeCalculationType,
        val feeAmount: String,
        val transferAmount: String,
        val expected: String,
        val fixedAmount: String? = null,
    )

    private fun provideTestModels() = listOf(
        AmountForModel(FeeCalculationType.FIXED, feeAmount = "1.50", transferAmount = "100", expected = "1.50"),
        AmountForModel(FeeCalculationType.FIXED, feeAmount = "15.00", transferAmount = "0", expected = "15.00"),
        AmountForModel(FeeCalculationType.PERCENTAGE, feeAmount = "1", transferAmount = "100", expected = "1.00"),
        AmountForModel(FeeCalculationType.PERCENTAGE, feeAmount = "1.5", transferAmount = "33.33", expected = "0.50"),
        AmountForModel(FeeCalculationType.PERCENTAGE, feeAmount = "1", transferAmount = "0.50", expected = "0.01"),
        AmountForModel(FeeCalculationType.PERCENTAGE, feeAmount = "1", transferAmount = "0.49", expected = "0.00"),
        AmountForModel(FeeCalculationType.PERCENTAGE, feeAmount = "0", transferAmount = "250", expected = "0.00"),
        AmountForModel(
            FeeCalculationType.PERCENTAGE,
            feeAmount = "1",
            transferAmount = "100",
            expected = "1.50",
            fixedAmount = "0.50",
        ),
        AmountForModel(
            FeeCalculationType.PERCENTAGE,
            feeAmount = "1",
            transferAmount = "33.33",
            expected = "0.83",
            fixedAmount = "0.50",
        ),
        AmountForModel(
            FeeCalculationType.FIXED,
            feeAmount = "14.00",
            transferAmount = "100",
            expected = "14.00",
            fixedAmount = "0.50",
        ),
    )
}