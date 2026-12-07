package com.tangem.features.details.model

import com.google.common.truth.Truth.assertThat
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.analytics.models.AnalyticsEvent
import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.core.navigation.Router
import com.tangem.core.decompose.ui.UiMessageSender
import com.tangem.domain.wallets.analytics.Settings
import com.tangem.domain.wallets.usecase.ApplyUserWalletListSortingUseCase
import com.tangem.domain.wallets.usecase.UnlockWalletUseCase
import com.tangem.features.details.utils.UserWalletSaver
import com.tangem.features.wallet.utils.UserWalletsFetcher
import com.tangem.features.welcome.analytics.ExternalSignInAnalyticsEvents
import com.tangem.test.core.getEmittedValues
import com.tangem.utils.coroutines.TestingCoroutineDispatcherProvider
import io.mockk.*
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

@OptIn(ExperimentalCoroutinesApi::class)
internal class UserWalletListModelAddWalletTest {

    private val userWalletsFetcherFactory: UserWalletsFetcher.Factory = mockk()
    private val userWalletsFetcher: UserWalletsFetcher = mockk()
    private val router: Router = mockk(relaxUnitFun = true)
    private val messageSender: UiMessageSender = mockk(relaxUnitFun = true)
    private val userWalletSaver: UserWalletSaver = mockk(relaxUnitFun = true)
    private val unlockWalletUseCase: UnlockWalletUseCase = mockk()
    private val analyticsEventHandler: AnalyticsEventHandler = mockk(relaxUnitFun = true)
    private val signInAnalyticsEvents: ExternalSignInAnalyticsEvents = mockk {
        every { buttonAddWallet(AnalyticsParam.ScreensSources.Settings) } returns ADD_WALLET_EVENT
    }
    private val applyUserWalletListSortingUseCase: ApplyUserWalletListSortingUseCase = mockk()

    @BeforeEach
    fun setUp() {
        clearMocks(
            userWalletsFetcherFactory,
            userWalletsFetcher,
            router,
            messageSender,
            userWalletSaver,
            unlockWalletUseCase,
            analyticsEventHandler,
            applyUserWalletListSortingUseCase,
        )

        every { userWalletsFetcher.userWallets } returns flowOf(persistentListOf())
        every { userWalletsFetcherFactory.create(any(), any(), any(), any(), any()) } returns userWalletsFetcher
    }

    @Test
    fun `GIVEN wallet list WHEN add new wallet clicked THEN the add wallet sheet is requested`() = runTest {
        // Arrange
        val model = createModel(testScope = this)
        advanceUntilIdle()
        val sheetRequests = getEmittedValues(model.addWalletSheetRequests)

        // Act
        model.state.value.onAddNewWalletClick()
        advanceUntilIdle()

        // Assert
        assertThat(sheetRequests).containsExactly(Unit)
        assertThat(sentEvents()).containsExactly(ADD_WALLET_EVENT)
        verify(exactly = 0) { router.push(any()) }

        model.onDestroy()
    }

    @Test
    fun `GIVEN the sheet card row tapped WHEN the scan runs THEN the block shows the progress until it ends`() =
        runTest {
            // Arrange
            val scanFinished = CompletableDeferred<Unit>()
            coEvery { userWalletSaver.scanAndSaveUserWallet(any()) } coAnswers { scanFinished.await() }
            val model = createModel(testScope = this)
            advanceUntilIdle()
            val progress = getEmittedValues(model.state.map { it.isWalletSavingInProgress }.distinctUntilChanged())

            // Act
            model.addWalletModelCallbacks.onAddCardClick()
            advanceUntilIdle()
            scanFinished.complete(Unit)
            advanceUntilIdle()

            // Assert
            assertThat(progress).containsExactly(false, true, false).inOrder()
            coVerify(exactly = 1) { userWalletSaver.scanAndSaveUserWallet(any()) }
            verify(exactly = 0) { analyticsEventHandler.send(any<Settings.ButtonAddHardwareWallet>()) }

            model.onDestroy()
        }

    private fun sentEvents(): List<AnalyticsEvent> {
        val events = mutableListOf<AnalyticsEvent>()
        verify { analyticsEventHandler.send(capture(events)) }
        return events
    }

    private fun createModel(testScope: TestScope): UserWalletListModel {
        val testDispatcher = StandardTestDispatcher(testScope.testScheduler)

        return UserWalletListModel(
            userWalletsFetcherFactory = userWalletsFetcherFactory,
            router = router,
            messageSender = messageSender,
            dispatchers = TestingCoroutineDispatcherProvider(
                main = testDispatcher,
                mainImmediate = testDispatcher,
                io = testDispatcher,
                default = testDispatcher,
                single = testDispatcher,
            ),
            userWalletSaver = userWalletSaver,
            unlockWalletUseCase = unlockWalletUseCase,
            analyticsEventHandler = analyticsEventHandler,
            signInAnalyticsEvents = signInAnalyticsEvents,
            unlockWalletErrorHandler = mockk(relaxed = true),
            applyUserWalletListSortingUseCase = applyUserWalletListSortingUseCase,
        )
    }

    private companion object {
        val ADD_WALLET_EVENT = AnalyticsEvent(category = "Sign In", event = "Button - Add Wallet")
    }
}