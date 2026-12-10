package com.tangem.features.txhistory.model

import android.content.Context
import com.tangem.common.TangemBlogUrlBuilder
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.decompose.model.MutableParamsContainer
import com.tangem.core.decompose.ui.UiMessageSender
import com.tangem.core.navigation.Router
import com.tangem.core.navigation.share.ShareManager
import com.tangem.core.navigation.url.UrlOpener
import com.tangem.core.ui.clipboard.ClipboardManager
import com.tangem.domain.account.status.usecase.GetAccountCurrencyStatusUseCase
import com.tangem.domain.addressbook.usecase.IsAddressBookCompatibleUseCase
import com.tangem.domain.appcurrency.GetSelectedAppCurrencyUseCase
import com.tangem.domain.appcurrency.model.AppCurrency
import com.tangem.domain.balancehiding.GetBalanceHidingSettingsUseCase
import com.tangem.domain.express.models.ExpressExchangeStatus
import com.tangem.domain.express.models.ExpressOnrampStatus
import com.tangem.domain.feedback.GetWalletMetaInfoUseCase
import com.tangem.domain.staking.GetStakingTargetsByAddressUseCase
import com.tangem.domain.tokens.model.analytics.TokenExchangeAnalyticsEvent
import com.tangem.domain.tokens.model.analytics.TokenOnrampAnalyticsEvent
import com.tangem.domain.txhistory.TxHistoryFeatureToggles
import com.tangem.domain.txhistory.list.HistoryTxListManager
import com.tangem.domain.txhistory.model.TxHistoryInfo
import com.tangem.domain.txhistory.usecase.GetCachedTokenInfoUseCase
import com.tangem.features.txhistory.analytics.TxHistoryAnalyticsEvent
import com.tangem.features.txhistory.component.TxHistoryDetailsComponent
import com.tangem.features.txhistory.converter.TxDetailsConverterTestBase
import com.tangem.features.txhistory.entity.TxHistoryDetailsUM
import com.tangem.features.txhistory.joint.operation.signers.FinishedJointOperationSigners
import com.tangem.test.core.createTestingCoroutineDispatcherProvider
import com.tangem.test.mock.MockAccounts
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance

