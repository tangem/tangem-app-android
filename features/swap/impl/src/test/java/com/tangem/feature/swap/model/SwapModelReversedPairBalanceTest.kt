package com.tangem.feature.swap.model

import arrow.core.Either
import com.google.common.truth.Truth.assertThat
import com.tangem.domain.account.status.model.AccountCryptoCurrencyStatus
import com.tangem.domain.express.models.ExpressError
import com.tangem.domain.models.account.Account
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.currency.CryptoCurrencyStatus
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.swap.models.SwapCurrencyStatus
import com.tangem.feature.swap.buildSwapCurrencyStatus
import com.tangem.feature.swap.models.SwapButton
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.math.BigDecimal

@OptIn(ExperimentalCoroutinesApi::class)
internal class SwapModelReversedPairBalanceTest : SwapModelTestBase() {

    private val wallet: UserWallet = mockk(relaxed = true) { every { walletId } returns userWalletId }
    private val usdt = swapCurrencyStatus(id = "usdt", amount = "4.48")
    private val usdc = swapCurrencyStatus(id = "usdc", amount = "16.39")
    private val usdtStatuses = MutableStateFlow(usdt.status)
    private val usdcStatuses = MutableStateFlow(usdc.status)

    @BeforeEach
    fun setUp() {
        setUpBase()
        coEvery {
            getFeePaidCryptoCurrencyStatusSyncUseCase(userWalletId = any(), cryptoCurrencyStatus = any())
        } returns Either.Right(null)
        coEvery { getMinimumTransactionAmountSyncUseCase(any(), any()) } returns Either.Right(null)
        every { swapTransferInteractor.shouldTransferInsteadOfSwap(any(), any()) } returns false
        coEvery { initialCurrenciesResolver.invoke(any(), any(), any(), any(), any()) } returns (usdt to usdc)
        coEvery {
            swapInteractor.getPair(fromSwapCurrencyStatus = any(), toSwapCurrencyStatus = any(), filterProviderTypes = any())
        } returns Either.Left(ExpressError.UnknownError())
        every { getAccountCurrencyStatusUseCase(userWalletId = userWalletId, currency = usdt.currency) } returns
            usdtStatuses.toAccountStatuses()
        every { getAccountCurrencyStatusUseCase(userWalletId = userWalletId, currency = usdc.currency) } returns
            usdcStatuses.toAccountStatuses()
    }

    @Test
    fun `GIVEN reversed pair WHEN source balance changes THEN source updated and destination kept`() = runTest {
        // Arrange
        val model = createReversedModel()
        val spentUsdc = statusWithAmount(usdc.currency, amount = "5.89")

        // Act
        usdcStatuses.value = spentUsdc
        advanceUntilIdle()

        // Assert
        assertThat(model.dataState.fromSwapCurrencyStatus?.status).isEqualTo(spentUsdc)
        assertThat(model.dataState.toSwapCurrencyStatus?.currency).isEqualTo(usdt.currency)
        model.onDestroy()
    }

    @Test
    fun `GIVEN pair without destination reversed WHEN former source balance changes THEN source stays empty`() =
        runTest {
            // Arrange
            coEvery { initialCurrenciesResolver.invoke(any(), any(), any(), any(), any()) } returns (usdc to null)
            val model = createReversedModel()
            val spentUsdc = statusWithAmount(usdc.currency, amount = "5.89")

            // Act
            usdcStatuses.value = spentUsdc
            advanceUntilIdle()

            // Assert
            assertThat(model.dataState.fromSwapCurrencyStatus).isNull()
            assertThat(model.dataState.toSwapCurrencyStatus?.status).isEqualTo(spentUsdc)
            model.onDestroy()
        }

    private fun TestScope.createReversedModel(): SwapModel {
        val model = createModel()
        advanceUntilIdle()
        model.uiState = model.uiState.copy(swapButton = model.uiState.swapButton.copy(mode = SwapButton.Mode.SWAP))
        model.uiState.onChangeCardsClicked()
        advanceUntilIdle()
        return model
    }

    private fun MutableStateFlow<CryptoCurrencyStatus>.toAccountStatuses() = flow {
        collect { status ->
            val account = mockk<Account.CryptoPortfolio>(relaxed = true) {
                every { cryptoCurrencies } returns listOf(status.currency)
            }
            emit(AccountCryptoCurrencyStatus(account = account, status = status))
        }
    }

    private fun swapCurrencyStatus(id: String, amount: String): SwapCurrencyStatus {
        val base = buildSwapCurrencyStatus(wallet)
        val currency = mockk<CryptoCurrency>(relaxed = true) {
            every { this@mockk.id } returns mockk(relaxed = true, name = id)
            every { symbol } returns id
            every { decimals } returns 6
            every { network } returns base.currency.network
        }
        return base.copy(status = statusWithAmount(currency, amount))
    }

    private fun statusWithAmount(currency: CryptoCurrency, amount: String) = CryptoCurrencyStatus(
        currency = currency,
        value = mockk(relaxed = true) { every { this@mockk.amount } returns BigDecimal(amount) },
    )
}