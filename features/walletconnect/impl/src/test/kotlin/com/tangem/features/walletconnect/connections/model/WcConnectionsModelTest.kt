package com.tangem.features.walletconnect.connections.model

import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.decompose.model.MutableParamsContainer
import com.tangem.core.decompose.navigation.Router
import com.tangem.core.decompose.ui.UiMessage
import com.tangem.core.decompose.ui.UiMessageSender
import com.tangem.core.ui.message.DialogMessage
import com.tangem.domain.account.status.usecase.IsAccountsModeEnabledUseCase
import com.tangem.domain.account.supplier.MultiAccountListSupplier
import com.tangem.domain.mcp.McpRequestService
import com.tangem.domain.mcp.repository.McpRepository
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.qrscanning.models.RawQrResult
import com.tangem.domain.qrscanning.usecases.ListenToQrScanningUseCase
import com.tangem.domain.walletconnect.ConnectionsAnalyticEvents
import com.tangem.domain.walletconnect.WcAnalyticEvents
import com.tangem.domain.walletconnect.WcPairService
import com.tangem.domain.walletconnect.usecase.WcSessionsUseCase
import com.tangem.domain.walletconnect.usecase.disconnect.WcDisconnectUseCase
import com.tangem.domain.wallets.usecase.GetWalletsUseCase
import com.tangem.features.walletconnect.connections.components.WcConnectionsComponent
import com.tangem.test.core.createTestingCoroutineDispatcherProvider
import com.tangem.domain.core.lce.Lce
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.qrscanning.models.QrResultSource
import com.tangem.domain.qrscanning.models.SourceType
import com.tangem.features.walletconnect.connections.entity.WcConnections
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.flowOf
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance

