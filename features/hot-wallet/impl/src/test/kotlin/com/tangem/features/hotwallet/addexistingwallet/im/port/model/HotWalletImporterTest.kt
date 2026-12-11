package com.tangem.features.hotwallet.addexistingwallet.im.port.model

import arrow.core.Either
import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.analytics.models.AnalyticsEvent
import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.crypto.bip39.Mnemonic
import com.tangem.domain.appsflyer.repository.AppsFlyerRepository
import com.tangem.domain.assetsdiscovery.usecase.StartAssetsDiscoveryUseCase
import com.tangem.domain.common.wallets.MobileWalletOrigin
import com.tangem.domain.common.wallets.UserWalletsListRepository
import com.tangem.domain.common.wallets.error.SaveWalletError
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.wallets.builder.HotUserWalletBuilder
import com.tangem.domain.wallets.models.HotWalletAdditionRestriction
import com.tangem.domain.wallets.models.WalletSyncResult
import com.tangem.domain.wallets.usecase.DiscardUnsavedHotWalletUseCase
import com.tangem.domain.wallets.usecase.GetHotWalletAdditionRestrictionUseCase
import com.tangem.domain.wallets.usecase.IsWalletAlreadySavedUseCase
import com.tangem.domain.wallets.usecase.SaveWalletUseCase
import com.tangem.features.hotwallet.restoresync.HotWalletRestoreSyncer
import com.tangem.features.onboarding.v2.analytics.ExternalOnboardingAnalyticsEvents
import com.tangem.features.onboarding.v2.analytics.ExternalOnboardingAnalyticsEvents.WalletCreationType
import com.tangem.hot.sdk.TangemHotSdk
import com.tangem.hot.sdk.exception.PassphraseTooLongException
import com.tangem.hot.sdk.model.HotAuth
import com.tangem.hot.sdk.model.HotWalletId
import com.tangem.test.core.ProvideTestModels
import com.tangem.test.core.stubAnalyticsEventsFactory
import com.tangem.utils.coroutines.TestingCoroutineDispatcherProvider
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.runs
import io.mockk.verify
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource

internal class HotWalletImporterTest {

    private val tangemHotSdk: TangemHotSdk = mockk()
    private val hotUserWalletBuilderFactory: HotUserWalletBuilder.Factory = mockk()
    private val hotUserWalletBuilder: HotUserWalletBuilder = mockk()
    private val saveUserWalletUseCase: SaveWalletUseCase = mockk()
    private val userWalletsListRepository: UserWalletsListRepository = mockk()
    private val startAssetsDiscoveryUseCase: StartAssetsDiscoveryUseCase = mockk(relaxed = true)
    private val analyticsEventHandler: AnalyticsEventHandler = mockk(relaxed = true)
    private val onboardingAnalyticsEvents = stubAnalyticsEventsFactory<ExternalOnboardingAnalyticsEvents>()
    private val appsFlyerRepository: AppsFlyerRepository = mockk(relaxed = true)
    private val isWalletAlreadySavedUseCase: IsWalletAlreadySavedUseCase = mockk()
    private val getHotWalletAdditionRestrictionUseCase: GetHotWalletAdditionRestrictionUseCase = mockk()
    private val discardUnsavedHotWalletUseCase: DiscardUnsavedHotWalletUseCase = mockk()
    private val hotWalletRestoreSyncer: HotWalletRestoreSyncer = mockk(relaxed = true)
    private val mnemonic: Mnemonic = mockk()

    private val importer = HotWalletImporter(
        tangemHotSdk = tangemHotSdk,
        hotUserWalletBuilderFactory = hotUserWalletBuilderFactory,
        saveUserWalletUseCase = saveUserWalletUseCase,
        userWalletsListRepository = userWalletsListRepository,
        startAssetsDiscoveryUseCase = startAssetsDiscoveryUseCase,
        analyticsEventHandler = analyticsEventHandler,
        onboardingAnalyticsEvents = onboardingAnalyticsEvents,
        appsFlyerRepository = appsFlyerRepository,
        isWalletAlreadySavedUseCase = isWalletAlreadySavedUseCase,
        getHotWalletAdditionRestrictionUseCase = getHotWalletAdditionRestrictionUseCase,
        discardUnsavedHotWalletUseCase = discardUnsavedHotWalletUseCase,
        hotWalletRestoreSyncer = hotWalletRestoreSyncer,
        dispatchers = TestingCoroutineDispatcherProvider(),
    )

