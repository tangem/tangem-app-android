package com.tangem.tap.common.analytics.appsflyer

import com.tangem.tap.routing.InitialRoute
import android.net.Uri
import com.google.common.truth.Truth.assertThat
import com.tangem.features.introduction.InitScreenLaunchMode
import com.tangem.core.navigation.Router
import com.tangem.core.navigation.FeatureEntry
import com.tangem.core.navigation.deeplink.DeepLinkHandler
import com.tangem.core.navigation.impl.deeplink.DeepLinkHandlerRegistry
import com.tangem.domain.appsflyer.repository.AppsFlyerRepository
import com.tangem.domain.appsflyer.usecase.ClearAppsFlyerDeeplinkUseCase
import com.tangem.domain.common.wallets.UserWalletsListRepository
import com.tangem.domain.models.kyc.KycOrigin
import com.tangem.domain.models.kyc.KycSource
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.feature.stories.api.StoriesFeatureEntry
import com.tangem.features.addressbook.AddressBookFeatureEntry
import com.tangem.features.createwalletstart.CreateWalletStartFeatureEntry
import com.tangem.features.details.component.DetailsFeatureEntry
import com.tangem.features.disclaimer.api.components.DisclaimerFeatureEntry
import com.tangem.features.feed.entry.components.FeedFeatureEntry
import com.tangem.features.introduction.IntroductionFeatureEntry
import com.tangem.features.jointaccount.JointAccountFeatureEntry
import com.tangem.features.jointaccount.shortflow.JointAccountShortFlowAvailability
import com.tangem.features.kyc.KycFeatureEntry
import com.tangem.features.onboarding.v2.entry.OnboardingFeatureEntry
import com.tangem.features.pushnotifications.api.PushNotificationsFeatureEntry
import com.tangem.features.tangempay.components.TangemPayOnboardingFeatureEntry
import com.tangem.features.tangempay.deeplink.TangemPayOnboardDeepLinkHandler
import com.tangem.features.wallet.WalletFeatureEntry
import com.tangem.features.welcome.WelcomeFeatureEntry
import com.tangem.store.features.appsettings.api.AppSettingsFeatureEntry
import com.tangem.test.core.ProvideTestModels
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import io.mockk.verify
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TestTimeSource