@OptIn(ExperimentalCoroutinesApi::class)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class WcConnectionsModelTest {

    private val router: Router = mockk(relaxed = true)
    private val uiMessageSender: UiMessageSender = mockk(relaxed = true)
    private val listenToQrScanningUseCase: ListenToQrScanningUseCase = mockk()
    private val wcSessionsUseCase: WcSessionsUseCase = mockk()
    private val getWalletsUseCase: GetWalletsUseCase = mockk()
    private val wcDisconnectUseCase: WcDisconnectUseCase = mockk()
    private val multiAccountListSupplier: MultiAccountListSupplier = mockk()
    private val isAccountsModeEnabledUseCase: IsAccountsModeEnabledUseCase = mockk()
    private val wcPairService: WcPairService = mockk()
    private val mcpRequestService: McpRequestService = mockk()
    private val mcpRepository: McpRepository = mockk()
    private val analytics: AnalyticsEventHandler = mockk(relaxUnitFun = true)

    @BeforeEach
    fun setUp() {
        clearMocks(
            uiMessageSender,
            listenToQrScanningUseCase,
            wcSessionsUseCase,
            getWalletsUseCase,
            wcDisconnectUseCase,
            multiAccountListSupplier,
            isAccountsModeEnabledUseCase,
            mcpRepository,
            wcPairService,
            analytics,
        )
        every { listenToQrScanningUseCase.listen(any()) } returns emptyFlow<RawQrResult>().right()
        every { wcSessionsUseCase() } returns emptyFlow()
        every { getWalletsUseCase() } returns emptyFlow()
        every { isAccountsModeEnabledUseCase() } returns emptyFlow()
        every { multiAccountListSupplier(Unit) } returns emptyFlow()
        every { mcpRepository.getSessions() } returns emptyFlow()
        coEvery { mcpRepository.revokeAllSessions() } returns Unit
        coEvery { wcDisconnectUseCase.disconnectAll() } returns Unit
        every { wcPairService.pair(any()) } returns Unit
    }

    @Test
    fun `GIVEN another wallet tab selected WHEN dApp QR scanned THEN pairs with the selected wallet`() = runTest {
        // Arrange
        val qrResults = MutableSharedFlow<RawQrResult>()
        every { listenToQrScanningUseCase.listen(any()) } returns qrResults.right()
        givenUnlockedWallets(wallet(id = OPENER_WALLET_ID), wallet(id = OTHER_WALLET_ID))
        val connectionsModel = createModel(testScope = this)
        advanceUntilIdle()
        (connectionsModel.uiState.value.connections as WcConnections.Content).onWalletSelect(OTHER_WALLET_ID)
        advanceUntilIdle()

        // Act
        qrResults.emit(dAppQrResult())
        advanceUntilIdle()

        // Assert
        verify(exactly = 1) { wcPairService.pair(match { it.userWalletId == UserWalletId(OTHER_WALLET_ID) }) }
        connectionsModel.onDestroy()
    }

    @Test
    fun `GIVEN screen opened from a non-first wallet WHEN tabs built THEN that wallet's tab is selected`() = runTest {
        // Arrange
        givenUnlockedWallets(wallet(id = OTHER_WALLET_ID), wallet(id = OPENER_WALLET_ID))

        // Act
        val connectionsModel = createModel(testScope = this)
        advanceUntilIdle()

        // Assert
        val content = connectionsModel.uiState.value.connections as WcConnections.Content
        assertThat(content.selectedWalletId).isEqualTo(OPENER_WALLET_ID)
        connectionsModel.onDestroy()
    }

    @Test
    fun `GIVEN tabs not built yet WHEN dApp QR scanned THEN pairs with the wallet the screen was opened for`() =
        runTest {
            // Arrange
            val qrResults = MutableSharedFlow<RawQrResult>()
            every { listenToQrScanningUseCase.listen(any()) } returns qrResults.right()
            val connectionsModel = createModel(testScope = this)
            advanceUntilIdle()

            // Act
            qrResults.emit(dAppQrResult())
            advanceUntilIdle()

            // Assert
            verify(exactly = 1) { wcPairService.pair(match { it.userWalletId == UserWalletId(OPENER_WALLET_ID) }) }
            connectionsModel.onDestroy()
        }

    private fun givenUnlockedWallets(vararg wallets: UserWallet) {
        every { getWalletsUseCase() } returns flowOf(wallets.toList())
        every { wcSessionsUseCase() } returns flowOf(emptyMap())
        every { isAccountsModeEnabledUseCase() } returns flowOf(false)
        every { multiAccountListSupplier(Unit) } returns flowOf(emptyList())
        every { mcpRepository.getSessions() } returns flowOf(Lce.Content(emptyList()))
    }

    private fun wallet(id: String): UserWallet {
        val hot: UserWallet.Hot = mockk()
        every { hot.walletId } returns UserWalletId(id)
        every { hot.name } returns "Wallet $id"
        every { hot.isLocked } returns false
        return hot
    }

    private fun dAppQrResult() = RawQrResult(
        qrCode = "wc:topic@2?relay-protocol=irn&symKey=key",
        resultSource = QrResultSource.CAMERA,
        requestSource = SourceType.WALLET_CONNECT,
    )

    @Test
    fun `GIVEN connections screen WHEN screen opened THEN connections screen opened event is sent`() = runTest {
        // Act
        val connectionsModel = createModel(testScope = this)
        advanceUntilIdle()

        // Assert
        verify(exactly = 1) { analytics.send(ConnectionsAnalyticEvents.ScreenOpened()) }
        verify(exactly = 0) { analytics.send(ofType<WcAnalyticEvents.ScreenOpened>()) }
        connectionsModel.onDestroy()
    }

    @Test
    fun `GIVEN disconnect all dialog WHEN confirmed THEN connections disconnect all event is sent`() = runTest {
        // Arrange
        val messages = mutableListOf<UiMessage>()
        every { uiMessageSender.send(capture(messages)) } returns Unit
        val connectionsModel = createModel(testScope = this)
        advanceUntilIdle()
        connectionsModel.uiState.value.topAppBarConfig.disconnectAllItem.onClick()

        // Act
        messages.filterIsInstance<DialogMessage>().single().firstAction.onClick()
        advanceUntilIdle()

        // Assert
        verify(exactly = 1) { analytics.send(ConnectionsAnalyticEvents.ButtonDisconnectAll()) }
        verify(exactly = 0) { analytics.send(ofType<WcAnalyticEvents.ButtonDisconnectAll>()) }
        coVerify(exactly = 1) { mcpRepository.revokeAllSessions() }
        connectionsModel.onDestroy()
    }

    @Test
    fun `GIVEN disconnect all dialog WHEN cancelled THEN no disconnect all event is sent`() = runTest {
        // Arrange
        val messages = mutableListOf<UiMessage>()
        every { uiMessageSender.send(capture(messages)) } returns Unit
        val connectionsModel = createModel(testScope = this)
        advanceUntilIdle()

        // Act
        connectionsModel.uiState.value.topAppBarConfig.disconnectAllItem.onClick()
        advanceUntilIdle()

        // Assert
        verify(exactly = 0) { analytics.send(ofType<ConnectionsAnalyticEvents.ButtonDisconnectAll>()) }
        verify(exactly = 0) { analytics.send(ofType<WcAnalyticEvents.ButtonDisconnectAll>()) }
        connectionsModel.onDestroy()
    }

    private fun createModel(testScope: TestScope) = WcConnectionsModel(
        router = router,
        uiMessageSender = uiMessageSender,
        listenToQrScanningUseCase = listenToQrScanningUseCase,
        wcSessionsUseCase = wcSessionsUseCase,
        getWalletsUseCase = getWalletsUseCase,
        wcDisconnectUseCase = wcDisconnectUseCase,
        multiAccountListSupplier = multiAccountListSupplier,
        isAccountsModeEnabledUseCase = isAccountsModeEnabledUseCase,
        wcPairService = wcPairService,
        mcpRequestService = mcpRequestService,
        mcpRepository = mcpRepository,
        dispatchers = testScope.createTestingCoroutineDispatcherProvider(),
        analytics = analytics,
        paramsContainer = MutableParamsContainer(WcConnectionsComponent.Params(UserWalletId(OPENER_WALLET_ID))),
    )

    private companion object {
        const val OPENER_WALLET_ID = "aabbcc"
        const val OTHER_WALLET_ID = "ddeeff"
    }
}