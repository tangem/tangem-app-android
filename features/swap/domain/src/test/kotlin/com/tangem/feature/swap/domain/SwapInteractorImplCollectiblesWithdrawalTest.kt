package com.tangem.feature.swap.domain

import com.google.common.truth.Truth.assertThat
import com.tangem.domain.express.models.ExpressOperationType
import com.tangem.domain.models.account.Account
import com.tangem.domain.models.network.Network
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.swap.models.SwapCurrencyStatus
import com.tangem.feature.swap.domain.models.SwapAmount
import com.tangem.feature.swap.domain.models.domain.ExchangeProviderType
import com.tangem.feature.swap.domain.models.domain.SwapBalanceStatus
import com.tangem.feature.swap.domain.models.ui.SwapTransactionState
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import java.math.BigDecimal

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class SwapInteractorImplCollectiblesWithdrawalTest : SwapInteractorImplTestBase() {

    @BeforeEach
    fun setup() {
        every { amountFormatter.formatSwapAmountToUI(any(), any()) } returns FORMATTED_AMOUNT
    }

    @Test
    fun `GIVEN extra id on a network with memo WHEN onSwap CEX from collectibles vault THEN refused`() = runTest {
        // Arrange
        stubExchangeData(buildCexSwapData(txExtraId = EXTRA_ID))

        // Act
        val result = onSwapCexFromVault()

        // Assert
        assertThat(result).isEqualTo(SwapTransactionState.Error.UnknownError)
    }

    @Test
    fun `GIVEN no extra id WHEN onSwap CEX from collectibles vault THEN withdrawal data returned`() = runTest {
        // Arrange
        val exchangeData = buildCexSwapData(txExtraId = null)
        stubExchangeData(exchangeData)

        // Act
        val result = onSwapCexFromVault()

        // Assert
        assertThat(result).isEqualTo(
            SwapTransactionState.CollectiblesWithdrawalData(
                amount = SwapAmount(BigDecimal(AMOUNT), USDC_DECIMALS),
                swapData = exchangeData,
                fromAmount = FORMATTED_AMOUNT,
                toAmount = FORMATTED_AMOUNT,
            ),
        )
    }

    private suspend fun onSwapCexFromVault(): SwapTransactionState = sut.onSwap(
        fromSwapCurrencyStatus = vaultUsdcStatus(),
        toSwapCurrencyStatus = buildSwapCurrencyStatus(),
        swapProvider = buildSwapProvider(ExchangeProviderType.CEX),
        swapData = null,
        amountToSwap = AMOUNT,
        balanceStatus = SwapBalanceStatus.Sufficient,
        fee = null,
        expressOperationType = ExpressOperationType.SWAP,
        isTangemPayWithdrawal = false,
    )

    private fun vaultUsdcStatus(): SwapCurrencyStatus {
        val userWalletId = UserWalletId(stringValue = "deadbeef")
        val status = buildSwapCurrencyStatus(
            contractAddress = USDC_CONTRACT,
            isCoin = false,
            decimals = USDC_DECIMALS,
            userWalletId = userWalletId,
            transactionExtrasType = Network.TransactionExtrasType.MEMO,
        )
        return SwapCurrencyStatus(
            userWallet = mockk<UserWallet.Hot>(relaxed = true),
            status = status.status,
            account = Account.Collectibles(userWalletId),
        )
    }

    private companion object {
        const val AMOUNT = "10"
        const val USDC_CONTRACT = "0xUsdcContract"
        const val USDC_DECIMALS = 6
        const val EXTRA_ID = "123456"
        const val FORMATTED_AMOUNT = "10 USDC"
    }
}