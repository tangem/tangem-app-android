package com.tangem.features.welcome.impl.model

import arrow.core.Either
import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.common.ui.userwallet.state.UserWalletItemUM
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.analytics.api.AnalyticsSessionHandler
import com.tangem.core.analytics.models.AnalyticsEvent
import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.core.analytics.models.Basic
import com.tangem.core.analytics.utils.TrackingContextProxy
import com.tangem.core.navigation.Router
import com.tangem.core.decompose.ui.UiMessageSender
import com.tangem.domain.card.ScanCardProcessor
import com.tangem.domain.card.models.ScanConfig
import com.tangem.domain.common.wallets.UserWalletsListRepository
import com.tangem.domain.common.wallets.error.UnlockWalletError
import com.tangem.domain.models.scan.ScanResponse
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.settings.CanUseBiometryUseCase
import com.tangem.domain.wallets.builder.ColdUserWalletBuilder
import com.tangem.domain.wallets.repository.WalletsRepository
import com.tangem.domain.wallets.usecase.GetCompletedBackupsUseCase
import com.tangem.domain.wallets.usecase.IsWalletBackedUpUseCase
import com.tangem.domain.wallets.usecase.NonBiometricUnlockWalletUseCase
import com.tangem.domain.wallets.usecase.SaveWalletUseCase
import com.tangem.features.onboarding.v2.addresssync.AddressSyncAvailability
import com.tangem.features.onboarding.v2.entry.OnboardingFeatureEntry
import com.tangem.features.wallet.WalletFeatureEntry
import com.tangem.features.wallet.utils.UserWalletsFetcher
import com.tangem.features.welcome.impl.analytics.SignInAnalyticsEvent
import com.tangem.features.welcome.impl.ui.state.WelcomeUM
import com.tangem.test.core.createTestingCoroutineDispatcherProvider
import com.tangem.test.core.getEmittedValues
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.runs
import io.mockk.slot
import io.mockk.verify
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

internal class WelcomeModelTest {

    private val router: Router = mockk(relaxed = true)
    private val uiMessageSender: UiMessageSender = mockk(relaxed = true)
    private val userWalletsListRepository: UserWalletsListRepository = mockk(relaxed = true)
    private val nonBiometricUnlockWalletUseCase: NonBiometricUnlockWalletUseCase = mockk(relaxed = true)
    private val canUseBiometryUseCase: CanUseBiometryUseCase = mockk()
    private val coldUserWalletBuilderFactory: ColdUserWalletBuilder.Factory = mockk(relaxed = true)
    private val saveWalletUseCase: SaveWalletUseCase = mockk(relaxed = true)
    private val walletsRepository: WalletsRepository = mockk(relaxed = true)
    private val trackingContextProxy: TrackingContextProxy = mockk(relaxed = true)
    private val analyticsEventHandler: AnalyticsEventHandler = mockk()
    private val analyticsSessionHandler: AnalyticsSessionHandler = mockk(relaxed = true)
    private val isWalletBackedUpUseCase: IsWalletBackedUpUseCase = mockk(relaxed = true)
    private val getCompletedBackupsUseCase: GetCompletedBackupsUseCase = mockk(relaxed = true)
    private val userWalletsFetcherFactory: UserWalletsFetcher.Factory = mockk()
    private val userWalletsFetcher: UserWalletsFetcher = mockk()
    private val scanCardProcessor: ScanCardProcessor = mockk()
    private val addressSyncAvailability: AddressSyncAvailability = mockk()
    private val coldUserWalletBuilder: ColdUserWalletBuilder = mockk()
    private val scanResponse: ScanResponse = mockk()

    private val sentEvents = mutableListOf<AnalyticsEvent>()