    @BeforeEach
    fun resetMocks() {
        clearMocks(
            tangemHotSdk,
            hotUserWalletBuilderFactory,
            hotUserWalletBuilder,
            saveUserWalletUseCase,
            startAssetsDiscoveryUseCase,
            isWalletAlreadySavedUseCase,
            getHotWalletAdditionRestrictionUseCase,
            discardUnsavedHotWalletUseCase,
            analyticsEventHandler,
            appsFlyerRepository,
            hotWalletRestoreSyncer,
            userWalletsListRepository,
        )
        coEvery { userWalletsListRepository.userWalletsSync() } returns listOf(USER_WALLET)
        coEvery { isWalletAlreadySavedUseCase(mnemonic, null) } returns false.right()
        coEvery { getHotWalletAdditionRestrictionUseCase() } returns null
        coEvery { tangemHotSdk.importWallet(mnemonic, null, HotAuth.NoAuth) } returns HOT_WALLET_ID
        every { hotUserWalletBuilderFactory.create(HOT_WALLET_ID) } returns hotUserWalletBuilder
        coEvery { hotUserWalletBuilder.build(any()) } returns USER_WALLET
        coEvery { discardUnsavedHotWalletUseCase(any()) } returns false
        every { hotWalletRestoreSyncer.syncWithRemote(any()) } returns
            CompletableDeferred(WalletSyncResult.AlreadyExists)
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class Materialize {

        @Test
        fun `GIVEN wallet already saved WHEN materialize THEN AlreadySaved without sdk import`() = runTest {
            // Arrange
            coEvery { isWalletAlreadySavedUseCase(mnemonic, null) } returns true.right()

            // Act
            val actual = importer.materialize(mnemonic, passphrase = null)

            // Assert
            assertThat(actual).isEqualTo(HotWalletImportError.AlreadySaved.left())
            coVerify(exactly = 0) { tangemHotSdk.importWallet(any(), any(), any()) }
        }

        @Test
        fun `GIVEN hot wallets limit reached WHEN materialize THEN LimitReached without sdk import`() = runTest {
            // Arrange
            coEvery {
                getHotWalletAdditionRestrictionUseCase()
            } returns HotWalletAdditionRestriction.LimitReached

            // Act
            val actual = importer.materialize(mnemonic, passphrase = null)

            // Assert
            assertThat(actual).isEqualTo(HotWalletImportError.LimitReached.left())
            coVerify(exactly = 0) { tangemHotSdk.importWallet(any(), any(), any()) }
        }

        @Test
        fun `GIVEN already saved check fails WHEN materialize THEN Unknown without sdk import`() = runTest {
            // Arrange
            coEvery { isWalletAlreadySavedUseCase(mnemonic, null) } returns SaveWalletError.DataError(null).left()

            // Act
            val actual = importer.materialize(mnemonic, passphrase = null)

            // Assert
            assertThat(actual).isEqualTo(HotWalletImportError.Unknown().left())
            coVerify(exactly = 0) { tangemHotSdk.importWallet(any(), any(), any()) }
        }

        @Test
        fun `GIVEN sdk rejects passphrase WHEN materialize THEN PassphraseTooLong`() = runTest {
            // Arrange
            coEvery { tangemHotSdk.importWallet(mnemonic, null, HotAuth.NoAuth) } throws
                PassphraseTooLongException(MAX_PASSPHRASE_BYTES)

            // Act
            val actual = importer.materialize(mnemonic, passphrase = null)

            // Assert
            assertThat(actual).isEqualTo(HotWalletImportError.PassphraseTooLong(MAX_PASSPHRASE_BYTES).left())
            coVerify(exactly = 0) { discardUnsavedHotWalletUseCase(any()) }
        }

        @Test
        fun `GIVEN build throws after import WHEN materialize THEN imported wallet discarded AND Unknown`() = runTest {
            // Arrange
            val cause = IllegalStateException("build failed")
            coEvery { hotUserWalletBuilder.build(any()) } throws cause

            // Act
            val actual = importer.materialize(mnemonic, passphrase = null)

            // Assert
            assertThat(actual).isEqualTo(HotWalletImportError.Unknown(cause).left())
            coVerify(exactly = 1) { discardUnsavedHotWalletUseCase(HOT_WALLET_ID) }
        }

        @Test
        fun `GIVEN build cancelled after import WHEN materialize THEN imported wallet discarded`() = runTest {
            // Arrange
            coEvery { hotUserWalletBuilder.build(any()) } throws CancellationException("left the screen")

            // Act
            val actual = runCatching { importer.materialize(mnemonic, passphrase = null) }

            // Assert
            assertThat(actual.exceptionOrNull()).isInstanceOf(CancellationException::class.java)
            coVerify(exactly = 1) { discardUnsavedHotWalletUseCase(HOT_WALLET_ID) }
        }

        @Test
        fun `GIVEN the limit check throws WHEN materialize THEN Unknown without sdk import`() = runTest {
            // Arrange
            val cause = IllegalStateException("wallets not loaded")
            coEvery { getHotWalletAdditionRestrictionUseCase() } throws cause

            // Act
            val actual = importer.materialize(mnemonic, passphrase = null)

            // Assert
            assertThat(actual).isEqualTo(HotWalletImportError.Unknown(cause).left())
            coVerify(exactly = 0) { tangemHotSdk.importWallet(any(), any(), any()) }
        }

        @Test
        fun `GIVEN new wallet below limit WHEN materialize THEN returns built wallet`() = runTest {
            // Act
            val actual = importer.materialize(mnemonic, passphrase = null, name = WALLET_NAME)

            // Assert
            assertThat(actual).isEqualTo(USER_WALLET.right())
            coVerify(exactly = 1) { hotUserWalletBuilder.build(name = WALLET_NAME) }
            coVerify(exactly = 0) { discardUnsavedHotWalletUseCase(any()) }
        }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class Save {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN save fails for unlisted wallet WHEN save THEN wallet discarded AND error mapped`(model: SaveErrorModel) = runTest {
            // Arrange
            coEvery { saveUserWalletUseCase(any(), any(), any(), any()) } returns model.saveError.left()

            // Act
            val actual = importer.save(backgroundScope, USER_WALLET, isSeedPhraseBackedUp = true)

            // Assert
            assertThat(actual).isEqualTo(model.expected.left())
            coVerify(exactly = 1) { discardUnsavedHotWalletUseCase(HOT_WALLET_ID) }
            verify(exactly = 0) { hotWalletRestoreSyncer.syncWithRemote(any()) }
        }

        private fun provideTestModels() = listOf(
            SaveErrorModel(
                saveError = SaveWalletError.HotWalletsLimitReached(messageId = null),
                expected = HotWalletImportError.LimitReached,
            ),
            SaveErrorModel(
                saveError = SaveWalletError.WalletAlreadySaved(messageId = 1),
                expected = HotWalletImportError.AlreadySaved,
            ),
            SaveErrorModel(
                saveError = SaveWalletError.DataError(messageId = null),
                expected = HotWalletImportError.Unknown(),
            ),
        )

        @Test
        fun `GIVEN save throws for unlisted wallet WHEN save THEN wallet discarded AND Unknown`() = runTest {
            // Arrange
            val cause = IllegalStateException("save failed")
            coEvery { saveUserWalletUseCase(any(), any(), any(), any()) } throws cause

            // Act
            val actual = importer.save(backgroundScope, USER_WALLET, isSeedPhraseBackedUp = true)

            // Assert
            assertThat(actual).isEqualTo(HotWalletImportError.Unknown(cause).left())
            coVerify(exactly = 1) { discardUnsavedHotWalletUseCase(HOT_WALLET_ID) }
            verify(exactly = 0) { hotWalletRestoreSyncer.syncWithRemote(any()) }
        }

        @Test
        fun `GIVEN DataError after wallet got listed WHEN save THEN Unknown AND no remote sync`() = runTest {
            // Arrange
            coEvery { saveUserWalletUseCase(any(), any(), any(), any()) } returns SaveWalletError.DataError(null).left()
            coEvery { discardUnsavedHotWalletUseCase(HOT_WALLET_ID) } returns true

            // Act
            val actual = importer.save(backgroundScope, USER_WALLET, isSeedPhraseBackedUp = true)

            // Assert
            assertThat(actual).isEqualTo(HotWalletImportError.Unknown().left())
            verify(exactly = 0) { hotWalletRestoreSyncer.syncWithRemote(any()) }
        }

        @Test
        fun `GIVEN save succeeds WHEN save THEN wallet kept as imported AND remote sync started`() = runTest {
            // Arrange
            coEvery { saveUserWalletUseCase(any(), any(), any(), any()) } returns Unit.right()

            // Act
            val actual = importer.save(backgroundScope, USER_WALLET, isSeedPhraseBackedUp = true)

            // Assert
            assertThat(actual).isEqualTo(Unit.right())
            coVerify(exactly = 1) {
                saveUserWalletUseCase(
                    userWallet = USER_WALLET.copy(isBackedUp = true),
                    canOverride = any(),
                    analyticsSource = any(),
                    mobileWalletOrigin = MobileWalletOrigin.Imported,
                )
            }
            verify(exactly = 1) { hotWalletRestoreSyncer.syncWithRemote(USER_WALLET.walletId) }
            coVerify(exactly = 0) { discardUnsavedHotWalletUseCase(any()) }
        }

        @ParameterizedTest
        @MethodSource("assetsDiscoveryModels")
        fun `GIVEN remote sync result WHEN save THEN assets discovered only for a new wallet`(
            model: AssetsDiscoveryModel,
        ) = runTest {
            // Arrange
            coEvery { saveUserWalletUseCase(any(), any(), any(), any()) } returns Unit.right()
            every { hotWalletRestoreSyncer.syncWithRemote(USER_WALLET.walletId) } returns
                CompletableDeferred(model.syncResult)

            // Act
            importer.save(this, USER_WALLET, isSeedPhraseBackedUp = true)
            advanceUntilIdle()

            // Assert
            coVerify(exactly = model.expectedDiscoveryCalls) { startAssetsDiscoveryUseCase(USER_WALLET.walletId) }
        }

        private fun assetsDiscoveryModels() = listOf(
            AssetsDiscoveryModel(syncResult = WalletSyncResult.Created, expectedDiscoveryCalls = 1),
            AssetsDiscoveryModel(syncResult = WalletSyncResult.AlreadyExists, expectedDiscoveryCalls = 0),
        )
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class Import {

        @Test
        fun `GIVEN save cancelled WHEN import THEN imported wallet discarded`() = runTest {
            // Arrange
            coEvery { saveUserWalletUseCase(any(), any(), any(), any()) } throws CancellationException("left the screen")

            // Act
            val actual = runCatching {
                importer.import(backgroundScope, mnemonic, passphrase = null, isSeedPhraseBackedUp = true)
            }

            // Assert
            assertThat(actual.exceptionOrNull()).isInstanceOf(CancellationException::class.java)
            coVerify(exactly = 1) { discardUnsavedHotWalletUseCase(HOT_WALLET_ID) }
            verify(exactly = 0) { hotWalletRestoreSyncer.syncWithRemote(any()) }
        }

        @Test
        fun `GIVEN the caller leaves during a save WHEN the save completes THEN wallet kept AND synced AND no result`() =
            runTest {
                // Arrange
                coEvery { saveUserWalletUseCase(any(), any(), any(), any()) } coAnswers {
                    delay(SAVE_DURATION_MS)
                    Unit.right()
                }
                var result: Either<HotWalletImportError, UserWalletId>? = null
                val job = launch {
                    result = importer.import(backgroundScope, mnemonic, passphrase = null, isSeedPhraseBackedUp = true)
                }
                runCurrent()

                // Act
                job.cancel()
                advanceUntilIdle()

                // Assert
                assertThat(result).isNull()
                verify(exactly = 1) { hotWalletRestoreSyncer.syncWithRemote(USER_WALLET.walletId) }
                coVerify(exactly = 0) { discardUnsavedHotWalletUseCase(any()) }
                verify(exactly = 0) { analyticsEventHandler.send(any()) }
            }

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN an analytics source WHEN import succeeds THEN the onboarding events carry it`(
            model: SourceModel,
        ) = runTest {
            // Arrange
            every { mnemonic.mnemonicComponents } returns List(SEED_PHRASE_LENGTH) { "word$it" }
            coEvery { appsFlyerRepository.getConversionData() } returns null
            coEvery { saveUserWalletUseCase(any(), any(), any(), any()) } returns Unit.right()
            val sentEvents = mutableListOf<AnalyticsEvent>()
            every { analyticsEventHandler.send(capture(sentEvents)) } just runs

            // Act
            val actual = model.import(importer, backgroundScope, mnemonic)

            // Assert
            assertThat(actual).isEqualTo(USER_WALLET.walletId.right())
            assertThat(sentEvents).containsExactly(
                onboardingAnalyticsEvents.onboardingFinished(source = model.expectedSource),
                onboardingAnalyticsEvents.walletCreatedSuccessfully(
                    source = model.expectedSource,
                    creationType = WalletCreationType.SeedImport,
                    seedPhraseLength = SEED_PHRASE_LENGTH,
                    passPhraseState = AnalyticsParam.EmptyFull.Empty,
                    referralId = null,
                    isFirstMobileWallet = true,
                ),
            ).inOrder()
        }

        private fun provideTestModels() = listOf(
            SourceModel(
                name = "default source",
                expectedSource = AnalyticsParam.ScreensSources.ImportWallet,
                import = { importer, scope, mnemonic ->
                    importer.import(scope, mnemonic, passphrase = null, isSeedPhraseBackedUp = true)
                },
            ),
            SourceModel(
                name = "add new wallet source",
                expectedSource = AnalyticsParam.ScreensSources.AddNewWallet,
                import = { importer, scope, mnemonic ->
                    importer.import(
                        scope = scope,
                        mnemonic = mnemonic,
                        passphrase = null,
                        isSeedPhraseBackedUp = true,
                        analyticsSource = AnalyticsParam.ScreensSources.AddNewWallet,
                    )
                },
            ),
        )
    }

    data class SourceModel(
        val name: String,
        val expectedSource: AnalyticsParam.ScreensSources,
        val import: suspend (HotWalletImporter, CoroutineScope, Mnemonic) -> Either<HotWalletImportError, UserWalletId>,
    ) {
        override fun toString(): String = name
    }

    data class SaveErrorModel(val saveError: SaveWalletError, val expected: HotWalletImportError)

    private companion object {
        const val MAX_PASSPHRASE_BYTES = 256
        const val SEED_PHRASE_LENGTH = 12
        const val WALLET_NAME = "Imported"
        const val SAVE_DURATION_MS = 1_000L
        val HOT_WALLET_ID = HotWalletId(value = "hot", authType = HotWalletId.AuthType.NoPassword)
        val USER_WALLET = UserWallet.Hot(
            name = WALLET_NAME,
            walletId = UserWalletId("0A0B"),
            hotWalletId = HOT_WALLET_ID,
            wallets = null,
            isBackedUp = false,
        )
    }

    data class AssetsDiscoveryModel(val syncResult: WalletSyncResult, val expectedDiscoveryCalls: Int)
}