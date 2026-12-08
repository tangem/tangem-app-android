@file:OptIn(ExperimentalCoroutinesApi::class)

package com.tangem.features.tangempay.model

import com.tangem.domain.models.account.MoneyAccountCurrency
import kotlinx.coroutines.CompletableDeferred
import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.core.decompose.model.MutableParamsContainer
import com.tangem.core.navigation.Router
import com.tangem.core.decompose.ui.UiMessageSender
import com.tangem.core.media.LoopingVideoController
import com.tangem.core.media.VideoFrameSize
import com.tangem.core.error.UniversalError
import com.tangem.core.navigation.url.UrlOpener
import com.tangem.domain.common.wallets.UserWalletsListRepository
import com.tangem.domain.models.kyc.KycCase
import com.tangem.domain.models.kyc.KycOrigin
import com.tangem.domain.models.kyc.KycSource
import com.tangem.domain.models.kyc.KycStatus
import com.tangem.domain.moneyaccount.usecase.IssueMoneyAccountUseCase
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.tangempay.TangemPayEligibilityManager
import com.tangem.domain.tangempay.model.CustomerInfo
import com.tangem.domain.tangempay.repository.OnboardingRepository
import com.tangem.domain.tangempay.usecase.ProduceTangemPayInitialDataUseCase
import com.tangem.domain.tangempay.TangemPayAnalyticsEvents
import com.tangem.domain.tangempay.error.TangemPayApiError
import com.tangem.domain.tangempay.model.TangemPayEntryPoint
import com.tangem.features.tangempay.components.TangemPayAllServicesItem
import com.tangem.features.tangempay.components.TangemPayOnboardingComponent
import com.tangem.features.tangempay.components.TangemPayOnboardingFeatureEntry
import com.tangem.features.tangempay.eligibility.TangemPayEligibilityFeatureEntry
import com.tangem.features.tangempay.onboarding.impl.R
import com.tangem.features.tangempay.ui.TangemPayOnboardingNavigation
import com.tangem.features.tangempay.ui.TangemPayOnboardingScreenState
import com.tangem.domain.wallets.usecase.SelectWalletUseCase
import com.tangem.features.kyc.KycFeatureEntry
import com.tangem.features.wallet.WalletFeatureEntry
import com.tangem.features.wallet.deeplink.WalletDeepLinkActionTrigger
import com.tangem.test.core.createTestingCoroutineDispatcherProvider
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.every
import io.mockk.coVerify
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource
import org.junit.jupiter.params.provider.EnumSource
import org.junit.jupiter.params.provider.ValueSource
import java.math.BigDecimal

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class TangemPayOnboardingModelTest {

    private val router: Router = mockk(relaxed = true)
    private val repository: OnboardingRepository = mockk(relaxed = true)
    private val eligibilityManager: TangemPayEligibilityManager = mockk()
    private val analytics: AnalyticsEventHandler = mockk(relaxed = true)
    private val produceInitialDataUseCase: ProduceTangemPayInitialDataUseCase = mockk(relaxed = true)
    private val urlOpener: UrlOpener = mockk(relaxed = true)
    private val userWalletsListRepository: UserWalletsListRepository = mockk()
    private val uiMessageSender: UiMessageSender = mockk(relaxed = true)
    private val video: LoopingVideoController = mockk(relaxed = true)
    private val videoFactory: LoopingVideoController.Factory = mockk()
    private val selectWalletUseCase: SelectWalletUseCase = mockk()
    private val walletDeepLinkActionTrigger: WalletDeepLinkActionTrigger = mockk(relaxed = true)
    private val issueMoneyAccount: IssueMoneyAccountUseCase = mockk()

    private val deeplink = "tangem://onboard-visa"

    @BeforeEach
    fun resetMocks() {
        clearMocks(
            router,
            repository,
            eligibilityManager,
            analytics,
            produceInitialDataUseCase,
            urlOpener,
            userWalletsListRepository,
            uiMessageSender,
            video,
            videoFactory,
            selectWalletUseCase,
            walletDeepLinkActionTrigger,
            issueMoneyAccount,
        )
        every { videoFactory.create(any(), any(), any(), any(), any()) } returns video
        coEvery { userWalletsListRepository.userWalletsSync() } returns listOf(mockk<UserWallet>(relaxed = true))
        coEvery {
            eligibilityManager.getCompatibleWalletsIds(shouldExcludePaeraCustomers = true)
        } returns listOf(OFFER_WALLET_ID)
        coEvery {
            eligibilityManager.getCompatibleWalletsIds(shouldExcludePaeraCustomers = false)
        } returns listOf(OFFER_WALLET_ID)
    }

    @ParameterizedTest
    @MethodSource("provideTangemIconModels")
    fun `GIVEN compatible wallets WHEN onboarding shown THEN tangem icon shown only if one of them is cold`(
        model: TangemIconModel,
    ) = runTest {
        // Arrange
        coEvery { userWalletsListRepository.userWalletsSync() } returns model.wallets
        coEvery {
            eligibilityManager.getCompatibleWalletsIds(shouldExcludePaeraCustomers = false)
        } returns model.compatibleWalletsIds

        // Act
        val onboardingModel = createModel(TangemPayOnboardingComponent.Params.FromBannerOnMain)
        advanceUntilIdle()

        // Assert
        val content = onboardingModel.uiState.value as TangemPayOnboardingScreenState.Content
        assertThat(content.buttonConfig.isTangemIconShown).isEqualTo(model.isIconShown)
        onboardingModel.onDestroy()
    }

    @Test
    fun `GIVEN valid deeplink WHEN model created THEN onboarding shown AND availability not checked`() = runTest {
        // Arrange
        coEvery { repository.validateDeeplink(deeplink) } returns true.right()

        // Act
        val model = createModel(TangemPayOnboardingComponent.Params.Deeplink(deeplink))
        advanceUntilIdle()

        // Assert
        assertThat(model.uiState.value).isInstanceOf(TangemPayOnboardingScreenState.Content::class.java)
        coVerify(exactly = 0) { eligibilityManager.getTangemPayAvailability(any()) }
        verify(exactly = 0) { router.replaceAll(TangemPayOnboardingFeatureEntry.TangemPayHotWalletOnboarding, onComplete = any()) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN valid deeplink AND no wallet can take offer WHEN model created THEN screen closed`() = runTest {
        // Arrange
        coEvery { repository.validateDeeplink(deeplink) } returns true.right()
        coEvery { eligibilityManager.getCompatibleWalletsIds(shouldExcludePaeraCustomers = true) } returns emptyList()

        // Act
        val model = createModel(TangemPayOnboardingComponent.Params.Deeplink(deeplink))
        advanceUntilIdle()

        // Assert
        verify(exactly = 1) { router.pop() }
        assertThat(model.uiState.value).isInstanceOf(TangemPayOnboardingScreenState.Loading::class.java)
        model.onDestroy()
    }

    @Test
    fun `GIVEN offer wallets gone before click WHEN get card clicked THEN error shown`() = runTest {
        // Arrange
        coEvery { repository.validateDeeplink(deeplink) } returns true.right()
        coEvery {
            eligibilityManager.getCompatibleWalletsIds(shouldExcludePaeraCustomers = true)
        } returns listOf(OFFER_WALLET_ID)
        coEvery { eligibilityManager.getCompatibleWalletsIds(shouldExcludePaeraCustomers = false) } returns emptyList()
        val model = createModel(TangemPayOnboardingComponent.Params.Deeplink(deeplink))
        advanceUntilIdle()
        val content = model.uiState.value as TangemPayOnboardingScreenState.Content

        // Act
        content.buttonConfig.onClick.invoke()
        advanceUntilIdle()

        // Assert
        verify(exactly = 1) { uiMessageSender.send(any()) }
        verify(exactly = 0) { router.pop(any()) }
        coVerify(exactly = 0) { repository.getCustomerInfo(any()) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN valid deeplink AND no wallets WHEN model created THEN hot wallet onboarding opened`() = runTest {
        // Arrange
        coEvery { repository.validateDeeplink(deeplink) } returns true.right()
        coEvery { userWalletsListRepository.userWalletsSync() } returns emptyList()

        // Act
        val model = createModel(TangemPayOnboardingComponent.Params.Deeplink(deeplink))
        advanceUntilIdle()

        // Assert
        verify(exactly = 1) { router.replaceAll(TangemPayOnboardingFeatureEntry.TangemPayHotWalletOnboarding, onComplete = any()) }
        assertThat(model.uiState.value).isInstanceOf(TangemPayOnboardingScreenState.Loading::class.java)
        verify(exactly = 0) { router.push(any(), any()) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN MobileOnboardingDeeplink AND no wallet can take offer WHEN model created THEN screen closed`() =
        runTest {
            // Arrange
            coEvery {
                eligibilityManager.getCompatibleWalletsIds(shouldExcludePaeraCustomers = true)
            } returns emptyList()

            // Act
            val model = createModel(TangemPayOnboardingComponent.Params.MobileOnboardingDeeplink)
            advanceUntilIdle()

            // Assert
            verify(exactly = 1) { router.pop() }
            verify(exactly = 0) { router.replaceAll(TangemPayOnboardingFeatureEntry.TangemPayHotWalletOnboarding, onComplete = any()) }
            coVerify(exactly = 0) { repository.validateDeeplink(any()) }
            model.onDestroy()
        }

    @Test
    fun `GIVEN invalid deeplink WHEN model created THEN sorry screen shown AND screen not closed`() = runTest {
        // Arrange
        coEvery { repository.validateDeeplink(deeplink) } returns false.right()

        // Act
        val model = createModel(TangemPayOnboardingComponent.Params.Deeplink(deeplink))
        advanceUntilIdle()

        // Assert
        assertThat(model.uiState.value).isInstanceOf(TangemPayOnboardingScreenState.NotAvailable::class.java)
        verify(exactly = 0) { router.pop() }
        coVerify(exactly = 0) { eligibilityManager.getTangemPayAvailability(any()) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN deeplink validation error WHEN model created THEN screen closed AND availability not checked`() =
        runTest {
            // Arrange
            coEvery { repository.validateDeeplink(deeplink) } returns DEEPLINK_ERROR.left()

            // Act
            val model = createModel(TangemPayOnboardingComponent.Params.Deeplink(deeplink))
            advanceUntilIdle()

            // Assert
            verify(exactly = 1) { router.pop() }
            coVerify(exactly = 0) { eligibilityManager.getTangemPayAvailability(any()) }
            model.onDestroy()
        }

    @Test
    fun `GIVEN sorry screen shown WHEN got it clicked THEN screen closed`() = runTest {
        // Arrange
        coEvery { repository.validateDeeplink(deeplink) } returns false.right()
        val model = createModel(TangemPayOnboardingComponent.Params.Deeplink(deeplink))
        advanceUntilIdle()

        // Act
        model.uiState.value.onBack.invoke()

        // Assert
        verify(exactly = 1) { router.pop() }
        model.onDestroy()
    }

    @Test
    fun `GIVEN from banner entry WHEN model created THEN content shown without availability check`() = runTest {
        // Act
        val model = createModel(TangemPayOnboardingComponent.Params.FromBannerOnMain)
        advanceUntilIdle()

        // Assert
        assertThat(model.uiState.value).isInstanceOf(TangemPayOnboardingScreenState.Content::class.java)
        coVerify(exactly = 0) { eligibilityManager.getTangemPayAvailability(any()) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN MobileOnboardingDeeplink WHEN model created THEN shows onboarding without validating deeplink`() =
        runTest {
            // Act
            val model = createModel(TangemPayOnboardingComponent.Params.MobileOnboardingDeeplink)
            advanceUntilIdle()

            // Assert
            assertThat(model.uiState.value).isInstanceOf(TangemPayOnboardingScreenState.Content::class.java)
            coVerify(exactly = 0) { repository.validateDeeplink(any()) }
            model.onDestroy()
        }

    @Test
    fun `GIVEN MobileOnboardingDeeplink WHEN get card clicked THEN uses possible wallets ignoring eligibility`() =
        runTest {
            // Arrange
            coEvery {
                eligibilityManager.getCompatibleWalletsIds(shouldExcludePaeraCustomers = true)
            } returns listOf(OFFER_WALLET_ID, UserWalletId("022"))
            coEvery {
                eligibilityManager.getCompatibleWalletsIds(shouldExcludePaeraCustomers = false)
            } returns listOf(OFFER_WALLET_ID, UserWalletId("022"))
            val model = createModel(TangemPayOnboardingComponent.Params.MobileOnboardingDeeplink)
            advanceUntilIdle()
            val content = model.uiState.value as TangemPayOnboardingScreenState.Content
            clearMocks(eligibilityManager, answers = false)

            // Act
            content.buttonConfig.onClick.invoke()
            advanceUntilIdle()

            // Assert
            coVerify(exactly = 1) { eligibilityManager.getCompatibleWalletsIds(shouldExcludePaeraCustomers = false) }
            model.onDestroy()
        }

    @Test
    fun `GIVEN single wallet WHEN get card clicked THEN residency step opened for it`() =
        runTest {
            // Arrange
            val userWalletId = UserWalletId("011")
            coEvery { eligibilityManager.getCompatibleWalletsIds(shouldExcludePaeraCustomers = false) } returns
                listOf(userWalletId)
            coEvery { produceInitialDataUseCase(userWalletId) } returns Unit.right()
            coEvery { repository.getCustomerInfo(userWalletId) } returns
                buildCustomerInfo(kycStatus = KycStatus.PENDING).right()
            val model = createModel(TangemPayOnboardingComponent.Params.FromBannerOnMain)
            advanceUntilIdle()
            val content = model.uiState.value as TangemPayOnboardingScreenState.Content
            clearMocks(eligibilityManager, answers = false)

            // Act
            content.buttonConfig.onClick.invoke()
            advanceUntilIdle()

            // Assert
            coVerify(exactly = 1) { produceInitialDataUseCase(userWalletId) }
            verify(exactly = 1) {
                router.replaceAll(
                    WalletFeatureEntry,
                    TangemPayEligibilityFeatureEntry(
                        userWalletId = userWalletId,
                    ),
                    onComplete = any(),
                )
            }
            model.onDestroy()
        }

    @Test
    fun `GIVEN several wallets WHEN get card clicked THEN wallet selector opened`() =
        runTest {
            // Arrange
            val walletsIds = listOf(UserWalletId("011"), UserWalletId("022"))
            coEvery { eligibilityManager.getCompatibleWalletsIds(shouldExcludePaeraCustomers = false) } returns
                walletsIds
            val model = createModel(TangemPayOnboardingComponent.Params.FromBannerOnMain)
            val openedSheets = mutableListOf<TangemPayOnboardingNavigation?>()
            model.bottomSheetNavigation.subscribe { event -> openedSheets += event.transformer(null) }
            advanceUntilIdle()
            val content = model.uiState.value as TangemPayOnboardingScreenState.Content

            // Act
            content.buttonConfig.onClick.invoke()
            advanceUntilIdle()

            // Assert
            assertThat(openedSheets).containsExactly(TangemPayOnboardingNavigation.WalletSelector(walletsIds))
            coVerify(exactly = 0) { produceInitialDataUseCase(any()) }
            verify(exactly = 0) { router.replaceAll(routes = anyVararg(), onComplete = any()) }
            model.onDestroy()
        }

    @Test
    fun `GIVEN wallet selector shown WHEN wallet selected THEN residency step opened`() =
        runTest {
            // Arrange
            val userWalletId = UserWalletId("022")
            coEvery { eligibilityManager.getCompatibleWalletsIds(shouldExcludePaeraCustomers = false) } returns
                listOf(UserWalletId("011"), userWalletId)
            coEvery { produceInitialDataUseCase(userWalletId) } returns Unit.right()
            coEvery { repository.getCustomerInfo(userWalletId) } returns
                buildCustomerInfo(kycStatus = KycStatus.PENDING).right()
            val model = createModel(TangemPayOnboardingComponent.Params.FromBannerOnMain)
            advanceUntilIdle()
            (model.uiState.value as TangemPayOnboardingScreenState.Content).buttonConfig.onClick.invoke()
            advanceUntilIdle()

            // Act
            model.onWalletSelected(userWalletId)
            advanceUntilIdle()

            // Assert
            verify(exactly = 1) {
                router.replaceAll(
                    WalletFeatureEntry,
                    TangemPayEligibilityFeatureEntry(
                        userWalletId = userWalletId,
                    ),
                    onComplete = any(),
                )
            }
            model.onDestroy()
        }

    @Test
    fun `GIVEN All Services entry AND no compatible wallet WHEN get card clicked THEN error shown without selector`() =
        runTest {
            // Arrange
            coEvery { eligibilityManager.getCompatibleWalletsIds(shouldExcludePaeraCustomers = true) } returns
                emptyList()
            coEvery { eligibilityManager.getCompatibleWalletsIds(shouldExcludePaeraCustomers = false) } returns
                emptyList()
            val model = createModel(PAYMENT_CARD_FROM_ALL_SERVICES)
            val openedSheets = mutableListOf<TangemPayOnboardingNavigation?>()
            model.bottomSheetNavigation.subscribe { event -> openedSheets += event.transformer(null) }
            advanceUntilIdle()
            val content = model.uiState.value as TangemPayOnboardingScreenState.Content

            // Act
            content.buttonConfig.onClick.invoke()
            advanceUntilIdle()

            // Assert
            assertThat(openedSheets).isEmpty()
            verify(exactly = 1) { uiMessageSender.send(any()) }
            verify(exactly = 0) { analytics.send(TangemPayAnalyticsEvents.ChooseWalletPopup()) }
            coVerify(exactly = 0) { repository.getCustomerInfo(any()) }
            model.onDestroy()
        }

    @Test
    fun `GIVEN All Services entry AND single offer wallet WHEN get card clicked THEN residency step opened without selector`() =
        runTest {
            // Arrange
            coEvery { produceInitialDataUseCase(OFFER_WALLET_ID) } returns Unit.right()
            coEvery { repository.getCustomerInfo(OFFER_WALLET_ID) } returns
                buildCustomerInfo(kycStatus = KycStatus.PENDING).right()
            val model = createModel(PAYMENT_CARD_FROM_ALL_SERVICES)
            val openedSheets = mutableListOf<TangemPayOnboardingNavigation?>()
            model.bottomSheetNavigation.subscribe { event -> openedSheets += event.transformer(null) }
            advanceUntilIdle()
            val content = model.uiState.value as TangemPayOnboardingScreenState.Content

            // Act
            content.buttonConfig.onClick.invoke()
            advanceUntilIdle()

            // Assert
            assertThat(openedSheets).isEmpty()
            verify(exactly = 0) { analytics.send(TangemPayAnalyticsEvents.ChooseWalletPopup()) }
            verify(exactly = 1) {
                router.replaceCurrent(TangemPayEligibilityFeatureEntry(userWalletId = OFFER_WALLET_ID), any())
            }
            model.onDestroy()
        }

    @Test
    fun `GIVEN All Services entry AND single wallet already has Tangem Pay WHEN get card clicked THEN its Main opened without selector`() =
        runTest {
            // Arrange
            coEvery { eligibilityManager.getCompatibleWalletsIds(shouldExcludePaeraCustomers = true) } returns
                emptyList()
            coEvery { eligibilityManager.getCompatibleWalletsIds(shouldExcludePaeraCustomers = false) } returns
                listOf(ADDED_WALLET_ID)
            coEvery { repository.getCustomerInfo(ADDED_WALLET_ID) } returns
                buildCustomerInfo(kycStatus = KycStatus.APPROVED).right()
            coEvery { selectWalletUseCase(ADDED_WALLET_ID) } returns mockk<UserWallet>().right()
            val onPopped = slot<(Boolean) -> Unit>()
            every { router.popTo(route = WalletFeatureEntry, onComplete = capture(onPopped)) } returns Unit
            val model = createModel(PAYMENT_CARD_FROM_ALL_SERVICES)
            val openedSheets = mutableListOf<TangemPayOnboardingNavigation?>()
            model.bottomSheetNavigation.subscribe { event -> openedSheets += event.transformer(null) }
            advanceUntilIdle()
            val content = model.uiState.value as TangemPayOnboardingScreenState.Content

            // Act
            content.buttonConfig.onClick.invoke()
            advanceUntilIdle()
            onPopped.captured.invoke(true)

            // Assert
            assertThat(openedSheets).isEmpty()
            verify(exactly = 0) { analytics.send(TangemPayAnalyticsEvents.ChooseWalletPopup()) }
            verify(exactly = 1) { walletDeepLinkActionTrigger.selectWallet(ADDED_WALLET_ID) }
            coVerify(exactly = 0) { produceInitialDataUseCase(any()) }
            model.onDestroy()
        }

    @Test
    fun `GIVEN a wallet already has Tangem Pay WHEN get card clicked from All Services THEN it is marked added`() =
        runTest {
            // Arrange
            val offerWalletId = UserWalletId("011")
            val customerWalletId = UserWalletId("022")
            coEvery { eligibilityManager.getCompatibleWalletsIds(shouldExcludePaeraCustomers = true) } returns
                listOf(offerWalletId)
            coEvery { eligibilityManager.getCompatibleWalletsIds(shouldExcludePaeraCustomers = false) } returns
                listOf(offerWalletId, customerWalletId)
            val model = createModel(PAYMENT_CARD_FROM_ALL_SERVICES)
            val openedSheets = mutableListOf<TangemPayOnboardingNavigation?>()
            model.bottomSheetNavigation.subscribe { event -> openedSheets += event.transformer(null) }
            advanceUntilIdle()
            val content = model.uiState.value as TangemPayOnboardingScreenState.Content

            // Act
            content.buttonConfig.onClick.invoke()
            advanceUntilIdle()

            // Assert
            assertThat(openedSheets).containsExactly(
                TangemPayOnboardingNavigation.WalletSelector(
                    walletsIds = listOf(offerWalletId),
                    addedWalletsIds = setOf(customerWalletId),
                ),
            )
            verify(exactly = 1) { analytics.send(TangemPayAnalyticsEvents.ChooseWalletPopup()) }
            model.onDestroy()
        }

    @Test
    fun `GIVEN no wallets WHEN get card clicked THEN error shown`() = runTest {
        // Arrange
        coEvery { eligibilityManager.getCompatibleWalletsIds(shouldExcludePaeraCustomers = false) } returns emptyList()
        val model = createModel(TangemPayOnboardingComponent.Params.FromBannerOnMain)
        advanceUntilIdle()
        val content = model.uiState.value as TangemPayOnboardingScreenState.Content

        // Act
        content.buttonConfig.onClick.invoke()
        advanceUntilIdle()

        // Assert
        verify(exactly = 1) { uiMessageSender.send(any()) }
        verify(exactly = 0) { router.pop(any()) }
        model.onDestroy()
    }

    @ParameterizedTest
    @MethodSource("provideEntryChannelModels")
    fun `GIVEN onboarding entry WHEN model created THEN activation screen event sent with its channel`(
        model: EntryChannelModel,
    ) = runTest {
        // Act
        val onboardingModel = createModel(model.params)

        // Assert
        verify(exactly = 1) {
            analytics.send(
                TangemPayAnalyticsEvents.ActivationScreenOpened(
                    entryChannel = model.expectedChannel,
                    entryPoint = model.expectedEntryPoint,
                ),
            )
        }
        onboardingModel.onDestroy()
    }

    @Test
    fun `GIVEN USD account row in All Services WHEN model created THEN USD account onboarding event sent`() = runTest {
        // Act
        val model = createModel(USD_ACCOUNT_FROM_ALL_SERVICES)

        // Assert
        verify(exactly = 1) {
            analytics.send(
                TangemPayAnalyticsEvents.UsdAccountOnboardingScreenOpened(
                    source = AnalyticsParam.ScreensSources.AllServices,
                ),
            )
        }
        model.onDestroy()
    }

    @ParameterizedTest
    @MethodSource("provideEntriesOtherThanUsdAccount")
    fun `GIVEN entry other than USD account row WHEN model created THEN USD account onboarding event not sent`(
        model: EntryChannelModel,
    ) = runTest {
        // Act
        val onboardingModel = createModel(model.params)

        // Assert
        verify(exactly = 0) {
            analytics.send(ofType<TangemPayAnalyticsEvents.UsdAccountOnboardingScreenOpened>())
        }
        onboardingModel.onDestroy()
    }

    @Test
    fun `GIVEN main banner entry WHEN get card clicked THEN get card event sent with banner channel`() = runTest {
        // Arrange
        coEvery { eligibilityManager.getCompatibleWalletsIds(shouldExcludePaeraCustomers = false) } returns emptyList()
        val model = createModel(TangemPayOnboardingComponent.Params.FromBannerOnMain)
        advanceUntilIdle()
        val content = model.uiState.value as TangemPayOnboardingScreenState.Content

        // Act
        content.buttonConfig.onClick.invoke()
        advanceUntilIdle()

        // Assert
        verify(exactly = 1) {
            analytics.send(
                TangemPayAnalyticsEvents.GetCardClicked(entryChannel = TangemPayAnalyticsEvents.EntryChannel.BANNER),
            )
        }
        model.onDestroy()
    }

    @Test
    fun `GIVEN KYC not approved WHEN onboarding starts THEN residency step opened without order`() = runTest {
        // Arrange
        val userWalletId = UserWalletId("011")
        coEvery { produceInitialDataUseCase(userWalletId) } returns Unit.right()
        coEvery { repository.getCustomerInfo(userWalletId) } returns
            buildCustomerInfo(kycStatus = KycStatus.PENDING).right()

        // Act
        val model = createModel(TangemPayOnboardingComponent.Params.HotWalletOnboarding(userWalletId))
        advanceUntilIdle()

        // Assert
        coVerify(exactly = 0) { repository.createOrder(any(), any(), any()) }
        verify(exactly = 1) {
            router.replaceAll(
                WalletFeatureEntry,
                TangemPayEligibilityFeatureEntry(
                    userWalletId = userWalletId,
                ),
                onComplete = any(),
            )
        }
        model.onDestroy()
    }

    @Test
    fun `GIVEN continue onboarding with kyc origin WHEN model created THEN KYC opened with that origin`() = runTest {
        // Arrange
        val origin = KycOrigin(source = KycSource.REJECTED_SHEET, kycCase = KycCase.DECLINED)

        // Act
        val model = createModel(TangemPayOnboardingComponent.Params.ContinueOnboarding(OFFER_WALLET_ID, origin))
        advanceUntilIdle()

        // Assert
        verify(exactly = 1) {
            router.replaceAll(
                WalletFeatureEntry,
                KycFeatureEntry(userWalletId = OFFER_WALLET_ID, origin = origin),
                onComplete = any(),
            )
        }
        model.onDestroy()
    }

    @Test
    fun `GIVEN onboarding WHEN model created THEN bundle video created`() = runTest {
        // Act
        val model = createModel(TangemPayOnboardingComponent.Params.FromBannerOnMain)

        // Assert
        verify(exactly = 1) {
            videoFactory.create(
                scope = any(),
                videoRes = R.raw.tangem_pay_bundle_background,
                frameSize = VideoFrameSize(width = 1080, height = 1920),
                diagnosticsSubject = any(),
                onFailed = any(),
            )
        }
        model.onDestroy()
    }

    @ParameterizedTest
    @ValueSource(booleans = [true, false])
    fun `GIVEN bundle video WHEN screen resumes or pauses THEN video is told`(isRunning: Boolean) = runTest {
        // Arrange
        val model = createModel(TangemPayOnboardingComponent.Params.FromBannerOnMain)

        // Act
        model.setVideoRunning(isRunning = isRunning)

        // Assert
        verify(exactly = 1) { video.setRunning(isRunning = isRunning) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN added wallet with approved KYC WHEN selected THEN its Main opened`() = runTest {
        // Arrange
        coEvery { repository.getCustomerInfo(ADDED_WALLET_ID) } returns
            buildCustomerInfo(kycStatus = KycStatus.APPROVED).right()
        coEvery { selectWalletUseCase(ADDED_WALLET_ID) } returns mockk<UserWallet>().right()
        val onPopped = slot<(Boolean) -> Unit>()
        every { router.popTo(route = WalletFeatureEntry, onComplete = capture(onPopped)) } returns Unit
        val model = createModel(PAYMENT_CARD_FROM_ALL_SERVICES)
        advanceUntilIdle()

        // Act
        model.onAddedWalletSelected(ADDED_WALLET_ID)
        advanceUntilIdle()
        onPopped.captured.invoke(true)

        // Assert
        coVerify(exactly = 1) { selectWalletUseCase(ADDED_WALLET_ID) }
        verify(exactly = 1) { walletDeepLinkActionTrigger.selectWallet(ADDED_WALLET_ID) }
        verify(exactly = 0) { router.replaceCurrent(any(), any()) }
        model.onDestroy()
    }

    @ParameterizedTest
    @EnumSource(value = KycStatus::class, names = ["APPROVED"], mode = EnumSource.Mode.EXCLUDE)
    fun `GIVEN added wallet with unfinished KYC WHEN selected THEN KYC opened`(kycStatus: KycStatus) = runTest {
        // Arrange
        coEvery { repository.getCustomerInfo(ADDED_WALLET_ID) } returns buildCustomerInfo(kycStatus).right()
        val model = createModel(PAYMENT_CARD_FROM_ALL_SERVICES)
        advanceUntilIdle()

        // Act
        model.onAddedWalletSelected(ADDED_WALLET_ID)
        advanceUntilIdle()

        // Assert
        verify(exactly = 1) {
            router.replaceCurrent(
                KycFeatureEntry(
                    userWalletId = ADDED_WALLET_ID,
                    origin = KycOrigin(source = KycSource.ONBOARDING, kycCase = null),
                ),
                any(),
            )
        }
        verify(exactly = 0) { router.popTo(route = WalletFeatureEntry, onComplete = any()) }
        coVerify(exactly = 0) { selectWalletUseCase(any()) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN customer info fails WHEN added wallet selected THEN error shown AND nothing opened`() = runTest {
        // Arrange
        coEvery { repository.getCustomerInfo(ADDED_WALLET_ID) } returns TangemPayApiError.Unspecified.left()
        val model = createModel(PAYMENT_CARD_FROM_ALL_SERVICES)
        advanceUntilIdle()

        // Act
        model.onAddedWalletSelected(ADDED_WALLET_ID)
        advanceUntilIdle()

        // Assert
        verify(exactly = 1) { uiMessageSender.send(any()) }
        verify(exactly = 0) { router.replaceCurrent(any(), any()) }
        verify(exactly = 0) { router.popTo(route = WalletFeatureEntry, onComplete = any()) }
        val content = model.uiState.value as TangemPayOnboardingScreenState.Content
        assertThat(content.buttonConfig.isLoading).isFalse()
        model.onDestroy()
    }

    @Test
    fun `GIVEN bundle video WHEN model destroyed THEN video released`() = runTest {
        // Arrange
        val model = createModel(TangemPayOnboardingComponent.Params.FromBannerOnMain)

        // Act
        model.onDestroy()

        // Assert
        verify(exactly = 1) { video.release() }
    }

    private fun buildCustomerInfo(kycStatus: KycStatus) = CustomerInfo(
        customerId = "cust_1",
        paymentAccount = null,
        productInstances = emptyList(),
        cards = emptyList(),
        kycStatus = kycStatus,
        state = CustomerInfo.State.NEW,
        fiatBalance = null,
        tariffPlan = null,
    )

    private fun provideEntriesOtherThanUsdAccount() =
        provideEntryChannelModels().filterNot { it.params == USD_ACCOUNT_FROM_ALL_SERVICES }

    private fun provideEntryChannelModels() = listOf(
        EntryChannelModel(
            params = TangemPayOnboardingComponent.Params.FromBannerOnMain,
            expectedChannel = TangemPayAnalyticsEvents.EntryChannel.BANNER,
            expectedEntryPoint = TangemPayEntryPoint.BANNER,
        ),
        EntryChannelModel(
            params = TangemPayOnboardingComponent.Params.FromBannerInSettings,
            expectedChannel = TangemPayAnalyticsEvents.EntryChannel.DETAILS,
            expectedEntryPoint = TangemPayEntryPoint.DETAILS,
        ),
        EntryChannelModel(
            params = PAYMENT_CARD_FROM_ALL_SERVICES,
            expectedChannel = TangemPayAnalyticsEvents.EntryChannel.ALL_SERVICES,
            expectedEntryPoint = TangemPayEntryPoint.ALL_SERVICES,
        ),
        EntryChannelModel(
            params = USD_ACCOUNT_FROM_ALL_SERVICES,
            expectedChannel = TangemPayAnalyticsEvents.EntryChannel.ALL_SERVICES,
            expectedEntryPoint = TangemPayEntryPoint.ALL_SERVICES,
        ),
        EntryChannelModel(
            params = TangemPayOnboardingComponent.Params.Deeplink(deeplink),
            expectedChannel = TangemPayAnalyticsEvents.EntryChannel.DEEPLINK,
            expectedEntryPoint = TangemPayEntryPoint.DEEPLINK,
        ),
        EntryChannelModel(
            params = TangemPayOnboardingComponent.Params.MobileOnboardingDeeplink,
            expectedChannel = TangemPayAnalyticsEvents.EntryChannel.DEEPLINK,
            expectedEntryPoint = TangemPayEntryPoint.DEEPLINK,
        ),
        EntryChannelModel(
            params = TangemPayOnboardingComponent.Params.ContinueOnboarding(
                OFFER_WALLET_ID,
                KycOrigin(source = KycSource.ONBOARDING, kycCase = null),
            ),
            expectedChannel = null,
            expectedEntryPoint = null,
        ),
        EntryChannelModel(
            params = TangemPayOnboardingComponent.Params.HotWalletOnboarding(OFFER_WALLET_ID),
            expectedChannel = null,
            expectedEntryPoint = null,
        ),
    )

    data class EntryChannelModel(
        val params: TangemPayOnboardingComponent.Params,
        val expectedChannel: TangemPayAnalyticsEvents.EntryChannel?,
        val expectedEntryPoint: TangemPayEntryPoint?,
    )

    @ParameterizedTest
    @ValueSource(booleans = [false, true])
    fun `GIVEN approved Sell customer WHEN onboarding starts THEN issues USD account and replaces only Pay`(
        isResidencyApproved: Boolean,
    ) = runTest {
        // Arrange
        coEvery { produceInitialDataUseCase(OFFER_WALLET_ID) } returns Unit.right()
        coEvery { repository.getCustomerInfo(OFFER_WALLET_ID) } returns
            buildCustomerInfo(kycStatus = KycStatus.APPROVED).right()
        val issuance = CompletableDeferred<Unit>()
        coEvery { issueMoneyAccount(OFFER_WALLET_ID, MoneyAccountCurrency.USD) } coAnswers { issuance.await().right() }

        // Act
        val model = createModel(
            TangemPayOnboardingComponent.Params.FromUsdAccountSell(OFFER_WALLET_ID, isResidencyApproved),
        )
        advanceUntilIdle()
        model.uiState.value.onBack()
        verify(exactly = 0) { router.pop(any()) }
        issuance.complete(Unit)
        advanceUntilIdle()

        // Assert
        verify(exactly = 0) { analytics.send(ofType<TangemPayAnalyticsEvents.ActivationScreenOpened>()) }
        coVerify(exactly = 1) { issueMoneyAccount(OFFER_WALLET_ID, MoneyAccountCurrency.USD) }
        verify(exactly = 1) {
            router.replaceCurrent(
                TangemPayOnboardingFeatureEntry.TangemPayOnboardingSuccess(
                    product = TangemPayOnboardingFeatureEntry.TangemPayOnboardingSuccess.Product.MONEY_ACCOUNT_USD,
                ),
                onComplete = any(),
            )
        }
        verify(exactly = 0) { router.replaceAll(routes = anyVararg(), onComplete = any()) }
        model.onDestroy()
    }

    private fun TestScope.createModel(params: TangemPayOnboardingComponent.Params): TangemPayOnboardingModel {
        return TangemPayOnboardingModel(
            issueMoneyAccount = issueMoneyAccount,
            paramsContainer = MutableParamsContainer(params),
            dispatchers = createTestingCoroutineDispatcherProvider(),
            analytics = analytics,
            router = router,
            repository = repository,
            urlOpener = urlOpener,
            eligibilityManager = eligibilityManager,
            onboardingStarter = TangemPayOnboardingStarter(
                router = router,
                uiMessageSender = mockk(relaxed = true),
                repository = repository,
                produceInitialDataUseCase = produceInitialDataUseCase,
                getCustomerOffersUseCase = mockk(relaxed = true),
                createHotWalletUseCase = mockk(relaxed = true),
                isHotWalletCreationSupported = mockk(relaxed = true),
                analyticsEventHandler = mockk(relaxed = true),
            ),
            userWalletsListRepository = userWalletsListRepository,
            uiMessageSender = uiMessageSender,
            selectWalletUseCase = selectWalletUseCase,
            walletDeepLinkActionTrigger = walletDeepLinkActionTrigger,
            videoFactory = videoFactory,
        )
    }

    private fun provideTangemIconModels(): List<TangemIconModel> {
        val coldWallet = mockk<UserWallet.Cold> { every { walletId } returns OFFER_WALLET_ID }
        val hotWallet = mockk<UserWallet.Hot> { every { walletId } returns HOT_WALLET_ID }
        return listOf(
            TangemIconModel(
                wallets = listOf(coldWallet),
                compatibleWalletsIds = listOf(OFFER_WALLET_ID),
                isIconShown = true,
            ),
            TangemIconModel(
                wallets = listOf(hotWallet),
                compatibleWalletsIds = listOf(HOT_WALLET_ID),
                isIconShown = false,
            ),
            TangemIconModel(
                wallets = listOf(coldWallet, hotWallet),
                compatibleWalletsIds = listOf(OFFER_WALLET_ID, HOT_WALLET_ID),
                isIconShown = true,
            ),
            TangemIconModel(
                wallets = listOf(coldWallet, hotWallet),
                compatibleWalletsIds = listOf(HOT_WALLET_ID),
                isIconShown = false,
            ),
        )
    }

    data class TangemIconModel(
        val wallets: List<UserWallet>,
        val compatibleWalletsIds: List<UserWalletId>,
        val isIconShown: Boolean,
    )

    private companion object {
        val OFFER_WALLET_ID = UserWalletId("011")
        val HOT_WALLET_ID = UserWalletId("033")
        val ADDED_WALLET_ID = UserWalletId("022")
        val PAYMENT_CARD_FROM_ALL_SERVICES = TangemPayOnboardingComponent.Params.FromAllServices(
            item = TangemPayAllServicesItem.PAYMENT_CARD,
        )
        val USD_ACCOUNT_FROM_ALL_SERVICES = TangemPayOnboardingComponent.Params.FromAllServices(
            item = TangemPayAllServicesItem.USD_ACCOUNT,
        )
        val DEEPLINK_ERROR = object : UniversalError {
            override val errorCode: Int = 0
        }
    }
}