    @BeforeEach
    fun resetMocks() {
        clearMocks(
            router,
            uiMessageSender,
            userWalletsListRepository,
            nonBiometricUnlockWalletUseCase,
            canUseBiometryUseCase,
            coldUserWalletBuilderFactory,
            saveWalletUseCase,
            walletsRepository,
            trackingContextProxy,
            analyticsEventHandler,
            analyticsSessionHandler,
            isWalletBackedUpUseCase,
            getCompletedBackupsUseCase,
            userWalletsFetcherFactory,
            userWalletsFetcher,
            scanCardProcessor,
            addressSyncAvailability,
            coldUserWalletBuilder,
        )
        sentEvents.clear()
        every { analyticsEventHandler.send(capture(sentEvents)) } just runs
        every { userWalletsFetcher.userWallets } returns MutableStateFlow(persistentListOf(walletItem))
        every { userWalletsFetcherFactory.create(any(), any(), any(), any(), any()) } returns userWalletsFetcher
        coEvery { userWalletsListRepository.userWalletsSync() } returns listOf(coldWallet)
        coEvery { canUseBiometryUseCase.strict() } returns false
        coEvery { scanCardProcessor.scan(any()) } just runs
        every { addressSyncAvailability.isAvailable(any()) } returns false
    }

    @Test
    fun `GIVEN saved wallets WHEN model created THEN screen opened sent with the wallet count`() = runTest {
        // Act
        val model = createModel()

        // Assert
        assertThat(sentEvents).containsExactly(SignInAnalyticsEvent.ScreenOpened(walletsCount = 1))
        model.onDestroy()
    }

    @Test
    fun `GIVEN biometric unlock cancelled WHEN unlock with biometric clicked THEN the button event is sent`() =
        runTest {
            // Arrange
            coEvery { canUseBiometryUseCase.strict() } returns true
            coEvery { walletsRepository.useBiometricAuthentication() } returns true
            coEvery { userWalletsListRepository.unlockAllWallets() } returns UnlockWalletError.UserCancelled.left()
            val model = createModel()
            sentEvents.clear()

            // Act
            model.selectWalletState().onUnlockWithBiometricClick()
            advanceUntilIdle()

            // Assert
            assertThat(sentEvents).containsExactly(SignInAnalyticsEvent.ButtonUnlockAllWithBiometric())
            coVerify(exactly = 2) { userWalletsListRepository.unlockAllWallets() }
            model.onDestroy()
        }

    @Test
    fun `GIVEN wallet selection WHEN add wallet clicked THEN the add wallet sheet is requested`() =
        runTest {
            // Arrange
            val model = createModel()
            val sheetRequests = getEmittedValues(model.addWalletSheetRequests)
            sentEvents.clear()

            // Act
            model.selectWalletState().addWalletClick()
            advanceUntilIdle()

            // Assert
            assertThat(sheetRequests).containsExactly(Unit)
            assertThat(sentEvents)
                .containsExactly(SignInAnalyticsEvent.ButtonAddWallet(AnalyticsParam.ScreensSources.SignIn))
            coVerify(exactly = 0) { scanCardProcessor.scan(any()) }
            model.onDestroy()
        }

    @Test
    fun `GIVEN the add wallet sheet WHEN its card row reports the tap THEN the card is scanned without a new event`() =
        runTest {
            // Arrange
            val model = createModel()
            sentEvents.clear()

            // Act
            model.addWalletModelCallbacks.onAddCardClick()
            advanceUntilIdle()

            // Assert
            assertThat(capturedScanConfig().analyticsSource).isEqualTo(AnalyticsParam.ScreensSources.SignIn)
            assertThat(sentEvents).isEmpty()
            model.onDestroy()
        }

    @Test
    fun `GIVEN biometric unlock succeeds WHEN lock screen left and destroyed THEN sign-in reported once`() = runTest {
        // Arrange
        coEvery { canUseBiometryUseCase.strict() } returns true
        coEvery { walletsRepository.useBiometricAuthentication() } returns true
        coEvery { userWalletsListRepository.unlockAllWallets() } returns Unit.right()

        // Act
        val model = createModel()
        model.onDestroy()

        // Assert
        verify(exactly = 1) { router.replaceAll(WalletFeatureEntry, onComplete = any()) }
        verify(exactly = 1) { analyticsSessionHandler.onSignedIn() }
    }

