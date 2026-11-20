package com.tangem.features.tangempay.withdraw.bank.model

import com.google.common.truth.Truth.assertThat
import com.tangem.domain.tangempay.model.FeeCalculationType
import com.tangem.domain.tangempay.model.bankofframp.BankRail
import com.tangem.features.tangempay.withdraw.bank.offrampDestination
import com.tangem.features.tangempay.withdraw.bank.speiDestination
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource
import java.math.BigDecimal

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class BankWithdrawAmountsTest {

    @ParameterizedTest
    @MethodSource("provideRailTotalFeeModels")
    fun `GIVEN rail fee WHEN totalFee THEN the fee charged on top of the amount plus the network fee`(
        model: RailTotalFeeModel,
    ) {
        // Arrange
        val destination = offrampDestination(
            rail = model.rail,
            fee = model.railFee,
            calculationType = model.calculationType,
            fixedFeeAmount = model.fixedFeeAmount,
        )

        // Act
        val actual = destination.totalFee(amount = model.amount, networkFee = BigDecimal("0.03"))

        // Assert
        assertThat(actual).isEqualTo(model.expected)
    }

    @Test
    fun `GIVEN SPEI fee WHEN totalAmount THEN the amount with its fee and the network fee`() {
        // Arrange
        val destination = speiDestination()

        // Act
        val actual = destination.totalAmount(amount = BigDecimal("3.00"), networkFee = BigDecimal("0.01"))

        // Assert
        assertThat(actual).isEqualTo(BigDecimal("3.55"))
    }

    @ParameterizedTest
    @MethodSource("provideMaxAmountModels")
    fun `GIVEN balance WHEN maxAmountFor THEN the largest amount whose fees the balance covers`(model: MaxAmountModel) {
        // Arrange
        val destination = offrampDestination(
            fee = model.railFee,
            calculationType = model.calculationType,
            fixedFeeAmount = model.fixedFeeAmount,
        )

        // Act
        val actual = destination.maxAmountFor(balance = model.balance, networkFee = model.networkFee)

        // Assert
        assertThat(actual).isEqualTo(model.expected)
    }

    @ParameterizedTest
    @MethodSource("provideLimitModels")
    fun `GIVEN amount limit WHEN maxAmountWithin THEN the largest entered amount the rail keeps within it`(
        model: LimitModel,
    ) {
        // Arrange
        val destination = offrampDestination(
            rail = model.rail,
            fee = model.railFee,
            calculationType = model.calculationType,
            fixedFeeAmount = model.fixedFeeAmount,
        )

        // Act
        val actual = destination.maxAmountWithin(BigDecimal("10000.00"))

        // Assert
        assertThat(actual).isEqualTo(model.expected)
    }

    private fun provideLimitModels() = listOf(
        LimitModel(rail = BankRail.ACH, expected = BigDecimal("10000.00")),
        LimitModel(rail = BankRail.WIRE, expected = BigDecimal("10000.00")),
        LimitModel(
            rail = BankRail.SPEI,
            railFee = BigDecimal("1"),
            calculationType = FeeCalculationType.PERCENTAGE,
            fixedFeeAmount = BigDecimal("0.50"),
            expected = BigDecimal("9899.50"),
        ),
    )

    internal data class LimitModel(
        val rail: BankRail,
        val expected: BigDecimal,
        val railFee: BigDecimal = BigDecimal("1.00"),
        val calculationType: FeeCalculationType = FeeCalculationType.FIXED,
        val fixedFeeAmount: BigDecimal? = null,
    )

    private fun provideRailTotalFeeModels() = listOf(
        RailTotalFeeModel(rail = BankRail.ACH, expected = BigDecimal("1.03")),
        RailTotalFeeModel(rail = BankRail.WIRE, expected = BigDecimal("1.03")),
        RailTotalFeeModel(
            rail = BankRail.SPEI,
            railFee = BigDecimal("1"),
            calculationType = FeeCalculationType.PERCENTAGE,
            fixedFeeAmount = BigDecimal("0.50"),
            amount = BigDecimal("3.00"),
            expected = BigDecimal("0.57"),
        ),
        RailTotalFeeModel(
            rail = BankRail.SPEI,
            railFee = BigDecimal("1"),
            calculationType = FeeCalculationType.PERCENTAGE,
            amount = BigDecimal("1000.00"),
            expected = BigDecimal("10.13"),
        ),
    )

    internal data class RailTotalFeeModel(
        val rail: BankRail,
        val expected: BigDecimal,
        val railFee: BigDecimal = BigDecimal("1.00"),
        val calculationType: FeeCalculationType = FeeCalculationType.FIXED,
        val fixedFeeAmount: BigDecimal? = null,
        val amount: BigDecimal = BigDecimal("500.00"),
    )

    private fun provideMaxAmountModels() = listOf(
        MaxAmountModel(balance = BigDecimal("10.00"), expected = BigDecimal("8.99")),
        MaxAmountModel(
            balance = BigDecimal("10.00"),
            railFee = BigDecimal("1"),
            calculationType = FeeCalculationType.PERCENTAGE,
            fixedFeeAmount = BigDecimal("0.50"),
            expected = BigDecimal("9.39"),
        ),
        MaxAmountModel(
            balance = BigDecimal("1010.11"),
            railFee = BigDecimal("1"),
            calculationType = FeeCalculationType.PERCENTAGE,
            expected = BigDecimal("1000.00"),
        ),
        MaxAmountModel(
            balance = BigDecimal("7179.033527"),
            networkFee = BigDecimal("0.46"),
            railFee = BigDecimal("0.35"),
            calculationType = FeeCalculationType.PERCENTAGE,
            fixedFeeAmount = BigDecimal("0.10"),
            expected = BigDecimal("7153.35"),
        ),
        MaxAmountModel(balance = BigDecimal("0.30"), expected = BigDecimal("-0.71")),
    )

    internal data class MaxAmountModel(
        val balance: BigDecimal,
        val expected: BigDecimal,
        val networkFee: BigDecimal = BigDecimal("0.01"),
        val railFee: BigDecimal = BigDecimal("1.00"),
        val calculationType: FeeCalculationType = FeeCalculationType.FIXED,
        val fixedFeeAmount: BigDecimal? = null,
    )
}