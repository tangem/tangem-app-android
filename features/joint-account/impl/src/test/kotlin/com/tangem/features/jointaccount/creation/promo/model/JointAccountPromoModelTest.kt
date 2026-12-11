package com.tangem.features.jointaccount.creation.promo.model

import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.common.ui.account.accountLimitReachedDialog
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.core.decompose.model.MutableParamsContainer
import com.tangem.core.navigation.Router
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.res.R
import com.tangem.core.decompose.ui.UiMessage
import com.tangem.core.decompose.ui.UiMessageSender
import com.tangem.core.navigation.url.UrlOpener
import com.tangem.core.ui.message.DialogMessage
import com.tangem.core.ui.message.dialog.Dialogs
import com.tangem.domain.account.models.AccountList
import com.tangem.domain.appsflyer.repository.AppsFlyerRepository
import com.tangem.domain.common.wallets.UserWalletsListRepository
import com.tangem.domain.hotwallet.IsHotWalletCreationSupported
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.wallets.analytics.Settings.NoticeMobileWalletLimit
import com.tangem.domain.wallets.models.CreateHotWalletError
import com.tangem.domain.wallets.usecase.CreateHotWalletUseCase
import com.tangem.features.commonfeatures.api.portfolioselector.AccountWalletPicker
import com.tangem.features.commonfeatures.api.portfolioselector.AccountWalletPicker.Pick
import com.tangem.features.commonfeatures.api.portfolioselector.AccountWalletPicker.Resolution
import com.tangem.features.jointaccount.JointAccountFeatureEntry
import com.tangem.features.jointaccount.analytics.JointAccountAnalyticsEvent
import com.tangem.features.jointaccount.analytics.JointAccountAnalyticsEvent.LimitSource
import com.tangem.features.jointaccount.creation.model.JointAccountCreationChildParams
import com.tangem.features.jointaccount.creation.model.JointAccountCreationDraftHolder
import com.tangem.features.jointaccount.creation.navigation.JointAccountCreationRoute
import com.tangem.features.introduction.IntroductionFeatureEntry
import com.tangem.features.onboarding.v2.analytics.ExternalOnboardingAnalyticsEvents
import com.tangem.hot.sdk.model.HotAuth
import com.tangem.hot.sdk.model.MnemonicType
import com.tangem.test.core.createTestingCoroutineDispatcherProvider
import com.tangem.test.core.stubAnalyticsEventsFactory
import io.mockk.*
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test

internal class JointAccountPromoModelTest {

    private val router: Router = mockk(relaxed = true)
    private val analyticsEventHandler: AnalyticsEventHandler = mockk(relaxed = true)
    private val messageSender: UiMessageSender = mockk(relaxed = true)
    private val walletPicker: AccountWalletPicker = mockk(relaxed = true)
    private val walletPickerFactory: AccountWalletPicker.Factory = mockk()
    private val urlOpener: UrlOpener = mockk(relaxed = true)
    private val isHotWalletCreationSupported: IsHotWalletCreationSupported = mockk()
    private val createHotWalletUseCase: CreateHotWalletUseCase = mockk()
    private val userWalletsListRepository: UserWalletsListRepository = mockk {
        coEvery { userWalletsSync() } returns listOf(mockk<UserWallet.Hot>())
    }
    private val appsFlyerRepository: AppsFlyerRepository = mockk()
    private val onboardingAnalyticsEvents: ExternalOnboardingAnalyticsEvents = stubAnalyticsEventsFactory()

    private val picks = MutableSharedFlow<Pick>()

    @BeforeEach
    fun resetMocks() {
        clearMocks(
            router,
            analyticsEventHandler,
            messageSender,
            walletPicker,
            walletPickerFactory,
            urlOpener,
            isHotWalletCreationSupported,
            createHotWalletUseCase,
            appsFlyerRepository,
        )
        every { walletPickerFactory.create(any()) } returns walletPicker
        every { walletPicker.picks } returns picks
        every { isHotWalletCreationSupported() } returns true
        every { isHotWalletCreationSupported.getLeastVersionName() } returns LEAST_VERSION_NAME
        coEvery { appsFlyerRepository.getConversionData() } returns null
    }