@OptIn(ExperimentalCoroutinesApi::class)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class AppsFlyerDeeplinkRouterTest {

    private val appsFlyerRepository: AppsFlyerRepository = mockk()
    private val userWalletsListRepository: UserWalletsListRepository = mockk()
    private val clearAppsFlyerDeeplinkUseCase: ClearAppsFlyerDeeplinkUseCase = mockk(relaxed = true)
    private val rootRouter: Router = mockk(relaxed = true)
    private val tangemPayOnboardDeepLinkHandler: TangemPayOnboardDeepLinkHandler = mockk(relaxed = true)
    private val deepLinkHandlerRegistry: DeepLinkHandlerRegistry = mockk()
    private val predictionsHandler: DeepLinkHandler = mockk(relaxed = true)
    private val screenLinkHandler: DeepLinkHandler = mockk(relaxed = true)
    private val jointShortFlowAvailability: JointAccountShortFlowAvailability = mockk()
    private val timeSource = TestTimeSource()
    private val pendingDeeplink = PendingAppsFlyerDeeplink(timeSource)
    private var isWalletInStack = false
    private val urisByString = listOf(DIRECT_URI, UNSUPPORTED_URI, PREDICTIONS_URI, SCREEN_LINK_URI)
        .associateWith { mockk<Uri>() }
    private val directUri: Uri = urisByString.getValue(DIRECT_URI)
    private val predictionsUri: Uri = urisByString.getValue(PREDICTIONS_URI)
    private val screenLinkUri: Uri = urisByString.getValue(SCREEN_LINK_URI)

    private val router = AppsFlyerDeeplinkRouter(
        appsFlyerRepository = appsFlyerRepository,
        userWalletsListRepository = userWalletsListRepository,
        clearAppsFlyerDeeplinkUseCase = clearAppsFlyerDeeplinkUseCase,
        tangemPayOnboardDeepLinkHandler = tangemPayOnboardDeepLinkHandler,
        pendingDeeplink = pendingDeeplink,
        deepLinkHandlerRegistry = deepLinkHandlerRegistry,
        jointShortFlowAvailability = jointShortFlowAvailability,
    )

    @BeforeAll
    fun mockUriParsing() {
        mockkStatic(Uri::class)
        every { Uri.parse(any()) } answers { urisByString.getValue(firstArg()) }
        urisByString.values.forEach { uri ->
            every { uri.isOpaque } returns false
            every { uri.queryParameterNames } returns emptySet()
        }
        every { screenLinkUri.queryParameterNames } returns SCREEN_LINK_PARAMS.keys
        SCREEN_LINK_PARAMS.forEach { (name, value) -> every { screenLinkUri.getQueryParameter(name) } returns value }
    }

    @AfterAll
    fun unmockUriParsing() {
        unmockkStatic(Uri::class)
    }

    @BeforeEach
    fun setup() {
        clearMocks(
            appsFlyerRepository,
            userWalletsListRepository,
            clearAppsFlyerDeeplinkUseCase,
            rootRouter,
            tangemPayOnboardDeepLinkHandler,
            deepLinkHandlerRegistry,
            predictionsHandler,
            screenLinkHandler,
            jointShortFlowAvailability,
        )
        every { jointShortFlowAvailability.isAvailable } returns true
        pendingDeeplink.uri.value?.let(pendingDeeplink::consume)
        timeSource += 2.seconds
        isWalletInStack = false
        coEvery { rootRouter.contains(WalletFeatureEntry) } answers { isWalletInStack }
        every { deepLinkHandlerRegistry.find(predictionsUri) } returns predictionsHandler
        every { deepLinkHandlerRegistry.find(screenLinkUri) } returns screenLinkHandler
        // Happy baseline: deep link pending, authorized.
        every { appsFlyerRepository.observeNavigationDeeplink() } returns flowOf("tpay_mobileonboard")
        coEvery { userWalletsListRepository.userWalletsSync() } returns listOf(mockk<UserWallet>())
    }

    // region navigation blocklist

    @ParameterizedTest
    @ProvideTestModels
    fun isNavigationBlocked(model: BlockedRouteModel) {
        assertThat(isNavigationBlocked(model.currentRoute)).isEqualTo(model.expected)
    }

    private fun provideTestModels(): List<BlockedRouteModel> = listOf(
        // Any regular screen — a deep link may route from here.
        BlockedRouteModel(IntroductionFeatureEntry(), expected = false),
        BlockedRouteModel(StoriesFeatureEntry(storyId = "id", screenSource = "src"), expected = false),
        BlockedRouteModel(WalletFeatureEntry, expected = false),
        BlockedRouteModel(DetailsFeatureEntry(userWalletId = WALLET_ID), expected = false),
        BlockedRouteModel(AppSettingsFeatureEntry, expected = false),
        BlockedRouteModel(AddressBookFeatureEntry(), expected = false),
        BlockedRouteModel(FeedFeatureEntry.Markets(), expected = false),
        // Startup gates and the Tangem Pay flows the links open — must not be interrupted.
        BlockedRouteModel(currentRoute = null, expected = true),
        BlockedRouteModel(InitialRoute, expected = true),
        BlockedRouteModel(WelcomeFeatureEntry, expected = true),
        BlockedRouteModel(DisclaimerFeatureEntry(isTosAccepted = true), expected = true),
        BlockedRouteModel(PushNotificationsFeatureEntry(source = PushNotificationsFeatureEntry.Source.Main), expected = true),
        BlockedRouteModel(OnboardingFeatureEntry(scanResponse = mockk()), expected = true),
        BlockedRouteModel(KycFeatureEntry(WALLET_ID, KycOrigin(KycSource.ONBOARDING, kycCase = null)), expected = true),
        BlockedRouteModel(TangemPayOnboardingFeatureEntry.TangemPayHotWalletOnboarding, expected = true),
        BlockedRouteModel(
            TangemPayOnboardingFeatureEntry.TangemPayOnboarding(TangemPayOnboardingFeatureEntry.TangemPayOnboarding.Mode.MobileOnboardingDeeplink),
            expected = true,
        ),
        BlockedRouteModel(TangemPayOnboardingFeatureEntry.TangemPayCampaign(CAMPAIGN_VALUE), expected = true),
        BlockedRouteModel(JOINT_SHORT_FLOW_ENTRY, expected = true),
    )

    data class BlockedRouteModel(val currentRoute: FeatureEntry?, val expected: Boolean)

    @ParameterizedTest
    @MethodSource("provideFreshInstallEntryModels")
    fun isFreshInstallEntry(model: BlockedRouteModel) {
        assertThat(isFreshInstallEntry(model.currentRoute)).isEqualTo(model.expected)
    }

    private fun provideFreshInstallEntryModels(): List<BlockedRouteModel> = listOf(
        BlockedRouteModel(IntroductionFeatureEntry(), expected = true),
        BlockedRouteModel(StoriesFeatureEntry(storyId = "id", screenSource = "src"), expected = false),
        BlockedRouteModel(
            IntroductionFeatureEntry(entryReason = IntroductionFeatureEntry.EntryReason.LastWalletForgotten),
            expected = false,
        ),
        BlockedRouteModel(WalletFeatureEntry, expected = false),
        BlockedRouteModel(AppSettingsFeatureEntry, expected = false),
        BlockedRouteModel(
            CreateWalletStartFeatureEntry,
            expected = false,
        ),
        BlockedRouteModel(currentRoute = null, expected = false),
    )

    @ParameterizedTest
    @MethodSource("provideIdleEntryPointModels")
    fun isIdleEntryPoint(model: BlockedRouteModel) {
        assertThat(isIdleEntryPoint(model.currentRoute)).isEqualTo(model.expected)
    }

    private fun provideIdleEntryPointModels(): List<BlockedRouteModel> = listOf(
        BlockedRouteModel(IntroductionFeatureEntry(), expected = true),
        BlockedRouteModel(StoriesFeatureEntry(storyId = "id", screenSource = "src"), expected = true),
        BlockedRouteModel(WalletFeatureEntry, expected = true),
        BlockedRouteModel(InitialRoute, expected = false),
        BlockedRouteModel(DisclaimerFeatureEntry(isTosAccepted = true), expected = false),
        BlockedRouteModel(
            CreateWalletStartFeatureEntry,
            expected = false,
        ),
        BlockedRouteModel(TangemPayOnboardingFeatureEntry.TangemPayHotWalletOnboarding, expected = false),
        BlockedRouteModel(
            TangemPayOnboardingFeatureEntry.TangemPayOnboarding(TangemPayOnboardingFeatureEntry.TangemPayOnboarding.Mode.MobileOnboardingDeeplink),
            expected = false,
        ),
        BlockedRouteModel(currentRoute = null, expected = false),
    )

    // endregion

    // region reactive observe

    @Test
    fun `GIVEN deeplink and authorized wallet on Wallet WHEN observe THEN push onboarding and clear`() =
        runTest(UnconfinedTestDispatcher()) {
            // Arrange
            coEvery { userWalletsListRepository.userWalletsSync() } returns listOf(mockk<UserWallet>())
            val currentRoute = MutableStateFlow<FeatureEntry?>(WalletFeatureEntry)

            // Act
            router.observe(backgroundScope, currentRoute, rootRouter)
            advanceUntilIdle()

            // Assert
            verify {
                rootRouter.push(
                    route = TangemPayOnboardingFeatureEntry.TangemPayOnboarding(TangemPayOnboardingFeatureEntry.TangemPayOnboarding.Mode.MobileOnboardingDeeplink),
                    onComplete = any(),
                )
            }
            coVerify { clearAppsFlyerDeeplinkUseCase() }
        }

    @Test
    fun `GIVEN deeplink and empty wallets on Home WHEN observe THEN replaceAll onboarding and clear`() =
        runTest(UnconfinedTestDispatcher()) {
            // Arrange
            coEvery { userWalletsListRepository.userWalletsSync() } returns emptyList()
            val currentRoute = MutableStateFlow<FeatureEntry?>(IntroductionFeatureEntry())

            // Act
            router.observe(backgroundScope, currentRoute, rootRouter)
            advanceUntilIdle()

            // Assert — root, not push: the onboarding falls back to Home with `replaceCurrent`.
            verify(exactly = 1) { rootRouter.replaceAll(TangemPayOnboardingFeatureEntry.TangemPayHotWalletOnboarding, onComplete = any()) }
            verify(exactly = 0) { rootRouter.push(route = any(), onComplete = any()) }
            coVerify(exactly = 1) { clearAppsFlyerDeeplinkUseCase() }
        }

    @Test
    fun `GIVEN deeplink and empty wallets on forgotten wallet Home WHEN observe THEN does not route`() =
        runTest(UnconfinedTestDispatcher()) {
            // Arrange
            coEvery { userWalletsListRepository.userWalletsSync() } returns emptyList()
            val currentRoute = MutableStateFlow<FeatureEntry?>(
                IntroductionFeatureEntry(entryReason = IntroductionFeatureEntry.EntryReason.LastWalletForgotten),
            )

            // Act
            router.observe(backgroundScope, currentRoute, rootRouter)
            advanceUntilIdle()

            // Assert — returning after forgetting the last wallet is not an install entry to hijack.
            verify(exactly = 0) { rootRouter.replaceAll(routes = anyVararg(), onComplete = any()) }
            coVerify(exactly = 0) { clearAppsFlyerDeeplinkUseCase() }
        }

    @Test
    fun `GIVEN deeplink and empty wallets on card scan launch WHEN observe THEN does not route`() =
        runTest(UnconfinedTestDispatcher()) {
            // Arrange
            coEvery { userWalletsListRepository.userWalletsSync() } returns emptyList()
            val currentRoute = MutableStateFlow<FeatureEntry?>(
                IntroductionFeatureEntry(launchMode = InitScreenLaunchMode.WithCardScan),
            )

            // Act
            router.observe(backgroundScope, currentRoute, rootRouter)
            advanceUntilIdle()

            // Assert — the NFC scan started by the launch owns the screen.
            verify(exactly = 0) { rootRouter.replaceAll(routes = anyVararg(), onComplete = any()) }
            coVerify(exactly = 0) { clearAppsFlyerDeeplinkUseCase() }
        }

    @Test
    fun `GIVEN deeplink and empty wallets on CreateWalletStart WHEN observe THEN does not route`() =
        runTest(UnconfinedTestDispatcher()) {
            // Arrange
            coEvery { userWalletsListRepository.userWalletsSync() } returns emptyList()
            val currentRoute = MutableStateFlow<FeatureEntry?>(
                CreateWalletStartFeatureEntry,
            )

            // Act
            router.observe(backgroundScope, currentRoute, rootRouter)
            advanceUntilIdle()

            // Assert — wallet creation is already under way; the link waits for a start screen.
            verify(exactly = 0) { rootRouter.replaceAll(routes = anyVararg(), onComplete = any()) }
            coVerify(exactly = 0) { clearAppsFlyerDeeplinkUseCase() }
        }

    @Test
    fun `GIVEN routed from Home WHEN route becomes onboarding THEN does not route again`() =
        runTest(UnconfinedTestDispatcher()) {
            // Arrange
            coEvery { userWalletsListRepository.userWalletsSync() } returns emptyList()
            val currentRoute = MutableStateFlow<FeatureEntry?>(IntroductionFeatureEntry())
            router.observe(backgroundScope, currentRoute, rootRouter)
            advanceUntilIdle()

            // Act — the store is mocked, so the link still reads as pending on the re-emission.
            currentRoute.value = TangemPayOnboardingFeatureEntry.TangemPayHotWalletOnboarding
            advanceUntilIdle()

            // Assert
            verify(exactly = 1) { rootRouter.replaceAll(TangemPayOnboardingFeatureEntry.TangemPayHotWalletOnboarding, onComplete = any()) }
            coVerify(exactly = 1) { clearAppsFlyerDeeplinkUseCase() }
        }

    @Test
    fun `GIVEN referral deeplink and empty wallets on Home WHEN observe THEN replaceAll create wallet, not cleared`() =
        runTest(UnconfinedTestDispatcher()) {
            // Arrange
            every { appsFlyerRepository.observeNavigationDeeplink() } returns flowOf("referral")
            coEvery { userWalletsListRepository.userWalletsSync() } returns emptyList()
            val currentRoute = MutableStateFlow<FeatureEntry?>(IntroductionFeatureEntry())

            // Act
            router.observe(backgroundScope, currentRoute, rootRouter)
            advanceUntilIdle()

            // Assert — referral install → hot wallet creation; the deep link stays until a wallet is created.
            verify { rootRouter.replaceAll(CreateWalletStartFeatureEntry, onComplete = any()) }
            coVerify(exactly = 0) { clearAppsFlyerDeeplinkUseCase() }
        }

    @Test
    fun `GIVEN campaign deeplink and authorized wallet WHEN observe THEN push container, not cleared`() =
        runTest(UnconfinedTestDispatcher()) {
            // Arrange
            every { appsFlyerRepository.observeNavigationDeeplink() } returns flowOf(CAMPAIGN_VALUE)
            coEvery { userWalletsListRepository.userWalletsSync() } returns listOf(mockk<UserWallet>())
            val currentRoute = MutableStateFlow<FeatureEntry?>(WalletFeatureEntry)

            // Act
            router.observe(backgroundScope, currentRoute, rootRouter)
            advanceUntilIdle()

            // Assert
            verify { rootRouter.push(route = TangemPayOnboardingFeatureEntry.TangemPayCampaign(CAMPAIGN_VALUE), onComplete = any()) }
            coVerify(exactly = 0) { clearAppsFlyerDeeplinkUseCase() }
        }

    @Test
    fun `GIVEN campaign deeplink and empty wallets WHEN observe THEN replaceAll container, not cleared`() =
        runTest(UnconfinedTestDispatcher()) {
            // Arrange
            every { appsFlyerRepository.observeNavigationDeeplink() } returns flowOf(CAMPAIGN_VALUE)
            coEvery { userWalletsListRepository.userWalletsSync() } returns emptyList()
            val currentRoute = MutableStateFlow<FeatureEntry?>(IntroductionFeatureEntry())

            // Act
            router.observe(backgroundScope, currentRoute, rootRouter)
            advanceUntilIdle()

            // Assert
            verify { rootRouter.replaceAll(TangemPayOnboardingFeatureEntry.TangemPayCampaign(CAMPAIGN_VALUE), onComplete = any()) }
            coVerify(exactly = 0) { clearAppsFlyerDeeplinkUseCase() }
        }

    @Test
    fun `GIVEN campaign deeplink on blocked route WHEN observe THEN does not route`() =
        runTest(UnconfinedTestDispatcher()) {
            // Arrange
            every { appsFlyerRepository.observeNavigationDeeplink() } returns flowOf(CAMPAIGN_VALUE)
            val currentRoute = MutableStateFlow<FeatureEntry?>(TangemPayOnboardingFeatureEntry.TangemPayCampaign(CAMPAIGN_VALUE))

            // Act
            router.observe(backgroundScope, currentRoute, rootRouter)
            advanceUntilIdle()

            // Assert
            verify(exactly = 0) { rootRouter.push(any(), any()) }
            verify(exactly = 0) { rootRouter.replaceAll(any(), onComplete = any()) }
        }

    @Test
    fun `GIVEN campaign deeplink and authorized wallet on AppSettings WHEN observe THEN push container`() =
        runTest(UnconfinedTestDispatcher()) {
            // Arrange
            every { appsFlyerRepository.observeNavigationDeeplink() } returns flowOf(CAMPAIGN_VALUE)
            val currentRoute = MutableStateFlow<FeatureEntry?>(AppSettingsFeatureEntry)

            // Act
            router.observe(backgroundScope, currentRoute, rootRouter)
            advanceUntilIdle()

            // Assert
            verify(exactly = 1) {
                rootRouter.push(route = TangemPayOnboardingFeatureEntry.TangemPayCampaign(CAMPAIGN_VALUE), onComplete = any())
            }
        }

    @Test
    fun `GIVEN campaign deeplink and empty wallets on CreateWalletStart WHEN observe THEN does not route`() =
        runTest(UnconfinedTestDispatcher()) {
            // Arrange
            every { appsFlyerRepository.observeNavigationDeeplink() } returns flowOf(CAMPAIGN_VALUE)
            coEvery { userWalletsListRepository.userWalletsSync() } returns emptyList()
            val currentRoute = MutableStateFlow<FeatureEntry?>(
                CreateWalletStartFeatureEntry,
            )

            // Act
            router.observe(backgroundScope, currentRoute, rootRouter)
            advanceUntilIdle()

            // Assert
            verify(exactly = 0) { rootRouter.push(any(), any()) }
            verify(exactly = 0) { rootRouter.replaceAll(any(), onComplete = any()) }
        }

    @Test
    fun `GIVEN referral deeplink and empty wallets on CreateWalletStart WHEN observe THEN does not route again`() =
        runTest(UnconfinedTestDispatcher()) {
            // Arrange
            every { appsFlyerRepository.observeNavigationDeeplink() } returns flowOf("referral")
            coEvery { userWalletsListRepository.userWalletsSync() } returns emptyList()
            val currentRoute = MutableStateFlow<FeatureEntry?>(
                CreateWalletStartFeatureEntry,
            )

            // Act
            router.observe(backgroundScope, currentRoute, rootRouter)
            advanceUntilIdle()

            // Assert
            verify(exactly = 0) { rootRouter.replaceAll(any(), onComplete = any()) }
        }

    @Test
    fun `GIVEN no stored deeplink WHEN observe THEN does not evaluate`() = runTest(UnconfinedTestDispatcher()) {
        // Arrange
        every { appsFlyerRepository.observeNavigationDeeplink() } returns flowOf(null)
        val currentRoute = MutableStateFlow<FeatureEntry?>(WalletFeatureEntry)

        // Act
        router.observe(backgroundScope, currentRoute, rootRouter)
        advanceUntilIdle()

        // Assert
        coVerify(exactly = 0) { userWalletsListRepository.userWalletsSync() }
        verify(exactly = 0) { rootRouter.push(any(), any()) }
    }

    // endregion

    // region joint short flow

    @Test
    fun `GIVEN joint short flow and empty wallets on Home WHEN observe THEN replaceAll short flow and clear`() =
        runTest(UnconfinedTestDispatcher()) {
            // Arrange
            every { appsFlyerRepository.observeNavigationDeeplink() } returns flowOf(JOINT_SHORT_FLOW_VALUE)
            coEvery { userWalletsListRepository.userWalletsSync() } returns emptyList()
            val currentRoute = MutableStateFlow<FeatureEntry?>(IntroductionFeatureEntry())

            // Act
            router.observe(backgroundScope, currentRoute, rootRouter)
            advanceUntilIdle()

            // Assert
            verify(exactly = 1) { rootRouter.replaceAll(JOINT_SHORT_FLOW_ENTRY, onComplete = any()) }
            coVerify(exactly = 1) { clearAppsFlyerDeeplinkUseCase() }
        }

    @Test
    fun `GIVEN joint short flow and empty wallets on forgotten wallet Home WHEN observe THEN does not route`() =
        runTest(UnconfinedTestDispatcher()) {
            // Arrange
            every { appsFlyerRepository.observeNavigationDeeplink() } returns flowOf(JOINT_SHORT_FLOW_VALUE)
            coEvery { userWalletsListRepository.userWalletsSync() } returns emptyList()
            val currentRoute = MutableStateFlow<FeatureEntry?>(
                IntroductionFeatureEntry(entryReason = IntroductionFeatureEntry.EntryReason.LastWalletForgotten),
            )

            // Act
            router.observe(backgroundScope, currentRoute, rootRouter)
            advanceUntilIdle()

            // Assert
            verify(exactly = 0) { rootRouter.replaceAll(routes = anyVararg(), onComplete = any()) }
            coVerify(exactly = 0) { clearAppsFlyerDeeplinkUseCase() }
        }

    @Test
    fun `GIVEN joint short flow and empty wallets on card scan launch WHEN observe THEN does not route`() =
        runTest(UnconfinedTestDispatcher()) {
            // Arrange
            every { appsFlyerRepository.observeNavigationDeeplink() } returns flowOf(JOINT_SHORT_FLOW_VALUE)
            coEvery { userWalletsListRepository.userWalletsSync() } returns emptyList()
            val currentRoute = MutableStateFlow<FeatureEntry?>(
                IntroductionFeatureEntry(launchMode = InitScreenLaunchMode.WithCardScan),
            )

            // Act
            router.observe(backgroundScope, currentRoute, rootRouter)
            advanceUntilIdle()

            // Assert
            verify(exactly = 0) { rootRouter.replaceAll(routes = anyVararg(), onComplete = any()) }
            coVerify(exactly = 0) { clearAppsFlyerDeeplinkUseCase() }
        }

    @Test
    fun `GIVEN joint short flow and empty wallets on CreateWalletStart WHEN observe THEN does not route`() =
        runTest(UnconfinedTestDispatcher()) {
            // Arrange
            every { appsFlyerRepository.observeNavigationDeeplink() } returns flowOf(JOINT_SHORT_FLOW_VALUE)
            coEvery { userWalletsListRepository.userWalletsSync() } returns emptyList()
            val currentRoute = MutableStateFlow<FeatureEntry?>(CreateWalletStartFeatureEntry)

            // Act
            router.observe(backgroundScope, currentRoute, rootRouter)
            advanceUntilIdle()

            // Assert
            verify(exactly = 0) { rootRouter.replaceAll(routes = anyVararg(), onComplete = any()) }
            coVerify(exactly = 0) { clearAppsFlyerDeeplinkUseCase() }
        }

    @Test
    fun `GIVEN joint short flow and wallets on Wallet WHEN observe THEN push regular creation and clear`() =
        runTest(UnconfinedTestDispatcher()) {
            // Arrange
            every { appsFlyerRepository.observeNavigationDeeplink() } returns flowOf(JOINT_SHORT_FLOW_VALUE)
            val currentRoute = MutableStateFlow<FeatureEntry?>(WalletFeatureEntry)

            // Act
            router.observe(backgroundScope, currentRoute, rootRouter)
            advanceUntilIdle()

            // Assert
            verify(exactly = 1) {
                rootRouter.push(
                    route = JOINT_SHORT_FLOW_ENTRY.copy(isShortFlow = false),
                    onComplete = any(),
                )
            }
            verify(exactly = 0) { rootRouter.replaceAll(routes = anyVararg(), onComplete = any()) }
            coVerify(exactly = 1) { clearAppsFlyerDeeplinkUseCase() }
        }

    @Test
    fun `GIVEN joint short flow on blocked route WHEN observe THEN does not route and keeps the link`() =
        runTest(UnconfinedTestDispatcher()) {
            // Arrange
            every { appsFlyerRepository.observeNavigationDeeplink() } returns flowOf(JOINT_SHORT_FLOW_VALUE)
            val currentRoute = MutableStateFlow<FeatureEntry?>(WelcomeFeatureEntry)

            // Act
            router.observe(backgroundScope, currentRoute, rootRouter)
            advanceUntilIdle()

            // Assert
            verify(exactly = 0) { rootRouter.push(route = any(), onComplete = any()) }
            verify(exactly = 0) { rootRouter.replaceAll(routes = anyVararg(), onComplete = any()) }
            coVerify(exactly = 0) { clearAppsFlyerDeeplinkUseCase() }
        }

    @Test
    fun `GIVEN joint short flow unavailable WHEN observe THEN link cleared without routing`() =
        runTest(UnconfinedTestDispatcher()) {
            // Arrange
            every { jointShortFlowAvailability.isAvailable } returns false
            every { appsFlyerRepository.observeNavigationDeeplink() } returns flowOf(JOINT_SHORT_FLOW_VALUE)
            coEvery { userWalletsListRepository.userWalletsSync() } returns emptyList()
            val currentRoute = MutableStateFlow<FeatureEntry?>(IntroductionFeatureEntry())

            // Act
            router.observe(backgroundScope, currentRoute, rootRouter)
            advanceUntilIdle()

            // Assert
            verify(exactly = 0) { rootRouter.push(route = any(), onComplete = any()) }
            verify(exactly = 0) { rootRouter.replaceAll(routes = anyVararg(), onComplete = any()) }
            coVerify(exactly = 1) { clearAppsFlyerDeeplinkUseCase() }
        }

    // endregion

    // region deferred direct deeplink

    @Test
    fun `GIVEN direct uri deeplink and wallet on Wallet WHEN observe THEN tangem pay onboarding handler created`() =
        runTest(UnconfinedTestDispatcher()) {
            // Arrange
            every { appsFlyerRepository.observeNavigationDeeplink() } returns flowOf(DIRECT_URI)
            val currentRoute = MutableStateFlow<FeatureEntry?>(WalletFeatureEntry)

            // Act
            router.observe(backgroundScope, currentRoute, rootRouter)
            advanceUntilIdle()

            // Assert
            verify(exactly = 1) {
                tangemPayOnboardDeepLinkHandler.handle(match { it.uri == directUri && it.router === rootRouter })
            }
            verify(exactly = 0) { rootRouter.push(any(), any()) }
        }

    @Test
    fun `GIVEN direct uri deeplink and empty wallets WHEN observe THEN handled without consulting wallets`() =
        runTest(UnconfinedTestDispatcher()) {
            // Arrange
            every { appsFlyerRepository.observeNavigationDeeplink() } returns flowOf(DIRECT_URI)
            coEvery { userWalletsListRepository.userWalletsSync() } returns emptyList()
            val currentRoute = MutableStateFlow<FeatureEntry?>(IntroductionFeatureEntry())

            // Act
            router.observe(backgroundScope, currentRoute, rootRouter)
            advanceUntilIdle()

            // Assert
            verify(exactly = 1) { tangemPayOnboardDeepLinkHandler.handle(match { it.uri == directUri }) }
            coVerify(exactly = 0) { userWalletsListRepository.userWalletsSync() }
            verify(exactly = 0) { rootRouter.replaceAll(routes = anyVararg(), onComplete = any()) }
        }

    @Test
    fun `GIVEN unsupported direct uri in store WHEN observe THEN not handled and not cleared`() =
        runTest(UnconfinedTestDispatcher()) {
            // Arrange
            every { appsFlyerRepository.observeNavigationDeeplink() } returns flowOf(UNSUPPORTED_URI)
            val currentRoute = MutableStateFlow<FeatureEntry?>(WalletFeatureEntry)

            // Act
            router.observe(backgroundScope, currentRoute, rootRouter)
            advanceUntilIdle()

            // Assert
            verify(exactly = 0) { tangemPayOnboardDeepLinkHandler.handle(any()) }
            coVerify(exactly = 0) { clearAppsFlyerDeeplinkUseCase() }
        }

    @Test
    fun `GIVEN direct uri deeplink on non-idle route WHEN observe THEN not handled`() =
        runTest(UnconfinedTestDispatcher()) {
            // Arrange
            every { appsFlyerRepository.observeNavigationDeeplink() } returns flowOf(DIRECT_URI)
            val currentRoute = MutableStateFlow<FeatureEntry?>(InitialRoute)

            // Act
            router.observe(backgroundScope, currentRoute, rootRouter)
            advanceUntilIdle()

            // Assert
            verify(exactly = 0) { tangemPayOnboardDeepLinkHandler.handle(any()) }
        }

    @Test
    fun `GIVEN direct uri deeplink WHEN route changes twice THEN handled once`() =
        runTest(UnconfinedTestDispatcher()) {
            // Arrange
            every { appsFlyerRepository.observeNavigationDeeplink() } returns flowOf(DIRECT_URI)
            val currentRoute = MutableStateFlow<FeatureEntry?>(WalletFeatureEntry)

            // Act
            router.observe(backgroundScope, currentRoute, rootRouter)
            currentRoute.value = IntroductionFeatureEntry()
            currentRoute.value = WalletFeatureEntry
            advanceUntilIdle()

            // Assert
            verify(exactly = 1) { tangemPayOnboardDeepLinkHandler.handle(match { it.uri == directUri }) }
        }

    @Test
    fun `GIVEN direct uri deeplink WHEN handled THEN stored deeplink cleared`() =
        runTest(UnconfinedTestDispatcher()) {
            // Arrange
            every { appsFlyerRepository.observeNavigationDeeplink() } returns flowOf(DIRECT_URI)
            val currentRoute = MutableStateFlow<FeatureEntry?>(WalletFeatureEntry)

            // Act
            router.observe(backgroundScope, currentRoute, rootRouter)
            advanceUntilIdle()

            // Assert
            coVerify(exactly = 1) { clearAppsFlyerDeeplinkUseCase() }
        }

    @Test
    fun `GIVEN direct uri stored again after clear WHEN observe THEN dispatched again`() =
        runTest(UnconfinedTestDispatcher()) {
            // Arrange
            val stored = MutableStateFlow<String?>(DIRECT_URI)
            every { appsFlyerRepository.observeNavigationDeeplink() } returns stored
            val currentRoute = MutableStateFlow<FeatureEntry?>(WalletFeatureEntry)

            // Act
            router.observe(backgroundScope, currentRoute, rootRouter)
            stored.value = null
            stored.value = DIRECT_URI
            advanceUntilIdle()

            // Assert
            verify(exactly = 2) { tangemPayOnboardDeepLinkHandler.handle(match { it.uri == directUri }) }
            coVerify(exactly = 2) { clearAppsFlyerDeeplinkUseCase() }
        }

    // endregion

    // region predictions

    @Test
    fun `GIVEN pending predictions WHEN fresh install goes Introduction to CreateWalletStart to Wallet THEN dispatched once`() =
        runTest(UnconfinedTestDispatcher()) {
            // Arrange
            every { appsFlyerRepository.observeNavigationDeeplink() } returns flowOf(null)
            val currentRoute = MutableStateFlow<FeatureEntry?>(IntroductionFeatureEntry())
            pendingDeeplink.set(PREDICTIONS_URI)

            // Act
            router.observe(backgroundScope, currentRoute, rootRouter)
            currentRoute.value = CreateWalletStartFeatureEntry
            advanceUntilIdle()
            verify(exactly = 0) { predictionsHandler.handle(any()) }
            isWalletInStack = true
            currentRoute.value = WalletFeatureEntry
            advanceUntilIdle()

            // Assert
            verify(exactly = 1) {
                predictionsHandler.handle(
                    match {
                        it.uri == predictionsUri && it.router === rootRouter && !it.isFromOnNewIntent &&
                            it.queryParams.isEmpty()
                    },
                )
            }
            assertThat(pendingDeeplink.uri.value).isNull()
        }

    @Test
    fun `GIVEN pending predictions WHEN installed app is on another screen with Wallet in stack THEN dispatched immediately`() =
        runTest(UnconfinedTestDispatcher()) {
            // Arrange
            every { appsFlyerRepository.observeNavigationDeeplink() } returns flowOf(null)
            isWalletInStack = true
            val currentRoute = MutableStateFlow<FeatureEntry?>(DetailsFeatureEntry(userWalletId = WALLET_ID))
            pendingDeeplink.set(PREDICTIONS_URI)

            // Act
            router.observe(backgroundScope, currentRoute, rootRouter)
            advanceUntilIdle()

            // Assert
            verify(exactly = 1) { predictionsHandler.handle(match { it.uri == predictionsUri }) }
            assertThat(pendingDeeplink.uri.value).isNull()
        }

    @ParameterizedTest
    @MethodSource("blockedPredictionsRoutes")
    fun `GIVEN pending predictions WHEN Wallet in stack but top is blocked THEN waits until routable`(
        blockedRoute: FeatureEntry,
    ) = runTest(UnconfinedTestDispatcher()) {
        // Arrange
        every { appsFlyerRepository.observeNavigationDeeplink() } returns flowOf(null)
        isWalletInStack = true
        val currentRoute = MutableStateFlow<FeatureEntry?>(blockedRoute)
        pendingDeeplink.set(PREDICTIONS_URI)

        // Act
        router.observe(backgroundScope, currentRoute, rootRouter)
        advanceUntilIdle()
        verify(exactly = 0) { predictionsHandler.handle(any()) }
        assertThat(pendingDeeplink.uri.value).isEqualTo(PREDICTIONS_URI)
        currentRoute.value = WalletFeatureEntry
        advanceUntilIdle()

        // Assert
        verify(exactly = 1) { predictionsHandler.handle(any()) }
    }

    private fun blockedPredictionsRoutes(): List<FeatureEntry> = listOf(
        WelcomeFeatureEntry,
        OnboardingFeatureEntry(scanResponse = mockk()),
        KycFeatureEntry(userWalletId = WALLET_ID, origin = KycOrigin(source = KycSource.ONBOARDING, kycCase = null)),
    )

    @Test
    fun `GIVEN predictions dispatched WHEN route re-emits THEN not dispatched twice`() =
        runTest(UnconfinedTestDispatcher()) {
            // Arrange
            every { appsFlyerRepository.observeNavigationDeeplink() } returns flowOf(null)
            isWalletInStack = true
            val currentRoute = MutableStateFlow<FeatureEntry?>(WalletFeatureEntry)
            pendingDeeplink.set(PREDICTIONS_URI)

            // Act
            router.observe(backgroundScope, currentRoute, rootRouter)
            currentRoute.value = DetailsFeatureEntry(userWalletId = WALLET_ID)
            currentRoute.value = WalletFeatureEntry
            advanceUntilIdle()

            // Assert
            verify(exactly = 1) { predictionsHandler.handle(any()) }
        }

    @Test
    fun `GIVEN pending predictions WHEN registry has no handler THEN consumed without crash`() =
        runTest(UnconfinedTestDispatcher()) {
            // Arrange
            every { appsFlyerRepository.observeNavigationDeeplink() } returns flowOf(null)
            every { deepLinkHandlerRegistry.find(predictionsUri) } returns null
            isWalletInStack = true
            val currentRoute = MutableStateFlow<FeatureEntry?>(WalletFeatureEntry)
            pendingDeeplink.set(PREDICTIONS_URI)

            // Act
            router.observe(backgroundScope, currentRoute, rootRouter)
            advanceUntilIdle()

            // Assert
            verify(exactly = 0) { predictionsHandler.handle(any()) }
            assertThat(pendingDeeplink.uri.value).isNull()
        }

    @Test
    fun `GIVEN stale persisted predictions value WHEN observe THEN stored value cleared`() =
        runTest(UnconfinedTestDispatcher()) {
            // Arrange
            every { appsFlyerRepository.observeNavigationDeeplink() } returns flowOf("predictions")
            val currentRoute = MutableStateFlow<FeatureEntry?>(WalletFeatureEntry)

            // Act
            router.observe(backgroundScope, currentRoute, rootRouter)
            advanceUntilIdle()

            // Assert
            coVerify(exactly = 1) { clearAppsFlyerDeeplinkUseCase() }
            verify(exactly = 0) { predictionsHandler.handle(any()) }
        }

    // endregion

    // region screen link

    @Test
    fun `GIVEN pending screen link WHEN fresh install reaches Wallet THEN dispatched once with its query params`() =
        runTest(UnconfinedTestDispatcher()) {
            // Arrange
            every { appsFlyerRepository.observeNavigationDeeplink() } returns flowOf(null)
            val currentRoute = MutableStateFlow<FeatureEntry?>(IntroductionFeatureEntry())
            pendingDeeplink.set(SCREEN_LINK_URI)

            // Act
            router.observe(backgroundScope, currentRoute, rootRouter)
            currentRoute.value = CreateWalletStartFeatureEntry
            advanceUntilIdle()
            verify(exactly = 0) { screenLinkHandler.handle(any()) }
            isWalletInStack = true
            currentRoute.value = WalletFeatureEntry
            advanceUntilIdle()

            // Assert
            verify(exactly = 1) {
                screenLinkHandler.handle(
                    match {
                        it.uri == screenLinkUri && it.router === rootRouter && !it.isFromOnNewIntent &&
                            it.queryParams == SCREEN_LINK_PARAMS
                    },
                )
            }
            assertThat(pendingDeeplink.uri.value).isNull()
            coVerify(exactly = 0) { clearAppsFlyerDeeplinkUseCase() }
        }

    @Test
    fun `GIVEN waiting screen link WHEN predictions link replaces it THEN only the last one is dispatched`() =
        runTest(UnconfinedTestDispatcher()) {
            // Arrange
            every { appsFlyerRepository.observeNavigationDeeplink() } returns flowOf(null)
            val currentRoute = MutableStateFlow<FeatureEntry?>(WelcomeFeatureEntry)
            pendingDeeplink.set(SCREEN_LINK_URI)
            router.observe(backgroundScope, currentRoute, rootRouter)
            pendingDeeplink.set(PREDICTIONS_URI)

            // Act
            isWalletInStack = true
            currentRoute.value = WalletFeatureEntry
            advanceUntilIdle()

            // Assert
            verify(exactly = 1) { predictionsHandler.handle(match { it.uri == predictionsUri }) }
            verify(exactly = 0) { screenLinkHandler.handle(any()) }
        }

    // endregion

    private companion object {
        const val CAMPAIGN_VALUE = "tpay_for_oxford"
        const val JOINT_SHORT_FLOW_VALUE = "joint_short_flow"
        val JOINT_SHORT_FLOW_ENTRY = JointAccountFeatureEntry.JointAccountCreation(
            userWalletId = null,
            source = JointAccountFeatureEntry.JointAccountCreation.Source.Deeplink,
            isShortFlow = true,
        )
        const val DIRECT_URI = "tangem://onboard-visa"
        const val PREDICTIONS_URI = "tangem://predictions"
        const val SCREEN_LINK_URI = "tangem://token_chart?token_id=bitcoin&interval=1w"
        val SCREEN_LINK_PARAMS = mapOf("token_id" to "bitcoin", "interval" to "1w")
        const val UNSUPPORTED_URI = "https://tangem.com/pay-app"
        val WALLET_ID = UserWalletId("0011")
    }
}