@OptIn(ExperimentalCoroutinesApi::class)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class TxHistoryDetailsModelAnalyticsTest : TxDetailsConverterTestBase() {

    private val context: Context = mockk(relaxed = true)
    private val tangemBlogUrlBuilder: TangemBlogUrlBuilder = mockk(relaxed = true)
    private val clipboardManager: ClipboardManager = mockk(relaxed = true)
    private val uiMessageSender: UiMessageSender = mockk(relaxed = true)
    private val urlOpener: UrlOpener = mockk(relaxed = true)
    private val shareManager: ShareManager = mockk(relaxed = true)
    private val analyticsEventHandler: AnalyticsEventHandler = mockk(relaxed = true)
    private val menuActions: TxDetailsMenuActions = mockk()
    private val getStakingTargetsByAddressUseCase: GetStakingTargetsByAddressUseCase = mockk(relaxed = true)
    private val getAccountCurrencyStatusUseCase: GetAccountCurrencyStatusUseCase = mockk()
    private val balanceHidingSettings: GetBalanceHidingSettingsUseCase = mockk()
    private val router: Router = mockk(relaxed = true)
    private val getWalletMetaInfoUseCase: GetWalletMetaInfoUseCase = mockk(relaxed = true)
    private val txHistoryFeatureToggles: TxHistoryFeatureToggles = mockk(relaxed = true)
    private val isAddressBookCompatibleUseCase: IsAddressBookCompatibleUseCase = mockk()
    private val getCachedTokenInfoUseCase: GetCachedTokenInfoUseCase = mockk()
    private val getSelectedAppCurrencyUseCase: GetSelectedAppCurrencyUseCase = mockk()
    private val ownerLookupProducer: TxHistoryOwnerLookupProducer = mockk()
    private val finishedJointOperationSigners: FinishedJointOperationSigners = mockk()
    private val historyTxListManager: HistoryTxListManager = mockk()

    @BeforeEach
    fun resetMocks() {
        clearMocks(
            urlOpener,
            analyticsEventHandler,
            menuActions,
            getAccountCurrencyStatusUseCase,
            balanceHidingSettings,
            isAddressBookCompatibleUseCase,
            getCachedTokenInfoUseCase,
            getSelectedAppCurrencyUseCase,
            ownerLookupProducer,
            finishedJointOperationSigners,
            historyTxListManager,
        )
        every { menuActions.copyTxIdAction(txInfo = any(), currency = any()) } returns null
        every { menuActions.exploreAction(txInfo = any(), currency = any()) } returns null
        every { getAccountCurrencyStatusUseCase(userWalletId = any(), currency = any()) } returns emptyFlow()
        every { balanceHidingSettings.isBalanceHidden() } returns flowOf(false)
        every { isAddressBookCompatibleUseCase(any()) } returns flowOf(true)
        coEvery { getCachedTokenInfoUseCase(userWalletId = any(), networkId = any<String>()) } returns emptySet()
        every { getSelectedAppCurrencyUseCase.invokeOrDefault() } returns flowOf(AppCurrency.Default)
        every { ownerLookupProducer(any()) } returns flowOf(lookupOf())
        every {
            finishedJointOperationSigners.observe(userWalletId = any(), currency = any(), txHistoryInfo = any())
        } returns flowOf(null)
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class ScreenOpened {

        @Test
        fun `GIVEN express swap WHEN screen opened THEN swap status opened sent once`() = runTest {
            // Arrange
            val swap = expressSwap(status = ExpressExchangeStatus.Exchanging, provider = provider(name = PROVIDER_NAME))

            // Act
            val model = createModel(txInfo = swap)

            // Assert
            verify(exactly = 1) {
                analyticsEventHandler.send(
                    TokenExchangeAnalyticsEvent.CexTxStatusOpened(token = currency.symbol, provider = PROVIDER_NAME),
                )
            }
            verify(exactly = 1) { analyticsEventHandler.send(ofType<TxHistoryAnalyticsEvent.TransactionDetailScreenOpened>()) }
            verify(exactly = 0) { analyticsEventHandler.send(ofType<TokenOnrampAnalyticsEvent>()) }
            model.onDestroy()
        }

        @Test
        fun `GIVEN express onramp WHEN screen opened THEN onramp status opened sent once`() = runTest {
            // Arrange
            val onramp = expressOnramp(
                status = ExpressOnrampStatus.Sending,
                provider = provider(name = ONRAMP_PROVIDER_NAME),
            )

            // Act
            val model = createModel(txInfo = onramp)

            // Assert
            verify(exactly = 1) {
                analyticsEventHandler.send(
                    TokenOnrampAnalyticsEvent.OnrampStatusOpened(
                        tokenSymbol = currency.symbol,
                        provider = ONRAMP_PROVIDER_NAME,
                        fiatCurrency = "SEK",
                    ),
                )
            }
            verify(exactly = 0) { analyticsEventHandler.send(ofType<TokenExchangeAnalyticsEvent.CexTxStatusOpened>()) }
            model.onDestroy()
        }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class GoToProvider {

        @Test
        fun `GIVEN verifying swap WHEN go to provider clicked THEN go to provider KYC sent`() = runTest {
            // Arrange
            val model = createModel(
                txInfo = expressSwap(status = ExpressExchangeStatus.Verifying, externalTxUrl = EXTERNAL_URL),
            )

            // Act
            model.clickProviderButton()

            // Assert
            verify(exactly = 1) {
                analyticsEventHandler.send(TokenExchangeAnalyticsEvent.GoToProviderKYC(currency.symbol))
            }
            verify(exactly = 0) {
                analyticsEventHandler.send(TokenExchangeAnalyticsEvent.GoToProviderStatus(currency.symbol))
            }
            verify(exactly = 1) { urlOpener.openUrl(EXTERNAL_URL) }
            model.onDestroy()
        }

        @Test
        fun `GIVEN failed swap WHEN go to provider clicked THEN go to provider status sent`() = runTest {
            // Arrange
            val model = createModel(
                txInfo = expressSwap(status = ExpressExchangeStatus.Failed, externalTxUrl = EXTERNAL_URL),
            )

            // Act
            model.clickProviderButton()

            // Assert
            verify(exactly = 1) {
                analyticsEventHandler.send(TokenExchangeAnalyticsEvent.GoToProviderStatus(currency.symbol))
            }
            verify(exactly = 0) {
                analyticsEventHandler.send(TokenExchangeAnalyticsEvent.GoToProviderKYC(currency.symbol))
            }
            verify(exactly = 1) { urlOpener.openUrl(EXTERNAL_URL) }
            model.onDestroy()
        }

        @Test
        fun `GIVEN onramp WHEN go to provider clicked THEN onramp go to provider sent`() = runTest {
            // Arrange
            val model = createModel(
                txInfo = expressOnramp(status = ExpressOnrampStatus.Verifying, externalTxUrl = EXTERNAL_URL),
            )

            // Act
            model.clickProviderButton()

            // Assert
            verify(exactly = 1) { analyticsEventHandler.send(TokenOnrampAnalyticsEvent.GoToProvider()) }
            verify(exactly = 0) { analyticsEventHandler.send(ofType<TokenExchangeAnalyticsEvent>()) }
            verify(exactly = 1) { urlOpener.openUrl(EXTERNAL_URL) }
            model.onDestroy()
        }
    }

    private fun TxHistoryDetailsModel.clickProviderButton() {
        val um = uiState.value as TxHistoryDetailsUM.TwoAssets
        requireNotNull(um.providerButton).onClick()
    }

    private fun TestScope.createModel(txInfo: TxHistoryInfo): TxHistoryDetailsModel {
        every { historyTxListManager.txHistoryItemFlow(TX_ID) } returns flowOf(txInfo)
        val model = TxHistoryDetailsModel(
            tangemBlogUrlBuilder = tangemBlogUrlBuilder,
            context = context,
            dispatchers = createTestingCoroutineDispatcherProvider(),
            clipboardManager = clipboardManager,
            uiMessageSender = uiMessageSender,
            urlOpener = urlOpener,
            shareManager = shareManager,
            analyticsEventHandler = analyticsEventHandler,
            menuActions = menuActions,
            getStakingTargetsByAddressUseCase = getStakingTargetsByAddressUseCase,
            getAccountCurrencyStatusUseCase = getAccountCurrencyStatusUseCase,
            balanceHidingSettings = balanceHidingSettings,
            router = router,
            getWalletMetaInfoUseCase = getWalletMetaInfoUseCase,
            txHistoryFeatureToggles = txHistoryFeatureToggles,
            isAddressBookCompatibleUseCase = isAddressBookCompatibleUseCase,
            getCachedTokenInfoUseCase = getCachedTokenInfoUseCase,
            getSelectedAppCurrencyUseCase = getSelectedAppCurrencyUseCase,
            ownerLookupProducer = ownerLookupProducer,
            finishedJointOperationSigners = finishedJointOperationSigners,
            paramsContainer = MutableParamsContainer(
                TxHistoryDetailsComponent.Params(
                    txId = TX_ID,
                    historyTxListManager = historyTxListManager,
                    userWalletId = MockAccounts.userWalletId,
                    currency = currency,
                    onDismiss = {},
                    onOpenTokenDetails = {},
                ),
            ),
        )
        backgroundScope.launch { model.uiState.collect {} }
        advanceUntilIdle()
        return model
    }

    private companion object {
        const val TX_ID = "swap-1"
        const val PROVIDER_NAME = "ChangeNOW"
        const val ONRAMP_PROVIDER_NAME = "Mercuryo"
    }
}