    @Test
    fun `GIVEN opened from main screen WHEN model created THEN intro event carries that source`() = runTest {
        // Arrange
        val source = JointAccountFeatureEntry.JointAccountCreation.Source.MainScreen

        // Act
        createModel(source = source, draftHolder = JointAccountCreationDraftHolder())

        // Assert
        verify(exactly = 1) {
            analyticsEventHandler.send(event = JointAccountAnalyticsEvent.IntroScreenOpened(source = source))
        }
    }

    @Test
    fun `GIVEN wallet known WHEN continue THEN opens config without resolving wallets`() = runTest {
        // Arrange
        val draftHolder = JointAccountCreationDraftHolder().apply { setWalletId(WALLET_A) }
        val model = createModel(draftHolder = draftHolder)
        advanceUntilIdle()

        // Act
        model.uiState.value.onContinueClick()
        advanceUntilIdle()

        // Assert
        verify(exactly = 1) { router.push(JointAccountCreationRoute.Config) }
        coVerify(exactly = 0) { walletPicker.resolve(any()) }
    }

    @Test
    fun `GIVEN no wallet and the only one has room WHEN continue THEN settles it and opens config`() = runTest {
        // Arrange
        coEvery { walletPicker.resolve(any()) } returns Resolution.Single(WALLET_A)
        val draftHolder = JointAccountCreationDraftHolder()
        val model = createModel(draftHolder = draftHolder)
        advanceUntilIdle()

        // Act
        model.uiState.value.onContinueClick()
        advanceUntilIdle()

        // Assert
        assertWalletSettled(draftHolder = draftHolder, walletId = WALLET_A)
    }

    @Test
    fun `GIVEN no wallet and several WHEN continue THEN chooser opens with the full ones marked`() = runTest {
        // Arrange
        coEvery { walletPicker.resolve(any()) } returns Resolution.Choose(fullWalletIds = setOf(WALLET_A))
        val model = createModel(draftHolder = JointAccountCreationDraftHolder())
        advanceUntilIdle()

        // Act
        model.uiState.value.onContinueClick()
        advanceUntilIdle()

        // Assert
        verify(exactly = 1) { walletPicker.openChooser(setOf(WALLET_A)) }
        verify(exactly = 0) { router.push(any()) }
    }

    @Test
    fun `GIVEN chooser open WHEN a wallet with room picked THEN it is settled and config opens`() = runTest {
        // Arrange
        val draftHolder = JointAccountCreationDraftHolder()
        val model = createModel(draftHolder = draftHolder)
        advanceUntilIdle()

        // Act
        picks.emit(Pick.Wallet(WALLET_B))
        advanceUntilIdle()

        // Assert
        assertWalletSettled(draftHolder = draftHolder, walletId = WALLET_B)
        model.onDestroy()
    }

    @Test
    fun `GIVEN chooser open WHEN a full wallet picked THEN limit notice sent and config not opened`() = runTest {
        // Arrange
        val model = createModel(draftHolder = JointAccountCreationDraftHolder())
        advanceUntilIdle()

        // Act
        picks.emit(Pick.Full)
        advanceUntilIdle()

        // Assert
        assertLimitNoticed()
        model.onDestroy()
    }

    @Test
    fun `GIVEN no wallet and the only one is full WHEN continue THEN limit notice sent and config not opened`() =
        runTest {
            // Arrange
            coEvery { walletPicker.resolve(any()) } returns Resolution.LimitReached
            val model = createModel(draftHolder = JointAccountCreationDraftHolder())
            advanceUntilIdle()

            // Act
            model.uiState.value.onContinueClick()
            advanceUntilIdle()

            // Assert
            assertLimitNoticed()
        }

