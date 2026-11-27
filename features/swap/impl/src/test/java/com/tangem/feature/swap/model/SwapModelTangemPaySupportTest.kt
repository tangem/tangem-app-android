package com.tangem.feature.swap.model

import arrow.core.Either
import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.core.analytics.models.AnalyticsEvent
import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.core.analytics.models.Basic
import com.tangem.core.error.UniversalError
import com.tangem.core.ui.extensions.stringReference
import com.tangem.core.ui.message.DialogMessage
import com.tangem.domain.express.models.ExpressError
import com.tangem.domain.feedback.models.FeedbackEmailType
import com.tangem.domain.feedback.models.NoMailAppError
import com.tangem.domain.feedback.models.WalletMetaInfo
import com.tangem.domain.feedback.pay.PaySupportContext
import com.tangem.domain.feedback.pay.PaySupportSource
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.feature.swap.buildSwapCurrencyStatus
import com.tangem.feature.swap.domain.models.domain.ExchangeProviderType
import com.tangem.feature.swap.domain.models.domain.SwapProvider
import com.tangem.feature.swap.domain.models.ui.SwapTransactionState
import com.tangem.feature.swap.models.states.ProviderState
import com.tangem.features.send.api.subcomponents.feeSelector.entity.FeeItem
import com.tangem.features.send.api.subcomponents.feeSelector.entity.FeeSelectorUM
import com.tangem.features.tangempay.components.PaySupportAddressComponent
import com.tangem.test.core.ProvideTestModels
import com.tangem.utils.coroutines.TestingCoroutineDispatcherProvider
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import java.io.File
import java.math.BigDecimal

@OptIn(ExperimentalCoroutinesApi::class)
internal class SwapModelTangemPaySupportTest : SwapModelTestBase() {

    private val provider: SwapProvider = swapProvider(name = "Changelly", type = ExchangeProviderType.CEX)
    private val walletMetaInfo = WalletMetaInfo(userWalletId = userWalletId)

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
        coEvery { getWalletMetaInfoUseCase(userWalletId) } returns walletMetaInfo.right()
        every { getTangemPayCustomerIdUseCase(userWalletId) } returns CUSTOMER_ID.right()
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN routing toggle WHEN withdrawal error support clicked THEN email context and event follow it`(
        model: TangemPaySupportModel,
    ) = runTest {
        // Arrange
        every { feedbackFeatureToggles.isPaySupportRoutingEnabled } returns model.isRoutingEnabled
        val swapModel = createModelFailingTangemPayWithdrawal()
        swapModel.uiState.swapButton.onClick()
        runCurrent()
        val alert = slot<DialogMessage>()
        verify(exactly = 1) { messageSender.send(capture(alert)) }

        // Act
        alert.captured.firstAction.onClick()
        runCurrent()

        // Assert
        val sentEvents = mutableListOf<AnalyticsEvent>()
        verify { analyticsEventHandler.send(capture(sentEvents)) }
        assertThat(sentEvents.filterIsInstance<Basic.ButtonSupport>()).containsExactly(model.expectedEvent)
        coVerify(exactly = 1) { sendFeedbackEmailUseCase(withdrawalEmail(), model.expectedContext) }
        swapModel.onDestroy()
    }

    @Test
    fun `GIVEN no mail app WHEN withdrawal error support clicked THEN pay support sheet opened`() = runTest {
        // Arrange
        every { feedbackFeatureToggles.isPaySupportRoutingEnabled } returns true
        coEvery { sendFeedbackEmailUseCase(any(), any()) } returns
            NoMailAppError(address = SUPPORT_ADDRESS, attachment = File("log.zip")).left()
        val swapModel = createModelFailingTangemPayWithdrawal()
        val openedSheets = mutableListOf<PaySupportAddressComponent.Params?>()
        swapModel.paySupportSlotNavigation.subscribe { event ->
            openedSheets.add(event.transformer(openedSheets.lastOrNull()))
        }
        swapModel.uiState.swapButton.onClick()
        runCurrent()
        val alert = slot<DialogMessage>()
        verify(exactly = 1) { messageSender.send(capture(alert)) }

        // Act
        alert.captured.firstAction.onClick()
        runCurrent()

        // Assert
        assertThat(openedSheets.last()).isEqualTo(
            PaySupportAddressComponent.Params(
                address = SUPPORT_ADDRESS,
                sourceId = "withdrawal_error",
                logsPath = "log.zip",
            ),
        )
        swapModel.onDestroy()
    }

    private fun TestScope.createModelFailingTangemPayWithdrawal(): SwapModel {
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
                quoteDefaultSlippages = any(),
                intentId = any(),
            )
        } returns tangemPayWithdrawalData()
        coEvery { tangemPayWithdrawWithSwapUseCase(any(), any(), any(), any(), any()) } returns
            mockk<UniversalError>().left()

        val model = createModel(createParams(), dispatchers = deferredDispatchers())
        advanceUntilIdle()
        model.dataState = model.dataState.copy(
            amount = "5",
            selectedPairProviders = listOf(provider),
            selectedProvider = provider,
            lastLoadedSwapStates = mapOf(provider to quotesLoadedState(provider)),
        )
        model.uiState = model.uiState.copy(providerState = providerContentState(provider))
        model.feeSelectorRepository.state.value = mockk<FeeSelectorUM.Content>(relaxed = true) {
            every { selectedFeeItem } returns FeeItem.Market(fee = mockk(relaxed = true))
        }
        return model
    }

    private fun tangemPayWithdrawalData() = SwapTransactionState.TangemPayWithdrawalData(
        cryptoAmount = BigDecimal.ONE,
        cexAddress = "0xcex",
        fromAmount = null,
        fromAmountValue = null,
        toAmount = null,
        toAmountValue = null,
        storeData = mockk(relaxed = true) { every { txExternalId } returns TX_ID },
        exchangeData = mockk(relaxed = true),
    )

    private fun withdrawalEmail() = FeedbackEmailType.TangemPay.Withdrawal(
        walletMetaInfo = walletMetaInfo,
        customerId = CUSTOMER_ID,
        providerName = provider.name,
        txId = TX_ID,
    )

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

    data class TangemPaySupportModel(
        val isRoutingEnabled: Boolean,
        val expectedEvent: Basic.ButtonSupport,
        val expectedContext: PaySupportContext?,
    )

    private companion object {
        const val CUSTOMER_ID = "customer-id"
        const val TX_ID = "tx-external-id"
        const val SUPPORT_ADDRESS = "support@tangempay.com"

        @JvmStatic
        fun provideTestModels() = listOf(
            TangemPaySupportModel(
                isRoutingEnabled = true,
                expectedEvent = Basic.ButtonSupport(sourceId = "withdrawal_error", destination = "l1"),
                expectedContext = PaySupportContext(
                    source = PaySupportSource.WITHDRAWAL_ERROR,
                    customerId = CUSTOMER_ID,
                    details = emptyList(),
                ),
            ),
            TangemPaySupportModel(
                isRoutingEnabled = false,
                expectedEvent = Basic.ButtonSupport(source = AnalyticsParam.ScreensSources.Swap),
                expectedContext = null,
            ),
        )
    }
}