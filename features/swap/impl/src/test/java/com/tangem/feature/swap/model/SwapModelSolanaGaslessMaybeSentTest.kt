package com.tangem.feature.swap.model

import arrow.core.Either
import com.tangem.core.ui.extensions.stringReference
import com.tangem.core.ui.message.DialogMessage
import com.tangem.domain.express.models.ExpressError
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.transaction.error.SolanaGaslessError
import com.tangem.feature.swap.buildSwapCurrencyStatus
import com.tangem.feature.swap.domain.models.domain.ExchangeProviderType
import com.tangem.feature.swap.domain.models.domain.SwapProvider
import com.tangem.feature.swap.domain.models.ui.SwapTransactionState
import com.tangem.feature.swap.models.states.ProviderState
import com.tangem.features.send.api.subcomponents.feeSelector.entity.FeeItem
import com.tangem.features.send.api.subcomponents.feeSelector.entity.FeeSelectorUM
import com.tangem.utils.coroutines.TestingCoroutineDispatcherProvider
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

@OptIn(ExperimentalCoroutinesApi::class)
internal class SwapModelSolanaGaslessMaybeSentTest : SwapModelTestBase() {

    private val jupiter: SwapProvider = swapProvider(id = "jupiter", type = ExchangeProviderType.DEX)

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
    fun `GIVEN sponsored swap may be sent WHEN error alert dismissed THEN source balance refreshed at once`() =
        runTest {
            // Arrange
            val model = createModelFailingWith(SolanaGaslessError.MaybeSent(signature = null))
            val alert = slot<DialogMessage>()
            every { messageSender.send(capture(alert)) } returns Unit
            model.uiState.swapButton.onClick()
            runCurrent()

            // Act
            alert.captured.onDismissRequest()
            runCurrent()

            // Assert
            val network = requireNotNull(model.dataState.fromSwapCurrencyStatus).currency.network
            coVerify(exactly = 1) {
                updateDelayedCurrencyStatusUseCase(userWalletId = userWalletId, network = network, delayMillis = 0L)
            }
            model.onDestroy()
        }

    @Test
    fun `GIVEN sponsored swap not sent WHEN error alert dismissed THEN balance not refreshed`() = runTest {
        // Arrange
        val model = createModelFailingWith(SolanaGaslessError.BlockhashExpired)
        val alert = slot<DialogMessage>()
        every { messageSender.send(capture(alert)) } returns Unit
        model.uiState.swapButton.onClick()
        runCurrent()

        // Act
        alert.captured.onDismissRequest()
        runCurrent()

        // Assert
        coVerify(exactly = 0) { updateDelayedCurrencyStatusUseCase(any(), any(), any()) }
        model.onDestroy()
    }

    private fun TestScope.createModelFailingWith(error: SolanaGaslessError): SwapModel {
        val wallet: UserWallet = mockk(relaxed = true) { every { walletId } returns userWalletId }
        coEvery {
            initialCurrenciesResolver.invoke(any(), any(), any(), any(), any())
        } returns (buildSwapCurrencyStatus(wallet) to buildSwapCurrencyStatus(wallet))
        coEvery {
            swapInteractor.getPair(fromSwapCurrencyStatus = any(), toSwapCurrencyStatus = any(), filterProviderTypes = any())
        } returns Either.Left(ExpressError.UnknownError())
        coEvery { swapInteractor.getUnfulfilledReceiveRequirement(any()) } returns null
        coEvery {
            swapInteractor.onSwap(
                any(), any(), any(), any(), any(), any(), any(), any(), any(), any(),
                customSlippage = any(),
                intentId = any(),
            )
        } returns SwapTransactionState.Error.SolanaGaslessError(error)

        val model = createModel(createParams(), dispatchers = deferredDispatchers())
        advanceUntilIdle()
        model.dataState = model.dataState.copy(
            amount = "0.3",
            selectedPairProviders = listOf(jupiter),
            selectedProvider = jupiter,
            lastLoadedSwapStates = mapOf(jupiter to quotesLoadedState(jupiter)),
        )
        model.uiState = model.uiState.copy(providerState = providerContentState(jupiter))
        model.feeSelectorRepository.state.value = mockk<FeeSelectorUM.Content>(relaxed = true) {
            every { selectedFeeItem } returns FeeItem.Market(fee = mockk(relaxed = true))
        }
        return model
    }

    private fun TestScope.deferredDispatchers(): TestingCoroutineDispatcherProvider {
        val deferred = StandardTestDispatcher(testScheduler)
        return TestingCoroutineDispatcherProvider(
            main = deferred,
            mainImmediate = deferred,
            io = deferred,
            default = deferred,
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
}