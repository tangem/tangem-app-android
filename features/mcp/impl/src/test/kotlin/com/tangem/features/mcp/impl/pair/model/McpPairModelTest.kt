package com.tangem.features.mcp.impl.pair.model

import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.decompose.model.MutableParamsContainer
import com.tangem.core.decompose.navigation.Router
import com.tangem.core.decompose.ui.UiMessageSender
import com.tangem.core.navigation.notifications.SystemNotificationsStateProvider
import com.tangem.core.navigation.settings.SettingsManager
import com.tangem.core.remote.response.ApiResponseError
import com.tangem.core.ui.message.DialogMessage
import com.tangem.domain.mcp.models.McpDeviceVerification
import com.tangem.domain.mcp.models.McpDeviceVerificationResult
import com.tangem.domain.mcp.models.McpRequest
import com.tangem.domain.mcp.models.analytics.McpAuthorizationAnalyticsEvent
import com.tangem.domain.mcp.repository.McpRepository
import com.tangem.domain.models.account.AccountId
import com.tangem.domain.models.account.AccountStatus
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.wallets.registration.WalletLinkError
import com.tangem.domain.wallets.usecase.EnableAddressesSharingUseCase
import com.tangem.domain.wallets.usecase.GetSelectedWalletSyncUseCase
import com.tangem.domain.wallets.usecase.GetWalletLinkStatusUseCase
import com.tangem.domain.wallets.usecase.LinkWalletToDeviceUseCase
import com.tangem.features.commonfeatures.api.portfolioselector.PortfolioFetcher
import com.tangem.features.commonfeatures.api.portfolioselector.PortfolioSelectorController
import com.tangem.features.mcp.impl.pair.McpPairComponent
import com.tangem.test.core.ProvideTestModels
import com.tangem.test.core.createTestingCoroutineDispatcherProvider
import com.tangem.utils.coroutines.AppCoroutineScope
import io.mockk.MockKMatcherScope
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import io.mockk.verifyOrder
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class McpPairModelTest {

    private val router: Router = mockk(relaxed = true)
    private val systemNotificationsStateProvider: SystemNotificationsStateProvider = mockk()
    private val settingsManager: SettingsManager = mockk(relaxed = true)
    private val mcpRepository: McpRepository = mockk()
    private val enableAddressesSharingUseCase: EnableAddressesSharingUseCase = mockk(relaxed = true)
    private val getSelectedWalletSyncUseCase: GetSelectedWalletSyncUseCase = mockk()
    private val getWalletLinkStatusUseCase: GetWalletLinkStatusUseCase = mockk()
    private val linkWalletToDeviceUseCase: LinkWalletToDeviceUseCase = mockk()
    private val messageSender: UiMessageSender = mockk(relaxed = true)
    private val analytics: AnalyticsEventHandler = mockk(relaxUnitFun = true)
    private val selectorController: PortfolioSelectorController = mockk(relaxUnitFun = true)
    private val portfolioFetcher: PortfolioFetcher = mockk()
    private val portfolioFetcherFactory: PortfolioFetcher.Factory = mockk()

    private val wallet: UserWallet = mockk<UserWallet.Cold> {
        every { walletId } returns WALLET_ID
        every { name } returns "Wallet"
    }

    private val otherWallet: UserWallet = mockk<UserWallet.Cold> {
        every { walletId } returns OTHER_WALLET_ID
        every { name } returns "Other wallet"
    }

    /** A wallet the fetcher does not offer, e.g. a single-currency one. */
    private val unofferedWallet: UserWallet = mockk<UserWallet.Cold> {
        every { walletId } returns UNOFFERED_WALLET_ID
        every { name } returns "Unoffered wallet"
    }

    @BeforeEach
    fun setUp() {
        clearMocks(
            router,
            systemNotificationsStateProvider,
            mcpRepository,
            messageSender,
            analytics,
            selectorController,
            portfolioFetcher,
            portfolioFetcherFactory,
            getSelectedWalletSyncUseCase,
            getWalletLinkStatusUseCase,
            linkWalletToDeviceUseCase,
        )
        every { systemNotificationsStateProvider.areNotificationsEnabled() } returns true
        every { portfolioFetcherFactory.create(any(), any()) } returns portfolioFetcher
        every { portfolioFetcher.data } returns flowOf(portfolioData())
        every { selectorController.selectedAccountSync } returns ACCOUNT_ID
        every { selectorController.selectedAccount } returns flowOf(ACCOUNT_ID)
        every { selectorController.selectedAccountWithData(any()) } returns
            flowOf(wallet to mockk<AccountStatus.CryptoPortfolio>())
        coEvery { mcpRepository.getDeviceVerification(USER_CODE) } returns verification().right()
        coEvery { mcpRepository.approveDeviceVerification(any(), WALLET_ID) } returns
            McpDeviceVerificationResult(isSuccess = true).right()
        coEvery { mcpRepository.rejectDeviceVerification(any()) } returns Unit.right()
        every { selectedWalletOfTheApp() } returns wallet.right()
        every { getWalletLinkStatusUseCase(any()) } returns flowOf(true)
        coEvery { linkWalletToDeviceUseCase(any()) } returns Unit.right()
    }

    @Nested
    inner class Opening {

        @Test
        fun `GIVEN verification loads WHEN model created THEN received and requested are sent`() =
            runTest {
                // Act
                val model = createModel(testScope = this)
                advanceUntilIdle()

                // Assert
                verifyOrder {
                    analytics.send(McpAuthorizationAnalyticsEvent.ConnectionReceived())
                    analytics.send(McpAuthorizationAnalyticsEvent.AgentConnectionRequested(verification()))
                }
                verify(exactly = 1) { analytics.send(McpAuthorizationAnalyticsEvent.ConnectionReceived()) }
                verify(exactly = 1) {
                    analytics.send(McpAuthorizationAnalyticsEvent.AgentConnectionRequested(verification()))
                }
                verify(exactly = 0) { analytics.send(ofType<McpAuthorizationAnalyticsEvent.AuthorizationFailed>()) }
                model.onDestroy()
            }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class ErrorCodes {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN verification fails WHEN model created THEN authorization failed carries its error code`(
            model: ErrorCodeModel,
        ) = runTest {
            // Arrange
            coEvery { mcpRepository.getDeviceVerification(USER_CODE) } returns model.error.left()

            // Act
            val pairModel = createModel(testScope = this)
            advanceUntilIdle()

            // Assert
            verify(exactly = 1) { analytics.send(McpAuthorizationAnalyticsEvent.ConnectionReceived()) }
            verify(exactly = 1) {
                analytics.send(McpAuthorizationAnalyticsEvent.AuthorizationFailed(errorCode = model.expected))
            }
            verify(exactly = 0) {
                analytics.send(ofType<McpAuthorizationAnalyticsEvent.AgentConnectionRequested>())
            }
            pairModel.onDestroy()
        }

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN approval fails WHEN connect clicked THEN authorization failed carries its error code`(
            model: ErrorCodeModel,
        ) = runTest {
            // Arrange
            coEvery { mcpRepository.approveDeviceVerification(any(), WALLET_ID) } returns model.error.left()
            val pairModel = createModel(testScope = this)
            advanceUntilIdle()

            // Act
            pairModel.agentInfo().connectButton.onClick()
            advanceUntilIdle()

            // Assert
            verify(exactly = 1) {
                analytics.send(McpAuthorizationAnalyticsEvent.AuthorizationFailed(errorCode = model.expected))
            }
            verify(exactly = 0) { analytics.send(ofType<McpAuthorizationAnalyticsEvent.AgentConnected>()) }
            pairModel.onDestroy()
        }

        private fun provideTestModels() = listOf(
            ErrorCodeModel(
                error = ApiResponseError.HttpException(
                    code = ApiResponseError.HttpException.Code.NOT_FOUND,
                    message = null,
                    errorBody = null,
                ),
                expected = "404",
            ),
            ErrorCodeModel(error = ApiResponseError.NetworkException(), expected = "network"),
            ErrorCodeModel(error = ApiResponseError.TimeoutException(), expected = "timeout"),
            ErrorCodeModel(error = IOException(), expected = "unknown"),
        )
    }

    @Nested
    inner class Approval {

        @Test
        fun `GIVEN service approves WHEN connect clicked THEN approve and connected are sent`() =
            runTest {
                // Arrange
                val model = createModel(testScope = this)
                advanceUntilIdle()

                // Act
                model.agentInfo().connectButton.onClick()
                advanceUntilIdle()

                // Assert
                verifyOrder {
                    analytics.send(McpAuthorizationAnalyticsEvent.ButtonApprove(verification()))
                    analytics.send(McpAuthorizationAnalyticsEvent.AgentConnected(verification()))
                }
                verify(exactly = 1) { analytics.send(McpAuthorizationAnalyticsEvent.ButtonApprove(verification())) }
                verify(exactly = 1) { analytics.send(McpAuthorizationAnalyticsEvent.AgentConnected(verification())) }
                verify(exactly = 0) { analytics.send(ofType<McpAuthorizationAnalyticsEvent.AuthorizationFailed>()) }
                model.onDestroy()
            }

        @Test
        fun `GIVEN service refuses approval WHEN connect clicked THEN authorization failed is refused`() = runTest {
            // Arrange
            coEvery { mcpRepository.approveDeviceVerification(any(), WALLET_ID) } returns
                McpDeviceVerificationResult(isSuccess = false).right()
            val model = createModel(testScope = this)
            advanceUntilIdle()

            // Act
            model.agentInfo().connectButton.onClick()
            advanceUntilIdle()

            // Assert
            verify(exactly = 1) { analytics.send(McpAuthorizationAnalyticsEvent.ButtonApprove(verification())) }
            verify(exactly = 1) {
                analytics.send(McpAuthorizationAnalyticsEvent.AuthorizationFailed(errorCode = "refused"))
            }
            verify(exactly = 0) { analytics.send(ofType<McpAuthorizationAnalyticsEvent.AgentConnected>()) }
            model.onDestroy()
        }

        @Test
        fun `GIVEN notifications stay off WHEN permission result THEN push notice is sent`() =
            runTest {
                // Arrange
                every { systemNotificationsStateProvider.areNotificationsEnabled() } returns false
                val model = createModel(testScope = this)
                advanceUntilIdle()
                model.agentInfo().connectButton.onClick()
                advanceUntilIdle()

                // Act
                model.onPushPermissionResult()
                advanceUntilIdle()

                // Assert
                verify(exactly = 1) {
                    analytics.send(McpAuthorizationAnalyticsEvent.NoticePushPermissionRequired())
                }
                verify(exactly = 0) { analytics.send(ofType<McpAuthorizationAnalyticsEvent.AgentConnected>()) }
                model.onDestroy()
            }

        @Test
        fun `GIVEN notifications turned on WHEN permission result THEN push notice is not sent`() =
            runTest {
                // Arrange
                every { systemNotificationsStateProvider.areNotificationsEnabled() } returns false
                val model = createModel(testScope = this)
                advanceUntilIdle()
                model.agentInfo().connectButton.onClick()
                advanceUntilIdle()
                every { systemNotificationsStateProvider.areNotificationsEnabled() } returns true

                // Act
                model.onPushPermissionResult()
                advanceUntilIdle()

                // Assert
                verify(exactly = 0) {
                    analytics.send(ofType<McpAuthorizationAnalyticsEvent.NoticePushPermissionRequired>())
                }
                verify(exactly = 1) { analytics.send(McpAuthorizationAnalyticsEvent.AgentConnected(verification())) }
                model.onDestroy()
            }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class WalletLinking {

        @Test
        fun `GIVEN link status unknown WHEN connect clicked THEN authorization continues without linking`() = runTest {
            // Arrange
            every { getWalletLinkStatusUseCase(wallet) } returns emptyFlow()
            val model = createModel(testScope = this)
            advanceUntilIdle()

            // Act
            model.agentInfo().connectButton.onClick()
            advanceUntilIdle()

            // Assert
            assertThat(model.uiState.value).isInstanceOf(McpPairUM.Success::class.java)
            coVerify(exactly = 1) { mcpRepository.approveDeviceVerification(verification(), WALLET_ID) }
            coVerify(exactly = 0) { linkWalletToDeviceUseCase(any()) }
            model.onDestroy()
        }

        @Test
        fun `GIVEN selected wallet status unknown WHEN another selection arrives THEN observer remains active`() = runTest {
            // Arrange
            val selections = MutableSharedFlow<AccountId?>(replay = 1)
            selections.tryEmit(ACCOUNT_ID)
            every { selectorController.selectedAccount } returns selections
            every { getWalletLinkStatusUseCase(wallet) } returnsMany listOf(emptyFlow(), flowOf(false))
            val model = createModel(testScope = this)
            advanceUntilIdle()

            // Act
            selections.emit(ACCOUNT_ID)
            advanceUntilIdle()
            assertThat(model.agentInfo().connectButton.isLoading).isFalse()
            selections.emit(ACCOUNT_ID)
            advanceUntilIdle()

            // Assert
            assertThat(model.uiState.value).isInstanceOf(McpPairUM.LinkWallet::class.java)
            verify(exactly = 2) { getWalletLinkStatusUseCase(wallet) }
            coVerify(exactly = 0) { mcpRepository.approveDeviceVerification(any(), any()) }
            model.onDestroy()
        }

        @Test
        fun `GIVEN registered wallet WHEN the selected one is picked again THEN the selector is closed`() = runTest {
            // Arrange
            val selections = MutableSharedFlow<AccountId?>(replay = 1)
            selections.tryEmit(ACCOUNT_ID)
            every { selectorController.selectedAccount } returns selections
            val model = createModel(testScope = this)
            advanceUntilIdle()
            val stacks = mutableListOf<List<McpPairRoutes>>()
            model.stackNavigation.subscribe { event ->
                stacks += event.transformer(listOf(McpPairRoutes.AgentInfo, McpPairRoutes.PortfolioSelector))
            }

            // Act
            selections.tryEmit(ACCOUNT_ID)
            advanceUntilIdle()

            // Assert
            assertThat(stacks).containsExactly(listOf(McpPairRoutes.AgentInfo))
            verify(exactly = 0) { messageSender.send(ofType<DialogMessage>()) }
            model.onDestroy()
        }

        @Test
        fun `GIVEN unlinked wallet WHEN connect clicked THEN linking shown without approval or push prompt`() = runTest {
            // Arrange
            every { getWalletLinkStatusUseCase(wallet) } returns flowOf(false)
            every { systemNotificationsStateProvider.areNotificationsEnabled() } returns false
            val model = createModel(testScope = this)
            advanceUntilIdle()

            // Act
            model.agentInfo().connectButton.onClick()
            advanceUntilIdle()

            // Assert
            assertThat(model.uiState.value).isInstanceOf(McpPairUM.LinkWallet::class.java)
            assertThat(model.walletLink().isColdWallet).isTrue()
            assertThat(model.walletLink().isLoading).isFalse()
            coVerify(exactly = 0) { mcpRepository.approveDeviceVerification(any(), any()) }
            verify(exactly = 0) { systemNotificationsStateProvider.areNotificationsEnabled() }
            verify {
                portfolioFetcherFactory.create(PortfolioFetcher.Mode.All(isOnlyMultiCurrency = true), any())
            }
            model.onDestroy()
        }

        @Test
        fun `GIVEN connection awaiting linking WHEN linking succeeds THEN original verification approved once`() = runTest {
            // Arrange
            every { getWalletLinkStatusUseCase(wallet) } returns flowOf(false)
            val model = createModel(testScope = this)
            advanceUntilIdle()
            model.agentInfo().connectButton.onClick()
            advanceUntilIdle()

            // Act
            model.walletLink().onLink()
            advanceUntilIdle()

            // Assert
            assertThat(model.uiState.value).isInstanceOf(McpPairUM.Success::class.java)
            coVerify(exactly = 1) { linkWalletToDeviceUseCase(wallet) }
            coVerify(exactly = 1) { mcpRepository.approveDeviceVerification(verification(), WALLET_ID) }
            coVerify(exactly = 0) { mcpRepository.rejectDeviceVerification(any()) }
            verify(exactly = 1) { analytics.send(McpAuthorizationAnalyticsEvent.ButtonApprove(verification())) }
            model.onDestroy()
        }

        @Test
        fun `GIVEN unlinked wallet and notifications off WHEN linked THEN permission required before approval`() = runTest {
            // Arrange
            every { getWalletLinkStatusUseCase(wallet) } returns flowOf(false)
            every { systemNotificationsStateProvider.areNotificationsEnabled() } returns false
            val model = createModel(testScope = this)
            advanceUntilIdle()
            model.agentInfo().connectButton.onClick()
            advanceUntilIdle()

            // Act
            model.walletLink().onLink()
            advanceUntilIdle()
            model.onPushPermissionResult()
            advanceUntilIdle()

            // Assert
            assertThat(model.agentInfo().notificationsWarning).isNotNull()
            coVerify(exactly = 1) { linkWalletToDeviceUseCase(wallet) }
            coVerify(exactly = 0) { mcpRepository.approveDeviceVerification(any(), any()) }
            model.onDestroy()
        }

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN wallet linking fails WHEN link clicked THEN retry available and authorization retained`(
            error: WalletLinkError,
        ) = runTest {
            // Arrange
            every { getWalletLinkStatusUseCase(wallet) } returns flowOf(false)
            coEvery { linkWalletToDeviceUseCase(wallet) } returns error.left()
            val model = createModel(testScope = this)
            advanceUntilIdle()
            model.agentInfo().connectButton.onClick()
            advanceUntilIdle()

            // Act
            model.walletLink().onLink()
            advanceUntilIdle()

            // Assert
            assertThat(model.walletLink().isLoading).isFalse()
            coVerify(exactly = 0) { mcpRepository.approveDeviceVerification(any(), any()) }
            coVerify(exactly = 0) { mcpRepository.rejectDeviceVerification(any()) }
            val isReportedByScanner = error is WalletLinkError.Cancelled || error is WalletLinkError.WrongCard
            verify(exactly = if (isReportedByScanner) 0 else 1) {
                messageSender.send(ofType<DialogMessage>())
            }
            model.onDestroy()
        }

        @Test
        fun `GIVEN linking in progress WHEN link clicked again or dismissed THEN single linking request remains`() = runTest {
            // Arrange
            every { getWalletLinkStatusUseCase(wallet) } returns flowOf(false)
            val completion = CompletableDeferred<Unit>()
            coEvery { linkWalletToDeviceUseCase(wallet) } coAnswers { completion.await().right() }
            val model = createModel(testScope = this)
            advanceUntilIdle()
            model.agentInfo().connectButton.onClick()
            advanceUntilIdle()
            val onLink = model.walletLink().onLink
            onLink()
            advanceUntilIdle()

            // Act
            onLink()
            model.onWalletLinkDismiss()
            advanceUntilIdle()

            // Assert
            assertThat(model.walletLink().isLoading).isTrue()
            coVerify(exactly = 1) { linkWalletToDeviceUseCase(wallet) }
            completion.complete(Unit)
            advanceUntilIdle()
            assertThat(model.uiState.value).isInstanceOf(McpPairUM.Success::class.java)
            model.onDestroy()
        }

        @Test
        fun `GIVEN linking requested WHEN dismissed THEN agent shown and verification retained`() = runTest {
            // Arrange
            every { getWalletLinkStatusUseCase(wallet) } returns flowOf(false)
            val model = createModel(testScope = this)
            advanceUntilIdle()
            model.agentInfo().connectButton.onClick()
            advanceUntilIdle()

            // Act
            model.onWalletLinkDismiss()
            advanceUntilIdle()

            // Assert
            assertThat(model.agentInfo().connectButton.isLoading).isFalse()
            assertThat(model.agentInfo().connectButton.isEnabled).isTrue()
            coVerify(exactly = 0) { mcpRepository.rejectDeviceVerification(any()) }
            coVerify(exactly = 0) { linkWalletToDeviceUseCase(any()) }
            model.onDestroy()
        }

        @Test
        fun `GIVEN unlinked wallet selected WHEN linked THEN connect still requires explicit approval`() = runTest {
            // Arrange
            val selections = MutableSharedFlow<AccountId?>(replay = 1)
            selections.tryEmit(ACCOUNT_ID)
            every { selectorController.selectedAccount } returns selections
            every { getWalletLinkStatusUseCase(wallet) } returns flowOf(false)
            val model = createModel(testScope = this)
            advanceUntilIdle()

            // Act
            model.agentInfo().wallet.onClick()
            selections.emit(ACCOUNT_ID)
            advanceUntilIdle()
            model.walletLink().onLink()
            advanceUntilIdle()

            // Assert
            assertThat(model.agentInfo().connectButton.isLoading).isFalse()
            assertThat(model.agentInfo().connectButton.isEnabled).isTrue()
            coVerify(exactly = 1) { linkWalletToDeviceUseCase(wallet) }
            coVerify(exactly = 0) { mcpRepository.approveDeviceVerification(any(), any()) }
            verify(exactly = 0) { analytics.send(ofType<McpAuthorizationAnalyticsEvent.ButtonApprove>()) }
            model.onDestroy()
        }

        @Test
        fun `GIVEN linking screen WHEN balances update THEN linking screen remains`() = runTest {
            // Arrange
            every { getWalletLinkStatusUseCase(wallet) } returns flowOf(false)
            val selectedWallet = MutableStateFlow(wallet to mockk<AccountStatus.CryptoPortfolio>())
            every { selectorController.selectedAccountWithData(any()) } returns selectedWallet
            val model = createModel(testScope = this)
            advanceUntilIdle()
            model.agentInfo().connectButton.onClick()
            advanceUntilIdle()

            // Act
            selectedWallet.value = wallet to mockk<AccountStatus.CryptoPortfolio>()
            advanceUntilIdle()

            // Assert
            assertThat(model.uiState.value).isInstanceOf(McpPairUM.LinkWallet::class.java)
            coVerify(exactly = 0) { mcpRepository.approveDeviceVerification(any(), any()) }
            model.onDestroy()
        }

        @Test
        fun `GIVEN another unlinked wallet selected WHEN connected after linking THEN selected wallet approved`() = runTest {
            // Arrange
            val otherWalletId = UserWalletId("ddeeff")
            val otherAccountId = AccountId.forMainCryptoPortfolio(otherWalletId)
            val otherWallet = mockk<UserWallet.Cold> {
                every { walletId } returns otherWalletId
                every { name } returns "Other wallet"
            }
            val selections = MutableSharedFlow<AccountId?>(replay = 1)
            selections.tryEmit(ACCOUNT_ID)
            val selectedWallet = MutableStateFlow(wallet to mockk<AccountStatus.CryptoPortfolio>())
            val isLinked = MutableStateFlow(false)
            every { portfolioFetcher.data } returns flowOf(portfolioData(listOf(wallet, otherWallet)))
            every { selectorController.selectedAccount } returns selections
            every { selectorController.selectedAccountWithData(any()) } returns selectedWallet
            every { getWalletLinkStatusUseCase(otherWallet) } returns isLinked
            coEvery { linkWalletToDeviceUseCase(otherWallet) } coAnswers {
                isLinked.value = true
                Unit.right()
            }
            coEvery { mcpRepository.approveDeviceVerification(any(), otherWalletId) } returns
                McpDeviceVerificationResult(isSuccess = true).right()
            val model = createModel(testScope = this)
            advanceUntilIdle()

            // Act
            model.agentInfo().wallet.onClick()
            selectedWallet.value = otherWallet to mockk<AccountStatus.CryptoPortfolio>()
            selections.emit(otherAccountId)
            advanceUntilIdle()
            model.walletLink().onLink()
            advanceUntilIdle()
            model.agentInfo().connectButton.onClick()
            advanceUntilIdle()

            // Assert
            assertThat(model.uiState.value).isInstanceOf(McpPairUM.Success::class.java)
            coVerify(exactly = 1) { linkWalletToDeviceUseCase(otherWallet) }
            coVerify(exactly = 1) { mcpRepository.approveDeviceVerification(verification(), otherWalletId) }
            coVerify(exactly = 0) { mcpRepository.approveDeviceVerification(any(), WALLET_ID) }
            model.onDestroy()
        }

        @Test
        fun `GIVEN hot wallet unlinked WHEN connect clicked THEN linking requests confirmation`() = runTest {
            // Arrange
            val hotWallet = mockk<UserWallet.Hot> {
                every { walletId } returns WALLET_ID
                every { name } returns "Hot wallet"
            }
            every { selectorController.selectedAccountWithData(any()) } returns
                flowOf(hotWallet to mockk<AccountStatus.CryptoPortfolio>())
            every { getWalletLinkStatusUseCase(hotWallet) } returns flowOf(false)
            val model = createModel(testScope = this)
            advanceUntilIdle()

            // Act
            model.agentInfo().connectButton.onClick()
            advanceUntilIdle()

            // Assert
            assertThat(model.walletLink().isColdWallet).isFalse()
            model.walletLink().onLink()
            advanceUntilIdle()
            coVerify(exactly = 1) { linkWalletToDeviceUseCase(hotWallet) }
            assertThat(model.uiState.value).isInstanceOf(McpPairUM.Success::class.java)
            model.onDestroy()
        }

        private fun provideTestModels() = listOf(
            WalletLinkError.Cancelled,
            WalletLinkError.WrongCard,
            WalletLinkError.NotSupported,
            WalletLinkError.Failed(reason = "Registration failed"),
        )
    }

    @Nested
    inner class InitialWallet {

        @Test
        fun `GIVEN the app wallet is offered WHEN model created THEN it is preselected`() = runTest {
            // Arrange
            every { selectorController.selectedAccountSync } returns null
            every { selectedWalletOfTheApp() } returns otherWallet.right()

            // Act
            val model = createModel(testScope = this)
            advanceUntilIdle()

            // Assert
            verify(exactly = 1) { selectorController.selectAccount(OTHER_ACCOUNT_ID) }
            model.onDestroy()
        }

        @Test
        fun `GIVEN the app wallet is not offered WHEN model created THEN the first offered one is preselected`() =
            runTest {
                // Arrange
                every { selectorController.selectedAccountSync } returns null
                every { selectedWalletOfTheApp() } returns unofferedWallet.right()

                // Act
                val model = createModel(testScope = this)
                advanceUntilIdle()

                // Assert
                verify(exactly = 1) { selectorController.selectAccount(ACCOUNT_ID) }
                model.onDestroy()
            }

        @Test
        fun `GIVEN no wallet is offered WHEN model created THEN the sheet is closed`() = runTest {
            // Arrange
            every { portfolioFetcher.data } returns flowOf(portfolioData(wallets = emptyList()))

            // Act
            val model = createModel(testScope = this)
            advanceUntilIdle()

            // Assert
            verify(exactly = 1) { router.pop(any()) }
            assertThat(model.uiState.value).isEqualTo(McpPairUM.Loading)
            model.onDestroy()
        }
    }

    @Nested
    inner class Decline {

        @Test
        fun `GIVEN agent shown WHEN decline clicked THEN decline is sent`() = runTest {
            // Arrange
            val model = createModel(testScope = this)
            advanceUntilIdle()

            // Act
            model.agentInfo().onDecline()

            // Assert
            verify(exactly = 1) { analytics.send(McpAuthorizationAnalyticsEvent.ButtonDecline(verification())) }
            model.onDestroy()
        }

        @Test
        fun `GIVEN agent shown WHEN sheet closed THEN decline is sent`() = runTest {
            // Arrange
            val model = createModel(testScope = this)
            advanceUntilIdle()

            // Act
            model.onClose()

            // Assert
            verify(exactly = 1) { analytics.send(McpAuthorizationAnalyticsEvent.ButtonDecline(verification())) }
            model.onDestroy()
        }

        @Test
        fun `GIVEN agent connected WHEN sheet closed THEN decline is not sent`() = runTest {
            // Arrange
            val model = createModel(testScope = this)
            advanceUntilIdle()
            model.agentInfo().connectButton.onClick()
            advanceUntilIdle()

            // Act
            model.onClose()

            // Assert
            verify(exactly = 0) { analytics.send(ofType<McpAuthorizationAnalyticsEvent.ButtonDecline>()) }
            model.onDestroy()
        }

        @Test
        fun `GIVEN verification not loaded WHEN sheet closed THEN decline is not sent`() = runTest {
            // Arrange
            coEvery { mcpRepository.getDeviceVerification(USER_CODE) } returns IOException().left()
            val model = createModel(testScope = this)
            advanceUntilIdle()

            // Act
            model.onClose()

            // Assert
            verify(exactly = 0) { analytics.send(ofType<McpAuthorizationAnalyticsEvent.ButtonDecline>()) }
            model.onDestroy()
        }
    }

    private fun McpPairModel.agentInfo(): McpPairUM.AgentInfo = uiState.value as McpPairUM.AgentInfo

    private fun McpPairModel.walletLink(): McpPairUM.LinkWallet = uiState.value as McpPairUM.LinkWallet

    private fun createModel(testScope: TestScope): McpPairModel = McpPairModel(
        dispatchers = testScope.createTestingCoroutineDispatcherProvider(),
        appScope = TestAppScope(testScope.backgroundScope),
        router = router,
        systemNotificationsStateProvider = systemNotificationsStateProvider,
        settingsManager = settingsManager,
        mcpRepository = mcpRepository,
        enableAddressesSharingUseCase = enableAddressesSharingUseCase,
        getSelectedWalletSyncUseCase = getSelectedWalletSyncUseCase,
        getWalletLinkStatusUseCase = getWalletLinkStatusUseCase,
        linkWalletToDeviceUseCase = linkWalletToDeviceUseCase,
        messageSender = messageSender,
        analytics = analytics,
        selectorController = selectorController,
        portfolioFetcherFactory = portfolioFetcherFactory,
        paramsContainer = MutableParamsContainer(McpPairComponent.Params(McpRequest.Pair(userCode = USER_CODE))),
    )

    private fun portfolioData(wallets: List<UserWallet> = listOf(wallet, otherWallet)): PortfolioFetcher.Data = mockk {
        every { balances } returns wallets.associate { wallet ->
            wallet.walletId to mockk<PortfolioFetcher.PortfolioBalance> {
                every { accountsBalance.mainAccount.accountId } returns
                    AccountId.forMainCryptoPortfolio(wallet.walletId)
                every { userWallet } returns wallet
            }
        }
    }

    private fun MockKMatcherScope.selectedWalletOfTheApp() = getSelectedWalletSyncUseCase()

    private fun verification() = McpDeviceVerification(
        clientId = "client-id",
        clientOrigin = AGENT_ORIGIN,
        clientName = AGENT_NAME,
        clientIconUrl = null,
        scope = "scope",
        state = "state",
        userCode = USER_CODE,
    )

    data class ErrorCodeModel(val error: Throwable, val expected: String)

    private class TestAppScope(scope: CoroutineScope) : AppCoroutineScope, CoroutineScope by scope

    private companion object {
        const val USER_CODE = "user-code"
        const val AGENT_ORIGIN = "claude.ai"
        const val AGENT_NAME = "Claude"
        val WALLET_ID = UserWalletId("aabbcc")
        val OTHER_WALLET_ID = UserWalletId("ddeeff")
        val UNOFFERED_WALLET_ID = UserWalletId("001122")
        val OTHER_ACCOUNT_ID = AccountId.forMainCryptoPortfolio(OTHER_WALLET_ID)
        val ACCOUNT_ID = AccountId.forMainCryptoPortfolio(WALLET_ID)
    }
}