    @Test
    fun `GIVEN lock screen not left by its own navigation WHEN destroyed THEN sign-in reported once`() = runTest {
        // Arrange
        val model = createModel()

        // Act
        model.onDestroy()

        // Assert
        verify(exactly = 1) { analyticsSessionHandler.onSignedIn() }
    }

    @Test
    fun `GIVEN wallet unlock in progress WHEN the wallet is tapped again THEN the second tap is ignored`() =
        runTest {
            // Arrange
            val unlockFinished = CompletableDeferred<Unit>()
            every { coldWallet.walletId } returns walletId
            every { coldWallet.isLocked } returns true
            coEvery { nonBiometricUnlockWalletUseCase(walletId, any()) } coAnswers {
                unlockFinished.await()
                Either.Right(Unit)
            }
            val model = createModel()
            val onWalletClick = capturedOnWalletClick()
            sentEvents.clear()

            // Act
            onWalletClick(walletId)
            advanceUntilIdle()
            onWalletClick(walletId)
            advanceUntilIdle()
            unlockFinished.complete(Unit)
            advanceUntilIdle()

            // Assert
            coVerify(exactly = 1) { nonBiometricUnlockWalletUseCase(walletId, AnalyticsParam.ScreensSources.SignIn) }
            assertThat(sentEvents.filterIsInstance<SignInAnalyticsEvent.ButtonWallet>()).hasSize(1)
            model.onDestroy()
        }

    @Test
    fun `GIVEN unlocked card and mobile wallets WHEN the card is tapped THEN signed in sent with counts`() =
        runTest {
            // Arrange
            val hotWallet = mockk<UserWallet.Hot>()
            every { coldWallet.walletId } returns walletId
            every { coldWallet.isLocked } returns false
            every { coldWallet.isImported } returns false
            coEvery { userWalletsListRepository.userWalletsSync() } returns listOf(coldWallet, hotWallet)
            coEvery { isWalletBackedUpUseCase(coldWallet) } returns true
            coEvery { getCompletedBackupsUseCase(coldWallet) } returns emptySet()
            val model = createModel()
            val onWalletClick = capturedOnWalletClick()
            sentEvents.clear()

            // Act
            onWalletClick(walletId)
            advanceUntilIdle()

            // Assert
            assertThat(sentEvents.filterIsInstance<Basic.SignedIn>()).containsExactly(
                Basic.SignedIn(
                    signInType = AnalyticsParam.SignInType.NoSecurity,
                    walletsCount = 2,
                    mobileWalletsCount = 1,
                    isImported = false,
                    isBackedUp = true,
                ),
            )
            model.onDestroy()
        }

    @Test
    fun `GIVEN wallet unlock finished WHEN the wallet is tapped again THEN a new unlock starts`() =
        runTest {
            // Arrange
            every { coldWallet.walletId } returns walletId
            every { coldWallet.isLocked } returns true
            coEvery { nonBiometricUnlockWalletUseCase(walletId, any()) } returns Either.Left(UnlockWalletError.UserCancelled)
            val model = createModel()
            val onWalletClick = capturedOnWalletClick()

            // Act
            onWalletClick(walletId)
            advanceUntilIdle()
            onWalletClick(walletId)
            advanceUntilIdle()

            // Assert
            coVerify(exactly = 2) { nonBiometricUnlockWalletUseCase(walletId, AnalyticsParam.ScreensSources.SignIn) }
            model.onDestroy()
        }

