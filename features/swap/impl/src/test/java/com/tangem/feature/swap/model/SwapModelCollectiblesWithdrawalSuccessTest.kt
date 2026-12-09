package com.tangem.feature.swap.model

import arrow.core.Either
import com.google.common.truth.Truth.assertThat
import com.tangem.common.ui.navigationButtons.NavigationUM
import com.tangem.core.ui.extensions.stringReference
import com.tangem.domain.express.models.ExpressError
import com.tangem.domain.models.account.Account
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.feature.swap.domain.models.SwapAmount
import com.tangem.feature.swap.domain.models.domain.ExchangeProviderType
import com.tangem.feature.swap.domain.models.domain.ExpressTransactionModel
import com.tangem.feature.swap.domain.models.domain.SwapDataModel
import com.tangem.feature.swap.domain.models.domain.SwapProvider
import com.tangem.feature.swap.domain.models.ui.SwapTransactionState
import com.tangem.feature.swap.models.states.ProviderState
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.math.BigDecimal

@OptIn(ExperimentalCoroutinesApi::class)
internal class SwapModelCollectiblesWithdrawalSuccessTest : SwapModelTestBase() {

    private val changelly: SwapProvider = swapProvider(id = "changelly", type = ExchangeProviderType.CEX)

    @BeforeEach
    fun setUp() {
        setUpBase()
        coEvery {
            getFeePaidCryptoCurrencyStatusSyncUseCase(userWalletId = any(), cryptoCurrencyStatus = any())
        } returns Either.Right(null)
        coEvery { getMinimumTransactionAmountSyncUseCase(any(), any()) } returns Either.Right(null)
        every { swapTransferInteractor.shouldTransferInsteadOfSwap(any(), any()) } returns false
        coEvery {
            swapInteractor.findBestQuote(any(), any(), any(), any(), any(), any(), any())
        } answers { thirdArg<List<SwapProvider>>().associateWith { provider -> quotesLoadedState(provider) } }
    }

