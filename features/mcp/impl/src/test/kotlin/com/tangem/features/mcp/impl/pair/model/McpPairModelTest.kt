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
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.message.DialogMessage
import com.tangem.domain.mcp.models.McpWalletNotLinkedException
import com.tangem.domain.mcp.models.McpDeviceVerification
import com.tangem.domain.mcp.models.McpDeviceVerificationResult
import com.tangem.domain.mcp.models.McpRequest
import com.tangem.domain.mcp.models.analytics.McpAuthorizationAnalyticsEvent
import com.tangem.domain.mcp.repository.McpRepository
import com.tangem.domain.models.account.AccountId
import com.tangem.domain.models.account.AccountStatus
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.wallets.repository.WalletsRepository
import com.tangem.domain.wallets.usecase.EnableAddressesSharingUseCase
import com.tangem.domain.wallets.usecase.GetSelectedWalletSyncUseCase
import com.tangem.features.commonfeatures.api.portfolioselector.PortfolioFetcher
import com.tangem.features.commonfeatures.api.portfolioselector.PortfolioSelectorController
import com.tangem.features.mcp.impl.R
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
    private val walletLinkGate: McpWalletLinkGate = mockk()
    private val walletsRepository: WalletsRepository = mockk()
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
            walletLinkGate,
            walletsRepository,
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
        coEvery { walletLinkGate.ensureLinked(any()) } returns McpLinkResult.Linked
        every { walletLinkGate.isEnabled } returns true
        every { walletLinkGate.canBeLinked(any()) } returns true
        coEvery { walletLinkGate.relink(any()) } returns McpLinkResult.Linked
        coEvery { walletsRepository.isWalletRegistered(any()) } returns true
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
            ErrorCodeModel(error = McpWalletNotLinkedException(), expected = "403"),
        )

        @Test
        fun `GIVEN linking toggle off WHEN approval refused as not linked THEN failure reports 403 without relink`() =
            runTest {
                // Arrange
                every { walletLinkGate.isEnabled } returns false
                coEvery { mcpRepository.approveDeviceVerification(any(), WALLET_ID) } returns
                    McpWalletNotLinkedException().left()
                val pairModel = createModel(testScope = this)
                advanceUntilIdle()

                // Act
                pairModel.agentInfo().connectButton.onClick()
                advanceUntilIdle()

                // Assert
                verify(exactly = 1) {
                    analytics.send(McpAuthorizationAnalyticsEvent.AuthorizationFailed(errorCode = "403"))
                }
                coVerify(exactly = 0) { walletLinkGate.relink(any()) }
                pairModel.onDestroy()
            }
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
    inner class WalletLinkingDisabled {

        @BeforeEach
        fun disableLinking() {
            every { walletLinkGate.isEnabled } returns false
        }

        @Test
        fun `GIVEN legacy connect awaiting permission WHEN wallet clicked THEN selector opens`() = runTest {
            // Arrange
            every { systemNotificationsStateProvider.areNotificationsEnabled() } returns false
            val model = createModel(testScope = this)
            advanceUntilIdle()
            var stack = listOf<McpPairRoutes>(McpPairRoutes.AgentInfo)
            model.stackNavigation.subscribe { stack = it.transformer(stack) }
            model.agentInfo().connectButton.onClick()
            advanceUntilIdle()

            // Act
            model.agentInfo().wallet.onClick()

            // Assert
            assertThat(stack.last()).isEqualTo(McpPairRoutes.PortfolioSelector)
            model.onDestroy()
        }

        @Test
        fun `GIVEN registered wallet WHEN connect clicked THEN approved without linking`() = runTest {
            // Arrange
            val model = createModel(testScope = this)
            advanceUntilIdle()

            // Act
            model.agentInfo().connectButton.onClick()
            advanceUntilIdle()

            // Assert
            coVerify(exactly = 0) { walletLinkGate.ensureLinked(any()) }
            coVerify(exactly = 1) { mcpRepository.approveDeviceVerification(any(), WALLET_ID) }
            model.onDestroy()
        }

        @Test
        fun `GIVEN wallet not registered WHEN connect clicked THEN alert is shown and approval is not requested`() =
            runTest {
                // Arrange
                coEvery { walletsRepository.isWalletRegistered(WALLET_ID) } returns false
                val model = createModel(testScope = this)
                advanceUntilIdle()

                // Act
                model.agentInfo().connectButton.onClick()
                advanceUntilIdle()

                // Assert
                verify(exactly = 1) { messageSender.send(needsSyncAlert()) }
                coVerify(exactly = 0) { mcpRepository.approveDeviceVerification(any(), any()) }
                coVerify(exactly = 0) { walletLinkGate.ensureLinked(any()) }
                model.onDestroy()
            }

        @Test
        fun `GIVEN wallet not registered WHEN picked in selector THEN alert is shown and linking is not requested`() =
            runTest {
                // Arrange
                val selections = MutableSharedFlow<AccountId?>(replay = 1)
                selections.tryEmit(ACCOUNT_ID)
                every { selectorController.selectedAccount } returns selections
                coEvery { walletsRepository.isWalletRegistered(OTHER_WALLET_ID) } returns false
                val model = createModel(testScope = this)
                advanceUntilIdle()

                // Act
                selections.emit(OTHER_ACCOUNT_ID)
                advanceUntilIdle()

                // Assert
                verify(exactly = 1) { messageSender.send(needsSyncAlert()) }
                coVerify(exactly = 0) { walletLinkGate.ensureLinked(any()) }
                model.onDestroy()
            }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class WalletLinking {

        @Test
        fun `GIVEN link host unavailable WHEN connect clicked THEN show retry message and allow retry`() = runTest {
            // Arrange
            coEvery { walletLinkGate.ensureLinked(wallet) } returnsMany
                listOf(McpLinkResult.TryLater, McpLinkResult.Linked)
            val model = createModel(testScope = this)
            advanceUntilIdle()

            // Act
            model.agentInfo().connectButton.onClick()
            advanceUntilIdle()

            // Assert
            verify(exactly = 1) { messageSender.send(any<DialogMessage>()) }
            coVerify(exactly = 0) { mcpRepository.approveDeviceVerification(any(), any()) }
            model.agentInfo().connectButton.onClick()
            advanceUntilIdle()
            coVerify(exactly = 1) { mcpRepository.approveDeviceVerification(any(), WALLET_ID) }
            model.onDestroy()
        }

        @Test
        fun `GIVEN wallet that can not be linked WHEN connect clicked THEN connect stops without retry message`() =
            runTest {
                // Arrange
                coEvery { walletLinkGate.ensureLinked(wallet) } returns McpLinkResult.NotSupported
                val model = createModel(testScope = this)
                advanceUntilIdle()

                // Act
                model.agentInfo().connectButton.onClick()
                advanceUntilIdle()

                // Assert
                assertThat(model.agentInfo().connectButton.isLoading).isFalse()
                verify(exactly = 0) { messageSender.send(any<DialogMessage>()) }
                coVerify(exactly = 0) { mcpRepository.approveDeviceVerification(any(), any()) }
                model.onDestroy()
            }

        @Test
        fun `GIVEN unlinked wallet WHEN connect clicked THEN linking requested and approval waits for it`() = runTest {
            // Arrange
            val linking = CompletableDeferred<McpLinkResult>()
            coEvery { walletLinkGate.ensureLinked(wallet) } coAnswers { linking.await() }
            val model = createModel(testScope = this)
            advanceUntilIdle()

            // Act
            model.agentInfo().connectButton.onClick()
            advanceUntilIdle()

            // Assert
            assertThat(model.agentInfo().connectButton.isLoading).isTrue()
            coVerify(exactly = 1) { walletLinkGate.ensureLinked(wallet) }
            coVerify(exactly = 0) { mcpRepository.approveDeviceVerification(any(), any()) }
            model.onDestroy()
        }

        @Test
        fun `GIVEN connection awaiting linking WHEN wallet linked THEN original verification approved once`() = runTest {
            // Arrange
            val linking = CompletableDeferred<McpLinkResult>()
            coEvery { walletLinkGate.ensureLinked(wallet) } coAnswers { linking.await() }
            val model = createModel(testScope = this)
            advanceUntilIdle()
            model.agentInfo().connectButton.onClick()
            advanceUntilIdle()

            // Act
            linking.complete(McpLinkResult.Linked)
            advanceUntilIdle()

            // Assert
            assertThat(model.uiState.value).isInstanceOf(McpPairUM.Success::class.java)
            coVerify(exactly = 1) { mcpRepository.approveDeviceVerification(verification(), WALLET_ID) }
            coVerify(exactly = 0) { mcpRepository.rejectDeviceVerification(any()) }
            verify(exactly = 1) { analytics.send(McpAuthorizationAnalyticsEvent.ButtonApprove(verification())) }
            model.onDestroy()
        }

        @Test
        fun `GIVEN unlinked wallet and notifications off WHEN linked THEN permission required before approval`() = runTest {
            // Arrange
            every { systemNotificationsStateProvider.areNotificationsEnabled() } returns false
            val model = createModel(testScope = this)
            advanceUntilIdle()

            // Act
            model.agentInfo().connectButton.onClick()
            advanceUntilIdle()
            model.onPushPermissionResult()
            advanceUntilIdle()

            // Assert
            assertThat(model.agentInfo().notificationsWarning).isNotNull()
            coVerify(exactly = 0) { mcpRepository.approveDeviceVerification(any(), any()) }
            model.onDestroy()
        }

        @Test
        fun `GIVEN linking dismissed WHEN connect clicked THEN agent retried later and verification retained`() = runTest {
            // Arrange
            coEvery { walletLinkGate.ensureLinked(wallet) } returnsMany listOf(McpLinkResult.Dismissed, McpLinkResult.Linked)
            val model = createModel(testScope = this)
            advanceUntilIdle()

            // Act
            model.agentInfo().connectButton.onClick()
            advanceUntilIdle()

            // Assert
            assertThat(model.agentInfo().connectButton.isLoading).isFalse()
            assertThat(model.agentInfo().connectButton.isEnabled).isTrue()
            coVerify(exactly = 0) { mcpRepository.approveDeviceVerification(any(), any()) }
            coVerify(exactly = 0) { mcpRepository.rejectDeviceVerification(any()) }
            model.agentInfo().connectButton.onClick()
            advanceUntilIdle()
            assertThat(model.uiState.value).isInstanceOf(McpPairUM.Success::class.java)
            model.onDestroy()
        }

        @Test
        fun `GIVEN linking in progress WHEN connect clicked again THEN single linking request`() = runTest {
            // Arrange
            val linking = CompletableDeferred<McpLinkResult>()
            coEvery { walletLinkGate.ensureLinked(wallet) } coAnswers { linking.await() }
            val model = createModel(testScope = this)
            advanceUntilIdle()
            val onConnect = model.agentInfo().connectButton.onClick
            onConnect()
            advanceUntilIdle()

            // Act
            onConnect()
            advanceUntilIdle()

            // Assert
            coVerify(exactly = 1) { walletLinkGate.ensureLinked(wallet) }
            model.onDestroy()
        }

        @Test
        fun `GIVEN another wallet selected WHEN selection completes THEN linking waits for connect`() = runTest {
            // Arrange
            val selections = MutableSharedFlow<AccountId?>(replay = 1)
            selections.tryEmit(ACCOUNT_ID)
            every { selectorController.selectedAccount } returns selections
            val model = createModel(testScope = this)
            advanceUntilIdle()

            // Act
            model.agentInfo().wallet.onClick()
            selections.emit(OTHER_ACCOUNT_ID)
            advanceUntilIdle()

            // Assert
            assertThat(model.agentInfo().connectButton.isLoading).isFalse()
            assertThat(model.agentInfo().connectButton.isEnabled).isTrue()
            coVerify(exactly = 0) { walletLinkGate.ensureLinked(any()) }
            coVerify(exactly = 0) { mcpRepository.approveDeviceVerification(any(), any()) }
            verify(exactly = 0) { analytics.send(ofType<McpAuthorizationAnalyticsEvent.ButtonApprove>()) }
            model.onDestroy()
        }

        @Test
        fun `GIVEN another wallet linked after selection WHEN connect clicked THEN selected wallet approved`() = runTest {
            // Arrange
            val selections = MutableSharedFlow<AccountId?>(replay = 1)
            selections.tryEmit(ACCOUNT_ID)
            val selectedWallet = MutableStateFlow(wallet to mockk<AccountStatus.CryptoPortfolio>())
            every { selectorController.selectedAccount } returns selections
            every { selectorController.selectedAccountWithData(any()) } returns selectedWallet
            coEvery { mcpRepository.approveDeviceVerification(any(), OTHER_WALLET_ID) } returns
                McpDeviceVerificationResult(isSuccess = true).right()
            val model = createModel(testScope = this)
            advanceUntilIdle()

            // Act
            model.agentInfo().wallet.onClick()
            selectedWallet.value = otherWallet to mockk<AccountStatus.CryptoPortfolio>()
            selections.emit(OTHER_ACCOUNT_ID)
            advanceUntilIdle()
            model.agentInfo().connectButton.onClick()
            advanceUntilIdle()

            // Assert
            assertThat(model.uiState.value).isInstanceOf(McpPairUM.Success::class.java)
            coVerify(exactly = 1) { mcpRepository.approveDeviceVerification(verification(), OTHER_WALLET_ID) }
            coVerify(exactly = 0) { mcpRepository.approveDeviceVerification(any(), WALLET_ID) }
            model.onDestroy()
        }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class PendingConnect {

        @Test
        fun `GIVEN connect awaiting permission WHEN selection changes THEN tapped wallet approved`() = runTest {
            // Arrange
            every { systemNotificationsStateProvider.areNotificationsEnabled() } returns false
            val selections = MutableSharedFlow<AccountId?>(replay = 1)
            selections.tryEmit(ACCOUNT_ID)
            every { selectorController.selectedAccount } returns selections
            coEvery { mcpRepository.approveDeviceVerification(any(), OTHER_WALLET_ID) } returns
                McpDeviceVerificationResult(isSuccess = true).right()
            val model = createModel(testScope = this)
            advanceUntilIdle()
            model.agentInfo().connectButton.onClick()
            advanceUntilIdle()
            every { selectorController.selectedAccountSync } returns OTHER_ACCOUNT_ID
            selections.emit(OTHER_ACCOUNT_ID)
            advanceUntilIdle()
            every { systemNotificationsStateProvider.areNotificationsEnabled() } returns true

            // Act
            model.onPushPermissionResult()
            advanceUntilIdle()

            // Assert
            coVerify(exactly = 1) { mcpRepository.approveDeviceVerification(verification(), WALLET_ID) }
            coVerify(exactly = 0) { mcpRepository.approveDeviceVerification(any(), OTHER_WALLET_ID) }
            model.onDestroy()
        }

        @Test
        fun `GIVEN no connect pending WHEN permission result THEN nothing approved`() = runTest {
            // Arrange
            val model = createModel(testScope = this)
            advanceUntilIdle()

            // Act
            model.onPushPermissionResult()
            advanceUntilIdle()

            // Assert
            coVerify(exactly = 0) { mcpRepository.approveDeviceVerification(any(), any()) }
            model.onDestroy()
        }

        @Test
        fun `GIVEN connect awaiting linking WHEN selection completes THEN pending connect keeps loading`() = runTest {
            // Arrange
            val linking = CompletableDeferred<McpLinkResult>()
            val selections = MutableSharedFlow<AccountId?>(replay = 1)
            selections.tryEmit(ACCOUNT_ID)
            every { selectorController.selectedAccount } returns selections
            coEvery { walletLinkGate.ensureLinked(wallet) } coAnswers { linking.await() }
            val model = createModel(testScope = this)
            advanceUntilIdle()
            model.agentInfo().connectButton.onClick()
            advanceUntilIdle()

            // Act
            selections.emit(OTHER_ACCOUNT_ID)
            advanceUntilIdle()

            // Assert
            assertThat(model.agentInfo().connectButton.isLoading).isTrue()
            coVerify(exactly = 0) { walletLinkGate.ensureLinked(otherWallet) }
            linking.complete(McpLinkResult.Linked)
            advanceUntilIdle()
            coVerify(exactly = 1) { mcpRepository.approveDeviceVerification(verification(), WALLET_ID) }
            model.onDestroy()
        }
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
        fun `GIVEN no linkable wallet WHEN model created THEN no compatible alert shown and sheet closed`() = runTest {
            // Arrange
            every { walletLinkGate.canBeLinked(any()) } returns false

            // Act
            val model = createModel(testScope = this)
            advanceUntilIdle()

            // Assert
            verify(exactly = 1) {
                messageSender.send(
                    match<DialogMessage> { dialog ->
                        (dialog.title as? TextReference.Res)?.id ==
                            R.string.mcp_connection_request_no_compatible_wallet_title
                    },
                )
            }
            verify(exactly = 1) { router.pop(any()) }
            model.onDestroy()
        }

        @Test
        fun `GIVEN backend says wallet not linked WHEN connect clicked THEN wallet relinked and approval retried`() =
            runTest {
                // Arrange
                coEvery { mcpRepository.approveDeviceVerification(any(), WALLET_ID) } returnsMany listOf(
                    McpWalletNotLinkedException().left(),
                    McpDeviceVerificationResult(isSuccess = true).right(),
                )
                coEvery { walletLinkGate.relink(wallet) } returns McpLinkResult.Linked
                val model = createModel(testScope = this)
                advanceUntilIdle()

                // Act
                model.agentInfo().connectButton.onClick()
                advanceUntilIdle()

                // Assert
                assertThat(model.uiState.value).isInstanceOf(McpPairUM.Success::class.java)
                coVerify(exactly = 1) { walletLinkGate.relink(wallet) }
                coVerify(exactly = 2) { mcpRepository.approveDeviceVerification(verification(), WALLET_ID) }
                model.onDestroy()
            }

        @Test
        fun `GIVEN relink dismissed WHEN backend says wallet not linked THEN connect stops and sheet stays`() =
            runTest {
                // Arrange
                coEvery { mcpRepository.approveDeviceVerification(any(), WALLET_ID) } returns
                    McpWalletNotLinkedException().left()
                coEvery { walletLinkGate.relink(wallet) } returns McpLinkResult.Dismissed
                val model = createModel(testScope = this)
                advanceUntilIdle()

                // Act
                model.agentInfo().connectButton.onClick()
                advanceUntilIdle()

                // Assert
                assertThat(model.agentInfo().connectButton.isLoading).isFalse()
                coVerify(exactly = 1) { mcpRepository.approveDeviceVerification(any(), any()) }
                verify(exactly = 0) { router.pop(any()) }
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

    private fun createModel(testScope: TestScope): McpPairModel = McpPairModel(
        dispatchers = testScope.createTestingCoroutineDispatcherProvider(),
        appScope = TestAppScope(testScope.backgroundScope),
        router = router,
        systemNotificationsStateProvider = systemNotificationsStateProvider,
        settingsManager = settingsManager,
        mcpRepository = mcpRepository,
        enableAddressesSharingUseCase = enableAddressesSharingUseCase,
        getSelectedWalletSyncUseCase = getSelectedWalletSyncUseCase,
        walletLinkGate = walletLinkGate,
        walletsRepository = walletsRepository,
        messageSender = messageSender,
        analytics = analytics,
        selectorController = selectorController,
        portfolioFetcherFactory = portfolioFetcherFactory,
        paramsContainer = MutableParamsContainer(McpPairComponent.Params(McpRequest.Pair(userCode = USER_CODE))),
    )

    private fun portfolioData(wallets: List<UserWallet> = listOf(wallet, otherWallet)) = PortfolioFetcher.Data(
        appCurrency = mockk(),
        isBalanceHidden = false,
        balances = wallets.associate { wallet ->
            wallet.walletId to mockk<PortfolioFetcher.PortfolioBalance> {
                every { accountsBalance.mainAccount.accountId } returns
                    AccountId.forMainCryptoPortfolio(wallet.walletId)
                every { accountsBalance.accountStatuses } returns emptyList()
                every { userWallet } returns wallet
            }
        },
    )

    private fun MockKMatcherScope.needsSyncAlert() = match<DialogMessage> { dialog ->
        (dialog.title as? TextReference.Res)?.id == R.string.mcp_connection_request_wallet_needs_sync_title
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