package com.tangem.features.createwalletstart

import arrow.core.left
import arrow.core.right
import com.tangem.common.core.TangemError
import com.tangem.common.core.TangemSdkError
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.core.analytics.models.Basic
import com.tangem.core.analytics.utils.TrackingContextProxy
import com.tangem.core.navigation.Router
import com.tangem.core.decompose.ui.UiMessageSender
import com.tangem.core.res.R
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.message.DialogMessage
import com.tangem.domain.appsflyer.repository.AppsFlyerRepository
import com.tangem.domain.card.ScanCardProcessor
import com.tangem.domain.card.analytics.IntroductionProcess
import com.tangem.domain.card.models.ScanConfig
import com.tangem.domain.card.repository.CardSdkConfigRepository
import com.tangem.domain.common.wallets.UserWalletsListRepository
import com.tangem.domain.common.wallets.error.SaveWalletError
import com.tangem.domain.hotwallet.IsHotWalletCreationSupported
import com.tangem.domain.models.scan.ScanResponse
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.settings.repositories.SettingsRepository
import com.tangem.domain.wallets.builder.ColdUserWalletBuilder
import com.tangem.domain.wallets.models.AppsFlyerConversionData
import com.tangem.domain.wallets.usecase.TangemShopOpener
import com.tangem.domain.wallets.usecase.SaveWalletUseCase
import com.tangem.features.createwalletstart.entity.CreateWalletStartUM
import com.tangem.features.hotwallet.HotWalletFeatureEntry
import com.tangem.features.onboarding.v2.addresssync.AddressSyncAvailability
import com.tangem.features.onboarding.v2.analytics.ExternalOnboardingAnalyticsEvents
import com.tangem.features.onboarding.v2.entry.OnboardingFeatureEntry
import com.tangem.features.wallet.WalletFeatureEntry
import com.tangem.test.core.createTestingCoroutineDispatcherProvider
import com.tangem.test.core.stubAnalyticsEventsFactory
import io.mockk.*
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import com.tangem.core.ui.R as CoreUiR

@OptIn(ExperimentalCoroutinesApi::class)
internal class CreateWalletStartModelTest {

    private val router: Router = mockk(relaxed = true)
    private val scanCardProcessor: ScanCardProcessor = mockk()
    private val cardSdkConfigRepository: CardSdkConfigRepository = mockk(relaxed = true)
    private val settingsRepository: SettingsRepository = mockk()
    private val coldUserWalletBuilderFactory: ColdUserWalletBuilder.Factory = mockk()
    private val coldUserWalletBuilder: ColdUserWalletBuilder = mockk()
    private val saveWalletUseCase: SaveWalletUseCase = mockk()
    private val isHotWalletCreationSupported: IsHotWalletCreationSupported = mockk()
    private val userWalletsListRepository: UserWalletsListRepository = mockk()
    private val uiMessageSender: UiMessageSender = mockk(relaxed = true)
    private val tangemShopOpener: TangemShopOpener = mockk(relaxed = true)
    private val trackingContextProxy: TrackingContextProxy = mockk(relaxed = true)
    private val analyticsEventHandler: AnalyticsEventHandler = mockk(relaxed = true)
    private val onboardingAnalyticsEvents = stubAnalyticsEventsFactory<ExternalOnboardingAnalyticsEvents>()
    private val appsFlyerRepository: AppsFlyerRepository = mockk()
    private val addressSyncAvailability: AddressSyncAvailability = mockk()

    private val testUserWalletId = UserWalletId("1234567890ABCDEF")
    private val testScanResponse: ScanResponse = mockk(relaxed = true)
    private val testColdWallet: UserWallet.Cold = mockk(relaxed = true) {
        every { walletId } returns testUserWalletId
    }

    @BeforeEach
    fun setUp() {
        coEvery { appsFlyerRepository.getConversionData() } returns null
        coEvery { settingsRepository.shouldSaveAccessCodes() } returns false
        every { coldUserWalletBuilderFactory.create(any()) } returns coldUserWalletBuilder
        coEvery { coldUserWalletBuilder.build() } returns testColdWallet
        every { addressSyncAvailability.isAvailable(any()) } returns false
        coEvery {
            scanCardProcessor.scan(config = any())
        } just Runs
    }

