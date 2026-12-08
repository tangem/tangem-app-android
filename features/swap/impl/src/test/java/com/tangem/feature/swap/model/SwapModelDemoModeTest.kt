package com.tangem.feature.swap.model

import arrow.core.Either
import com.google.common.truth.Truth.assertThat
import com.tangem.common.ui.alerts.demoModeDialogMessage
import com.tangem.core.decompose.ui.UiMessage
import com.tangem.core.ui.extensions.stringReference
import com.tangem.core.ui.message.DialogMessage
import com.tangem.domain.express.models.ExpressError
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.feature.swap.buildSwapCurrencyStatus
import com.tangem.feature.swap.domain.models.domain.ExchangeProviderType
import com.tangem.feature.swap.domain.models.domain.SwapProvider
import com.tangem.feature.swap.models.states.ProviderState
import com.tangem.features.send.api.subcomponents.feeSelector.entity.FeeItem
import com.tangem.features.send.api.subcomponents.feeSelector.entity.FeeSelectorUM
import com.tangem.utils.coroutines.TestingCoroutineDispatcherProvider
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

@OptIn(ExperimentalCoroutinesApi::class)
internal class SwapModelDemoModeTest : SwapModelTestBase() {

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
    fun `GIVEN demo card wallet WHEN swap button clicked THEN demo dialog shown and swap not requested`() = runTest {
        // Arrange
        every { isDemoCardUseCase(any<UserWallet>()) } returns true
        val model = createModelReadyToSwap()
        val messages = mutableListOf<UiMessage>()
        every { messageSender.send(capture(messages)) } returns Unit

        // Act
        model.uiState.swapButton.onClick()
        runCurrent()

        // Assert
        val dialog = messages.single() as DialogMessage
        assertThat(dialog).isEqualTo(demoModeDialogMessage(onDismissRequest = dialog.onDismissRequest))
        coVerify(exactly = 0) {
            swapInteractor.onSwap(
                any(), any(), any(), any(), any(), any(), any(), any(), any(), any(),
                customSlippage = any(),
                intentId = any(),
            )
        }
        model.onDestroy()
    }

    @Test
    fun `GIVEN demo card wallet WHEN swap blocked THEN quotes reload and swap button leaves progress`() = runTest {
        // Arrange
        every { isDemoCardUseCase(any<UserWallet>()) } returns true
        every { messageSender.send(any()) } returns Unit
        val model = createModelReadyToSwap()
        clearMocks(swapInteractor, answers = false)

        // Act
        model.uiState.swapButton.onClick()
        runCurrent()

        // Assert
        coVerify(exactly = 1) { swapInteractor.findBestQuote(any(), any(), any(), any(), any(), any(), any(), any()) }
        assertThat(model.uiState.swapButton.isInProgress).isFalse()
        model.onDestroy()
    }

    private fun TestScope.createModelReadyToSwap(): SwapModel {
        val wallet: UserWallet = mockk(relaxed = true) { every { walletId } returns userWalletId }
        coEvery {
            initialCurrenciesResolver.invoke(any(), any(), any(), any(), any())
        } returns (buildSwapCurrencyStatus(wallet) to buildSwapCurrencyStatus(wallet))
        coEvery {
            swapInteractor.getPair(
                fromSwapCurrencyStatus = any(),
                toSwapCurrencyStatus = any(),
                filterProviderTypes = any(),
            )
        } returns Either.Left(ExpressError.UnknownError())
        coEvery { swapInteractor.getUnfulfilledReceiveRequirement(any()) } returns null

        val model = createModel(createParams(), dispatchers = deferredDispatchers())
        advanceUntilIdle()
        model.dataState = model.dataState.copy(
            amount = "5",
            selectedPairProviders = listOf(changelly),
            selectedProvider = changelly,
            lastLoadedSwapStates = mapOf(changelly to quotesLoadedState(changelly)),
        )
        model.uiState = model.uiState.copy(providerState = providerContentState(changelly))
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