    @Test
    fun `GIVEN a collectibles withdrawal swap sent WHEN explore clicked THEN the blockchain explorer opens`() = runTest {
        // Arrange
        val model = createSentWithdrawalModel()
        every { getExplorerTransactionUrlUseCase(txHash = TX_HASH, currency = any()) } returns
            Either.Right(EXPLORER_URL)
        model.uiState.swapButton.onClick()
        advanceUntilIdle()
        val successState = requireNotNull(model.uiState.successState)

        // Act
        (successState.navigationUM as NavigationUM.Content).primaryButton.onClick()

        // Assert
        assertThat(successState.txUrl).isEqualTo(EXPLORER_URL)
        verify(exactly = 1) { urlOpener.openUrl(EXPLORER_URL) }
        verify(exactly = 0) { urlOpener.openUrl(PROVIDER_STATUS_URL) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN a collectibles withdrawal swap via CEX sent WHEN status clicked THEN the provider page opens`() = runTest {
        // Arrange
        val model = createSentWithdrawalModel()
        every { getExplorerTransactionUrlUseCase(txHash = any(), currency = any()) } returns
            Either.Right(EXPLORER_URL)
        model.uiState.swapButton.onClick()
        advanceUntilIdle()
        val successState = requireNotNull(model.uiState.successState)

        // Act
        successState.onStatusButtonClick()

        // Assert
        assertThat(successState.shouldShowStatusButton).isTrue()
        verify(exactly = 1) { urlOpener.openUrl(PROVIDER_STATUS_URL) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN a collectibles withdrawal swap via DEX sent WHEN success shown THEN no status button`() = runTest {
        // Arrange
        val dex = swapProvider(id = "jupiter", type = ExchangeProviderType.DEX)
        val model = createSentWithdrawalModel(provider = dex)
        every { getExplorerTransactionUrlUseCase(txHash = any(), currency = any()) } returns
            Either.Right(EXPLORER_URL)

        // Act
        model.uiState.swapButton.onClick()
        advanceUntilIdle()

        // Assert
        assertThat(requireNotNull(model.uiState.successState).shouldShowStatusButton).isFalse()
        model.onDestroy()
    }

    @Test
    fun `GIVEN explorer unsupported for the network WHEN swap sent THEN success has no explorer url`() = runTest {
        // Arrange
        val model = createSentWithdrawalModel()
        every { getExplorerTransactionUrlUseCase(txHash = any(), currency = any()) } returns
            Either.Left(mockk(relaxed = true))

        // Act
        model.uiState.swapButton.onClick()
        advanceUntilIdle()

        // Assert
        assertThat(requireNotNull(model.uiState.successState).txUrl).isEmpty()
        model.onDestroy()
    }

    private fun TestScope.createSentWithdrawalModel(provider: SwapProvider = changelly): SwapModel {
        val wallet: UserWallet = mockk(relaxed = true) { every { walletId } returns userWalletId }
        val vaultStatus = swapCurrencyStatus(
            wallet = wallet,
            currency = mockk<CryptoCurrency.Token>(relaxed = true),
            account = Account.Collectibles(userWalletId),
        )
        coEvery {
            initialCurrenciesResolver.invoke(any(), any(), any(), any(), any())
        } returns (vaultStatus to swapCurrencyStatus(wallet = wallet))
        coEvery {
            swapInteractor.getPair(fromSwapCurrencyStatus = any(), toSwapCurrencyStatus = any(), filterProviderTypes = any())
        } returns Either.Left(ExpressError.UnknownError())
        coEvery { swapInteractor.getUnfulfilledReceiveRequirement(any()) } returns null
        coEvery {
            swapInteractor.onSwap(
                any(), any(), any(), any(), any(), any(), any(), any(), any(), any(),
                customSlippage = any(),
                quoteDefaultSlippages = any(),
                intentId = any(),
            )
        } returns withdrawalData()
        coEvery { withdrawFromCollectiblesVaultUseCase(any(), any(), any(), any()) } returns Either.Right(TX_HASH)
        coEvery { swapInteractor.notifyExchangeSent(any(), any(), any()) } returns Either.Right(Unit)

        val model = createModel(createParams())
        advanceUntilIdle()
        model.dataState = model.dataState.copy(
            fromSwapCurrencyStatus = vaultStatus,
            amount = "10",
            selectedPairProviders = listOf(provider),
            selectedProvider = provider,
            lastLoadedSwapStates = mapOf(provider to quotesLoadedState(provider)),
        )
        model.uiState = model.uiState.copy(providerState = providerContentState(provider))
        return model
    }

    private fun withdrawalData(): SwapTransactionState.CollectiblesWithdrawalData {
        val amount = SwapAmount(value = BigDecimal.TEN, decimals = 6)
        return SwapTransactionState.CollectiblesWithdrawalData(
            amount = amount,
            swapData = SwapDataModel(
                toTokenAmount = amount,
                transaction = ExpressTransactionModel.CEX(
                    fromAmount = amount,
                    toAmount = amount,
                    txValue = null,
                    txId = "express-tx-id",
                    txTo = "0xDeposit",
                    txExtraId = null,
                    externalTxId = "changelly-tx-id",
                    externalTxUrl = PROVIDER_STATUS_URL,
                    txExtraIdName = null,
                ),
            ),
            fromAmount = "10 USDC",
            toAmount = "10 USDT",
        )
    }

    private fun providerContentState(provider: SwapProvider) = ProviderState.Content(
        id = provider.providerId,
        name = provider.name,
        type = provider.type.providerName,
        iconUrl = "",
        subtitle = stringReference(""),
        selectionType = ProviderState.SelectionType.CLICK,
        additionalBadge = ProviderState.AdditionalBadge.Empty,
        namePrefix = ProviderState.PrefixType.NONE,
        onProviderClick = {},
    )

    private companion object {
        const val TX_HASH = "0xhash"
        const val EXPLORER_URL = "https://polygonscan.com/tx/0xhash"
        const val PROVIDER_STATUS_URL = "https://changelly.com/track/changelly-tx-id"
    }
}