    @Test
    fun `GIVEN screen opened WHEN onScanClick THEN ButtonScanCard event sent AND scan called`() = runTest {
        val model = createModel(testScope = this)
        advanceUntilIdle()

        model.uiState.value.onScanClick.invoke()
        advanceUntilIdle()

        verify {
            analyticsEventHandler.send(
                match<IntroductionProcess.ButtonScanCard> {
                    it.source == AnalyticsParam.ScreensSources.CreateWalletIntro
                },
            )
        }
        coVerify {
            scanCardProcessor.scan(
                config = match {
                    it == ScanConfig(
                        analyticsSource = AnalyticsParam.ScreensSources.CreateWalletIntro,
                        callback = it.callback,
                    )
                },
            )
        }
    }

    @Test
    fun `GIVEN hot wallet not supported WHEN onPrimaryButtonClick THEN dialog sent`() = runTest {
        every { isHotWalletCreationSupported() } returns false
        every { isHotWalletCreationSupported.getLeastVersionName() } returns "13"

        val model = createModel(testScope = this)
        advanceUntilIdle()

        model.uiState.value.onPrimaryButtonClick.invoke()
        advanceUntilIdle()

        verify { trackingContextProxy.addHotWalletContext() }
        verify {
            analyticsEventHandler.send(
                onboardingAnalyticsEvents.buttonMobileWallet(
                    source = AnalyticsParam.ScreensSources.CreateWalletIntro.value,
                ),
            )
        }
        verify { uiMessageSender.send(match<DialogMessage> { true }) }
        verify(exactly = 0) { router.push(any(), any()) }
    }

    @Test
    fun `GIVEN hot wallet supported WHEN onPrimaryButtonClick THEN CreateMobileWallet pushed`() =
        runTest {
            every { isHotWalletCreationSupported() } returns true

            val model = createModel(testScope = this)
            advanceUntilIdle()

            model.uiState.value.onPrimaryButtonClick.invoke()
            advanceUntilIdle()

            verify { trackingContextProxy.addHotWalletContext() }
            verify {
                analyticsEventHandler.send(
                    match { it.event == "buttonMobileWallet" },
                )
            }
            verify {
                router.push(
                    route = HotWalletFeatureEntry.CreateMobileWallet(
                        source = AnalyticsParam.ScreensSources.CreateWalletIntro,
                    ),
                    onComplete = any(),
                )
            }
            verify(exactly = 0) { uiMessageSender.send(any()) }
        }

    @Test
    fun `GIVEN buy option WHEN otherMethodClick THEN shop opened`() = runTest {
        val model = createModel(testScope = this)
        advanceUntilIdle()

        model.uiState.value.otherMethodClick.invoke()
        advanceUntilIdle()

        verify {
            analyticsEventHandler.send(
                match<Basic.ButtonBuy> { true },
            )
        }
        coVerify { tangemShopOpener.open(TangemShopOpener.Source.Creation) }
    }

    @Test
    fun `WHEN scanCard THEN access code policy set AND scanProcessor called`() = runTest {
        coEvery { settingsRepository.shouldSaveAccessCodes() } returns true
        val model = createModel(testScope = this)
        advanceUntilIdle()

        model.uiState.value.onScanClick.invoke()
        advanceUntilIdle()

        verify { cardSdkConfigRepository.setAccessCodeRequestPolicy(isBiometricsRequestPolicy = true) }
        coVerify {
            scanCardProcessor.scan(
                config = match {
                    it == ScanConfig(
                        analyticsSource = AnalyticsParam.ScreensSources.CreateWalletIntro,
                        callback = it.callback,
                    )
                },
            )
        }
    }

    @Test
    fun `GIVEN NfcFeatureIsUnavailable WHEN handleScanError THEN nfcFeatureUnavailable dialog sent`() = runTest {
        val error = TangemSdkError.NfcFeatureIsUnavailable()
        coEvery {
            scanCardProcessor.scan(config = any())
        } coAnswers {
            firstArg<ScanConfig>().callback.onFailure(error)
        }

        val model = createModel(testScope = this)
        advanceUntilIdle()

        model.uiState.value.onScanClick.invoke()
        advanceUntilIdle()

        verify { uiMessageSender.send(match<DialogMessage> { true }) }
    }

