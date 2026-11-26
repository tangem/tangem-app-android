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
import com.tangem.utils.Provider
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.Test
import java.math.BigDecimal

internal class StateBuilderSourceAmountToggleTest {

    private val coldWallet: UserWallet.Cold = mockk(relaxed = true) {
        every { walletId } returns UserWalletId("aabbccdd")
    }
    private val emptyAmountState = SwapState.EmptyAmountState(zeroAmountEquivalent = stringReference("$0.00"))

    @Test
    fun `GIVEN toggle off WHEN TO not chosen THEN amount input disabled and receive card not fully clickable`() {
        // Arrange
        val sut = stateBuilder(isEnabled = false)

        // Act
        val loading = sut.createInitialLoadingState()
        val ready = sut.createInitialReadyState(
            uiStateHolder = loading,
            emptyAmountState = emptyAmountState,
            fromSwapCurrencyStatus = fromStatusWithBalance(BigDecimal.TEN),
            toSwapCurrencyStatus = null,
        )

        // Assert
        assertThat(loading.isReceiveCardFullyClickable).isFalse()
        assertThat(ready.sendInput.isEnabled).isFalse()
    }

    @Test
    fun `GIVEN toggle on WHEN TO not chosen THEN amount input enabled and receive card fully clickable`() {
        // Arrange
        val sut = stateBuilder(isEnabled = true)

        // Act
        val loading = sut.createInitialLoadingState()
        val ready = sut.createInitialReadyState(
            uiStateHolder = loading,
            emptyAmountState = emptyAmountState,
            fromSwapCurrencyStatus = fromStatusWithBalance(BigDecimal.TEN),
            toSwapCurrencyStatus = null,
        )

        // Assert
        assertThat(loading.isReceiveCardFullyClickable).isTrue()
        assertThat(ready.sendInput.isEnabled).isTrue()
    }

    @Test
    fun `GIVEN toggle off WHEN amount above balance entered THEN no insufficient funds error before quote`() {
        // Arrange
        val sut = stateBuilder(isEnabled = false)
        val from = fromStatusWithBalance(BigDecimal("100"))
        val ready = sut.createInitialReadyState(
            uiStateHolder = sut.createInitialLoadingState(),
            emptyAmountState = emptyAmountState,
            fromSwapCurrencyStatus = from,
            toSwapCurrencyStatus = from,
        )

        // Act
        val result = sut.updateSwapAmount(
            uiState = ready,
            amountRaw = "150",
            fieldValue = "150",
            isFiatValue = false,
            fromSwapCurrencyStatus = from,
            minTxAmount = null,
            isPastedAmount = false,
        )

        // Assert
        assertThat(result.sendInput.inputError).isEqualTo(TransactionCardType.InputError.Empty)
    }

    @Test
    fun `GIVEN toggle on WHEN amount above balance entered THEN insufficient funds error before quote`() {
        // Arrange
        val sut = stateBuilder(isEnabled = true)
        val from = fromStatusWithBalance(BigDecimal("100"))
        val ready = sut.createInitialReadyState(
            uiStateHolder = sut.createInitialLoadingState(),
            emptyAmountState = emptyAmountState,
            fromSwapCurrencyStatus = from,
            toSwapCurrencyStatus = null,
        )

        // Act
        val result = sut.updateSwapAmount(
            uiState = ready,
            amountRaw = "150",
            fieldValue = "150",
            isFiatValue = false,
            fromSwapCurrencyStatus = from,
            minTxAmount = null,
            isPastedAmount = false,
        )

        // Assert
        assertThat(result.sendInput.inputError).isEqualTo(TransactionCardType.InputError.InsufficientFunds)
    }

    private fun stateBuilder(isEnabled: Boolean) = StateBuilder(
        actions = mockk(relaxed = true),
        isBalanceHiddenProvider = Provider { false },
        appCurrencyProvider = Provider { AppCurrency.Default },
        isAccountsModeProvider = Provider { false },
        isEvmGaslessFeeSupportedForNetwork = mockk(),
        isSourceAmountBeforeReceiveTokenEnabled = isEnabled,
    )

    private fun fromStatusWithBalance(balance: BigDecimal): SwapCurrencyStatus {
        val status = buildSwapCurrencyStatus(coldWallet)
        every { status.status.value.amount } returns balance
        return status
    }

    private val SwapStateHolder.sendInput: TransactionCardType.Inputtable
        get() = (sendCardData as SwapCardState.SwapCardData).type as TransactionCardType.Inputtable
}