    @Test
    fun `GIVEN account lists unavailable WHEN continue THEN error dialog shown without limit notice`() = runTest {
        // Arrange
        coEvery { walletPicker.resolve(any()) } returns Resolution.Unavailable
        val model = createModel(draftHolder = JointAccountCreationDraftHolder())
        advanceUntilIdle()
        val message = slot<UiMessage>()

        // Act
        model.uiState.value.onContinueClick()
        advanceUntilIdle()

        // Assert
        verify(exactly = 1) { messageSender.send(capture(message)) }
        assertThat(isLimitDialog(message.captured)).isFalse()
        verify(exactly = 0) { analyticsEventHandler.send(any<JointAccountAnalyticsEvent.NoticeAccountsLimitReached>()) }
        verify(exactly = 0) { router.push(any()) }
    }

    @Nested
    inner class ShortFlow {

        @Test
        fun `GIVEN short flow WHEN model created THEN short flow screen event sent AND legal shown`() = runTest {
            // Act
            val model = createModel(draftHolder = JointAccountCreationDraftHolder(), isShortFlow = true)

            // Assert
            verify(exactly = 1) { analyticsEventHandler.send(event = JointAccountAnalyticsEvent.ShortFlowScreenOpened()) }
            assertThat(model.uiState.value.legal).isNotNull()
        }

        @Test
        fun `GIVEN regular flow WHEN model created THEN no short flow screen event AND no legal`() = runTest {
            // Act
            val model = createModel(draftHolder = JointAccountCreationDraftHolder())

            // Assert
            verify(exactly = 0) { analyticsEventHandler.send(any<JointAccountAnalyticsEvent.ShortFlowScreenOpened>()) }
            assertThat(model.uiState.value.legal).isNull()
        }

        @Test
        fun `GIVEN short flow WHEN terms clicked THEN terms of service opened`() = runTest {
            // Arrange
            val model = createModel(draftHolder = JointAccountCreationDraftHolder(), isShortFlow = true)

            // Act
            model.uiState.value.legal?.onTermsOfServiceClick?.invoke()

            // Assert
            verify(exactly = 1) { urlOpener.openUrl("https://tangem.com/tangem_tos.html") }
        }

        @Test
        fun `GIVEN short flow WHEN privacy policy clicked THEN privacy policy opened`() = runTest {
            // Arrange
            val model = createModel(draftHolder = JointAccountCreationDraftHolder(), isShortFlow = true)

            // Act
            model.uiState.value.legal?.onPrivacyPolicyClick?.invoke()

            // Assert
            verify(exactly = 1) { urlOpener.openUrl("https://tangem.com/privacy-policy.html") }
        }

        @Test
        fun `GIVEN mobile wallet is being created WHEN close THEN flow is not closed`() = runTest {
            // Arrange
            coEvery { createHotWalletUseCase(any(), any()) } coAnswers { awaitCancellation() }
            val model = createModel(draftHolder = JointAccountCreationDraftHolder(), isShortFlow = true)
            model.uiState.value.onContinueClick()
            runCurrent()

            // Act
            model.onCloseClick()

            // Assert
            assertThat(model.uiState.value.isContinueLoading).isTrue()
            verify(exactly = 0) { router.pop() }
            model.onDestroy()
        }

        @Test
        fun `GIVEN short flow idle WHEN close THEN flow closed`() = runTest {
            // Arrange
            val model = createModel(draftHolder = JointAccountCreationDraftHolder(), isShortFlow = true)

            // Act
            model.onCloseClick()

            // Assert
            verify(exactly = 1) { router.pop() }
        }

        @Test
        fun `GIVEN short flow WHEN continue THEN mobile wallet created AND wallet created sent AND config opened`() =
            runTest {
                // Arrange
                val userWallet: UserWallet.Hot = mockk { every { walletId } returns WALLET_A }
                coEvery { createHotWalletUseCase(any(), any()) } returns userWallet.right()
                val draftHolder = JointAccountCreationDraftHolder()
                val model = createModel(draftHolder = draftHolder, isShortFlow = true)
                advanceUntilIdle()

                // Act
                model.uiState.value.onContinueClick()
                advanceUntilIdle()

                // Assert
                coVerify(exactly = 1) {
                    createHotWalletUseCase(auth = HotAuth.NoAuth, mnemonicType = MnemonicType.Words12)
                }
                verify(exactly = 1) {
                    analyticsEventHandler.send(
                        onboardingAnalyticsEvents.walletCreatedSuccessfully(
                            creationType = ExternalOnboardingAnalyticsEvents.WalletCreationType.NewSeed,
                            seedPhraseLength = 12,
                            passPhraseState = AnalyticsParam.EmptyFull.Empty,
                            referralId = null,
                            source = AnalyticsParam.ScreensSources.CreateWalletIntro,
                            isFirstMobileWallet = true,
                        ),
                    )
                }
                assertWalletSettled(draftHolder = draftHolder, walletId = WALLET_A)
                assertThat(model.uiState.value.isContinueLoading).isFalse()
                coVerify(exactly = 0) { walletPicker.resolve(any()) }
            }

        @Test
        fun `GIVEN creation not supported WHEN continue THEN dialog shown AND start screen opened`() = runTest {
            // Arrange
            every { isHotWalletCreationSupported() } returns false
            val model = createModel(draftHolder = JointAccountCreationDraftHolder(), isShortFlow = true)
            advanceUntilIdle()
            val message = slot<UiMessage>()

            // Act
            model.uiState.value.onContinueClick()
            advanceUntilIdle()

            // Assert
            verify(exactly = 1) { messageSender.send(capture(message)) }
            assertThat((message.captured as DialogMessage).message)
                .isEqualTo(Dialogs.hotWalletCreationNotSupportedDialog(LEAST_VERSION_NAME).message)
            verify(exactly = 1) { router.replaceAll(IntroductionFeatureEntry()) }
            coVerify(exactly = 0) { createHotWalletUseCase(any(), any()) }
        }

        @Test
        fun `GIVEN creation fails WHEN continue THEN error dialog shown AND intro stays open`() = runTest {
            // Arrange
            coEvery { createHotWalletUseCase(any(), any()) } returns
                CreateHotWalletError.Failed(RuntimeException("boom")).left()
            val model = createModel(draftHolder = JointAccountCreationDraftHolder(), isShortFlow = true)
            advanceUntilIdle()

            // Act
            model.uiState.value.onContinueClick()
            advanceUntilIdle()

            // Assert
            verify(exactly = 1) { messageSender.send(any<DialogMessage>()) }
            verify(exactly = 0) { router.replaceAll(routes = anyVararg(), onComplete = any()) }
            verify(exactly = 0) { router.push(any()) }
            assertThat(model.uiState.value.isContinueLoading).isFalse()
            verify(exactly = 0) { analyticsEventHandler.send(any<NoticeMobileWalletLimit>()) }
        }

        @Test
        fun `GIVEN mobile wallets limit reached WHEN continue THEN limit reported AND intro stays open`() = runTest {
            // Arrange
            coEvery { createHotWalletUseCase(any(), any()) } returns CreateHotWalletError.LimitReached.left()
            val model = createModel(draftHolder = JointAccountCreationDraftHolder(), isShortFlow = true)
            advanceUntilIdle()
            val message = slot<UiMessage>()

            // Act
            model.uiState.value.onContinueClick()
            advanceUntilIdle()

            // Assert
            verify(exactly = 1) {
                analyticsEventHandler.send(
                    NoticeMobileWalletLimit(
                        type = NoticeMobileWalletLimit.Type.Create,
                        limit = NoticeMobileWalletLimit.Limit.MobileWallets,
                    ),
                )
            }
            verify(exactly = 1) { messageSender.send(capture(message)) }
            assertThat((message.captured as DialogMessage).message)
                .isEqualTo(Dialogs.hotWalletsLimitReachedDialog().message)
            verify(exactly = 0) { router.replaceAll(routes = anyVararg(), onComplete = any()) }
            assertThat(model.uiState.value.isContinueLoading).isFalse()
        }

        @Test
        fun `GIVEN short flow WHEN model created THEN create account button AND no close button`() = runTest {
            // Act
            val model = createModel(draftHolder = JointAccountCreationDraftHolder(), isShortFlow = true)

            // Assert
            assertThat(model.uiState.value.continueText).isEqualTo(resourceReference(R.string.common_create_account))
            assertThat(model.uiState.value.onCloseClick).isNull()
        }

        @Test
        fun `GIVEN regular flow WHEN model created THEN continue button AND close button`() = runTest {
            // Act
            val model = createModel(draftHolder = JointAccountCreationDraftHolder())

            // Assert
            assertThat(model.uiState.value.continueText).isEqualTo(resourceReference(R.string.common_continue))
            assertThat(model.uiState.value.onCloseClick).isNotNull()
        }

        @Test
        fun `GIVEN mobile wallet is being created WHEN continue tapped again THEN one wallet created`() = runTest {
            // Arrange
            coEvery { createHotWalletUseCase(any(), any()) } coAnswers { awaitCancellation() }
            val model = createModel(draftHolder = JointAccountCreationDraftHolder(), isShortFlow = true)
            model.uiState.value.onContinueClick()
            runCurrent()

            // Act
            model.uiState.value.onContinueClick()
            runCurrent()

            // Assert
            coVerify(exactly = 1) { createHotWalletUseCase(any(), any()) }
            model.onDestroy()
        }

        @Test
        fun `GIVEN mobile wallet already created WHEN continue again THEN no new wallet AND config opened`() = runTest {
            // Arrange
            val draftHolder = JointAccountCreationDraftHolder().apply { setWalletId(WALLET_A) }
            val model = createModel(draftHolder = draftHolder, isShortFlow = true)
            advanceUntilIdle()

            // Act
            model.uiState.value.onContinueClick()
            advanceUntilIdle()

            // Assert
            coVerify(exactly = 0) { createHotWalletUseCase(any(), any()) }
            verify(exactly = 1) { router.push(JointAccountCreationRoute.Config) }
        }
    }