    @Test
    fun `GIVEN generic TangemSdkError WHEN handleScanError THEN no dialog sent`() = runTest {
        val error: TangemSdkError = mockk(relaxed = true)
        coEvery {
            scanCardProcessor.scan(config = any())
        } coAnswers {
            firstArg<ScanConfig>().callback.onFailure(error)
        }

        val model = createModel(testScope = this)
        advanceUntilIdle()

        model.uiState.value.onScanClick.invoke()
        advanceUntilIdle()

        verify(exactly = 0) { uiMessageSender.send(any()) }
    }

    @Test
    fun `GIVEN non-sdk TangemError WHEN handleScanError THEN no dialog sent`() = runTest {
        val error: TangemError = mockk(relaxed = true)
        coEvery {
            scanCardProcessor.scan(config = any())
        } coAnswers {
            firstArg<ScanConfig>().callback.onFailure(error)
        }

        val model = createModel(testScope = this)
        advanceUntilIdle()

        model.uiState.value.onScanClick.invoke()
        advanceUntilIdle()

        verify(exactly = 0) { uiMessageSender.send(any()) }
    }

    @Test
    fun `GIVEN builder returns null WHEN proceedWithScanResponse THEN saveWalletUseCase not called`() = runTest {
        coEvery { coldUserWalletBuilder.build() } returns null
        coEvery {
            scanCardProcessor.scan(config = any())
        } coAnswers {
            firstArg<ScanConfig>().callback.onSuccess(testScanResponse)
        }

        val model = createModel(testScope = this)
        advanceUntilIdle()

        model.uiState.value.onScanClick.invoke()
        advanceUntilIdle()

        verify { coldUserWalletBuilderFactory.create(scanResponse = testScanResponse) }
        coVerify(exactly = 0) { saveWalletUseCase(userWallet = any(), canOverride = any(), analyticsSource = any()) }
        verify(exactly = 0) { router.replaceAll(routes = anyVararg(), onComplete = any()) }
    }

    @Test
    fun `GIVEN save returns WalletAlreadySaved WHEN proceedWithScanResponse THEN unlock called AND Wallet replaced`() =
        runTest {
            coEvery {
                saveWalletUseCase(userWallet = any(), canOverride = any(), analyticsSource = any())
            } returns SaveWalletError.WalletAlreadySaved(messageId = 0).left()
            coEvery {
                userWalletsListRepository.unlock(
                    userWalletId = testUserWalletId,
                    unlockMethod = any(),
                )
            } returns Unit.right()
            coEvery {
                scanCardProcessor.scan(config = any())
            } coAnswers {
                firstArg<ScanConfig>().callback.onSuccess(testScanResponse)
            }

            val model = createModel(testScope = this)
            advanceUntilIdle()

            model.uiState.value.onScanClick.invoke()
            advanceUntilIdle()

            coVerify {
                userWalletsListRepository.unlock(
                    userWalletId = testUserWalletId,
                    unlockMethod = UserWalletsListRepository.UnlockMethod.Scan(
                        scanResponse = testScanResponse,
                        source = AnalyticsParam.ScreensSources.Intro,
                    ),
                )
            }
            verify { router.replaceAll(routes = arrayOf(WalletFeatureEntry), onComplete = any()) }
        }

    @Test
    fun `GIVEN save returns DataError WHEN proceedWithScanResponse THEN no unlock AND no replace`() = runTest {
        coEvery {
            saveWalletUseCase(userWallet = any(), canOverride = any(), analyticsSource = any())
        } returns SaveWalletError.DataError(messageId = 0).left()
        coEvery {
            scanCardProcessor.scan(config = any())
        } coAnswers {
            firstArg<ScanConfig>().callback.onSuccess(testScanResponse)
        }

        val model = createModel(testScope = this)
        advanceUntilIdle()

        model.uiState.value.onScanClick.invoke()
        advanceUntilIdle()

        coVerify(exactly = 0) { userWalletsListRepository.unlock(any(), any()) }
        verify(exactly = 0) { router.replaceAll(routes = anyVararg(), onComplete = any()) }
    }

    @Test
    fun `GIVEN save success AND address sync unavailable WHEN proceedWithScanResponse THEN Wallet replaced`() =
        runTest {
            every { addressSyncAvailability.isAvailable(any()) } returns false
            coEvery {
                saveWalletUseCase(userWallet = any(), canOverride = any(), analyticsSource = any())
            } returns Unit.right()
            coEvery {
                scanCardProcessor.scan(config = any())
            } coAnswers {
                firstArg<ScanConfig>().callback.onSuccess(testScanResponse)
            }

            val model = createModel(testScope = this)
            advanceUntilIdle()

            model.uiState.value.onScanClick.invoke()
            advanceUntilIdle()

            verify { router.replaceAll(routes = arrayOf(WalletFeatureEntry), onComplete = any()) }
        }

