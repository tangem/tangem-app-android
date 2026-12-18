package com.tangem.feature.wallet.presentation.wallet.domain

import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import com.tangem.common.test.domain.token.MockCryptoCurrencyFactory
import com.tangem.common.ui.notifications.MessageBannerUM
import com.tangem.core.ui.ds2.image.TangemIconUM
import com.tangem.core.ui.ds2.messagebanner.TangemMessageBanner
import com.tangem.domain.account.models.AccountStatusList
import com.tangem.domain.account.status.producer.SingleAccountStatusListProducer
import com.tangem.domain.account.status.supplier.SingleAccountStatusListSupplier
import com.tangem.domain.appupdate.model.AppUpdateState
import com.tangem.domain.appupdate.usecase.GetAppUpdateStateUseCase
import com.tangem.domain.assetsdiscovery.model.AssetsDiscoveryProgress
import com.tangem.domain.assetsdiscovery.usecase.ObserveAssetsDiscoveryUseCase
import com.tangem.domain.card.CardTypesResolver
import com.tangem.domain.card.IsWalletBackupProblematicUseCase
import com.tangem.domain.card.common.util.cardTypesResolver
import com.tangem.domain.collectibles.usecase.GetMissingCollectiblesOwnerKeysCountUseCase
import com.tangem.domain.demo.IsDemoCardUseCase
import com.tangem.domain.hotwallet.CheckHotWalletUpgradeBannerUseCase
import com.tangem.domain.hotwallet.GetAccessCodeSkippedUseCase
import com.tangem.domain.hotwallet.GetUpgradeBannerClosureTimestampUseCase
import com.tangem.domain.hotwallet.ShouldShowUpgradeHotWalletBannerUseCase
import com.tangem.domain.jointaccount.usecase.GetMissingJointOwnerKeysCountUseCase
import com.tangem.domain.models.StatusSource
import com.tangem.domain.models.TotalFiatBalance
import com.tangem.domain.models.account.Account
import com.tangem.domain.models.account.AccountStatus
import com.tangem.domain.models.account.CollectiblesAccountStatusValue
import com.tangem.domain.models.account.PaymentAccountStatusValue
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.currency.CryptoCurrencyStatus
import com.tangem.domain.models.scan.ScanResponse
import arrow.core.left
import arrow.core.right
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.tangempay.repository.OnboardingRepository
import com.tangem.domain.sociallogin.usecase.IsSocialBackupCompletedUseCase
import com.tangem.domain.wallets.hot.RestoredWalletSyncStatus
import com.tangem.domain.wallets.models.errors.GetUserWalletError
import com.tangem.domain.wallets.usecase.GetUserWalletUseCase
import com.tangem.domain.wallets.usecase.GetWalletLinkStatusUseCase
import com.tangem.domain.wallets.usecase.IsWalletBackedUpUseCase
import com.tangem.domain.wallets.usecase.IsNeedToBackupUseCase
import com.tangem.feature.wallet.child.wallet.model.intents.WalletClickIntents
import com.tangem.feature.wallet.presentation.account.AccountDependencies
import com.tangem.feature.wallet.presentation.wallet.state.WalletLinkProgressHolder
import com.tangem.feature.wallet.presentation.wallet.state.model.WalletNotificationUM
import com.tangem.hot.sdk.model.HotWalletId
import com.tangem.lib.crypto.BlockchainUtils
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.mockkStatic
import io.mockk.unmockkObject
import io.mockk.unmockkStatic
import io.mockk.verify
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource
import org.junit.jupiter.params.provider.ValueSource
import java.math.BigDecimal

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class GetWalletNotificationsFactoryTest {

    private val isDemoCardUseCase: IsDemoCardUseCase = mockk()
    private val isNeedToBackupUseCase: IsNeedToBackupUseCase = mockk()
    private val isWalletBackupProblematicUseCase: IsWalletBackupProblematicUseCase = mockk()
    private val accountDependencies: AccountDependencies = mockk()
    private val getAccessCodeSkippedUseCase: GetAccessCodeSkippedUseCase = mockk()
    private val hasSingleWalletSignedHashesUseCase: HasSingleWalletSignedHashesUseCase = mockk()
    private val observeAssetsDiscoveryUseCase: ObserveAssetsDiscoveryUseCase = mockk()
    private val getAppUpdateStateUseCase: GetAppUpdateStateUseCase = mockk()
    private val isWalletBackedUpUseCase: IsWalletBackedUpUseCase = mockk()
    private val getUserWalletUseCase: GetUserWalletUseCase = mockk()
    private val getMissingJointOwnerKeysCountUseCase: GetMissingJointOwnerKeysCountUseCase = mockk()
    private val getMissingCollectiblesOwnerKeysCountUseCase: GetMissingCollectiblesOwnerKeysCountUseCase = mockk()
    private val singleAccountStatusListSupplier: SingleAccountStatusListSupplier = mockk()
    private val onboardingRepository: OnboardingRepository = mockk()
    private val shouldShowUpgradeHotWalletBannerUseCase: ShouldShowUpgradeHotWalletBannerUseCase = mockk()
    private val getUpgradeBannerClosureTimestampUseCase: GetUpgradeBannerClosureTimestampUseCase = mockk()
    private val checkHotWalletUpgradeBannerUseCase: CheckHotWalletUpgradeBannerUseCase = mockk()
    private val isSocialBackupCompletedUseCase: IsSocialBackupCompletedUseCase = mockk()
    private val getWalletLinkStatusUseCase: GetWalletLinkStatusUseCase = mockk()
    private val clickIntents: WalletClickIntents = mockk(relaxed = true)

    private val currencyFactory = MockCryptoCurrencyFactory()

    private val coldResolver: CardTypesResolver = mockk(relaxed = true)
    private val coldWallet: UserWallet.Cold = mockk(relaxed = true)
    private val hotWallet: UserWallet.Hot = mockk(relaxed = true)

    private var walletLinkProgressHolder = WalletLinkProgressHolder()
    private val isRestoreSyncing = MutableStateFlow(false)
    private val restoredWalletSyncStatus: RestoredWalletSyncStatus = mockk {
        every { isSyncing(any()) } returns isRestoreSyncing
    }

    private val factory get() = GetWalletNotificationsFactory(
        isDemoCardUseCase = isDemoCardUseCase,
        isNeedToBackupUseCase = isNeedToBackupUseCase,
        isWalletBackupProblematicUseCase = isWalletBackupProblematicUseCase,
        accountDependencies = accountDependencies,
        getAccessCodeSkippedUseCase = getAccessCodeSkippedUseCase,
        hasSingleWalletSignedHashesUseCase = hasSingleWalletSignedHashesUseCase,
        observeAssetsDiscoveryUseCase = observeAssetsDiscoveryUseCase,
        getAppUpdateStateUseCase = getAppUpdateStateUseCase,
        isWalletBackedUpUseCase = isWalletBackedUpUseCase,
        getUserWalletUseCase = getUserWalletUseCase,
        getMissingJointOwnerKeysCountUseCase = getMissingJointOwnerKeysCountUseCase,
        getMissingCollectiblesOwnerKeysCountUseCase = getMissingCollectiblesOwnerKeysCountUseCase,
        onboardingRepository = onboardingRepository,
        shouldShowUpgradeHotWalletBannerUseCase = shouldShowUpgradeHotWalletBannerUseCase,
        getUpgradeBannerClosureTimestampUseCase = getUpgradeBannerClosureTimestampUseCase,
        checkHotWalletUpgradeBannerUseCase = checkHotWalletUpgradeBannerUseCase,
        isSocialBackupCompletedUseCase = isSocialBackupCompletedUseCase,
        getWalletLinkStatusUseCase = getWalletLinkStatusUseCase,
        walletLinkProgressHolder = walletLinkProgressHolder,
        restoredWalletSyncStatus = restoredWalletSyncStatus,
    )

    @BeforeEach
    fun setup() {
        clearMocks(
            onboardingRepository,
            isDemoCardUseCase,
            isNeedToBackupUseCase,
            isWalletBackupProblematicUseCase,
            accountDependencies,
            getAccessCodeSkippedUseCase,
            hasSingleWalletSignedHashesUseCase,
            observeAssetsDiscoveryUseCase,
            getAppUpdateStateUseCase,
            isWalletBackedUpUseCase,
            getUserWalletUseCase,
            getMissingJointOwnerKeysCountUseCase,
            getMissingCollectiblesOwnerKeysCountUseCase,
            singleAccountStatusListSupplier,
            shouldShowUpgradeHotWalletBannerUseCase,
            getUpgradeBannerClosureTimestampUseCase,
            checkHotWalletUpgradeBannerUseCase,
            isSocialBackupCompletedUseCase,
            getWalletLinkStatusUseCase,
            clickIntents,
            coldResolver,
            coldWallet,
            hotWallet,
        )
        mockkStatic(ScanResponse::cardTypesResolver)
        walletLinkProgressHolder = WalletLinkProgressHolder()
        isRestoreSyncing.value = false

        // Defaults: every notification is suppressed. Each test flips exactly one gate on.
        every { accountDependencies.singleAccountStatusListSupplier } returns singleAccountStatusListSupplier
        every { isDemoCardUseCase(any<String>()) } returns false
        every { isWalletBackupProblematicUseCase(any()) } returns false
        every { isNeedToBackupUseCase(any()) } returns flowOf(false)
        every { getAccessCodeSkippedUseCase(any()) } returns flowOf(true)
        every { observeAssetsDiscoveryUseCase(any()) } returns flowOf(AssetsDiscoveryProgress.Idle)
        every { getAppUpdateStateUseCase.getBannerStateFlow() } returns flowOf(AppUpdateState.NoUpdate)
        every { hasSingleWalletSignedHashesUseCase(any(), any()) } returns flowOf(false)
        every { isWalletBackedUpUseCase.flow(any()) } returns flowOf(true)
        every { onboardingRepository.isMainOnboardingBannerHidden(any()) } returns flowOf(false)
        every { getUserWalletUseCase.invokeFlow(any()) } returns
            flowOf(GetUserWalletError.UserWalletNotFound.left())
        coEvery { getMissingJointOwnerKeysCountUseCase(any(), any()) } returns 0
        coEvery { getMissingCollectiblesOwnerKeysCountUseCase(any(), any()) } returns 0
        every { shouldShowUpgradeHotWalletBannerUseCase(any()) } returns flowOf(false)
        every { getUpgradeBannerClosureTimestampUseCase(any()) } returns flowOf(null)
        coEvery { checkHotWalletUpgradeBannerUseCase(any(), any(), any(), any()) } returns false.right()
        every { isSocialBackupCompletedUseCase.flow(any()) } returns flowOf(false)
        every { getWalletLinkStatusUseCase(any<UserWallet>()) } returns flowOf(true)
        // Balance is loaded and non-zero, so both the outdated-data and add-funds banners stay hidden.
        stubAccountStatusList(balance = LOADED_NON_ZERO)

        // Cold wallet: release firmware, attestation ok, no low signatures, not a test/demo card.
        val scanResponse = mockk<ScanResponse>()
        every { scanResponse.cardTypesResolver } returns coldResolver
        every { coldWallet.walletId } returns WALLET_ID
        every { coldWallet.scanResponse } returns scanResponse
        every { coldWallet.isMultiCurrency } returns true
        every { coldResolver.isReleaseFirmwareType() } returns true
        every { coldResolver.isAttestationFailed() } returns false
        every { coldResolver.getRemainingSignatures() } returns null
        every { coldResolver.isTestCard() } returns false
        every { coldResolver.getCardId() } returns CARD_ID

        // Hot wallet: backed up and access-code protected, so the finish-activation banner stays hidden.
        val hotWalletId = mockk<HotWalletId> { every { authType } returns HotWalletId.AuthType.Password }
        every { hotWallet.walletId } returns WALLET_ID
        every { hotWallet.hotWalletId } returns hotWalletId
        every { hotWallet.isBackedUp } returns true
    }

    @AfterEach
    fun tearDown() {
        unmockkStatic(ScanResponse::cardTypesResolver)
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class LinkWalletToDevice {

        @ParameterizedTest
        @MethodSource("provideTestModels")
        fun `GIVEN wallet not linked WHEN create THEN link banner is shown`(model: LinkBannerModel) = runTest {
            // Arrange
            val wallet = if (model.isHotWallet) hotWallet else coldWallet
            every { getWalletLinkStatusUseCase(wallet) } returns flowOf(false)

            // Act
            val result = factory.create(wallet, clickIntents).first().notifications

            // Assert
            assertThat(result).hasSize(1)
            assertThat(result.single()).isInstanceOf(WalletNotificationUM.LinkWalletToDevice::class.java)
        }

        private fun provideTestModels() = listOf(
            LinkBannerModel(isHotWallet = false),
            LinkBannerModel(isHotWallet = true),
        )

        @Test
        fun `GIVEN link status unreadable WHEN create THEN notifications are emitted without the banner`() = runTest {
            // Arrange
            every { getWalletLinkStatusUseCase(coldWallet) } returns emptyFlow()

            // Act
            val result = factory.create(coldWallet, clickIntents).first().notifications

            // Assert
            assertThat(result).isEmpty()
        }

        @Test
        fun `GIVEN wallet gets linked WHEN create collected THEN banner disappears`() = runTest {
            // Arrange
            val isLinked = MutableStateFlow(false)
            every { getWalletLinkStatusUseCase(coldWallet) } returns isLinked

            factory.create(coldWallet, clickIntents).test {
                assertThat(awaitItem().notifications.single())
                    .isInstanceOf(WalletNotificationUM.LinkWalletToDevice::class.java)

                // Act
                isLinked.value = true

                // Assert
                assertThat(awaitItem().notifications).isEmpty()
            }
        }

        @Test
        fun `GIVEN link banner shown WHEN its button clicked THEN link intent gets the wallet`() = runTest {
            // Arrange
            every { getWalletLinkStatusUseCase(coldWallet) } returns flowOf(false)
            val banner = factory.create(coldWallet, clickIntents).first().notifications.single()

            // Act
            banner.messageUM.buttons.single().onClick()

            // Assert
            verify(exactly = 1) { clickIntents.onLinkWalletClick(coldWallet) }
        }

        @Test
        fun `GIVEN stored wallet updated WHEN link button clicked THEN link intent gets the stored wallet`() = runTest {
            // Arrange
            val storedWallet = mockk<UserWallet.Hot>(relaxed = true) {
                every { walletId } returns WALLET_ID
                every { isBackedUp } returns true
                every { hotWalletId } returns hotWallet.hotWalletId
            }
            every { getUserWalletUseCase.invokeFlow(WALLET_ID) } returns flowOf(storedWallet.right())
            every { getWalletLinkStatusUseCase(hotWallet) } returns flowOf(false)
            val banner = factory.create(hotWallet, clickIntents).first().notifications.single()

            // Act
            banner.messageUM.buttons.single().onClick()

            // Assert
            verify(exactly = 1) { clickIntents.onLinkWalletClick(storedWallet) }
        }

        @Test
        fun `GIVEN wallet is being linked WHEN notifications rebuilt THEN banner keeps progress`() = runTest {
            // Arrange
            every { getWalletLinkStatusUseCase(coldWallet) } returns flowOf(false)
            val isNeedToBackup = MutableStateFlow(false)
            every { isNeedToBackupUseCase(WALLET_ID) } returns isNeedToBackup

            factory.create(coldWallet, clickIntents).test {
                assertThat(awaitItem().isLinkBannerLoading()).isFalse()
                walletLinkProgressHolder.tryStart(WALLET_ID)
                assertThat(awaitItem().isLinkBannerLoading()).isTrue()

                // Act
                isNeedToBackup.value = true

                // Assert
                assertThat(awaitItem().isLinkBannerLoading()).isTrue()
                walletLinkProgressHolder.finish(WALLET_ID)
                assertThat(awaitItem().isLinkBannerLoading()).isFalse()
            }
        }

        private fun WalletNotificationsSnapshot.isLinkBannerLoading(): Boolean {
            val banner = notifications.filterIsInstance<WalletNotificationUM.LinkWalletToDevice>().single()
            return banner.messageUM.buttons.single().isLoading
        }
    }

    data class LinkBannerModel(val isHotWallet: Boolean)

    @Test
    fun `GIVEN default gates WHEN create THEN no notification is shown for cold wallet`() = runTest {
        // Act
        val result = factory.create(coldWallet, clickIntents).first().notifications

        // Assert
        assertThat(result).isEmpty()
    }

    @Test
    fun `GIVEN default gates WHEN create THEN no notification is shown for hot wallet`() = runTest {
        // Act
        val result = factory.create(hotWallet, clickIntents).first().notifications

        // Assert
        assertThat(result).isEmpty()
    }

    // region UsedOutdatedData
    @ParameterizedTest
    @MethodSource("provideBalanceModels")
    fun `GIVEN balance source WHEN create THEN outdated-data banner visibility matches`(
        model: OutdatedDataModel,
    ) = runTest {
        // Arrange
        stubAccountStatusList(balance = model.balance)

        // Act
        val result = factory.create(coldWallet, clickIntents).first().notifications

        // Assert
        assertThat(result.any { it is WalletNotificationUM.UsedOutdatedData }).isEqualTo(model.expectedShown)
    }

    internal data class OutdatedDataModel(val balance: TotalFiatBalance, val expectedShown: Boolean)

    private fun provideBalanceModels() = listOf(
        // Only a loaded balance sourced from cache-only marks the data as outdated.
        OutdatedDataModel(TotalFiatBalance.Loaded(BigDecimal.ONE, StatusSource.ONLY_CACHE), expectedShown = true),
        OutdatedDataModel(TotalFiatBalance.Loaded(BigDecimal.ONE, StatusSource.ACTUAL), expectedShown = false),
        OutdatedDataModel(TotalFiatBalance.Loaded(BigDecimal.ONE, StatusSource.CACHE), expectedShown = false),
        OutdatedDataModel(TotalFiatBalance.Loading, expectedShown = false),
        OutdatedDataModel(TotalFiatBalance.Failed, expectedShown = false),
    )
    // endregion

    // region AddFunds
    @ParameterizedTest
    @MethodSource("provideAddFundsModels")
    fun `GIVEN balance state WHEN create THEN add-funds banner visibility matches`(
        model: AddFundsModel,
    ) = runTest {
        // Arrange
        stubAccountStatusList(balance = model.balance)

        // Act
        val result = factory.create(coldWallet, clickIntents).first().notifications

        // Assert
        assertThat(result.any { it is WalletNotificationUM.AddFunds }).isEqualTo(model.expectedShown)
    }

    internal data class AddFundsModel(val balance: TotalFiatBalance, val expectedShown: Boolean)

    private fun provideAddFundsModels() = listOf(
        // Shown only when the balance is loaded and zero.
        AddFundsModel(TotalFiatBalance.Loaded(BigDecimal.ZERO, StatusSource.ACTUAL), expectedShown = true),
        AddFundsModel(TotalFiatBalance.Loaded(BigDecimal.ONE, StatusSource.ACTUAL), expectedShown = false),
        AddFundsModel(TotalFiatBalance.Loading, expectedShown = false),
        AddFundsModel(TotalFiatBalance.Failed, expectedShown = false),
    )
    // endregion

    // region Critical notifications (cold wallet only)
    @ParameterizedTest
    @MethodSource("provideBooleans")
    fun `GIVEN backup problematic flag WHEN create THEN backup-error banner visibility matches`(
        problematic: Boolean,
    ) = runTest {
        // Arrange
        every { isWalletBackupProblematicUseCase(coldWallet) } returns problematic

        // Act
        val result = factory.create(coldWallet, clickIntents).first().notifications

        // Assert
        assertThat(result.any { it is WalletNotificationUM.BackupError }).isEqualTo(problematic)
    }

    @Test
    fun `GIVEN backup problematic WHEN create on hot wallet THEN backup-error banner is hidden`() = runTest {
        // Arrange
        every { isWalletBackupProblematicUseCase(any()) } returns true

        // Act
        val result = factory.create(hotWallet, clickIntents).first().notifications

        // Assert
        assertThat(result.none { it is WalletNotificationUM.BackupError }).isTrue()
    }

    @ParameterizedTest
    @MethodSource("provideBooleans")
    fun `GIVEN release firmware flag WHEN create THEN dev-card banner visibility matches`(
        isRelease: Boolean,
    ) = runTest {
        // Arrange
        every { coldResolver.isReleaseFirmwareType() } returns isRelease

        // Act
        val result = factory.create(coldWallet, clickIntents).first().notifications

        // Assert
        assertThat(result.any { it is WalletNotificationUM.DevCard }).isEqualTo(!isRelease)
    }

    @ParameterizedTest
    @MethodSource("provideFailedValidationModels")
    fun `GIVEN release and attestation flags WHEN create THEN failed-validation banner visibility matches`(
        model: FailedValidationModel,
    ) = runTest {
        // Arrange
        every { coldResolver.isReleaseFirmwareType() } returns model.isRelease
        every { coldResolver.isAttestationFailed() } returns model.isAttestationFailed

        // Act
        val result = factory.create(coldWallet, clickIntents).first().notifications

        // Assert
        assertThat(result.any { it is WalletNotificationUM.FailedCardValidation }).isEqualTo(model.expectedShown)
    }

    internal data class FailedValidationModel(
        val isRelease: Boolean,
        val isAttestationFailed: Boolean,
        val expectedShown: Boolean,
    )

    private fun provideFailedValidationModels() = listOf(
        // Only release firmware with a failed attestation triggers the banner.
        FailedValidationModel(isRelease = true, isAttestationFailed = true, expectedShown = true),
        FailedValidationModel(isRelease = true, isAttestationFailed = false, expectedShown = false),
        FailedValidationModel(isRelease = false, isAttestationFailed = true, expectedShown = false),
    )

    @ParameterizedTest
    @MethodSource("provideLowSignaturesModels")
    fun `GIVEN remaining signatures WHEN create THEN low-signatures banner visibility matches`(
        model: LowSignaturesModel,
    ) = runTest {
        // Arrange
        every { coldResolver.getRemainingSignatures() } returns model.remainingSignatures

        // Act
        val result = factory.create(coldWallet, clickIntents).first().notifications

        // Assert
        assertThat(result.any { it is WalletNotificationUM.LowSignatures }).isEqualTo(model.expectedShown)
    }

    internal data class LowSignaturesModel(val remainingSignatures: Int?, val expectedShown: Boolean)

    private fun provideLowSignaturesModels() = listOf(
        // Shown only when the count is known and at/below the threshold (10).
        LowSignaturesModel(remainingSignatures = 10, expectedShown = true),
        LowSignaturesModel(remainingSignatures = 1, expectedShown = true),
        LowSignaturesModel(remainingSignatures = 11, expectedShown = false),
        LowSignaturesModel(remainingSignatures = null, expectedShown = false),
    )
    // endregion

    // region DemoCard
    @ParameterizedTest
    @MethodSource("provideBooleans")
    fun `GIVEN demo card flag WHEN create THEN demo-card banner visibility matches`(isDemo: Boolean) = runTest {
        // Arrange
        every { isDemoCardUseCase(CARD_ID) } returns isDemo

        // Act
        val result = factory.create(coldWallet, clickIntents).first().notifications

        // Assert
        assertThat(result.any { it is WalletNotificationUM.DemoCard }).isEqualTo(isDemo)
    }

    @Test
    fun `GIVEN hot wallet WHEN create THEN demo-card banner is hidden`() = runTest {
        // Arrange
        every { isDemoCardUseCase(any<String>()) } returns true

        // Act
        val result = factory.create(hotWallet, clickIntents).first().notifications

        // Assert
        assertThat(result.none { it is WalletNotificationUM.DemoCard }).isTrue()
    }
    // endregion

    // region MissingAddresses
    @Test
    fun `GIVEN missed derivation currencies WHEN create THEN missing-addresses banner is shown`() = runTest {
        // Arrange
        stubAccountStatusList(
            balance = LOADED_NON_ZERO,
            currencies = listOf(
                missedDerivationStatus(currencyFactory.ethereum),
                missedDerivationStatus(currencyFactory.stellar),
            ),
        )

        // Act
        val result = factory.create(coldWallet, clickIntents).first().notifications

        // Assert
        val banner = result.filterIsInstance<WalletNotificationUM.MissingAddresses>().single()
        assertThat(banner.missingAddressesCount).isEqualTo(2)
        assertThat(banner.isHotWallet).isFalse()
    }

    @Test
    fun `GIVEN no missed derivation currencies WHEN create THEN missing-addresses banner is hidden`() = runTest {
        // Arrange
        stubAccountStatusList(balance = LOADED_NON_ZERO, currencies = emptyList())

        // Act
        val result = factory.create(coldWallet, clickIntents).first().notifications

        // Assert
        assertThat(result.none { it is WalletNotificationUM.MissingAddresses }).isTrue()
    }

    @Test
    fun `GIVEN hot wallet with missed derivation WHEN create THEN missing-addresses banner marks hot wallet`() =
        runTest {
            // Arrange
            stubAccountStatusList(
                balance = LOADED_NON_ZERO,
                currencies = listOf(missedDerivationStatus(currencyFactory.ethereum)),
            )

            // Act
            val result = factory.create(hotWallet, clickIntents).first().notifications

            // Assert
            val banner = result.filterIsInstance<WalletNotificationUM.MissingAddresses>().single()
            assertThat(banner.isHotWallet).isTrue()
            assertThat(banner.missingAddressesCount).isEqualTo(1)
        }

    @Test
    fun `GIVEN missing joint owner key only WHEN create THEN missing-addresses banner is shown`() = runTest {
        // Arrange
        val jointAccount = mockk<Account.Joint>()
        stubAccountStatusList(
            balance = LOADED_NON_ZERO,
            currencies = emptyList(),
            accountStatuses = listOf(jointAccountStatus(jointAccount)),
        )
        coEvery { getMissingJointOwnerKeysCountUseCase(listOf(jointAccount), coldWallet) } returns 1

        // Act
        val result = factory.create(coldWallet, clickIntents).first().notifications

        // Assert
        val banner = result.filterIsInstance<WalletNotificationUM.MissingAddresses>().single()
        assertThat(banner.missingAddressesCount).isEqualTo(1)
    }

    @Test
    fun `GIVEN missing collectibles owner key only WHEN create THEN missing-addresses banner is shown`() = runTest {
        // Arrange
        stubAccountStatusList(
            balance = LOADED_NON_ZERO,
            currencies = emptyList(),
            accountStatuses = listOf(collectiblesAccountStatus()),
        )
        coEvery { getMissingCollectiblesOwnerKeysCountUseCase(listOf(COLLECTIBLES_ACCOUNT), coldWallet) } returns 1

        // Act
        val result = factory.create(coldWallet, clickIntents).first().notifications

        // Assert
        val banner = result.filterIsInstance<WalletNotificationUM.MissingAddresses>().single()
        assertThat(banner.missingAddressesCount).isEqualTo(1)
    }

    @ParameterizedTest
    @ValueSource(ints = [0, 1])
    fun `GIVEN a missing-addresses banner WHEN generate clicked THEN whether the owner key is missing is passed`(
        missingCollectiblesOwnerKeysCount: Int,
    ) = runTest {
        // Arrange
        stubAccountStatusList(
            balance = LOADED_NON_ZERO,
            currencies = listOf(missedDerivationStatus(currencyFactory.ethereum)),
            accountStatuses = listOf(collectiblesAccountStatus()),
        )
        coEvery { getMissingCollectiblesOwnerKeysCountUseCase(listOf(COLLECTIBLES_ACCOUNT), coldWallet) } returns
            missingCollectiblesOwnerKeysCount
        val userWalletId = coldWallet.walletId
        val banner = factory.create(coldWallet, clickIntents).first().notifications
            .filterIsInstance<WalletNotificationUM.MissingAddresses>()
            .single()

        // Act
        banner.onGenerateClick()

        // Assert
        verify(exactly = 1) {
            clickIntents.onGenerateMissedAddressesClick(
                userWalletId = userWalletId,
                missedAddressCurrencies = any(),
                isCollectiblesOwnerKeyMissing = missingCollectiblesOwnerKeysCount > 0,
            )
        }
    }

    @Test
    fun `GIVEN no collectibles account WHEN create THEN no collectibles accounts are counted`() = runTest {
        // Arrange
        stubAccountStatusList(balance = LOADED_NON_ZERO, currencies = emptyList())

        // Act
        factory.create(coldWallet, clickIntents).first()

        // Assert
        coVerify { getMissingCollectiblesOwnerKeysCountUseCase(emptyList(), coldWallet) }
    }

    @Test
    fun `GIVEN currencies, a joint and the collectibles owner key missing WHEN create THEN all are counted`() =
        runTest {
            // Arrange
            val jointAccount = mockk<Account.Joint>()
            stubAccountStatusList(
                balance = LOADED_NON_ZERO,
                currencies = listOf(missedDerivationStatus(currencyFactory.ethereum)),
                accountStatuses = listOf(jointAccountStatus(jointAccount), collectiblesAccountStatus()),
            )
            coEvery { getMissingJointOwnerKeysCountUseCase(listOf(jointAccount), coldWallet) } returns 1
            coEvery { getMissingCollectiblesOwnerKeysCountUseCase(listOf(COLLECTIBLES_ACCOUNT), coldWallet) } returns
                1

            // Act
            val result = factory.create(coldWallet, clickIntents).first().notifications

            // Assert
            val banner = result.filterIsInstance<WalletNotificationUM.MissingAddresses>().single()
            assertThat(banner.missingAddressesCount).isEqualTo(3)
        }

    @Test
    fun `GIVEN missed derivation currencies and a missing joint owner key WHEN create THEN counts are combined`() =
        runTest {
            // Arrange
            val jointAccount = mockk<Account.Joint>()
            stubAccountStatusList(
                balance = LOADED_NON_ZERO,
                currencies = listOf(missedDerivationStatus(currencyFactory.ethereum)),
                accountStatuses = listOf(jointAccountStatus(jointAccount)),
            )
            coEvery { getMissingJointOwnerKeysCountUseCase(listOf(jointAccount), coldWallet) } returns 1

            // Act
            val result = factory.create(coldWallet, clickIntents).first().notifications

            // Assert
            val banner = result.filterIsInstance<WalletNotificationUM.MissingAddresses>().single()
            assertThat(banner.missingAddressesCount).isEqualTo(2)
        }

    @Test
    fun `GIVEN restore sync in progress WHEN create THEN missing-addresses banner is hidden`() = runTest {
        // Arrange
        every { hotWallet.walletId } returns WALLET_ID
        val jointAccount = mockk<Account.Joint>()
        stubAccountStatusList(
            balance = LOADED_NON_ZERO,
            currencies = listOf(missedDerivationStatus(currencyFactory.ethereum)),
            accountStatuses = listOf(jointAccountStatus(jointAccount)),
        )
        coEvery { getMissingJointOwnerKeysCountUseCase(listOf(jointAccount), hotWallet) } returns 1
        isRestoreSyncing.value = true

        // Act
        val result = factory.create(hotWallet, clickIntents).first().notifications

        // Assert
        assertThat(result.none { it is WalletNotificationUM.MissingAddresses }).isTrue()
    }

    @Test
    fun `GIVEN restore sync in progress WHEN sync finishes THEN missing-addresses banner is shown`() = runTest {
        // Arrange
        every { hotWallet.walletId } returns WALLET_ID
        stubAccountStatusList(
            balance = LOADED_NON_ZERO,
            currencies = listOf(missedDerivationStatus(currencyFactory.ethereum)),
        )
        isRestoreSyncing.value = true

        factory.create(hotWallet, clickIntents).test {
            assertThat(awaitItem().hasMissingAddressesBanner()).isFalse()

            // Act
            isRestoreSyncing.value = false

            // Assert
            assertThat(awaitItem().hasMissingAddressesBanner()).isTrue()
        }
    }

    private fun WalletNotificationsSnapshot.hasMissingAddressesBanner(): Boolean {
        return notifications.any { it is WalletNotificationUM.MissingAddresses }
    }
    // endregion

    // region MissingBackup
    @ParameterizedTest
    @MethodSource("provideBooleans")
    fun `GIVEN need-to-backup flag WHEN create THEN missing-backup banner visibility matches`(
        needToBackup: Boolean,
    ) = runTest {
        // Arrange
        every { isNeedToBackupUseCase(WALLET_ID) } returns flowOf(needToBackup)

        // Act
        val result = factory.create(coldWallet, clickIntents).first().notifications

        // Assert
        assertThat(result.any { it is WalletNotificationUM.MissingBackup }).isEqualTo(needToBackup)
    }
    // endregion

    // region TestnetCard
    @ParameterizedTest
    @MethodSource("provideBooleans")
    fun `GIVEN test card flag WHEN create THEN testnet-card banner visibility matches`(isTestCard: Boolean) = runTest {
        // Arrange
        every { coldResolver.isTestCard() } returns isTestCard

        // Act
        val result = factory.create(coldWallet, clickIntents).first().notifications

        // Assert
        assertThat(result.any { it is WalletNotificationUM.TestnetCard }).isEqualTo(isTestCard)
    }
    // endregion

    // region SomeNetworksUnreachable
    @Test
    fun `GIVEN unreachable currency WHEN create THEN unreachable-networks banner is shown`() = runTest {
        // Arrange
        stubAccountStatusList(
            balance = LOADED_NON_ZERO,
            currencies = listOf(unreachableStatus(currencyFactory.ethereum)),
        )

        // Act
        val result = factory.create(coldWallet, clickIntents).first().notifications

        // Assert
        assertThat(result.any { it is WalletNotificationUM.SomeNetworksUnreachable }).isTrue()
    }

    @Test
    fun `GIVEN no unreachable currency WHEN create THEN unreachable-networks banner is hidden`() = runTest {
        // Act
        val result = factory.create(coldWallet, clickIntents).first().notifications

        // Assert
        assertThat(result.none { it is WalletNotificationUM.SomeNetworksUnreachable }).isTrue()
    }
    // endregion

    // region CloreMigration
    @ParameterizedTest
    @MethodSource("provideCloreMigrationModels")
    fun `GIVEN clore currency and multi-currency flag WHEN create THEN clore-migration banner visibility matches`(
        model: CloreMigrationModel,
    ) = runTest {
        // Arrange
        mockkObject(BlockchainUtils)
        try {
            every { BlockchainUtils.isClore(any()) } returns model.hasCloreCurrency
            every { coldWallet.isMultiCurrency } returns model.isMultiCurrency
            stubAccountStatusList(
                balance = LOADED_NON_ZERO,
                currencies = listOf(plainStatus(currencyFactory.ethereum)),
            )

            // Act
            val result = factory.create(coldWallet, clickIntents).first().notifications

            // Assert
            assertThat(result.any { it is WalletNotificationUM.CloreMigration }).isEqualTo(model.expectedShown)
        } finally {
            unmockkObject(BlockchainUtils)
        }
    }

    internal data class CloreMigrationModel(
        val hasCloreCurrency: Boolean,
        val isMultiCurrency: Boolean,
        val expectedShown: Boolean,
    )

    private fun provideCloreMigrationModels() = listOf(
        // Shown only for a multi-currency wallet that holds a Clore currency.
        CloreMigrationModel(hasCloreCurrency = true, isMultiCurrency = true, expectedShown = true),
        CloreMigrationModel(hasCloreCurrency = true, isMultiCurrency = false, expectedShown = false),
        CloreMigrationModel(hasCloreCurrency = false, isMultiCurrency = true, expectedShown = false),
    )
    // endregion

    // region NumberOfSignedHashesIncorrect
    @ParameterizedTest
    @MethodSource("provideBooleans")
    fun `GIVEN signed hashes flag WHEN create THEN signed-hashes banner visibility matches`(
        hasSignedHashes: Boolean,
    ) = runTest {
        // Arrange
        every { hasSingleWalletSignedHashesUseCase(any(), any()) } returns flowOf(hasSignedHashes)
        stubAccountStatusList(
            balance = LOADED_NON_ZERO,
            currencies = listOf(plainStatus(currencyFactory.ethereum)),
        )

        // Act
        val result = factory.create(coldWallet, clickIntents).first().notifications

        // Assert
        assertThat(result.any { it is WalletNotificationUM.NumberOfSignedHashesIncorrect }).isEqualTo(hasSignedHashes)
    }

    @Test
    fun `GIVEN hot wallet WHEN create THEN signed-hashes banner is hidden`() = runTest {
        // Arrange
        every { hasSingleWalletSignedHashesUseCase(any(), any()) } returns flowOf(true)
        stubAccountStatusList(
            balance = LOADED_NON_ZERO,
            currencies = listOf(plainStatus(currencyFactory.ethereum)),
        )

        // Act
        val result = factory.create(hotWallet, clickIntents).first().notifications

        // Assert
        assertThat(result.none { it is WalletNotificationUM.NumberOfSignedHashesIncorrect }).isTrue()
    }
    // endregion

    // region FinishWalletActivation (hot wallet only)
    @ParameterizedTest
    @MethodSource("provideFinishActivationModels")
    fun `GIVEN hot wallet state WHEN create THEN finish-activation banner visibility matches`(
        model: FinishActivationModel,
    ) = runTest {
        // Arrange
        val hotWalletId = mockk<HotWalletId> { every { authType } returns model.authType }
        every { hotWallet.hotWalletId } returns hotWalletId
        every { hotWallet.isBackedUp } returns model.backedUp
        every { isWalletBackedUpUseCase.flow(hotWallet) } returns flowOf(model.backedUp)
        every { getAccessCodeSkippedUseCase(WALLET_ID) } returns flowOf(model.accessCodeSkipped)
        every { isSocialBackupCompletedUseCase.flow(WALLET_ID) } returns flowOf(model.hasSocialBackup)
        stubAccountStatusList(balance = model.balance)

        // Act
        val result = factory.create(hotWallet, clickIntents).first().notifications

        // Assert
        assertThat(result.any { it is WalletNotificationUM.FinishWalletActivation }).isEqualTo(model.expectedShown)
    }

    internal data class FinishActivationModel(
        val backedUp: Boolean,
        val authType: HotWalletId.AuthType,
        val accessCodeSkipped: Boolean,
        val balance: TotalFiatBalance,
        val expectedShown: Boolean,
        val hasSocialBackup: Boolean = false,
    )

    private fun provideFinishActivationModels() = listOf(
        // Backed up and access-code protected — nothing to finish.
        FinishActivationModel(
            backedUp = true,
            authType = HotWalletId.AuthType.Password,
            accessCodeSkipped = false,
            balance = LOADED_NON_ZERO,
            expectedShown = false,
        ),
        // Not backed up — must finish activation.
        FinishActivationModel(
            backedUp = false,
            authType = HotWalletId.AuthType.Password,
            accessCodeSkipped = false,
            balance = LOADED_NON_ZERO,
            expectedShown = true,
        ),
        // No access code set and not skipped — must finish activation.
        FinishActivationModel(
            backedUp = true,
            authType = HotWalletId.AuthType.NoPassword,
            accessCodeSkipped = false,
            balance = LOADED_NON_ZERO,
            expectedShown = true,
        ),
        // No access code but skipped — nothing to finish.
        FinishActivationModel(
            backedUp = true,
            authType = HotWalletId.AuthType.NoPassword,
            accessCodeSkipped = true,
            balance = LOADED_NON_ZERO,
            expectedShown = false,
        ),
        // Balance still loading — banner suppressed even though activation is pending.
        FinishActivationModel(
            backedUp = false,
            authType = HotWalletId.AuthType.Password,
            accessCodeSkipped = false,
            balance = TotalFiatBalance.Loading,
            expectedShown = false,
        ),
        // Zero balance shows the add-funds banner instead, so finish-activation is suppressed.
        FinishActivationModel(
            backedUp = false,
            authType = HotWalletId.AuthType.Password,
            accessCodeSkipped = false,
            balance = TotalFiatBalance.Loaded(BigDecimal.ZERO, StatusSource.ACTUAL),
            expectedShown = false,
        ),
        FinishActivationModel(
            backedUp = true,
            authType = HotWalletId.AuthType.NoPassword,
            accessCodeSkipped = false,
            balance = LOADED_NON_ZERO,
            expectedShown = true,
            hasSocialBackup = true,
        ),
        // Social login wallets must set a real access code, so a stored skip is ignored.
        FinishActivationModel(
            backedUp = true,
            authType = HotWalletId.AuthType.NoPassword,
            accessCodeSkipped = true,
            balance = LOADED_NON_ZERO,
            expectedShown = true,
            hasSocialBackup = true,
        ),
        FinishActivationModel(
            backedUp = true,
            authType = HotWalletId.AuthType.Password,
            accessCodeSkipped = false,
            balance = LOADED_NON_ZERO,
            expectedShown = false,
            hasSocialBackup = true,
        ),
        FinishActivationModel(
            backedUp = true,
            authType = HotWalletId.AuthType.Password,
            accessCodeSkipped = true,
            balance = LOADED_NON_ZERO,
            expectedShown = false,
            hasSocialBackup = true,
        ),
    )

    @Test
    fun `GIVEN social backup without access code WHEN banner clicked THEN access code setup opens`() =
        runTest {
            // Arrange
            val hotWalletId = mockk<HotWalletId> { every { authType } returns HotWalletId.AuthType.NoPassword }
            every { hotWallet.hotWalletId } returns hotWalletId
            every { getAccessCodeSkippedUseCase(WALLET_ID) } returns flowOf(true)
            every { isSocialBackupCompletedUseCase.flow(WALLET_ID) } returns flowOf(true)
            val banner = factory.create(hotWallet, clickIntents).first().notifications
                .filterIsInstance<WalletNotificationUM.FinishWalletActivation>()
                .single()

            // Act
            banner.onClick()

            // Assert
            verify(exactly = 1) { clickIntents.onFinishWalletActivationClick(true) }
        }

    @Test
    fun `GIVEN skipped access code WHEN social backup completes THEN finish-activation banner appears`() = runTest {
        // Arrange
        val hasSocialBackup = MutableStateFlow(false)
        val hotWalletId = mockk<HotWalletId> { every { authType } returns HotWalletId.AuthType.NoPassword }
        every { hotWallet.hotWalletId } returns hotWalletId
        every { getAccessCodeSkippedUseCase(WALLET_ID) } returns flowOf(true)
        every { isSocialBackupCompletedUseCase.flow(WALLET_ID) } returns hasSocialBackup

        factory.create(hotWallet, clickIntents)
            .map { snapshot -> snapshot.notifications.any { it is WalletNotificationUM.FinishWalletActivation } }
            .distinctUntilChanged()
            .test {
                assertThat(awaitItem()).isFalse()

                // Act
                hasSocialBackup.value = true

                // Assert
                assertThat(awaitItem()).isTrue()
                cancelAndIgnoreRemainingEvents()
            }
    }

    @Test
    fun `GIVEN cloud backup only WHEN create THEN finish-activation banner is hidden`() = runTest {
        // Arrange
        every { hotWallet.isBackedUp } returns false
        every { isWalletBackedUpUseCase.flow(hotWallet) } returns flowOf(true)
        every { getAccessCodeSkippedUseCase(WALLET_ID) } returns flowOf(false)

        // Act
        val result = factory.create(hotWallet, clickIntents).first().notifications

        // Assert
        assertThat(result.none { it is WalletNotificationUM.FinishWalletActivation }).isTrue()
    }

    @Test
    fun `GIVEN access code set after screen creation WHEN create THEN banner uses the fresh wallet`() = runTest {
        // Arrange
        val snapshotHotWalletId = mockk<HotWalletId> { every { authType } returns HotWalletId.AuthType.NoPassword }
        every { hotWallet.hotWalletId } returns snapshotHotWalletId
        every { getAccessCodeSkippedUseCase(WALLET_ID) } returns flowOf(false)

        val freshHotWalletId = mockk<HotWalletId> { every { authType } returns HotWalletId.AuthType.Password }
        val freshHotWallet = mockk<UserWallet.Hot>(relaxed = true) {
            every { walletId } returns WALLET_ID
            every { hotWalletId } returns freshHotWalletId
            every { isBackedUp } returns false
        }
        every { getUserWalletUseCase.invokeFlow(WALLET_ID) } returns flowOf(freshHotWallet.right())
        every { isWalletBackedUpUseCase.flow(freshHotWallet) } returns flowOf(true)

        // Act
        val result = factory.create(hotWallet, clickIntents).first().notifications

        // Assert
        assertThat(result.none { it is WalletNotificationUM.FinishWalletActivation }).isTrue()
    }

    @Test
    fun `GIVEN cold wallet WHEN create THEN finish-activation banner is hidden`() = runTest {
        // Act
        val result = factory.create(coldWallet, clickIntents).first().notifications

        // Assert
        assertThat(result.none { it is WalletNotificationUM.FinishWalletActivation }).isTrue()
    }
    // endregion

    // region AssetsDiscoveryCompleted (hot wallet only)
    @Test
    fun `GIVEN completed assets discovery WHEN create THEN assets-discovery banner is shown`() = runTest {
        // Arrange
        every { observeAssetsDiscoveryUseCase(WALLET_ID) } returns flowOf(AssetsDiscoveryProgress.Completed)

        // Act
        val result = factory.create(hotWallet, clickIntents).first().notifications

        // Assert
        assertThat(result.any { it is WalletNotificationUM.AssetsDiscoveryCompleted }).isTrue()
    }

    @ParameterizedTest
    @MethodSource("provideNonCompletedProgress")
    fun `GIVEN non-completed assets discovery WHEN create THEN assets-discovery banner is hidden`(
        progress: AssetsDiscoveryProgress,
    ) = runTest {
        // Arrange
        every { observeAssetsDiscoveryUseCase(WALLET_ID) } returns flowOf(progress)

        // Act
        val result = factory.create(hotWallet, clickIntents).first().notifications

        // Assert
        assertThat(result.none { it is WalletNotificationUM.AssetsDiscoveryCompleted }).isTrue()
    }

    private fun provideNonCompletedProgress() = listOf(
        AssetsDiscoveryProgress.Idle,
        AssetsDiscoveryProgress.InProgress(completedNetworks = 1, totalNetworks = 3),
    )

    @Test
    fun `GIVEN cold wallet WHEN create THEN assets-discovery banner is hidden`() = runTest {
        // Arrange — the use case is only observed for hot wallets; cold wallets use Idle.
        every { observeAssetsDiscoveryUseCase(any()) } returns flowOf(AssetsDiscoveryProgress.Completed)

        // Act
        val result = factory.create(coldWallet, clickIntents).first().notifications

        // Assert
        assertThat(result.none { it is WalletNotificationUM.AssetsDiscoveryCompleted }).isTrue()
    }
    // endregion

    // region SoftUpdate
    @Test
    fun `GIVEN optional update WHEN create THEN soft-update banner is shown`() = runTest {
        // Arrange
        every { getAppUpdateStateUseCase.getBannerStateFlow() } returns flowOf(AppUpdateState.OptionalUpdate)

        // Act
        val result = factory.create(coldWallet, clickIntents).first().notifications

        // Assert
        assertThat(result.any { it is WalletNotificationUM.SoftUpdateAvailable }).isTrue()
    }

    @ParameterizedTest
    @MethodSource("provideNonOptionalUpdateStates")
    fun `GIVEN non-optional update state WHEN create THEN soft-update banner is hidden`(
        state: AppUpdateState,
    ) = runTest {
        // Arrange
        every { getAppUpdateStateUseCase.getBannerStateFlow() } returns flowOf(state)

        // Act
        val result = factory.create(coldWallet, clickIntents).first().notifications

        // Assert
        assertThat(result.none { it is WalletNotificationUM.SoftUpdateAvailable }).isTrue()
    }

    private fun provideNonOptionalUpdateStates() = listOf(
        AppUpdateState.NoUpdate,
        AppUpdateState.ForceUpdate,
        AppUpdateState.Brick,
        AppUpdateState.OsTooOld,
    )
    // endregion

    // region TangemPay warnings
    @ParameterizedTest
    @MethodSource("provideTangemPayModels")
    fun `GIVEN payment account status WHEN create THEN tangem-pay banner matches`(
        model: TangemPayModel,
    ) = runTest {
        // Arrange
        val paymentStatus = AccountStatus.Payment(
            account = mockk<Account.Payment>(relaxed = true),
            value = model.value,
        )
        stubAccountStatusList(balance = LOADED_NON_ZERO, accountStatuses = listOf(paymentStatus))
        every { onboardingRepository.isMainOnboardingBannerHidden(WALLET_ID) } returns flowOf(model.isPromoHidden)

        // Act
        val result = factory.create(coldWallet, clickIntents).first().notifications

        // Assert
        assertThat(result.any { it is WalletNotificationUM.TangemPayRefreshNeeded })
            .isEqualTo(model.expectRefreshNeeded)
        assertThat(result.any { it is WalletNotificationUM.TangemPayPromo }).isEqualTo(model.expectPromo)
        assertThat(result.any { it is WalletNotificationUM.TangemPayUnreachable }).isEqualTo(model.expectUnreachable)
    }

    internal data class TangemPayModel(
        val value: PaymentAccountStatusValue,
        val isPromoHidden: Boolean = false,
        val expectRefreshNeeded: Boolean = false,
        val expectPromo: Boolean = false,
        val expectUnreachable: Boolean = false,
    )

    private fun provideTangemPayModels() = listOf(
        TangemPayModel(value = PaymentAccountStatusValue.Error.NotSynced, expectRefreshNeeded = true),
        TangemPayModel(value = PaymentAccountStatusValue.NotCreated, expectPromo = true),
        TangemPayModel(value = PaymentAccountStatusValue.NotCreated, isPromoHidden = true),
        TangemPayModel(value = PaymentAccountStatusValue.Error.Unavailable, expectUnreachable = true),
        // Non-actionable statuses produce no TangemPay notification.
        TangemPayModel(value = PaymentAccountStatusValue.Loading),
    )

    @ParameterizedTest
    @ValueSource(booleans = [true, false])
    fun `GIVEN not synced payment account WHEN create THEN tangem icon shown only for cold wallet`(
        isColdWallet: Boolean,
    ) = runTest {
        // Arrange
        val paymentStatus = AccountStatus.Payment(
            account = mockk<Account.Payment>(relaxed = true),
            value = PaymentAccountStatusValue.Error.NotSynced,
        )
        stubAccountStatusList(balance = LOADED_NON_ZERO, accountStatuses = listOf(paymentStatus))
        val wallet = if (isColdWallet) coldWallet else hotWallet

        // Act
        val result = factory.create(wallet, clickIntents).first().notifications

        // Assert
        val banner = result.filterIsInstance<WalletNotificationUM.TangemPayRefreshNeeded>().single()
        val icon = banner.messageUM.buttons.single().iconEnd
        if (isColdWallet) {
            assertThat(icon).isInstanceOf(TangemIconUM.Icon::class.java)
        } else {
            assertThat(icon).isNull()
        }
    }

    @Test
    fun `GIVEN no payment account status WHEN create THEN no tangem-pay banner is shown`() = runTest {
        // Act
        val result = factory.create(coldWallet, clickIntents).first().notifications

        // Assert
        assertThat(
            result.none {
                it is WalletNotificationUM.TangemPayRefreshNeeded ||
                    it is WalletNotificationUM.TangemPayPromo ||
                    it is WalletNotificationUM.TangemPayUnreachable
            },
        ).isTrue()
    }
    // endregion

    // region UpgradeHotWalletPromo (hot wallet only)
    @ParameterizedTest
    @MethodSource("provideUpgradePromoModels")
    fun `GIVEN banner rules and balance WHEN create THEN upgrade banner visibility matches`(
        model: UpgradePromoModel,
    ) = runTest {
        // Arrange
        coEvery { checkHotWalletUpgradeBannerUseCase(any(), any(), any(), any()) } returns model.isDue.right()
        stubAccountStatusList(balance = model.balance)

        // Act
        val result = factory.create(hotWallet, clickIntents).first().notifications

        // Assert
        assertThat(result.any { it is WalletNotificationUM.UpgradeHotWalletPromo }).isEqualTo(model.expectedShown)
    }

    internal data class UpgradePromoModel(
        val isDue: Boolean,
        val balance: TotalFiatBalance,
        val expectedShown: Boolean,
    )

    private fun provideUpgradePromoModels() = listOf(
        UpgradePromoModel(isDue = true, balance = LOADED_NON_ZERO, expectedShown = true),
        UpgradePromoModel(isDue = false, balance = LOADED_NON_ZERO, expectedShown = false),
        UpgradePromoModel(isDue = true, balance = TotalFiatBalance.Failed, expectedShown = true),
        // The Add funds banner may still take its place.
        UpgradePromoModel(isDue = true, balance = TotalFiatBalance.Loading, expectedShown = false),
        UpgradePromoModel(
            isDue = true,
            balance = TotalFiatBalance.Loaded(BigDecimal.ZERO, StatusSource.ACTUAL),
            expectedShown = false,
        ),
    )

    @ParameterizedTest
    @MethodSource("provideUnsettledBalances")
    fun `GIVEN balance loading or Add funds shown WHEN create THEN upgrade banner rules are not checked`(
        balance: TotalFiatBalance,
    ) = runTest {
        // Arrange
        stubAccountStatusList(balance = balance)

        // Act
        factory.create(hotWallet, clickIntents).first()

        // Assert
        coVerify(exactly = 0) { checkHotWalletUpgradeBannerUseCase(any(), any(), any(), any()) }
    }

    private fun provideUnsettledBalances() = listOf(
        TotalFiatBalance.Loading,
        TotalFiatBalance.Loaded(BigDecimal.ZERO, StatusSource.ACTUAL),
    )

    @Test
    fun `GIVEN stored banner state and a funded currency WHEN create THEN the rules get both`() = runTest {
        // Arrange
        val fundedStatus = CryptoCurrencyStatus(
            currency = currencyFactory.ethereum,
            value = mockk<CryptoCurrencyStatus.NoQuote> {
                every { amount } returns BigDecimal.ONE
                every { sources } returns CryptoCurrencyStatus.Sources()
            },
        )
        every { shouldShowUpgradeHotWalletBannerUseCase(WALLET_ID) } returns flowOf(true)
        every { getUpgradeBannerClosureTimestampUseCase(WALLET_ID) } returns flowOf(CLOSURE_TIMESTAMP)
        stubAccountStatusList(balance = LOADED_NON_ZERO, currencies = listOf(fundedStatus))

        // Act
        factory.create(hotWallet, clickIntents).first()

        // Assert
        coVerify(exactly = 1) {
            checkHotWalletUpgradeBannerUseCase(
                walletId = WALLET_ID,
                hasBalance = true,
                shouldShowUpgradeBanner = true,
                closureTimestamp = CLOSURE_TIMESTAMP,
            )
        }
    }

    @Test
    fun `GIVEN cold wallet WHEN create THEN upgrade banner is hidden without checking the rules`() = runTest {
        // Arrange
        coEvery { checkHotWalletUpgradeBannerUseCase(any(), any(), any(), any()) } returns true.right()

        // Act
        val result = factory.create(coldWallet, clickIntents).first().notifications

        // Assert
        assertThat(result.none { it is WalletNotificationUM.UpgradeHotWalletPromo }).isTrue()
        coVerify(exactly = 0) { checkHotWalletUpgradeBannerUseCase(any(), any(), any(), any()) }
    }
    // endregion

    // region Balance state
    @ParameterizedTest
    @MethodSource("provideBalanceStateModels")
    fun `GIVEN balance and network sources WHEN create THEN balance state matches`(
        model: BalanceStateModel,
    ) = runTest {
        // Arrange
        val currencies = model.networkSources.map { networkSource ->
            CryptoCurrencyStatus(
                currency = currencyFactory.ethereum,
                value = mockk<CryptoCurrencyStatus.NoAmount> {
                    every { sources } returns CryptoCurrencyStatus.Sources(networkSource = networkSource)
                },
            )
        }
        stubAccountStatusList(balance = model.balance, currencies = currencies)

        // Act
        val actual = factory.create(coldWallet, clickIntents).first().balanceState

        // Assert
        assertThat(actual).isEqualTo(model.expected)
    }

    internal data class BalanceStateModel(
        val balance: TotalFiatBalance,
        val networkSources: List<StatusSource>,
        val expected: NotificationsBalanceState,
    )

    private fun provideBalanceStateModels() = listOf(
        BalanceStateModel(
            balance = TotalFiatBalance.Loading,
            networkSources = listOf(StatusSource.CACHE),
            expected = NotificationsBalanceState.Loading,
        ),
        BalanceStateModel(
            balance = LOADED_NON_ZERO,
            networkSources = listOf(StatusSource.ACTUAL, StatusSource.CACHE),
            expected = NotificationsBalanceState.Resolved,
        ),
        BalanceStateModel(
            balance = LOADED_NON_ZERO,
            networkSources = listOf(StatusSource.ACTUAL, StatusSource.ONLY_CACHE),
            expected = NotificationsBalanceState.Settled,
        ),
        BalanceStateModel(
            balance = TotalFiatBalance.Failed,
            networkSources = listOf(StatusSource.ACTUAL),
            expected = NotificationsBalanceState.Settled,
        ),
        BalanceStateModel(
            balance = TotalFiatBalance.Failed,
            networkSources = listOf(StatusSource.CACHE),
            expected = NotificationsBalanceState.Resolved,
        ),
        BalanceStateModel(
            balance = LOADED_NON_ZERO,
            networkSources = emptyList(),
            expected = NotificationsBalanceState.Settled,
        ),
    )
    // endregion

    // region Outdated data banner across refreshes
    @Test
    fun `GIVEN outdated banner shown WHEN refresh resets source to cache THEN banner is kept`() = runTest {
        // Arrange
        val accountLists = MutableStateFlow(accountStatusListOf(loadedBalance(StatusSource.ONLY_CACHE)))
        stubAccountStatusListFlow(accountLists)

        factory.create(coldWallet, clickIntents).test {
            assertThat(awaitItem().hasOutdatedDataBanner()).isTrue()

            // Act
            accountLists.value = accountStatusListOf(loadedBalance(StatusSource.CACHE))

            // Assert
            assertThat(awaitItem().hasOutdatedDataBanner()).isTrue()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `GIVEN outdated banner held WHEN data becomes actual THEN banner is removed`() = runTest {
        // Arrange
        val accountLists = MutableStateFlow(accountStatusListOf(loadedBalance(StatusSource.ONLY_CACHE)))
        stubAccountStatusListFlow(accountLists)

        factory.create(coldWallet, clickIntents).test {
            awaitItem()
            accountLists.value = accountStatusListOf(loadedBalance(StatusSource.CACHE))
            awaitItem()

            // Act
            accountLists.value = accountStatusListOf(loadedBalance(StatusSource.ACTUAL))

            // Assert
            assertThat(awaitItem().hasOutdatedDataBanner()).isFalse()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `GIVEN outdated banner shown WHEN balance fails THEN banner is removed`() = runTest {
        // Arrange
        val accountLists = MutableStateFlow(accountStatusListOf(loadedBalance(StatusSource.ONLY_CACHE)))
        stubAccountStatusListFlow(accountLists)

        factory.create(coldWallet, clickIntents).test {
            awaitItem()

            // Act
            accountLists.value = accountStatusListOf(TotalFiatBalance.Failed)

            // Assert
            assertThat(awaitItem().hasOutdatedDataBanner()).isFalse()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `GIVEN outdated banner shown WHEN balance starts loading THEN banner is removed`() = runTest {
        // Arrange
        val accountLists = MutableStateFlow(accountStatusListOf(loadedBalance(StatusSource.ONLY_CACHE)))
        stubAccountStatusListFlow(accountLists)

        factory.create(coldWallet, clickIntents).test {
            awaitItem()

            // Act
            accountLists.value = accountStatusListOf(TotalFiatBalance.Loading)

            // Assert
            assertThat(awaitItem().hasOutdatedDataBanner()).isFalse()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `GIVEN banner held in previous collection WHEN flow is collected again on cache THEN banner is not shown`() =
        runTest {
            // Arrange
            val accountLists = MutableStateFlow(accountStatusListOf(loadedBalance(StatusSource.ONLY_CACHE)))
            stubAccountStatusListFlow(accountLists)
            factory.create(coldWallet, clickIntents).test {
                awaitItem()
                cancelAndIgnoreRemainingEvents()
            }
            accountLists.value = accountStatusListOf(loadedBalance(StatusSource.CACHE))

            // Act
            val actual = factory.create(coldWallet, clickIntents).first()

            // Assert
            assertThat(actual.hasOutdatedDataBanner()).isFalse()
        }
    // endregion

    private fun stubAccountStatusList(
        balance: TotalFiatBalance,
        currencies: List<CryptoCurrencyStatus> = emptyList(),
        accountStatuses: List<AccountStatus> = emptyList(),
    ) {
        stubAccountStatusListFlow(flowOf(accountStatusListOf(balance, currencies, accountStatuses)))
    }

    private fun stubAccountStatusListFlow(accountLists: Flow<AccountStatusList>) {
        every {
            singleAccountStatusListSupplier(any<SingleAccountStatusListProducer.Params>())
        } returns accountLists
    }

    private fun accountStatusListOf(
        balance: TotalFiatBalance,
        currencies: List<CryptoCurrencyStatus> = emptyList(),
        accountStatuses: List<AccountStatus> = emptyList(),
    ): AccountStatusList = mockk {
        every { totalFiatBalance } returns balance
        every { flattenCurrencies() } returns currencies
        every { flattenPersonalCurrencies() } returns currencies
        every { this@mockk.accountStatuses } returns accountStatuses
    }

    private fun loadedBalance(source: StatusSource) = TotalFiatBalance.Loaded(BigDecimal.ONE, source)

    private fun WalletNotificationsSnapshot.hasOutdatedDataBanner() =
        notifications.any { it is WalletNotificationUM.UsedOutdatedData }

    private fun missedDerivationStatus(currency: CryptoCurrency) = CryptoCurrencyStatus(
        currency = currency,
        value = CryptoCurrencyStatus.MissedDerivation(priceChange = null, fiatRate = null),
    )

    private fun unreachableStatus(currency: CryptoCurrency) = CryptoCurrencyStatus(
        currency = currency,
        value = CryptoCurrencyStatus.Unreachable(priceChange = null, fiatRate = null, networkAddress = null),
    )

    private fun plainStatus(currency: CryptoCurrency) = CryptoCurrencyStatus(
        currency = currency,
        value = CryptoCurrencyStatus.NoAmount(priceChange = null, fiatRate = null),
    )

    private fun jointAccountStatus(jointAccount: Account.Joint): AccountStatus.Joint = mockk {
        every { account } returns jointAccount
    }

    private fun collectiblesAccountStatus(): AccountStatus.Collectibles = AccountStatus.Collectibles(
        account = COLLECTIBLES_ACCOUNT,
        value = CollectiblesAccountStatusValue.MissedDerivation,
    )

    private fun provideBooleans() = listOf(true, false)

    private companion object {
        val WALLET_ID = UserWalletId("01")
        val COLLECTIBLES_ACCOUNT = Account.Collectibles(WALLET_ID)
        const val CARD_ID = "cardId"
        const val CLOSURE_TIMESTAMP = 5L
        val LOADED_NON_ZERO = TotalFiatBalance.Loaded(BigDecimal.ONE, StatusSource.ACTUAL)
    }
}

private val MessageBannerUM.buttons: List<TangemMessageBanner.Button>
    get() = listOfNotNull(secondaryButton, primaryButton)