package com.tangem.features.swap.v2.impl.common

import com.google.common.truth.Truth.assertThat
import com.tangem.blockchain.common.Amount
import com.tangem.blockchain.common.transaction.Fee
import com.tangem.domain.models.currency.CryptoCurrencyStatus
import com.tangem.domain.swap.models.SwapAmountType
import com.tangem.test.core.ProvideTestModels
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import java.math.BigDecimal

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class ConfirmDataFeeAdjustedFromAmountTest {

    private val fromStatus: CryptoCurrencyStatus = mockk(relaxed = true) {
        every { value.amount } returns BALANCE
        every { currency.decimals } returns DECIMALS
    }

    @ParameterizedTest
    @ProvideTestModels
    fun feeAdjustedFromAmount(model: FeeAdjustedFromAmountModel) {
        // Arrange
        val confirmData = confirmData(
            enteredFromAmount = BigDecimal(model.enteredAmount),
            feeValue = BigDecimal(model.fee),
            reduceAmountBy = BigDecimal(model.reduceAmountBy),
            amountType = model.amountType,
        )

        // Act
        val actual = confirmData.feeAdjustedFromAmount(isAmountSubtractAvailable = model.isSubtractAvailable)

        // Assert
        assertThat(actual?.stripTrailingZeros()).isEqualTo(model.expected?.let(::BigDecimal)?.stripTrailingZeros())
    }

    private fun provideTestModels() = listOf(
        FeeAdjustedFromAmountModel(
            name = "GIVEN amount fits beside the fee WHEN resolved THEN the entered amount",
            enteredAmount = "1.0",
            expected = "1.0",
        ),
        FeeAdjustedFromAmountModel(
            name = "GIVEN max entered WHEN resolved THEN exactly the balance minus the fee",
            enteredAmount = "1.5",
            expected = "1.49",
        ),
        FeeAdjustedFromAmountModel(
            name = "GIVEN amount just over what fits WHEN resolved THEN exactly the balance minus the fee",
            enteredAmount = "1.495",
            expected = "1.49",
        ),
        FeeAdjustedFromAmountModel(
            name = "GIVEN balance reduced by an amount WHEN resolved THEN that amount is left out too",
            enteredAmount = "1.4",
            reduceAmountBy = "0.1",
            expected = "1.39",
        ),
        FeeAdjustedFromAmountModel(
            name = "GIVEN an over-precise fee WHEN resolved THEN cut rounds down to the currency decimals",
            enteredAmount = "1.5",
            fee = "0.0100000000000000000001",
            expected = "1.489999999999999999",
        ),
        FeeAdjustedFromAmountModel(
            name = "GIVEN fee cannot come out of the amount WHEN resolved THEN the entered amount",
            enteredAmount = "1.5",
            isSubtractAvailable = false,
            expected = "1.5",
        ),
        FeeAdjustedFromAmountModel(
            name = "GIVEN to amount entered WHEN resolved THEN null",
            enteredAmount = "1.5",
            amountType = SwapAmountType.To,
            expected = null,
        ),
    )

    private fun confirmData(
        enteredFromAmount: BigDecimal,
        feeValue: BigDecimal,
        reduceAmountBy: BigDecimal,
        amountType: SwapAmountType,
    ) = ConfirmData(
        enteredFromAmount = enteredFromAmount,
        enteredToAmount = null,
        reduceAmountBy = reduceAmountBy,
        isIgnoreReduce = false,
        enteredDestination = null,
        enteredMemo = null,
        fee = Fee.Common(Amount(currencySymbol = "ETH", value = feeValue, decimals = 18)),
        feeError = null,
        fromCryptoCurrencyStatus = fromStatus,
        toCryptoCurrencyStatus = null,
        fromAccount = null,
        quote = null,
        rateType = null,
        amountType = amountType,
        priceImpact = null,
    )

    data class FeeAdjustedFromAmountModel(
        val name: String,
        val enteredAmount: String,
        val expected: String?,
        val fee: String = "0.01",
        val reduceAmountBy: String = "0",
        val isSubtractAvailable: Boolean = true,
        val amountType: SwapAmountType = SwapAmountType.From,
    ) {
        override fun toString() = name
    }

    private companion object {
        val BALANCE = BigDecimal("1.5")
        const val DECIMALS = 18
    }
}