    private fun assertLimitNoticed() {
        verify(exactly = 1) {
            analyticsEventHandler.send(JointAccountAnalyticsEvent.NoticeAccountsLimitReached(LimitSource.Create))
        }
        verify(exactly = 1) { messageSender.send(match(::isLimitDialog)) }
        verify(exactly = 0) { router.push(any()) }
    }

    private fun isLimitDialog(message: UiMessage): Boolean = (message as? DialogMessage)?.message ==
        accountLimitReachedDialog(limit = AccountList.MAX_JOINT_ACCOUNTS_COUNT).message

    private fun assertWalletSettled(draftHolder: JointAccountCreationDraftHolder, walletId: UserWalletId) {
        assertThat(draftHolder.draft.value.walletId).isEqualTo(walletId)
        verify(exactly = 1) { router.push(JointAccountCreationRoute.Config) }
    }

    private fun TestScope.createModel(
        draftHolder: JointAccountCreationDraftHolder,
        source: JointAccountFeatureEntry.JointAccountCreation.Source = JointAccountFeatureEntry.JointAccountCreation.Source.AllServices,
        isShortFlow: Boolean = false,
    ) = JointAccountPromoModel(
        dispatchers = createTestingCoroutineDispatcherProvider(),
        paramsContainer = MutableParamsContainer(
            JointAccountCreationChildParams(source = source, isShortFlow = isShortFlow, draftHolder = draftHolder),
        ),
        router = router,
        analyticsEventHandler = analyticsEventHandler,
        messageSender = messageSender,
        urlOpener = urlOpener,
        isHotWalletCreationSupported = isHotWalletCreationSupported,
        createHotWalletUseCase = createHotWalletUseCase,
        userWalletsListRepository = userWalletsListRepository,
        appsFlyerRepository = appsFlyerRepository,
        onboardingAnalyticsEvents = onboardingAnalyticsEvents,
        accountWalletPickerFactory = walletPickerFactory,
    )

    private companion object {
        val WALLET_A = UserWalletId("011")
        val WALLET_B = UserWalletId("022")
        const val LEAST_VERSION_NAME = "Android 10"
    }
}