package com.tangem.features.tangempay.withdraw.bank.amount.model

import com.google.common.truth.Truth.assertThat
import com.tangem.features.tangempay.withdraw.bank.amount.model.BankWithdrawAmountValidator.Result
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import java.math.BigDecimal

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class BankWithdrawAmountValidatorTest {

    private val minAmount = BigDecimal("1.00")
    private val maxAmount = BigDecimal("10000.00")

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN amount balance and fee WHEN validate THEN expected result`(model: ValidateModel) {
        // Act
        val actual = BankWithdrawAmountValidator.validate(
            amount = model.amount,
            minAmount = minAmount,
            maxAmount = maxAmount,
            balance = model.balance,
            fee = model.fee,
        )

        // Assert
        assertThat(actual).isEqualTo(model.expected)
    }

    @ParameterizedTest
    @CsvSource("0.50, -0.50", "1, 0")
    fun `GIVEN balance not covering fees WHEN maxInputAmount THEN whole balance`(
        balance: BigDecimal,
        balanceAfterFees: BigDecimal,
    ) {
        // Act
        val actual = BankWithdrawAmountValidator.maxInputAmount(
            maxAmount = maxAmount,
            balance = balance,
            balanceAfterFees = balanceAfterFees,
        )

        // Assert
        assertThat(actual).isEqualTo(balance)
    }

    @ParameterizedTest
    @CsvSource("9.99, OutOfRange", "10, Valid", "15000, Valid", "19999, Valid", "20000, NotEnoughFunds")
    fun `GIVEN a minimum without a maximum WHEN validate THEN only the minimum and the balance bound it`(
        amount: BigDecimal,
        expected: String,
    ) {
        // Act
        val actual = BankWithdrawAmountValidator.validate(
            amount = amount,
            minAmount = BigDecimal("10"),
            maxAmount = null,
            balance = BigDecimal("20000"),
            fee = BigDecimal("1"),
        )

        // Assert
        assertThat(actual.toString()).isEqualTo(expected)
    }

    @Test
    fun `GIVEN no maximum WHEN maxInputAmount THEN balance after fees uncapped`() {
        // Act
        val actual = BankWithdrawAmountValidator.maxInputAmount(
            maxAmount = null,
            balance = BigDecimal("20000"),
            balanceAfterFees = BigDecimal("19999"),
        )

        // Assert
        assertThat(actual).isEqualTo(BigDecimal("19999"))
    }

    @Test
    fun `GIVEN balance after fees within limit WHEN maxInputAmount THEN balance after fees`() {
        // Act
        val actual = BankWithdrawAmountValidator.maxInputAmount(
            maxAmount = maxAmount,
            balance = BigDecimal("2325.55"),
            balanceAfterFees = BigDecimal("2324.55"),
        )

        // Assert
        assertThat(actual).isEqualTo(BigDecimal("2324.55"))
    }

    @Test
    fun `GIVEN balance after fees above limit WHEN maxInputAmount THEN limit`() {
        // Act
        val actual = BankWithdrawAmountValidator.maxInputAmount(
            maxAmount = maxAmount,
            balance = BigDecimal("20000"),
            balanceAfterFees = BigDecimal("19999"),
        )

        // Assert
        assertThat(actual).isEqualTo(maxAmount)
    }

    data class ValidateModel(
        val amount: BigDecimal?,
        val balance: BigDecimal = BigDecimal("2325.55"),
        val fee: BigDecimal = BigDecimal("1"),
        val expected: Result,
    )

    private fun provideTestModels() = listOf(
        ValidateModel(amount = null, expected = Result.Empty),
        ValidateModel(amount = BigDecimal("0"), expected = Result.Empty),
        ValidateModel(amount = BigDecimal("0.5"), expected = Result.OutOfRange),
        ValidateModel(amount = BigDecimal("0.5"), balance = BigDecimal("0.3"), expected = Result.OutOfRange),
        ValidateModel(amount = BigDecimal("1"), expected = Result.Valid),
        ValidateModel(amount = BigDecimal("2324.55"), expected = Result.Valid),
        ValidateModel(amount = BigDecimal("2325"), expected = Result.NotEnoughFunds),
        ValidateModel(amount = BigDecimal("500"), balance = BigDecimal("100"), expected = Result.NotEnoughFunds),
        ValidateModel(amount = BigDecimal("10000"), balance = BigDecimal("20000"), expected = Result.Valid),
        ValidateModel(amount = BigDecimal("10000"), balance = BigDecimal("10000"), expected = Result.NotEnoughFunds),
        ValidateModel(amount = BigDecimal("10000.01"), balance = BigDecimal("20000"), expected = Result.OutOfRange),
        ValidateModel(amount = BigDecimal("10001"), expected = Result.OutOfRange),
        ValidateModel(amount = BigDecimal("100015"), expected = Result.OutOfRange),
    )
}