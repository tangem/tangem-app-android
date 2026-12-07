package com.tangem.features.details.model

import arrow.core.Either
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.core.navigation.Router
import com.tangem.core.decompose.ui.UiMessageSender
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.wallets.usecase.ApplyUserWalletListSortingUseCase
import com.tangem.domain.wallets.usecase.UnlockWalletUseCase
import com.tangem.feature.walletsettings.component.WalletSettingsFeatureEntry
import com.tangem.features.details.utils.UserWalletSaver
import com.tangem.features.wallet.utils.UserWalletsFetcher
import com.tangem.test.core.createTestingCoroutineDispatcherProvider
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

internal class UserWalletListModelUnlockTest {

    private val userWalletsFetcherFactory: UserWalletsFetcher.Factory = mockk()
    private val userWalletsFetcher: UserWalletsFetcher = mockk()
    private val router: Router = mockk(relaxUnitFun = true)
    private val messageSender: UiMessageSender = mockk(relaxUnitFun = true)
    private val userWalletSaver: UserWalletSaver = mockk(relaxUnitFun = true)
    private val unlockWalletUseCase: UnlockWalletUseCase = mockk()
    private val analyticsEventHandler: AnalyticsEventHandler = mockk(relaxUnitFun = true)
    private val applyUserWalletListSortingUseCase: ApplyUserWalletListSortingUseCase = mockk()

    @BeforeEach
    fun resetMocks() {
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
    fun `GIVEN wallet unlock in progress WHEN the wallet is tapped again THEN the second tap is ignored`() =
        runTest {
            // Arrange
            val unlockFinished = CompletableDeferred<Unit>()
            coEvery { unlockWalletUseCase(walletId, any()) } coAnswers {
                unlockFinished.await()
                Either.Right(Unit)
            }
            val model = createModel()
            val onWalletClick = capturedOnWalletClick()

            // Act
            onWalletClick(walletId)
            advanceUntilIdle()
            onWalletClick(walletId)
            advanceUntilIdle()
            unlockFinished.complete(Unit)
            advanceUntilIdle()

            // Assert
            coVerify(exactly = 1) { unlockWalletUseCase(walletId, AnalyticsParam.ScreensSources.Settings) }
            verify(exactly = 1) { router.push(WalletSettingsFeatureEntry(walletId)) }
            model.onDestroy()
        }

    @Test
    fun `GIVEN wallet unlock finished WHEN the wallet is tapped again THEN a new unlock starts`() = runTest {
        // Arrange
        coEvery { unlockWalletUseCase(walletId, any()) } returns Either.Right(Unit)
        val model = createModel()
        val onWalletClick = capturedOnWalletClick()

        // Act
        onWalletClick(walletId)
        advanceUntilIdle()
        onWalletClick(walletId)
        advanceUntilIdle()

        // Assert
        coVerify(exactly = 2) { unlockWalletUseCase(walletId, AnalyticsParam.ScreensSources.Settings) }
        model.onDestroy()
    }

    private fun capturedOnWalletClick(): (UserWalletId) -> Unit {
        val onWalletClick = slot<(UserWalletId) -> Unit>()
        verify { userWalletsFetcherFactory.create(any(), any(), any(), any(), capture(onWalletClick)) }
        return onWalletClick.captured
    }

    private fun TestScope.createModel(): UserWalletListModel {
        val model = UserWalletListModel(
            userWalletsFetcherFactory = userWalletsFetcherFactory,
            router = router,
            messageSender = messageSender,
            dispatchers = createTestingCoroutineDispatcherProvider(),
            userWalletSaver = userWalletSaver,
            unlockWalletUseCase = unlockWalletUseCase,
            analyticsEventHandler = analyticsEventHandler,
            signInAnalyticsEvents = mockk(relaxed = true),
            unlockWalletErrorHandler = mockk(relaxed = true),
            applyUserWalletListSortingUseCase = applyUserWalletListSortingUseCase,
        )
        advanceUntilIdle()
        return model
    }

    private companion object {
        val walletId = UserWalletId("011")
    }
}