    @Test
    fun `GIVEN save success AND address sync available WHEN proceedWithScanResponse THEN AddressSync replaced`() =
        runTest {
            every { addressSyncAvailability.isAvailable(any()) } returns true
            coEvery {
                saveWalletUseCase(userWallet = any(), canOverride = any(), analyticsSource = any())
            } returns Unit.right()
            coEvery {
                scanCardProcessor.scan(config = any())
            } coAnswers {
                firstArg<ScanConfig>().callback.onSuccess(testScanResponse)
            }

            val model = createModel(testScope = this)
            advanceUntilIdle()

            model.uiState.value.onScanClick.invoke()
            advanceUntilIdle()

            verify {
                router.replaceAll(
                    routes = arrayOf(
                        OnboardingFeatureEntry(
                            scanResponse = testScanResponse,
                            mode = OnboardingFeatureEntry.Mode.AddressSync(
                                userWalletId = testUserWalletId,
                                isWalletStarted = false,
                            ),
                        )
                    ),
                    onComplete = any()
                )
            }
        }

    @Test
    fun `WHEN model initialized THEN CreateWalletIntroScreenOpened event sent with referral id`() = runTest {
        val refcode = "referralCode"
        coEvery { appsFlyerRepository.getConversionData() } returns AppsFlyerConversionData(refcode = refcode, campaign = null)

        createModel(testScope = this)
        advanceUntilIdle()

        verify {
            analyticsEventHandler.send(
                match<IntroductionProcess.CreateWalletIntroScreenOpened> { true },
            )
        }
    }

    @Test
    fun `GIVEN mobile wallet intro WHEN model created THEN correct resources`() = runTest {
        val model = createModel(testScope = this)
        val state = model.uiState.value
        assert(state.title == resourceReference(R.string.hw_mobile_wallet))
        assert(state.description == resourceReference(R.string.welcome_create_wallet_mobile_description_full))
        assert(
            state.featureItems == persistentListOf(
                CreateWalletStartUM.FeatureItem(
                    iconResId = CoreUiR.drawable.ic_shield_check_16,
                    text = resourceReference(R.string.welcome_create_wallet_feature_seamless),
                ),
                CreateWalletStartUM.FeatureItem(
                    iconResId = CoreUiR.drawable.ic_flash_16,
                    text = resourceReference(R.string.welcome_create_wallet_feature_one_tap),
                ),
                CreateWalletStartUM.FeatureItem(
                    iconResId = CoreUiR.drawable.ic_stack_fill_new_16,
                    text = resourceReference(R.string.welcome_create_wallet_feature_assets),
                ),
            )
        )
        assert(state.imageResId == CoreUiR.drawable.img_mobile_wallet)
        assert(state.primaryButtonText == resourceReference(R.string.welcome_create_wallet_mobile_title))
        assert(state.otherMethodTitle == resourceReference(R.string.welcome_create_wallet_use_hardware_title))
        assert(state.otherMethodDescription == resourceReference(R.string.welcome_create_wallet_use_hardware_description))
        assert(state.isScanInProgress.not())
    }

    private fun createModel(
        testScope: TestScope,
    ): CreateWalletStartModel {
        return CreateWalletStartModel(
            dispatchers = testScope.createTestingCoroutineDispatcherProvider(),
            router = router,
            scanCardProcessor = scanCardProcessor,
            cardSdkConfigRepository = cardSdkConfigRepository,
            settingsRepository = settingsRepository,
            coldUserWalletBuilderFactory = coldUserWalletBuilderFactory,
            saveWalletUseCase = saveWalletUseCase,
            isHotWalletCreationSupported = isHotWalletCreationSupported,
            userWalletsListRepository = userWalletsListRepository,
            uiMessageSender = uiMessageSender,
            tangemShopOpener = tangemShopOpener,
            trackingContextProxy = trackingContextProxy,
            analyticsEventHandler = analyticsEventHandler,
            onboardingAnalyticsEvents = onboardingAnalyticsEvents,
            appsFlyerRepository = appsFlyerRepository,
            addressSyncAvailability = addressSyncAvailability,
        )
    }
}