package com.tangem.feature.swap

import com.google.common.truth.Truth.assertThat
import com.tangem.core.ui.extensions.stringReference
import com.tangem.domain.appcurrency.model.AppCurrency
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.swap.models.SwapCurrencyStatus
import com.tangem.feature.swap.domain.models.ui.SwapState
import com.tangem.feature.swap.models.SwapCardState
import com.tangem.feature.swap.models.SwapStateHolder
import com.tangem.feature.swap.models.TransactionCardType
import com.tangem.feature.swap.ui.StateBuilder
import com.tangem.feature.swap.ui.readOnlyAmount
import com.tangem.utils.Provider
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.Test
import java.math.BigDecimal

internal class StateBuilderPreQuoteBalanceCheckTest {

    private val coldWallet: UserWallet.Cold = mockk(relaxed = true) {
        every { walletId } returns UserWalletId("aabbccdd")
    }
    private val emptyAmountState = SwapState.EmptyAmountState(zeroAmountEquivalent = stringReference("$0.00"))

    private val sut = StateBuilder(
        actions = mockk(relaxed = true),
        isBalanceHiddenProvider = Provider { false },
        appCurrencyProvider = Provider { AppCurrency.Default },
        isAccountsModeProvider = Provider { false },
        isEvmGaslessFeeSupportedForNetwork = mockk(),
        isSourceAmountBeforeReceiveTokenEnabled = true,
    )

    @Test
    fun `GIVEN amount above balance before TO WHEN balance grows above it THEN insufficient funds error cleared`() {
        // Arrange
        val fromStatus = fromStatusWithBalance(BigDecimal("100"))
        val withError = enterAmount(readyStateWithoutReceiveToken(fromStatus), fromStatus, amount = "150")
        val refreshedFromStatus = fromStatusWithBalance(BigDecimal("200"))

        // Act
        val result = sut.updateCurrencyBalanceStatus(
            uiState = withError,
            fromSwapCurrencyStatus = refreshedFromStatus,
            toSwapCurrencyStatus = null,
            emptyAmountState = emptyAmountState,
        )

        // Assert
        assertThat(withError.sendInputError).isEqualTo(TransactionCardType.InputError.InsufficientFunds)
        assertThat(result.sendInputError).isEqualTo(TransactionCardType.InputError.Empty)
    }

    @Test
    fun `GIVEN amount below balance before TO WHEN balance drops below it THEN insufficient funds error shown`() {
        // Arrange
        val fromStatus = fromStatusWithBalance(BigDecimal("200"))
        val noError = enterAmount(readyStateWithoutReceiveToken(fromStatus), fromStatus, amount = "150")
        val refreshedFromStatus = fromStatusWithBalance(BigDecimal("100"))

        // Act
        val result = sut.updateCurrencyBalanceStatus(
            uiState = noError,
            fromSwapCurrencyStatus = refreshedFromStatus,
            toSwapCurrencyStatus = null,
            emptyAmountState = emptyAmountState,
        )

        // Assert
        assertThat(noError.sendInputError).isEqualTo(TransactionCardType.InputError.Empty)
        assertThat(result.sendInputError).isEqualTo(TransactionCardType.InputError.InsufficientFunds)
    }

    @Test
    fun `GIVEN below-minimum amount WHEN currency status refreshes THEN the minimum error stays`() {
        // Arrange
        val fromStatus = fromStatusWithBalance(BigDecimal("100"))
        val belowMinimum = sut.updateSwapAmount(
            uiState = readyStateWithoutReceiveToken(fromStatus),
            amountRaw = "5",
            fieldValue = "5",
            isFiatValue = false,
            fromSwapCurrencyStatus = fromStatus,
            minTxAmount = BigDecimal.TEN,
            isPastedAmount = false,
        )

        // Act
        val result = sut.updateCurrencyBalanceStatus(
            uiState = belowMinimum,
            fromSwapCurrencyStatus = fromStatus,
            toSwapCurrencyStatus = null,
            emptyAmountState = emptyAmountState,
        )

        // Assert
        assertThat(belowMinimum.sendInputError).isEqualTo(TransactionCardType.InputError.WrongAmount)
        assertThat(result.sendInputError).isEqualTo(TransactionCardType.InputError.WrongAmount)
        assertThat(result.sendInput.accountTitleUM).isEqualTo(belowMinimum.sendInput.accountTitleUM)
    }

    @Test
    fun `GIVEN fiat entry WHEN the pair is blocked THEN the retained field displays its currency`() {
        // Arrange
        val from = fromStatusWithBalance(BigDecimal.TEN)
        every { from.status.value.fiatRate } returns BigDecimal.TEN
        val entered = sut.updateSwapAmount(
            uiState = readyStateWithoutReceiveToken(from),
            amountRaw = "2",
            fieldValue = "20",
            isFiatValue = true,
            fromSwapCurrencyStatus = from,
            minTxAmount = null,
            isPastedAmount = false,
        )

        // Act
        val blocked = sut.createSwapNotSupportedState(entered, from, from).sendCardData as SwapCardState.SwapCardData

        // Assert
        assertThat(blocked.readOnlyAmount()).contains(AppCurrency.Default.symbol)
        assertThat(blocked.readOnlyAmount()).contains("20")
        assertThat(blocked.amountField?.value).isEqualTo("20")
    }

    private fun readyStateWithoutReceiveToken(fromStatus: SwapCurrencyStatus): SwapStateHolder =
        sut.createInitialReadyState(
            uiStateHolder = sut.createInitialLoadingState(),
            emptyAmountState = emptyAmountState,
            fromSwapCurrencyStatus = fromStatus,
            toSwapCurrencyStatus = null,
        )

    private fun enterAmount(state: SwapStateHolder, fromStatus: SwapCurrencyStatus, amount: String) =
        sut.updateSwapAmount(
            uiState = state,
            amountRaw = amount,
            fieldValue = amount,
            isFiatValue = false,
            fromSwapCurrencyStatus = fromStatus,
            minTxAmount = null,
            isPastedAmount = false,
        )

    private fun fromStatusWithBalance(balance: BigDecimal): SwapCurrencyStatus {
        val status = buildSwapCurrencyStatus(coldWallet)
        every { status.status.value.amount } returns balance
        return status
    }

    private val SwapStateHolder.sendInput: TransactionCardType.Inputtable
        get() = (sendCardData as SwapCardState.SwapCardData).type as TransactionCardType.Inputtable

    private val SwapStateHolder.sendInputError: TransactionCardType.InputError
        get() = sendInput.inputError
}