    @Test
    fun `GIVEN address sync available WHEN a new card is saved THEN address sync opens`() =
        runTest {
            // Arrange
            givenScannedCardIsSaved()
            every { addressSyncAvailability.isAvailable(scanResponse) } returns true
            val model = createModel()

            // Act
            model.addWalletModelCallbacks.onAddCardClick()
            advanceUntilIdle()

            // Assert
            verify(exactly = 1) {
                router.replaceAll(
                    OnboardingFeatureEntry(
                        scanResponse = scanResponse,
                        mode = OnboardingFeatureEntry.Mode.AddressSync(userWalletId = walletId, isWalletStarted = false),
                    ),
                )
            }
            verify(exactly = 0) { router.replaceAll(WalletFeatureEntry) }
            model.onDestroy()
        }

    @Test
    fun `GIVEN address sync unavailable WHEN a new card is saved THEN the wallet opens`() =
        runTest {
            // Arrange
            givenScannedCardIsSaved()
            every { addressSyncAvailability.isAvailable(scanResponse) } returns false
            val model = createModel()

            // Act
            model.addWalletModelCallbacks.onAddCardClick()
            advanceUntilIdle()

            // Assert
            verify(exactly = 1) { router.replaceAll(WalletFeatureEntry) }
            model.onDestroy()
        }

    private fun givenScannedCardIsSaved() {
        every { coldWallet.walletId } returns walletId
        every { coldUserWalletBuilderFactory.create(scanResponse = scanResponse) } returns coldUserWalletBuilder
        coEvery { coldUserWalletBuilder.build() } returns coldWallet
        coEvery { saveWalletUseCase(userWallet = coldWallet, analyticsSource = any()) } returns Unit.right()
        coEvery { scanCardProcessor.scan(any()) } coAnswers {
            firstArg<ScanConfig>().callback.onSuccess(scanResponse)
        }
    }

    private fun capturedOnWalletClick(): (UserWalletId) -> Unit {
        val onWalletClick = slot<(UserWalletId) -> Unit>()
        verify { userWalletsFetcherFactory.create(any(), any(), any(), any(), capture(onWalletClick)) }
        return onWalletClick.captured
    }

    private fun capturedScanConfig(): ScanConfig {
        val config = slot<ScanConfig>()
        coVerify(exactly = 1) { scanCardProcessor.scan(capture(config)) }
        return config.captured
    }

    private fun WelcomeModel.selectWalletState(): WelcomeUM.SelectWallet =
        uiState.value as? WelcomeUM.SelectWallet ?: error("the screen is not on the wallet selection")

    private fun TestScope.createModel(): WelcomeModel {
        val model = WelcomeModel(
            dispatchers = createTestingCoroutineDispatcherProvider(),
            router = router,
            uiMessageSender = uiMessageSender,
            userWalletsListRepository = userWalletsListRepository,
            nonBiometricUnlockWalletUseCase = nonBiometricUnlockWalletUseCase,
            canUseBiometryUseCase = canUseBiometryUseCase,
            coldUserWalletBuilderFactory = coldUserWalletBuilderFactory,
            saveWalletUseCase = saveWalletUseCase,
            walletsRepository = walletsRepository,
            trackingContextProxy = trackingContextProxy,
            analyticsEventHandler = analyticsEventHandler,
            analyticsSessionHandler = analyticsSessionHandler,
            isWalletBackedUpUseCase = isWalletBackedUpUseCase,
            getCompletedBackupsUseCase = getCompletedBackupsUseCase,
            userWalletsFetcherFactory = userWalletsFetcherFactory,
            scanCardProcessor = scanCardProcessor,
            messageSender = uiMessageSender,
            addressSyncAvailability = addressSyncAvailability,
            unlockWalletErrorHandler = mockk(relaxed = true),
        )
        advanceUntilIdle()
        return model
    }

    private companion object {
        val walletId = UserWalletId("011")
        val walletItem: UserWalletItemUM = mockk()
        val coldWallet: UserWallet.Cold = mockk()
    }
}