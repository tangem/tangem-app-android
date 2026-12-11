package com.tangem.tap.domain.userWalletList.repository

import arrow.core.left
import com.google.common.truth.Truth.assertThat
import com.tangem.common.CompletionResult
import com.tangem.common.core.TangemError
import com.tangem.common.test.domain.card.MockScanResponseFactory
import com.tangem.common.test.domain.wallet.MockUserWalletFactory
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.core.analytics.models.Basic
import com.tangem.core.analytics.utils.TrackingContextProxy
import com.tangem.datasource.local.preferences.AppPreferencesStore
import com.tangem.store.datasource.preferences.StorePreferencesKeys
import com.tangem.domain.appsflyer.usecase.ClearReferralInstallUseCase
import com.tangem.domain.card.configs.GenericCardConfig
import com.tangem.domain.common.wallets.UserWalletSelectedHandler
import com.tangem.domain.common.wallets.MAX_HOT_WALLETS_COUNT
import com.tangem.domain.common.wallets.MobileWalletOrigin
import com.tangem.domain.common.wallets.UserWalletsListRepository
import com.tangem.domain.common.wallets.error.SaveWalletError
import com.tangem.domain.common.wallets.error.UnlockWalletError
import com.tangem.domain.hotwallet.repository.HotWalletRepository
import com.tangem.domain.models.scan.CardDTO
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.wallets.hot.HotWalletAccessCodeAttemptsRepository
import com.tangem.domain.wallets.hot.HotWalletPasswordRequester
import com.tangem.domain.wallets.backup.SeenWalletCardReporter
import com.tangem.domain.wallets.registration.WalletRegistrationTrigger
import com.tangem.domain.wallets.usecase.GetCompletedBackupsUseCase
import com.tangem.domain.wallets.usecase.IsWalletBackedUpUseCase
import com.tangem.hot.sdk.TangemHotSdk
import com.tangem.hot.sdk.model.HotAuth
import com.tangem.hot.sdk.model.HotWalletId
import com.tangem.sdk.api.TangemSdkManager
import com.tangem.tap.domain.userWalletList.model.UserWalletEncryptionKey
import com.tangem.tap.domain.userWalletList.model.UserWalletSensitiveInformation
import com.tangem.tap.domain.userWalletList.utils.publicInformation
import com.tangem.test.core.ProvideTestModels
import com.tangem.utils.Provider
import com.tangem.utils.ProviderSuspend
import dagger.Lazy
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class DefaultUserWalletsListRepositoryTest {

    private val publicInformationRepository: UserWalletsPublicInformationRepository = mockk()
    private val sensitiveInformationRepository: UserWalletsSensitiveInformationRepository = mockk()
    private val selectedUserWalletRepository: SelectedUserWalletRepository = mockk(relaxed = true)
    private val passwordRequester: HotWalletPasswordRequester = mockk(relaxed = true)
    private val userWalletEncryptionKeysRepository: UserWalletEncryptionKeysRepository = mockk(relaxed = true)
    private val tangemSdkManager: TangemSdkManager = mockk(relaxed = true)
    private val appPreferencesStore: AppPreferencesStore = mockk(relaxed = true)
    private val storePreferencesKeys = StorePreferencesKeys()
    private val hotWalletAccessCodeAttemptsRepository: HotWalletAccessCodeAttemptsRepository = mockk(relaxed = true)
    private val tangemHotSdk: TangemHotSdk = mockk(relaxed = true)
    private val trackingContextProxy: TrackingContextProxy = mockk(relaxed = true)
    private val analyticsEventHandler: AnalyticsEventHandler = mockk(relaxed = true)
    private val hotWalletRepository: HotWalletRepository = mockk(relaxed = true)
    private val clearReferralInstallUseCase: ClearReferralInstallUseCase = mockk(relaxed = true)
    private val userWalletSelectedHandler: UserWalletSelectedHandler = mockk(relaxed = true)
    private val isWalletBackedUpUseCase: IsWalletBackedUpUseCase = mockk(relaxed = true)
    private val getCompletedBackupsUseCase: GetCompletedBackupsUseCase = mockk(relaxed = true)
    private val walletRegistrationTrigger: WalletRegistrationTrigger = mockk(relaxed = true)
    private val seenWalletCardReporter: SeenWalletCardReporter = mockk(relaxed = true)

    private val walletA = MockUserWalletFactory.create().copy(walletId = UserWalletId("0011"), name = "Wallet A")
    private val walletB = MockUserWalletFactory.create().copy(walletId = UserWalletId("0022"), name = "Wallet B")

    private lateinit var repository: DefaultUserWalletsListRepository

    @BeforeEach
    fun setup() {
        clearMocks(
            publicInformationRepository,
            sensitiveInformationRepository,
            selectedUserWalletRepository,
            userWalletEncryptionKeysRepository,
            trackingContextProxy,
            clearReferralInstallUseCase,
            userWalletSelectedHandler,
            walletRegistrationTrigger,
            seenWalletCardReporter,
            passwordRequester,
            hotWalletRepository,
            analyticsEventHandler,
            isWalletBackedUpUseCase,
            getCompletedBackupsUseCase,
        )

        coEvery { publicInformationRepository.delete(any()) } returns CompletionResult.Success(Unit)
        coEvery { sensitiveInformationRepository.delete(any()) } returns CompletionResult.Success(Unit)

        repository = DefaultUserWalletsListRepository(
            publicInformationRepository = publicInformationRepository,
            sensitiveInformationRepository = sensitiveInformationRepository,
            selectedUserWalletRepository = selectedUserWalletRepository,
            passwordRequester = passwordRequester,
            userWalletEncryptionKeysRepository = userWalletEncryptionKeysRepository,
            tangemSdkManagerProvider = Provider { tangemSdkManager },
            savePersistentInformation = ProviderSuspend { true },
            appPreferencesStore = appPreferencesStore,
            storePreferencesKeys = storePreferencesKeys,
            hotWalletAccessCodeAttemptsRepository = hotWalletAccessCodeAttemptsRepository,
            tangemHotSdk = tangemHotSdk,
            trackingContextProxy = trackingContextProxy,
            analyticsEventHandler = analyticsEventHandler,
            hotWalletRepository = hotWalletRepository,
            clearReferralInstallUseCase = clearReferralInstallUseCase,
            userWalletSelectedHandler = Lazy { userWalletSelectedHandler },
            isWalletBackedUpUseCase = isWalletBackedUpUseCase,
            getCompletedBackupsUseCase = getCompletedBackupsUseCase,
            walletRegistrationTrigger = Lazy { walletRegistrationTrigger },
            seenWalletCardReporter = Lazy { seenWalletCardReporter },
        )
    }

    @Test
    fun `GIVEN two wallets WHEN delete non-last wallet THEN remaining wallet identified and context not erased`() =
        runTest {
            // Arrange
            repository.userWallets.value = listOf(walletA, walletB)
            repository.selectedUserWallet.value = walletA

            // Act
            val result = repository.delete(listOf(walletA.walletId))

            // Assert
            assertThat(result.isRight()).isTrue()
            assertThat(repository.userWallets.value).containsExactly(walletB)
            assertThat(repository.selectedUserWallet.value).isEqualTo(walletB)
            coVerify(exactly = 1) { userWalletSelectedHandler.invoke(walletB) }
            verify(exactly = 0) { trackingContextProxy.eraseContext() }
        }

    @Test
    fun `GIVEN single wallet WHEN delete it THEN context erased after local state teardown`() = runTest {
        // Arrange
        repository.userWallets.value = listOf(walletA)
        repository.selectedUserWallet.value = walletA

        var walletsOnErase: List<UserWallet>? = listOf(walletA)
        var selectedOnErase: UserWallet? = walletA
        every { trackingContextProxy.eraseContext() } answers {
            walletsOnErase = repository.userWallets.value
            selectedOnErase = repository.selectedUserWallet.value
        }

        // Act
        val result = repository.delete(listOf(walletA.walletId))

        // Assert
        assertThat(result.isRight()).isTrue()
        verify(exactly = 1) { trackingContextProxy.eraseContext() }
        assertThat(walletsOnErase).isEmpty()
        assertThat(selectedOnErase).isNull()
        coVerify(exactly = 0) { userWalletSelectedHandler.invoke(any()) }
    }

    @Test
    fun `GIVEN hot wallet WHEN delete it THEN its upgrade balance threshold flag is cleared`() = runTest {
        // Arrange
        val hotWallet = hotWallet(index = 0)
        repository.userWallets.value = listOf(walletA, hotWallet)
        repository.selectedUserWallet.value = walletA

        // Act
        val result = repository.delete(listOf(hotWallet.walletId))

        // Assert
        assertThat(result.isRight()).isTrue()
        coVerify(exactly = 1) {
            hotWalletRepository.setBalanceThresholdReached(hotWallet.walletId, isReached = false)
        }
    }

    @Test
    fun `GIVEN single wallet WHEN delete fails THEN context not erased`() = runTest {
        // Arrange
        repository.userWallets.value = listOf(walletA)
        repository.selectedUserWallet.value = walletA
        coEvery { publicInformationRepository.delete(any()) } returns
            CompletionResult.Failure(mockk<TangemError>(relaxed = true))

        // Act
        val result = repository.delete(listOf(walletA.walletId))

        // Assert
        assertThat(result.isLeft()).isTrue()
        verify(exactly = 0) { trackingContextProxy.eraseContext() }
    }

    @Test
    fun `GIVEN stale backup status WHEN duplicate save rejected THEN stored card state refreshed`() = runTest {
        // Arrange
        val storedWallet = MockUserWalletFactory.create(staleScanResponse)
        val freshWallet = MockUserWalletFactory.create(freshScanResponse)
        repository.userWallets.value = listOf(storedWallet)
        coEvery { publicInformationRepository.save(any(), any()) } returns CompletionResult.Success(Unit)

        // Act
        val result = repository.saveWithoutLock(freshWallet, canOverride = false)

        // Assert
        assertThat(result.isLeft()).isTrue()
        val updatedWallet = repository.userWallets.value?.single() as UserWallet.Cold
        assertThat(updatedWallet.scanResponse.card.backupStatus)
            .isEqualTo(CardDTO.BackupStatus.Active(cardCount = 1))
        assertThat(updatedWallet.scanResponse.card.isAccessCodeSet).isTrue()
        coVerify(exactly = 1) { publicInformationRepository.save(any(), true) }
    }

    @Test
    fun `GIVEN locked wallet with stale backup status WHEN unlock with scanned card THEN stored card state refreshed`() =
        runTest {
            // Arrange
            val storedWallet = MockUserWalletFactory.create(staleScanResponse).let { wallet ->
                wallet.copy(
                    scanResponse = wallet.scanResponse.copy(
                        card = wallet.scanResponse.card.copy(wallets = emptyList()),
                    ),
                )
            }
            repository.userWallets.value = listOf(storedWallet)
            coEvery { publicInformationRepository.save(any(), any()) } returns CompletionResult.Success(Unit)
            coEvery { sensitiveInformationRepository.getAll(any()) } returns CompletionResult.Success(emptyMap())

            // Act
            val result = repository.unlock(
                userWalletId = storedWallet.walletId,
                unlockMethod = UserWalletsListRepository.UnlockMethod.Scan(
                    scanResponse = freshScanResponse,
                    source = AnalyticsParam.ScreensSources.SignIn,
                ),
            )

            // Assert
            assertThat(result.isRight()).isTrue()
            val updatedWallet = repository.userWallets.value?.single() as UserWallet.Cold
            assertThat(updatedWallet.scanResponse.card.backupStatus)
                .isEqualTo(CardDTO.BackupStatus.Active(cardCount = 1))
            assertThat(updatedWallet.scanResponse.card.isAccessCodeSet).isTrue()
            coVerify(exactly = 1) { publicInformationRepository.save(any(), true) }
        }

    @Test
    fun `GIVEN active card of backup set scanned WHEN duplicate save rejected THEN stored card state refreshed`() =
        runTest {
            // Arrange
            val storedWallet = MockUserWalletFactory.create(staleScanResponse)
            val otherCardScanResponse = freshScanResponse.copy(
                card = freshScanResponse.card.copy(cardId = "OTHER-CARD"),
            )
            val freshWallet = MockUserWalletFactory.create(otherCardScanResponse)
            repository.userWallets.value = listOf(storedWallet)
            coEvery { publicInformationRepository.save(any(), any()) } returns CompletionResult.Success(Unit)

            // Act
            val result = repository.saveWithoutLock(freshWallet, canOverride = false)

            // Assert
            assertThat(result.isLeft()).isTrue()
            val updatedWallet = repository.userWallets.value?.single() as UserWallet.Cold
            assertThat(updatedWallet.scanResponse.card.cardId).isEqualTo(storedWallet.scanResponse.card.cardId)
            assertThat(updatedWallet.scanResponse.card.backupStatus)
                .isEqualTo(CardDTO.BackupStatus.Active(cardCount = 1))
            assertThat(updatedWallet.scanResponse.card.isAccessCodeSet).isTrue()
            coVerify(exactly = 1) { publicInformationRepository.save(any(), true) }
        }

    @Test
    fun `GIVEN no backup card of same wallet scanned WHEN duplicate save rejected THEN stored status downgraded`() =
        runTest {
            // Arrange
            val storedWallet = MockUserWalletFactory.create(freshScanResponse)
            val newCardScanResponse = staleScanResponse.copy(
                card = staleScanResponse.card.copy(cardId = "SAME-SEED-NEW-CARD"),
            )
            val freshWallet = MockUserWalletFactory.create(newCardScanResponse)
            repository.userWallets.value = listOf(storedWallet)
            coEvery { publicInformationRepository.save(any(), any()) } returns CompletionResult.Success(Unit)

            // Act
            val result = repository.saveWithoutLock(freshWallet, canOverride = false)

            // Assert
            assertThat(result.isLeft()).isTrue()
            val updatedWallet = repository.userWallets.value?.single() as UserWallet.Cold
            assertThat(updatedWallet.scanResponse.card.cardId).isEqualTo(storedWallet.scanResponse.card.cardId)
            assertThat(updatedWallet.scanResponse.card.backupStatus).isEqualTo(CardDTO.BackupStatus.NoBackup)
            assertThat(updatedWallet.scanResponse.card.isAccessCodeSet).isFalse()
            coVerify(exactly = 1) { publicInformationRepository.save(any(), true) }
        }

    @Test
    fun `GIVEN stored card linked status WHEN duplicate save with another card rejected THEN status preserved`() =
        runTest {
            // Arrange
            val cardLinkedScanResponse = staleScanResponse.copy(
                card = staleScanResponse.card.copy(backupStatus = CardDTO.BackupStatus.CardLinked(cardCount = 1)),
            )
            val storedWallet = MockUserWalletFactory.create(cardLinkedScanResponse)
            val otherCardScanResponse = freshScanResponse.copy(
                card = freshScanResponse.card.copy(cardId = "OTHER-CARD"),
            )
            val freshWallet = MockUserWalletFactory.create(otherCardScanResponse)
            repository.userWallets.value = listOf(storedWallet)

            // Act
            val result = repository.saveWithoutLock(freshWallet, canOverride = false)

            // Assert
            assertThat(result.isLeft()).isTrue()
            assertThat(repository.userWallets.value).containsExactly(storedWallet)
            coVerify(exactly = 0) { publicInformationRepository.save(any(), any()) }
        }

    @Test
    fun `GIVEN stored card state is actual WHEN duplicate save rejected THEN nothing persisted`() = runTest {
        // Arrange
        val storedWallet = MockUserWalletFactory.create(freshScanResponse)
        val freshWallet = MockUserWalletFactory.create(freshScanResponse)
        repository.userWallets.value = listOf(storedWallet)

        // Act
        val result = repository.saveWithoutLock(freshWallet, canOverride = false)

        // Assert
        assertThat(result.isLeft()).isTrue()
        assertThat(repository.userWallets.value).containsExactly(storedWallet)
        coVerify(exactly = 0) { publicInformationRepository.save(any(), any()) }
    }

    @Test
    fun `GIVEN another card of saved wallet WHEN duplicate save rejected THEN scanned card reported as seen`() =
        runTest {
            // Arrange
            val cardLinkedScanResponse = staleScanResponse.copy(
                card = staleScanResponse.card.copy(backupStatus = CardDTO.BackupStatus.CardLinked(cardCount = 1)),
            )
            val storedWallet = MockUserWalletFactory.create(cardLinkedScanResponse)
            val otherCardScanResponse = freshScanResponse.copy(
                card = freshScanResponse.card.copy(cardId = "OTHER-CARD"),
            )
            repository.userWallets.value = listOf(storedWallet)

            // Act
            repository.saveWithoutLock(MockUserWalletFactory.create(otherCardScanResponse), canOverride = false)

            // Assert
            verify(exactly = 1) {
                seenWalletCardReporter.report(
                    userWallet = storedWallet.copy(scanResponse = otherCardScanResponse),
                    isNewWallet = false,
                )
            }
        }

    @Test
    fun `GIVEN locked wallet WHEN unlock with scanned card THEN scanned card reported as seen`() = runTest {
        // Arrange
        val storedWallet = MockUserWalletFactory.create(freshScanResponse).let { wallet ->
            wallet.copy(
                scanResponse = wallet.scanResponse.copy(card = wallet.scanResponse.card.copy(wallets = emptyList())),
            )
        }
        repository.userWallets.value = listOf(storedWallet)
        coEvery { sensitiveInformationRepository.getAll(any()) } returns CompletionResult.Success(emptyMap())

        // Act
        repository.unlock(
            userWalletId = storedWallet.walletId,
            unlockMethod = UserWalletsListRepository.UnlockMethod.Scan(
                scanResponse = freshScanResponse,
                source = AnalyticsParam.ScreensSources.SignIn,
            ),
        )

        // Assert
        verify(exactly = 1) {
            seenWalletCardReporter.report(
                userWallet = storedWallet.copy(scanResponse = freshScanResponse),
                isNewWallet = false,
            )
        }
    }

    @Test
    fun `GIVEN new cold wallet WHEN saved THEN its card reported as seen in a new wallet`() = runTest {
        // Arrange
        val newCold = MockUserWalletFactory.create().copy(walletId = UserWalletId("00aa"))
        repository.userWallets.value = listOf(walletB)
        coEvery { publicInformationRepository.save(any(), any()) } returns CompletionResult.Success(Unit)
        coEvery { sensitiveInformationRepository.save(any(), any()) } returns CompletionResult.Success(Unit)

        // Act
        repository.saveWithoutLock(newCold, canOverride = false)

        // Assert
        verify(exactly = 1) { seenWalletCardReporter.report(userWallet = newCold, isNewWallet = true) }
    }

    @Test
    fun `GIVEN saved cold wallet WHEN overridden THEN no card reported as seen in a new wallet`() = runTest {
        // Arrange
        repository.userWallets.value = listOf(walletA)
        coEvery { publicInformationRepository.save(any(), any()) } returns CompletionResult.Success(Unit)
        coEvery { sensitiveInformationRepository.save(any(), any()) } returns CompletionResult.Success(Unit)

        // Act
        repository.saveWithoutLock(walletA.copy(name = "Renamed"), canOverride = true)

        // Assert
        verify(exactly = 0) { seenWalletCardReporter.report(any(), isNewWallet = true) }
    }

    @Test
    fun `GIVEN new hot wallet WHEN saved THEN it is remembered as the first mobile wallet`() = runTest {
        // Arrange
        val hotWallet = hotWallet(index = 0)
        repository.userWallets.value = listOf(walletB)
        coEvery { publicInformationRepository.save(any(), any()) } returns CompletionResult.Success(Unit)
        coEvery { sensitiveInformationRepository.save(any(), any()) } returns CompletionResult.Success(Unit)

        // Act
        repository.saveWithoutLock(hotWallet, canOverride = false)

        // Assert
        coVerify(exactly = 1) { hotWalletRepository.rememberFirstMobileWallet(hotWallet.walletId) }
    }

    @Test
    fun `GIVEN stored hot wallets WHEN loaded THEN the first of them is remembered as the first mobile wallet`() =
        runTest {
            // Arrange
            val hotWallets = hotWallets(count = 2)
            coEvery { userWalletEncryptionKeysRepository.getAllUnsecured() } returns emptyList()
            coEvery { publicInformationRepository.getAll() } returns CompletionResult.Success(
                listOf(walletA.publicInformation) + hotWallets.map { it.publicInformation },
            )
            coEvery { sensitiveInformationRepository.getAll(any()) } returns CompletionResult.Success(emptyMap())

            // Act
            repository.load()

            // Assert
            coVerify(exactly = 1) { hotWalletRepository.rememberFirstMobileWallet(hotWallets.first().walletId) }
        }

    @Test
    fun `GIVEN stored hot wallet WHEN loaded THEN it is remembered before the wallets are published`() = runTest {
        // Arrange
        val hotWallet = hotWallet(index = 0)
        coEvery { userWalletEncryptionKeysRepository.getAllUnsecured() } returns emptyList()
        coEvery { publicInformationRepository.getAll() } returns CompletionResult.Success(
            listOf(hotWallet.publicInformation),
        )
        coEvery { sensitiveInformationRepository.getAll(any()) } returns CompletionResult.Success(emptyMap())
        var publishedWhenRemembered: List<UserWallet>? = emptyList()
        coEvery { hotWalletRepository.rememberFirstMobileWallet(any()) } answers {
            publishedWhenRemembered = repository.userWallets.value
        }

        // Act
        repository.load()

        // Assert
        assertThat(publishedWhenRemembered).isNull()
    }

    @Test
    fun `GIVEN cold and hot wallets WHEN hot wallet unlocked with access code THEN signed in sent with counts`() =
        runTest {
            // Arrange
            val walletId = UserWalletId("00bb")
            val lockedHot = UserWallet.Hot(
                name = "Hot",
                walletId = walletId,
                hotWalletId = mockk(relaxed = true),
                wallets = null, // locked
                isBackedUp = false,
            )
            repository.userWallets.value = listOf(walletA, lockedHot)
            coEvery { passwordRequester.requestPassword(any()) } returns
                HotWalletPasswordRequester.Result.EnteredPassword(HotAuth.Password("111111".toCharArray()))
            coEvery { userWalletEncryptionKeysRepository.getEncryptedWithPassword(walletId, any()) } returns
                UserWalletEncryptionKey(walletId = walletId, encryptionKey = ByteArray(size = 32) { 1 })
            coEvery { sensitiveInformationRepository.getAll(any()) } returns CompletionResult.Success(
                mapOf(walletId to UserWalletSensitiveInformation(wallets = null, mobileWallets = emptyList())),
            )
            coEvery { isWalletBackedUpUseCase(any()) } returns false
            coEvery { getCompletedBackupsUseCase(any()) } returns emptySet()

            // Act
            repository.unlock(walletId, UserWalletsListRepository.UnlockMethod.AccessCode)

            // Assert
            verify(exactly = 1) {
                analyticsEventHandler.send(
                    Basic.SignedIn(
                        signInType = AnalyticsParam.SignInType.AccessCode,
                        walletsCount = 2,
                        mobileWalletsCount = 1,
                        isImported = true,
                        isBackedUp = false,
                    ),
                )
            }
        }

    @Test
    fun `GIVEN only cold wallets stored WHEN loaded THEN no mobile wallet is remembered`() = runTest {
        // Arrange
        coEvery { userWalletEncryptionKeysRepository.getAllUnsecured() } returns emptyList()
        coEvery { publicInformationRepository.getAll() } returns CompletionResult.Success(
            listOf(walletA.publicInformation),
        )
        coEvery { sensitiveInformationRepository.getAll(any()) } returns CompletionResult.Success(emptyMap())

        // Act
        repository.load()

        // Assert
        coVerify(exactly = 0) { hotWalletRepository.rememberFirstMobileWallet(any()) }
    }

    @Test
    fun `GIVEN new hot wallet WHEN saved THEN mobile registration triggered with its origin`() = runTest {
        // Arrange
        val walletId = UserWalletId("00aa")
        val hotWallet = mockk<UserWallet.Hot>(relaxed = true) {
            every { this@mockk.walletId } returns walletId
            every { isLocked } returns false
        }
        repository.userWallets.value = listOf(walletB)
        coEvery { publicInformationRepository.save(any(), any()) } returns CompletionResult.Success(Unit)
        coEvery { sensitiveInformationRepository.save(any(), any()) } returns CompletionResult.Success(Unit)

        // Act
        val result = repository.saveWithoutLock(
            userWallet = hotWallet,
            canOverride = true,
            mobileWalletOrigin = MobileWalletOrigin.Imported,
        )

        // Assert
        assertThat(result.isRight()).isTrue()
        verify(exactly = 1) { walletRegistrationTrigger.onMobileWalletCreated(hotWallet, MobileWalletOrigin.Imported) }
    }

    @Test
    fun `GIVEN new cold wallet WHEN saved THEN no mobile registration trigger`() = runTest {
        // Arrange
        val newCold = MockUserWalletFactory.create().copy(walletId = UserWalletId("00aa"))
        repository.userWallets.value = listOf(walletB)
        coEvery { publicInformationRepository.save(any(), any()) } returns CompletionResult.Success(Unit)
        coEvery { sensitiveInformationRepository.save(any(), any()) } returns CompletionResult.Success(Unit)

        // Act
        val result = repository.saveWithoutLock(newCold, canOverride = true)

        // Assert
        assertThat(result.isRight()).isTrue()
        verify(exactly = 0) { walletRegistrationTrigger.onMobileWalletCreated(any(), any()) }
    }

    @Test
    fun `GIVEN locked hot wallet WHEN unlockAllWallets THEN mobile registration retried for it`() = runTest {
        // Arrange
        val walletId = UserWalletId("00aa")
        val lockedHot = UserWallet.Hot(
            name = "Hot",
            walletId = walletId,
            hotWalletId = mockk(relaxed = true),
            wallets = null, // locked
            isBackedUp = false,
        )
        repository.userWallets.value = listOf(lockedHot)
        val key = UserWalletEncryptionKey(walletId = walletId, encryptionKey = ByteArray(size = 32) { 1 })
        coEvery { userWalletEncryptionKeysRepository.getAllBiometric() } returns listOf(key)
        coEvery { userWalletEncryptionKeysRepository.getAllUnsecured() } returns emptyList()
        coEvery { sensitiveInformationRepository.getAll(any()) } returns CompletionResult.Success(
            mapOf(walletId to UserWalletSensitiveInformation(wallets = null, mobileWallets = emptyList())),
        )

        // Act
        val result = repository.unlockAllWallets()

        // Assert
        assertThat(result.isRight()).isTrue()
        verify(exactly = 1) {
            walletRegistrationTrigger.onMobileWalletsUnlocked(
                match { wallets -> wallets.singleOrNull()?.walletId == walletId },
            )
        }
    }

    @Test
    fun `GIVEN locked hot wallet WHEN unlocked with access code THEN registration reuses that code`() = runTest {
        // Arrange
        val walletId = UserWalletId("00bb")
        val lockedHot = UserWallet.Hot(
            name = "Hot",
            walletId = walletId,
            hotWalletId = mockk(relaxed = true),
            wallets = null, // locked
            isBackedUp = false,
        )
        repository.userWallets.value = listOf(lockedHot)
        val accessCode = "111111".toCharArray()
        coEvery { passwordRequester.requestPassword(any()) } returns
            HotWalletPasswordRequester.Result.EnteredPassword(HotAuth.Password(accessCode))
        coEvery { userWalletEncryptionKeysRepository.getEncryptedWithPassword(walletId, any()) } returns
            UserWalletEncryptionKey(walletId = walletId, encryptionKey = ByteArray(size = 32) { 1 })
        coEvery { sensitiveInformationRepository.getAll(any()) } returns CompletionResult.Success(
            mapOf(walletId to UserWalletSensitiveInformation(wallets = null, mobileWallets = emptyList())),
        )

        // Act
        val result = repository.unlock(walletId, UserWalletsListRepository.UnlockMethod.AccessCode)

        // Assert
        assertThat(result.isRight()).isTrue()
        verify(exactly = 1) {
            walletRegistrationTrigger.onMobileWalletUnlockedWithAccessCode(
                userWallet = match { it.walletId == walletId },
                accessCode = match { it.value.contentEquals(accessCode) },
            )
        }
        verify(exactly = 0) { walletRegistrationTrigger.onMobileWalletsUnlocked(any()) }
    }

    @Test
    fun `GIVEN wallet deleted on wrong code WHEN unlock with access code THEN no retry and no dismiss`() = runTest {
        // Arrange
        val walletId = UserWalletId("00cc")
        val lockedHot = UserWallet.Hot(
            name = "Hot",
            walletId = walletId,
            hotWalletId = mockk(relaxed = true),
            wallets = null, // locked
            isBackedUp = false,
        )
        repository.userWallets.value = listOf(lockedHot)
        coEvery { passwordRequester.requestPassword(any()) } returnsMany listOf(
            HotWalletPasswordRequester.Result.EnteredPassword(HotAuth.Password("000000".toCharArray())),
            HotWalletPasswordRequester.Result.Dismiss,
        )
        coEvery { userWalletEncryptionKeysRepository.getEncryptedWithPassword(walletId, any()) } returns null
        coEvery { passwordRequester.wrongPassword(any()) } coAnswers {
            repository.userWallets.value = emptyList()
        }

        // Act
        val result = repository.unlock(walletId, UserWalletsListRepository.UnlockMethod.AccessCode)

        // Assert
        assertThat(result.leftOrNull()).isEqualTo(UnlockWalletError.UserCancelled)
        coVerify(exactly = 1) { passwordRequester.requestPassword(any()) }
        coVerify(exactly = 0) { passwordRequester.dismiss() }
    }

    @Test
    fun `GIVEN hot wallets limit reached WHEN save new hot wallet THEN limit error and nothing persisted`() =
        runTest {
            // Arrange
            val listedWallets = hotWallets(MAX_HOT_WALLETS_COUNT)
            repository.userWallets.value = listedWallets

            // Act
            val result = repository.saveWithoutLock(hotWallet(index = 99), canOverride = true)

            // Assert
            assertThat(result).isEqualTo(SaveWalletError.HotWalletsLimitReached(messageId = null).left())
            assertThat(repository.userWallets.value).isEqualTo(listedWallets)
            coVerify(exactly = 0) { publicInformationRepository.save(any(), any()) }
            coVerify(exactly = 0) { sensitiveInformationRepository.save(any(), any()) }
            verify(exactly = 0) { walletRegistrationTrigger.onMobileWalletCreated(any(), any()) }
        }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN hot wallets listed WHEN save wallet allowed by limit THEN wallet saved`(model: HotWalletsLimitModel) =
        runTest {
            // Arrange
            repository.userWallets.value = model.listedWallets
            coEvery { publicInformationRepository.save(any(), any()) } returns CompletionResult.Success(Unit)
            coEvery { sensitiveInformationRepository.save(any(), any()) } returns CompletionResult.Success(Unit)

            // Act
            val result = repository.saveWithoutLock(model.walletToSave, canOverride = true)

            // Assert
            assertThat(result.getOrNull()).isEqualTo(model.walletToSave)
            assertThat(repository.userWallets.value).contains(model.walletToSave)
            coVerify(exactly = 1) { publicInformationRepository.save(model.walletToSave, true) }
        }

    private fun provideTestModels() = listOf(
        HotWalletsLimitModel(
            description = "existing hot wallet re-saved at the limit",
            listedWallets = hotWallets(MAX_HOT_WALLETS_COUNT),
            walletToSave = hotWallet(index = 0).copy(name = "Renamed"),
        ),
        HotWalletsLimitModel(
            description = "new cold wallet at the limit",
            listedWallets = hotWallets(MAX_HOT_WALLETS_COUNT),
            walletToSave = MockUserWalletFactory.create().copy(walletId = UserWalletId("00aa")),
        ),
        HotWalletsLimitModel(
            description = "new hot wallet below the limit",
            listedWallets = hotWallets(MAX_HOT_WALLETS_COUNT - 1),
            walletToSave = hotWallet(index = 99),
        ),
    )

    private fun hotWallets(count: Int): List<UserWallet> = List(count) { hotWallet(index = it) }

    private fun hotWallet(index: Int): UserWallet.Hot = UserWallet.Hot(
        name = "Hot $index",
        walletId = UserWalletId("ff%02x".format(index)),
        hotWalletId = HotWalletId(value = "hot_$index", authType = HotWalletId.AuthType.NoPassword),
        wallets = null,
        isBackedUp = false,
    )

    data class HotWalletsLimitModel(
        val description: String,
        val listedWallets: List<UserWallet>,
        val walletToSave: UserWallet,
    ) {
        override fun toString(): String = description
    }

    private companion object {

        val staleScanResponse = MockScanResponseFactory.create(
            cardConfig = GenericCardConfig(maxWalletCount = 2),
            derivedKeys = emptyMap(),
        ).let { scanResponse ->
            scanResponse.copy(card = scanResponse.card.copy(backupStatus = CardDTO.BackupStatus.NoBackup))
        }

        val freshScanResponse = staleScanResponse.copy(
            card = staleScanResponse.card.copy(
                backupStatus = CardDTO.BackupStatus.Active(cardCount = 1),
                isAccessCodeSet = true,
            ),
        )
    }
}