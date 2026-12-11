package com.tangem.features.polymarket.impl.onboarding.model

import app.cash.turbine.test
import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.core.decompose.model.MutableParamsContainer
import com.tangem.core.navigation.Router
import com.tangem.core.decompose.ui.UiMessage
import com.tangem.core.decompose.ui.UiMessageSender
import com.tangem.core.media.LoopingVideoController
import com.tangem.core.media.VideoFrameSize
import com.tangem.core.navigation.url.UrlOpener
import com.tangem.core.res.R
import com.tangem.core.ui.coil.ImagePreloader
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.message.DialogMessage
import com.tangem.core.ui.message.SnackbarMessage
import com.tangem.domain.common.wallets.UserWalletsListRepository
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.polymarket.PolymarketOnboardedStore
import com.tangem.domain.polymarket.interactor.CheckNewPolymarketAccountAllowedInteractor
import com.tangem.domain.polymarket.interactor.ResolvePolymarketEntryInteractor
import com.tangem.domain.polymarket.interactor.RunPolymarketOnboardingInteractor
import com.tangem.domain.polymarket.model.PolymarketSigningError
import com.tangem.domain.polymarket.model.PolymarketEntry
import com.tangem.domain.polymarket.model.PolymarketApprovalCall
import com.tangem.domain.polymarket.model.PolymarketNewAccountAllowance
import com.tangem.domain.polymarket.model.PolymarketOnboardingFastTrading
import com.tangem.domain.polymarket.model.PolymarketOnboardingError
import com.tangem.domain.polymarket.model.PolymarketOnboardingProgress
import com.tangem.domain.polymarket.model.PolymarketSessionKeyAuthorization
import com.tangem.domain.polymarket.model.PolymarketWalletStatus
import com.tangem.domain.polymarket.usecase.GetPolymarketEligibleWalletsUseCase
import com.tangem.domain.stories.GetStoryContentUseCase
import com.tangem.domain.stories.ShouldShowStoriesInteractor
import com.tangem.domain.stories.models.StoryContent
import com.tangem.domain.stories.models.StoryContentIds
import com.tangem.core.ui.R as CoreUiR
import com.tangem.feature.stories.api.StoriesFeatureEntry
import com.tangem.features.storiesv2.StoriesV2Prefetcher
import com.tangem.features.storiesv2.StoryV2Type
import com.tangem.features.polymarket.api.PolymarketFeatureToggles
import com.tangem.features.polymarket.impl.R as PolymarketR
import com.tangem.features.polymarket.impl.common.FakeSlotHost
import com.tangem.features.polymarket.impl.common.analytics.PredictionsAnalytics
import com.tangem.features.polymarket.impl.common.analytics.PredictionsAnalyticsEvent
import com.tangem.features.polymarket.impl.common.analytics.PredictionsEntrySourceConsumer
import com.tangem.features.polymarket.impl.common.analytics.PredictionsWalletContextActivator
import com.tangem.features.polymarket.impl.common.walletlink.PolymarketWalletLinkGate
import com.tangem.features.polymarket.impl.fasttrading.PolymarketOnboardingFastTradingHandover
import com.tangem.features.polymarket.impl.navigation.PolymarketRoute
import com.tangem.features.polymarket.impl.onboarding.PolymarketOnboardingBottomSheetConfig
import com.tangem.features.polymarket.impl.onboarding.story.PolymarketRemoteOnboardingStory
import com.tangem.features.polymarket.impl.onboarding.ui.state.PolymarketOnboardingUM
import com.tangem.features.polymarket.impl.onboarding.walletchoice.model.PolymarketOnlyWalletFinder
import com.tangem.test.core.ProvideTestModels
import com.tangem.test.core.createTestingCoroutineDispatcherProvider
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import io.mockk.verifyOrder
import io.mockk.coVerifyOrder
import io.mockk.just
import io.mockk.Runs
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource

internal class PolymarketOnboardingModelTest {

    private val checkNewAccountAllowed: CheckNewPolymarketAccountAllowedInteractor = mockk()
    private val resolvePolymarketEntryInteractor: ResolvePolymarketEntryInteractor = mockk()
    private val runOnboardingUseCase: RunPolymarketOnboardingInteractor = mockk()
    private val shouldShowStoriesInteractor: ShouldShowStoriesInteractor = mockk()
    private val getStoryContentUseCase: GetStoryContentUseCase = mockk()
    private val imagePreloader: ImagePreloader = mockk(relaxed = true)
    private val featureToggles: PolymarketFeatureToggles = mockk()
    private val fastTradingHandover: PolymarketOnboardingFastTradingHandover = mockk(relaxed = true)
    private val storiesV2Prefetcher: StoriesV2Prefetcher = mockk()
    private val router: Router = mockk(relaxed = true)
    private val urlOpener: UrlOpener = mockk(relaxed = true)
    private val messageSender: UiMessageSender = mockk(relaxed = true)
    private val heroVideo: LoopingVideoController = mockk(relaxed = true)
    private val videoFactory: LoopingVideoController.Factory = mockk()
    private val analyticsEventHandler: AnalyticsEventHandler = mockk(relaxed = true)
    private val walletLinkGate: PolymarketWalletLinkGate = mockk()
    private val walletContextActivator: PredictionsWalletContextActivator = mockk(relaxed = true)
    private val userWalletsListRepository: UserWalletsListRepository = mockk()
    private val getEligibleWalletsUseCase: GetPolymarketEligibleWalletsUseCase = mockk()
    private val onboardedStore: PolymarketOnboardedStore = mockk()
    private val userWallets = MutableStateFlow<List<UserWallet>?>(null)

    private val userWalletId = UserWalletId("011")
    private val params = PolymarketOnboardingParams(userWalletId = userWalletId)

    @BeforeEach
    fun resetMocks() {
        clearMocks(
            checkNewAccountAllowed,
            resolvePolymarketEntryInteractor,
            runOnboardingUseCase,
            shouldShowStoriesInteractor,
            getStoryContentUseCase,
            imagePreloader,
            featureToggles,
            fastTradingHandover,
            storiesV2Prefetcher,
            router,
            urlOpener,
            messageSender,
            heroVideo,
            videoFactory,
            analyticsEventHandler,
            walletLinkGate,
            walletContextActivator,
            userWalletsListRepository,
            getEligibleWalletsUseCase,
            onboardedStore,
        )
        userWallets.value = listOf(mockk(), mockk())
        every { userWalletsListRepository.userWallets } returns userWallets
        every { getEligibleWalletsUseCase.isEligible(any()) } returns true
        coEvery { getEligibleWalletsUseCase() } answers {
            userWallets.value.orEmpty().filter(getEligibleWalletsUseCase::isEligible)
        }
        coEvery { walletLinkGate.ensureLinked(any()) } returns true
        every { videoFactory.create(any(), any(), any(), any(), any()) } returns heroVideo
        every { featureToggles.isPolymarketFastOrdersEnabled } returns false
        every { featureToggles.isPolymarketPhaseTwoEnabled } returns false
        allowsNewAccount(PolymarketNewAccountAllowance.ALLOWED)
        storyWasSeen()
        coEvery { getStoryContentUseCase.invokeSync(id = any(), refresh = any()) } returns null.right()
    }

    @Test
    fun `GIVEN resolution fails WHEN model created THEN a snackbar is sent AND nothing is navigated`() =
        runTest {
            // Arrange
            gateFails(PolymarketOnboardingError.Network)

            // Act
            val model = createModel(testScope = this)
            advanceUntilIdle()

            // Assert
            assertThat(model.welcome().isInProgress).isFalse()
            verify(exactly = 1) {
                messageSender.send(SnackbarMessage(resourceReference(R.string.common_something_went_wrong)))
            }
            verify(exactly = 0) { router.replaceAll(routes = anyVararg(), onComplete = any()) }
            verify(exactly = 0) { router.push(route = any(), onComplete = any()) }
            model.onDestroy()
        }

    @Test
    fun `GIVEN entry is Onboarded WHEN model created THEN the feed is opened`() = runTest {
        // Arrange
        gateResolves(PolymarketEntry.Onboarded)

        // Act
        val model = createModel(testScope = this)
        advanceUntilIdle()

        // Assert
        verify(exactly = 1) {
            router.replaceAll(
                routes = arrayOf(
                    PolymarketRoute.Main(userWalletId = userWalletId),
                ),
                onComplete = any(),
            )
        }
        model.onDestroy()
    }

    @Test
    fun `GIVEN entry is Onboard WHEN model created THEN the Welcome screen is idle AND nothing is navigated`() =
        runTest {
            // Arrange
            gateResolves(PolymarketEntry.Onboard(status = PolymarketWalletStatus.NOT_CREATED))

            // Act
            val model = createModel(testScope = this)
            advanceUntilIdle()

            // Assert
            val state = model.welcome()
            assertThat(state.isInProgress).isFalse()
            assertThat(state.isRegionRestrictionsShown).isFalse()
            verify(exactly = 0) { router.replaceAll(routes = anyVararg(), onComplete = any()) }
            model.onDestroy()
        }

    @Test
    fun `GIVEN the gate failed to resolve WHEN start is tapped THEN the run decides`() = runTest {
        // Arrange
        gateFails(PolymarketOnboardingError.Network)
        every { runOnboardingUseCase(userWalletId) } returns flowOf(PolymarketOnboardingProgress.Ready(isNewAccount = true))
        val model = createModel(testScope = this)
        advanceUntilIdle()

        // Act
        model.welcome().onActionClick()
        advanceUntilIdle()

        // Assert
        verify(exactly = 1) { runOnboardingUseCase(userWalletId) }
        verify(exactly = 1) {
            router.replaceAll(
                routes = arrayOf(
                    PolymarketRoute.Main(userWalletId = userWalletId),
                ),
                onComplete = any(),
            )
        }
        model.onDestroy()
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class GateAsksForNothing {

        @Test
        fun `GIVEN the key is not derived here WHEN the gate opens THEN nothing is derived AND the button is idle`() =
            runTest {
                // Arrange
                gateResolves(PolymarketEntry.Undetermined)

                // Act
                val model = createModel(testScope = this)
                advanceUntilIdle()

                // Assert
                val state = model.welcome()
                assertThat(state.isInProgress).isFalse()
                assertThat(state.isRegionRestrictionsShown).isFalse()
                assertThat(state.actionButtonText)
                    .isEqualTo(resourceReference(R.string.prediction_onboarding_start_button))
                coVerify(exactly = 0) { resolvePolymarketEntryInteractor(userWalletId) }
                verify(exactly = 0) { router.replaceAll(routes = anyVararg(), onComplete = any()) }
                model.onDestroy()
            }

        @Test
        fun `GIVEN an undetermined entry WHEN start is pressed THEN the run is launched`() = runTest {
            // Arrange
            gateResolves(PolymarketEntry.Undetermined)
            every { runOnboardingUseCase(userWalletId) } returns flowOf(PolymarketOnboardingProgress.AwaitingSignature)
            val model = createModel(testScope = this)
            advanceUntilIdle()

            // Act
            model.welcome().onActionClick()
            advanceUntilIdle()

            // Assert
            verify(exactly = 1) { runOnboardingUseCase(userWalletId) }
            model.onDestroy()
        }

        @Test
        fun `GIVEN start is pressed WHEN the card tap is cancelled THEN the button returns to idle AND nothing is reported`() =
            runTest {
                // Arrange
                gateResolves(PolymarketEntry.Undetermined)
                every { runOnboardingUseCase(userWalletId) } returns flowOf(
                    PolymarketOnboardingProgress.Failed(
                        error = PolymarketOnboardingError.Signing(PolymarketSigningError.UserCancelled),
                        isRetryable = true,
                    ),
                )
                val model = createModel(testScope = this)
                advanceUntilIdle()

                // Act
                model.welcome().onActionClick()
                advanceUntilIdle()

                // Assert
                val state = model.welcome()
                assertThat(state.isInProgress).isFalse()
                assertThat(state.isRegionRestrictionsShown).isFalse()
                verify(exactly = 0) { messageSender.send(any()) }
                verify(exactly = 1) { runOnboardingUseCase(userWalletId) }
                model.onDestroy()
            }

        @Test
        fun `GIVEN the region allows a new account WHEN start is tapped THEN the run starts without a second read`() =
            runTest {
                // Arrange
                gateResolves(PolymarketEntry.Onboard(status = PolymarketWalletStatus.NOT_CREATED))
                every { runOnboardingUseCase(userWalletId) } returns flowOf(PolymarketOnboardingProgress.AwaitingSignature)
                val model = createModel(testScope = this)
                advanceUntilIdle()

                // Act
                model.welcome().onActionClick()
                advanceUntilIdle()

                // Assert
                coVerify(exactly = 0) { resolvePolymarketEntryInteractor(userWalletId) }
                coVerify(exactly = 1) { resolvePolymarketEntryInteractor.withoutPrompting(userWalletId) }
                verify(exactly = 1) { runOnboardingUseCase(userWalletId) }
                model.onDestroy()
            }

        @Test
        fun `GIVEN the region refuses a new account WHEN start is pressed THEN nothing is asked of the user`() =
            runTest {
                // Arrange
                owesOnboarding()
                allowsNewAccount(PolymarketNewAccountAllowance.REGION_BLOCKED)
                val model = createModel(testScope = this)
                advanceUntilIdle()

                // Act
                model.welcome().onActionClick()
                advanceUntilIdle()

                // Assert
                val state = model.welcome()
                assertThat(state.isRegionRestrictionsShown).isTrue()
                assertThat(state.isInProgress).isFalse()
                coVerify(exactly = 0) { resolvePolymarketEntryInteractor(userWalletId) }
                verify(exactly = 0) { runOnboardingUseCase(userWalletId) }
                verify(exactly = 0) { messageSender.send(any()) }
                model.onDestroy()
            }

        @Test
        fun `GIVEN the region cannot be read WHEN start is pressed THEN a retry dialog is shown AND no sheet`() =
            runTest {
                // Arrange
                owesOnboarding()
                allowsNewAccount(PolymarketNewAccountAllowance.UNDETERMINED)
                val model = createModel(testScope = this)
                advanceUntilIdle()

                // Act
                model.welcome().onActionClick()
                advanceUntilIdle()

                // Assert
                val state = model.welcome()
                assertThat(state.isRegionRestrictionsShown).isFalse()
                assertThat(state.isInProgress).isFalse()
                coVerify(exactly = 0) { resolvePolymarketEntryInteractor(userWalletId) }
                val dialog = sentDialog()
                assertThat(dialog.title).isEqualTo(resourceReference(R.string.common_something_went_wrong))
                assertThat(dialog.message)
                    .isEqualTo(resourceReference(R.string.prediction_onboarding_error_region_unknown))
                assertThat(dialog.firstAction.title).isEqualTo(resourceReference(R.string.alert_button_try_again))
                assertThat(dialog.secondAction?.title).isEqualTo(resourceReference(R.string.common_cancel))
                model.onDestroy()
            }

        @Test
        fun `GIVEN the region sheet is shown WHEN it is dismissed THEN it closes AND nothing is navigated`() =
            runTest {
                // Arrange
                owesOnboarding()
                allowsNewAccount(PolymarketNewAccountAllowance.REGION_BLOCKED)
                val model = createModel(testScope = this)
                advanceUntilIdle()
                model.welcome().onActionClick()
                advanceUntilIdle()

                // Act
                model.welcome().onRegionRestrictionsDismiss()
                advanceUntilIdle()

                // Assert
                assertThat(model.welcome().isRegionRestrictionsShown).isFalse()
                verify(exactly = 0) { router.replaceAll(routes = anyVararg(), onComplete = any()) }
                model.onDestroy()
            }
    }

    @Test
    fun `GIVEN entry owes onboarding WHEN start clicked THEN run is launched`() = runTest {
        // Arrange
        owesOnboarding()
        every { runOnboardingUseCase(userWalletId) } returns flowOf(PolymarketOnboardingProgress.AwaitingSignature)
        val model = createModel(testScope = this)
        advanceUntilIdle()

        // Act
        model.welcome().onActionClick()
        advanceUntilIdle()

        // Assert
        verify(exactly = 1) { runOnboardingUseCase(userWalletId) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN no account yet WHEN the entry resolves THEN the button invites the user to start`() = runTest {
        // Arrange
        gateResolves(PolymarketEntry.Onboard(status = PolymarketWalletStatus.NOT_CREATED))

        // Act
        val model = createModel(testScope = this)
        advanceUntilIdle()

        // Assert
        assertThat(model.welcome().actionButtonText)
            .isEqualTo(resourceReference(R.string.prediction_onboarding_start_button))
        model.onDestroy()
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class ProgressMapping {

        private fun provideTestModels() = listOf(
            ProgressModel(progress = PolymarketOnboardingProgress.AwaitingSignature, expectedIsInProgress = true),
            ProgressModel(
                progress = PolymarketOnboardingProgress.Working(PolymarketWalletStatus.DEPLOYMENT_IN_PROGRESS),
                expectedIsInProgress = true,
            ),
            ProgressModel(
                progress = PolymarketOnboardingProgress.Failed(
                    error = PolymarketOnboardingError.Network,
                    isRetryable = true,
                ),
                expectedIsInProgress = false,
            ),
            ProgressModel(
                progress = PolymarketOnboardingProgress.Failed(
                    error = PolymarketOnboardingError.AddressMismatch(expected = "0xA", actual = "0xB"),
                    isRetryable = false,
                ),
                expectedIsInProgress = false,
            ),
        )

        @ParameterizedTest
        @ProvideTestModels
        fun progressMapping(model: ProgressModel) = runTest {
            // Arrange
            owesOnboarding()
            every { runOnboardingUseCase(userWalletId) } returns flowOf(model.progress)
            val subject = createModel(testScope = this)
            advanceUntilIdle()
            val idleState = subject.welcome()

            // Act
            idleState.onActionClick()
            advanceUntilIdle()

            // Assert
            assertThat(subject.uiState.value).isEqualTo(idleState.copy(isInProgress = model.expectedIsInProgress))
            subject.onDestroy()
        }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class ResumeLabel {

        private fun provideTestModels() = listOf(
            ResumeLabelModel(status = PolymarketWalletStatus.DEPLOYMENT_IN_PROGRESS),
            ResumeLabelModel(status = PolymarketWalletStatus.DEPLOYED),
            ResumeLabelModel(status = PolymarketWalletStatus.DEPLOYMENT_FAILED),
            ResumeLabelModel(status = PolymarketWalletStatus.APPROVALS_IN_PROGRESS),
            ResumeLabelModel(status = PolymarketWalletStatus.APPROVALS_FAILED),
            ResumeLabelModel(status = PolymarketWalletStatus.UNKNOWN),
        )

        @ParameterizedTest
        @ProvideTestModels
        fun resumeLabel(model: ResumeLabelModel) = runTest {
            // Arrange
            gateResolves(PolymarketEntry.Onboard(status = model.status))

            // Act
            val subject = createModel(testScope = this)
            advanceUntilIdle()

            // Assert
            assertThat(subject.welcome().actionButtonText)
                .isEqualTo(resourceReference(R.string.common_continue))
            subject.onDestroy()
        }
    }

    @Test
    fun `GIVEN the prefetch is in flight WHEN run reports ready THEN the story waits for it`() = runTest {
        // Arrange
        owesOnboarding()
        val release = storyArrivesOnRelease()
        every { runOnboardingUseCase(userWalletId) } returns flowOf(PolymarketOnboardingProgress.Ready(isNewAccount = true))
        val model = createModel(testScope = this)
        advanceUntilIdle()

        // Act
        model.welcome().onActionClick()
        runCurrent()
        release.complete(Unit)
        advanceUntilIdle()

        // Assert
        verify(exactly = 1) {
            router.push(StoriesFeatureEntry(storyId = STORY_ID, screenSource = STORY_SOURCE))
        }
        model.onDestroy()
    }

    @Test
    fun `GIVEN the prefetch found nothing WHEN run reports ready THEN the content is fetched again`() = runTest {
        // Arrange
        owesOnboarding()
        storyIsUnseen()
        every { runOnboardingUseCase(userWalletId) } returns flowOf(PolymarketOnboardingProgress.Ready(isNewAccount = true))
        val model = createModel(testScope = this)
        advanceUntilIdle()

        // Act
        model.welcome().onActionClick()
        advanceUntilIdle()

        // Assert
        coVerify(exactly = 2) { getStoryContentUseCase.invokeSync(id = STORY_ID, refresh = true) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN entry is Reconnect WHEN model created THEN the story content is not prefetched`() = runTest {
        // Arrange
        gateResolves(PolymarketEntry.Reconnect)

        // Act
        val model = createModel(testScope = this)
        advanceUntilIdle()

        // Assert
        coVerify(exactly = 0) { getStoryContentUseCase.invokeSync(id = any(), refresh = any()) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN entry is Onboarded WHEN model created THEN the story content is not prefetched`() = runTest {
        // Arrange
        gateResolves(PolymarketEntry.Onboarded)

        // Act
        val model = createModel(testScope = this)
        advanceUntilIdle()

        // Assert
        coVerify(exactly = 0) { getStoryContentUseCase.invokeSync(id = any(), refresh = any()) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN the story is unseen WHEN run reports ready THEN the story is shown over the feed`() = runTest {
        // Arrange
        owesOnboarding()
        storyIsUnseen()
        every { runOnboardingUseCase(userWalletId) } returns flowOf(PolymarketOnboardingProgress.Ready(isNewAccount = true))
        val model = createModel(testScope = this)
        advanceUntilIdle()

        // Act
        model.welcome().onActionClick()
        advanceUntilIdle()

        // Assert
        verify(exactly = 1) {
            router.push(StoriesFeatureEntry(storyId = STORY_ID, screenSource = STORY_SOURCE))
        }
        verify(exactly = 1) { router.replaceAll(PolymarketRoute.Main(userWalletId = userWalletId)) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN the story was seen WHEN run reports ready THEN only the feed is opened`() = runTest {
        // Arrange
        owesOnboarding()
        storyWasSeen()
        every { runOnboardingUseCase(userWalletId) } returns flowOf(PolymarketOnboardingProgress.Ready(isNewAccount = true))
        val model = createModel(testScope = this)
        advanceUntilIdle()

        // Act
        model.welcome().onActionClick()
        advanceUntilIdle()

        // Assert
        verify(exactly = 0) { router.push(route = any(), onComplete = any()) }
        verify(exactly = 1) { router.replaceAll(PolymarketRoute.Main(userWalletId = userWalletId)) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN the story is unseen WHEN run reports a new account THEN account created toast is sent`() = runTest {
        // Arrange
        owesOnboarding()
        storyIsUnseen()
        every { runOnboardingUseCase(userWalletId) } returns flowOf(
            PolymarketOnboardingProgress.Ready(isNewAccount = true),
        )
        val model = createModel(testScope = this)
        advanceUntilIdle()

        // Act
        model.welcome().onActionClick()
        advanceUntilIdle()

        // Assert
        verify(exactly = 1) { messageSender.send(ACCOUNT_CREATED_TOAST) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN the story was seen WHEN run reports a new account THEN account created toast is sent`() = runTest {
        // Arrange
        owesOnboarding()
        storyWasSeen()
        every { runOnboardingUseCase(userWalletId) } returns flowOf(
            PolymarketOnboardingProgress.Ready(isNewAccount = true),
        )
        val model = createModel(testScope = this)
        advanceUntilIdle()

        // Act
        model.welcome().onActionClick()
        advanceUntilIdle()

        // Assert
        verify(exactly = 1) { messageSender.send(ACCOUNT_CREATED_TOAST) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN an account that existed before WHEN run reports ready THEN nothing is sent`() = runTest {
        // Arrange
        owesOnboarding()
        every { runOnboardingUseCase(userWalletId) } returns flowOf(
            PolymarketOnboardingProgress.Ready(isNewAccount = false),
        )
        val model = createModel(testScope = this)
        advanceUntilIdle()

        // Act
        model.welcome().onActionClick()
        advanceUntilIdle()

        // Assert
        verify(exactly = 0) { messageSender.send(any()) }
        verify(exactly = 1) { router.replaceAll(PolymarketRoute.Main(userWalletId = userWalletId)) }
        model.onDestroy()
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class ExistingAccountStories {

        private fun provideTestModels() = listOf(
            PolymarketEntry.Reconnect,
            PolymarketEntry.Undetermined,
            PolymarketEntry.Onboard(status = PolymarketWalletStatus.APPROVALS_IN_PROGRESS),
            PolymarketEntry.Onboard(status = PolymarketWalletStatus.DEPLOYED),
        )

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN unseen stories WHEN the run restores a ready account THEN only the feed opens`(
            entry: PolymarketEntry,
        ) = runTest {
            // Arrange
            gateResolves(entry)
            storyIsUnseen()
            coEvery { getStoryContentUseCase.invokeSync(id = STORY_ID, refresh = true) } returns STORY_CONTENT.right()
            every { runOnboardingUseCase(userWalletId) } returns flowOf(
                PolymarketOnboardingProgress.Ready(isNewAccount = false),
            )
            val model = createModel(testScope = this)
            advanceUntilIdle()

            // Act
            (model.uiState.value as PolymarketOnboardingUM.Action).onActionClick()
            advanceUntilIdle()

            // Assert
            verify(exactly = 0) { router.push(route = any(), onComplete = any()) }
            verify(exactly = 1) { router.replaceAll(PolymarketRoute.Main(userWalletId = userWalletId)) }
            coVerify(exactly = 0) { shouldShowStoriesInteractor.invokeSync(STORY_ID) }
            model.onDestroy()
        }

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN stories are still loading WHEN the run restores a ready account THEN the feed opens immediately`(
            entry: PolymarketEntry,
        ) = runTest {
            // Arrange
            gateResolves(entry)
            storyIsUnseen()
            coEvery { getStoryContentUseCase.invokeSync(id = STORY_ID, refresh = true) } coAnswers {
                awaitCancellation()
            }
            every { runOnboardingUseCase(userWalletId) } returns flowOf(
                PolymarketOnboardingProgress.Ready(isNewAccount = false),
            )
            val model = createModel(testScope = this)
            runCurrent()

            // Act
            (model.uiState.value as PolymarketOnboardingUM.Action).onActionClick()
            runCurrent()

            // Assert
            verify(exactly = 0) { router.push(route = any(), onComplete = any()) }
            verify(exactly = 1) { router.replaceAll(PolymarketRoute.Main(userWalletId = userWalletId)) }
            model.onDestroy()
        }
    }

    @Test
    fun `GIVEN unfinished approvals WHEN the run completes onboarding THEN unseen stories are shown`() = runTest {
        // Arrange
        gateResolves(PolymarketEntry.Onboard(status = PolymarketWalletStatus.APPROVALS_IN_PROGRESS))
        storyIsUnseen()
        every { runOnboardingUseCase(userWalletId) } returns flowOf(
            PolymarketOnboardingProgress.Ready(isNewAccount = true),
        )
        val model = createModel(testScope = this)
        advanceUntilIdle()

        // Act
        model.welcome().onActionClick()
        advanceUntilIdle()

        // Assert
        verify(exactly = 1) {
            router.push(StoriesFeatureEntry(storyId = STORY_ID, screenSource = STORY_SOURCE))
        }
        verify(exactly = 1) { router.replaceAll(PolymarketRoute.Main(userWalletId = userWalletId)) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN entry is Onboarded WHEN model created THEN no story is shown`() = runTest {
        // Arrange
        gateResolves(PolymarketEntry.Onboarded)
        storyIsUnseen()

        // Act
        val model = createModel(testScope = this)
        advanceUntilIdle()

        // Assert
        verify(exactly = 0) { router.push(route = any(), onComplete = any()) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN the story content never arrives WHEN run reports ready THEN the feed opens without it`() = runTest {
        // Arrange
        owesOnboarding()
        storyIsUnseen()
        coEvery { getStoryContentUseCase.invokeSync(id = STORY_ID, refresh = true) } coAnswers { awaitCancellation() }
        every { runOnboardingUseCase(userWalletId) } returns flowOf(PolymarketOnboardingProgress.Ready(isNewAccount = true))
        val model = createModel(testScope = this)
        advanceUntilIdle()

        // Act
        model.welcome().onActionClick()
        advanceUntilIdle()

        // Assert
        verify(exactly = 0) { router.push(route = any(), onComplete = any()) }
        verify(exactly = 1) { router.replaceAll(PolymarketRoute.Main(userWalletId = userWalletId)) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN the story content arrives WHEN model created THEN its slide images are preloaded`() = runTest {
        // Arrange
        owesOnboarding()
        coEvery { getStoryContentUseCase.invokeSync(id = STORY_ID, refresh = true) } returns STORY_CONTENT.right()

        // Act
        val model = createModel(testScope = this)
        advanceUntilIdle()

        // Assert
        verify(exactly = 1) { imagePreloader.preload("https://host/first.webp") }
        verify(exactly = 1) { imagePreloader.preload("https://host/second.webp") }
        model.onDestroy()
    }

    @Test
    fun `GIVEN the gate is opened WHEN model created THEN the story content is refreshed`() = runTest {
        // Arrange
        owesOnboarding()

        // Act
        val model = createModel(testScope = this)
        advanceUntilIdle()

        // Assert
        coVerify(exactly = 1) { getStoryContentUseCase.invokeSync(id = STORY_ID, refresh = true) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN run reports ready WHEN collected THEN opens the feed in trading mode`() = runTest {
        // Arrange
        owesOnboarding()
        every { runOnboardingUseCase(userWalletId) } returns flowOf(PolymarketOnboardingProgress.Ready(isNewAccount = true))
        val model = createModel(testScope = this)
        advanceUntilIdle()

        // Act
        model.welcome().onActionClick()
        advanceUntilIdle()

        // Assert
        verify(exactly = 1) {
            router.replaceAll(
                PolymarketRoute.Main(userWalletId = userWalletId),
            )
        }
        model.onDestroy()
    }

    @Test
    fun `GIVEN the run failed WHEN start is pressed again THEN a new run is started`() = runTest {
        // Arrange
        owesOnboarding()
        every { runOnboardingUseCase(userWalletId) } returns flowOf(
            PolymarketOnboardingProgress.Failed(
                error = PolymarketOnboardingError.Network,
                isRetryable = true,
            ),
        )
        val model = createModel(testScope = this)
        advanceUntilIdle()
        model.welcome().onActionClick()
        advanceUntilIdle()

        // Act
        model.welcome().onActionClick()
        advanceUntilIdle()

        // Assert
        verify(exactly = 2) { runOnboardingUseCase(userWalletId) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN start is tapped WHEN the run has not emitted yet THEN the button already spins`() = runTest {
        // Arrange
        owesOnboarding()
        every { runOnboardingUseCase(userWalletId) } returns emptyFlow()
        val model = createModel(testScope = this)
        advanceUntilIdle()

        // Act
        model.welcome().onActionClick()

        // Assert
        assertThat(model.welcome().isInProgress).isTrue()
        advanceUntilIdle()
        model.onDestroy()
    }

    @Test
    fun `GIVEN a run is in flight WHEN start is tapped again THEN the second tap is ignored`() = runTest {
        // Arrange
        owesOnboarding()
        every { runOnboardingUseCase(userWalletId) } returns flow {
            emit(PolymarketOnboardingProgress.AwaitingSignature)
            awaitCancellation()
        }
        val model = createModel(testScope = this)
        advanceUntilIdle()
        model.welcome().onActionClick()
        advanceUntilIdle()

        // Act
        model.welcome().onActionClick()
        advanceUntilIdle()

        // Assert
        verify(exactly = 1) { runOnboardingUseCase(userWalletId) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN the welcome screen WHEN the Polymarket terms are tapped THEN the terms page is opened`() =
        runTest {
            // Arrange
            gateResolves(PolymarketEntry.Onboard(status = PolymarketWalletStatus.NOT_CREATED))
            val model = createModel(testScope = this)
            advanceUntilIdle()

            // Act
            model.welcome().onPolymarketTermsClick()

            // Assert
            verify(exactly = 1) { urlOpener.openUrl("https://polymarket.com/tos") }
            model.onDestroy()
        }

    @Test
    fun `GIVEN the welcome screen WHEN the Tangem terms are tapped THEN the terms page is opened`() = runTest {
        // Arrange
        gateResolves(PolymarketEntry.Onboard(status = PolymarketWalletStatus.NOT_CREATED))
        val model = createModel(testScope = this)
        advanceUntilIdle()

        // Act
        model.welcome().onTangemTermsClick()

        // Assert
        verify(exactly = 1) { urlOpener.openUrl("https://tangem.com/tangem_tos.html") }
        model.onDestroy()
    }

    @Test
    fun `GIVEN the gate is open WHEN close is tapped THEN the gate is popped`() = runTest {
        // Arrange
        gateResolves(PolymarketEntry.Onboard(status = PolymarketWalletStatus.NOT_CREATED))
        val model = createModel(testScope = this)
        advanceUntilIdle()

        // Act
        model.onCloseClick()

        // Assert
        verify(exactly = 1) { router.pop(onComplete = any()) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN the entry is still resolving WHEN the gate opens THEN the Welcome screen is not shown yet`() =
        runTest {
            // Arrange
            coEvery { resolvePolymarketEntryInteractor.withoutPrompting(userWalletId) } coAnswers {
                delay(RESOLUTION_DELAY_MILLIS)
                PolymarketEntry.Onboard(status = PolymarketWalletStatus.NOT_CREATED).right()
            }

            // Act
            val model = createModel(testScope = this)
            runCurrent()

            // Assert
            assertThat(model.uiState.value).isEqualTo(PolymarketOnboardingUM.Resolving)
            advanceUntilIdle()
            model.onDestroy()
        }

    @Test
    fun `GIVEN a wallet already onboarded WHEN the gate opens THEN the Welcome screen never appears`() = runTest {
        // Arrange
        gateResolves(PolymarketEntry.Onboarded)
        val model = createModel(testScope = this)

        // Act
        model.uiState.test {
            // Assert
            assertThat(awaitItem()).isEqualTo(PolymarketOnboardingUM.Resolving)
            advanceUntilIdle()
            expectNoEvents()
        }
        model.onDestroy()
    }


    @Test
    fun `GIVEN the run fails WHEN collected THEN the button returns to idle AND the failure is reported`() = runTest {
        // Arrange
        owesOnboarding()
        every { runOnboardingUseCase(userWalletId) } returns flowOf(
            PolymarketOnboardingProgress.Failed(error = PolymarketOnboardingError.Network, isRetryable = true),
        )
        val model = createModel(testScope = this)
        advanceUntilIdle()

        // Act
        model.welcome().onActionClick()
        advanceUntilIdle()

        // Assert
        assertThat(model.welcome().isInProgress).isFalse()
        val dialog = sentDialog()
        assertThat(dialog.title).isEqualTo(resourceReference(R.string.common_something_went_wrong))
        assertThat(dialog.message).isEqualTo(resourceReference(R.string.common_unknown_error))
        model.onDestroy()
    }

    /**
     * The use case reports cancellation as a failure, and the snackbar is global — a gate the user has left
     * would otherwise report itself on whatever screen they moved to.
     */
    @Test
    fun `GIVEN the gate is destroyed WHEN the in-flight resolution fails THEN nothing is reported`() = runTest {
        // Arrange
        coEvery { resolvePolymarketEntryInteractor.withoutPrompting(userWalletId) } coAnswers {
            runCatching { delay(RESOLUTION_DELAY_MILLIS) }
            PolymarketOnboardingError.Network.left()
        }
        val model = createModel(testScope = this)
        runCurrent()

        // Act
        model.onDestroy()
        advanceUntilIdle()

        // Assert
        verify(exactly = 0) { messageSender.send(any()) }
    }

    @Test
    fun `GIVEN the gate is destroyed WHEN the in-flight run fails THEN nothing is reported`() = runTest {
        // Arrange
        gateResolves(PolymarketEntry.Undetermined)
        every { runOnboardingUseCase(userWalletId) } returns flow {
            delay(RESOLUTION_DELAY_MILLIS)
            emit(
                PolymarketOnboardingProgress.Failed(
                    error = PolymarketOnboardingError.Signing(PolymarketSigningError.UserCancelled),
                    isRetryable = true,
                ),
            )
        }
        val model = createModel(testScope = this)
        advanceUntilIdle()
        model.welcome().onActionClick()
        runCurrent()

        // Act
        model.onDestroy()
        advanceUntilIdle()

        // Assert
        verify(exactly = 0) { messageSender.send(any()) }
    }

    internal data class ProgressModel(
        val progress: PolymarketOnboardingProgress,
        val expectedIsInProgress: Boolean,
    )

    internal data class ResumeLabelModel(val status: PolymarketWalletStatus)

    @Test
    fun `GIVEN entry is Reconnect WHEN model created THEN the Reconnect screen is idle AND nothing is navigated`() =
        runTest {
            // Arrange
            gateResolves(PolymarketEntry.Reconnect)

            // Act
            val model = createModel(testScope = this)
            advanceUntilIdle()

            // Assert
            assertThat(model.reconnect().isInProgress).isFalse()
            verify(exactly = 0) { router.replaceAll(routes = anyVararg(), onComplete = any()) }
            model.onDestroy()
        }

    @Test
    fun `GIVEN the Reconnect screen WHEN the action is tapped THEN the same onboarding run is started`() = runTest {
        // Arrange
        gateResolves(PolymarketEntry.Reconnect)
        every { runOnboardingUseCase(userWalletId) } returns emptyFlow()
        val model = createModel(testScope = this)
        advanceUntilIdle()

        // Act
        model.reconnect().onActionClick()

        // Assert
        assertThat(model.reconnect().isInProgress).isTrue()
        advanceUntilIdle()
        verify(exactly = 1) { runOnboardingUseCase(userWalletId) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN the Reconnect screen WHEN the run fails THEN the button goes idle again`() = runTest {
        // Arrange
        gateResolves(PolymarketEntry.Reconnect)
        every { runOnboardingUseCase(userWalletId) } returns flowOf(
            PolymarketOnboardingProgress.Failed(error = PolymarketOnboardingError.Network, isRetryable = true),
        )
        val model = createModel(testScope = this)
        advanceUntilIdle()

        // Act
        model.reconnect().onActionClick()
        advanceUntilIdle()

        // Assert
        assertThat(model.reconnect().isInProgress).isFalse()
        model.onDestroy()
    }

    @Test
    fun `GIVEN the Reconnect screen WHEN the region refuses THEN the button goes idle AND the restriction is shown`() =
        runTest {
            // Arrange
            gateResolves(PolymarketEntry.Reconnect)
            allowsNewAccount(PolymarketNewAccountAllowance.REGION_BLOCKED)
            val model = createModel(testScope = this)
            advanceUntilIdle()

            // Act
            model.reconnect().onActionClick()
            advanceUntilIdle()

            // Assert
            assertThat(model.reconnect().isInProgress).isFalse()
            val dialog = sentDialog()
            assertThat(dialog.title).isEqualTo(resourceReference(R.string.prediction_region_restrictions_title))
            assertThat(dialog.message).isEqualTo(resourceReference(R.string.prediction_region_restrictions_subtitle))
            verify(exactly = 0) { runOnboardingUseCase(userWalletId) }
            model.onDestroy()
        }

    @Test
    fun `GIVEN the run fails for good WHEN collected THEN an OK dialog explains why`() = runTest {
        // Arrange
        owesOnboarding()
        every { runOnboardingUseCase(userWalletId) } returns flowOf(
            PolymarketOnboardingProgress.Failed(
                error = PolymarketOnboardingError.AddressMismatch(expected = "0xA", actual = "0xB"),
                isRetryable = false,
            ),
        )
        val model = createModel(testScope = this)
        advanceUntilIdle()

        // Act
        model.welcome().onActionClick()
        advanceUntilIdle()

        // Assert
        val dialog = sentDialog()
        assertThat(dialog.title).isNull()
        assertThat(dialog.message).isEqualTo(resourceReference(R.string.prediction_onboarding_error_address_mismatch))
        assertThat(dialog.firstAction.title).isEqualTo(resourceReference(R.string.common_ok))
        assertThat(dialog.secondAction).isNull()
        model.onDestroy()
    }

    @Test
    fun `GIVEN a retry dialog WHEN try again is tapped THEN the run starts again`() = runTest {
        // Arrange
        owesOnboarding()
        every { runOnboardingUseCase(userWalletId) } returns flowOf(
            PolymarketOnboardingProgress.Failed(error = PolymarketOnboardingError.Network, isRetryable = true),
        )
        val model = createModel(testScope = this)
        advanceUntilIdle()
        model.welcome().onActionClick()
        advanceUntilIdle()

        // Act
        sentDialog().firstAction.onClick()
        advanceUntilIdle()

        // Assert
        verify(exactly = 2) { runOnboardingUseCase(userWalletId) }
        model.onDestroy()
    }

    private fun sentDialog(): DialogMessage {
        val sent = slot<UiMessage>()
        verify(exactly = 1) { messageSender.send(capture(sent)) }
        return sent.captured as DialogMessage
    }

    private fun PolymarketOnboardingModel.welcome(): PolymarketOnboardingUM.Welcome =
        uiState.value as PolymarketOnboardingUM.Welcome

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class RemoteStory {

        @BeforeEach
        fun setUp() {
            every { featureToggles.isPolymarketPhaseTwoEnabled } returns true
            coEvery { shouldShowStoriesInteractor.neverToShow(STORY_ID) } just Runs
            coEvery { shouldShowStoriesInteractor.isNotShownYet(STORY_ID) } returns true
            owesOnboarding()
            every { runOnboardingUseCase(userWalletId) } returns
                flowOf(PolymarketOnboardingProgress.Ready(isNewAccount = true))
        }

        @ParameterizedTest
        @ValueSource(booleans = [true, false])
        fun `GIVEN the remote story is ready WHEN run reports ready THEN it is shown instead of the legacy one`(
            isLegacyStoryAvailable: Boolean,
        ) = runTest {
            // Arrange
            if (isLegacyStoryAvailable) storyIsUnseen() else storyWasSeen()
            coEvery { storiesV2Prefetcher.awaitPrefetch(StoryV2Type.PREDICTIONS_ONBOARDING) } returns true
            val model = createModel(testScope = this)
            advanceUntilIdle()

            // Act
            model.welcome().onActionClick()
            advanceUntilIdle()

            // Assert
            coVerifyOrder {
                shouldShowStoriesInteractor.neverToShow(STORY_ID)
                router.replaceAll(
                    routes = arrayOf(PolymarketRoute.Main(userWalletId = userWalletId), PolymarketRoute.OnboardingStory),
                    onComplete = any(),
                )
            }
            verify(exactly = 0) { router.push(route = any(), onComplete = any()) }
            coVerify(exactly = 0) { shouldShowStoriesInteractor.invokeSync(any()) }
            model.onDestroy()
        }

        @Test
        fun `GIVEN the remote story failed to load WHEN run reports ready THEN the legacy story is shown`() = runTest {
            // Arrange
            storyIsUnseen()
            coEvery { storiesV2Prefetcher.awaitPrefetch(StoryV2Type.PREDICTIONS_ONBOARDING) } returns false
            val model = createModel(testScope = this)
            advanceUntilIdle()

            // Act
            model.welcome().onActionClick()
            advanceUntilIdle()

            // Assert
            verify(exactly = 1) {
                router.push(StoriesFeatureEntry(storyId = STORY_ID, screenSource = STORY_SOURCE))
            }
            verify(exactly = 1) { router.replaceAll(PolymarketRoute.Main(userWalletId = userWalletId)) }
            coVerify(exactly = 0) { shouldShowStoriesInteractor.neverToShow(any()) }
            model.onDestroy()
        }

        @Test
        fun `GIVEN the remote story is still loading WHEN run reports ready THEN the legacy story is shown`() =
            runTest {
                // Arrange
                storyIsUnseen()
                coEvery { storiesV2Prefetcher.awaitPrefetch(StoryV2Type.PREDICTIONS_ONBOARDING) } coAnswers {
                    awaitCancellation()
                }
                val model = createModel(testScope = this)
                advanceUntilIdle()

                // Act
                model.welcome().onActionClick()
                advanceUntilIdle()

                // Assert
                verify(exactly = 1) {
                    router.push(StoriesFeatureEntry(storyId = STORY_ID, screenSource = STORY_SOURCE))
                }
                model.onDestroy()
            }

        @Test
        fun `GIVEN the story was seen WHEN run reports ready THEN only the feed is opened`() = runTest {
            // Arrange
            coEvery { shouldShowStoriesInteractor.isNotShownYet(STORY_ID) } returns false
            coEvery { storiesV2Prefetcher.awaitPrefetch(StoryV2Type.PREDICTIONS_ONBOARDING) } returns true
            val model = createModel(testScope = this)
            advanceUntilIdle()

            // Act
            model.welcome().onActionClick()
            advanceUntilIdle()

            // Assert
            verify(exactly = 1) { router.replaceAll(PolymarketRoute.Main(userWalletId = userWalletId)) }
            verify(exactly = 0) { router.push(route = any(), onComplete = any()) }
            coVerify(exactly = 0) { shouldShowStoriesInteractor.neverToShow(any()) }
            model.onDestroy()
        }

        @Test
        fun `GIVEN an existing account WHEN run reports ready THEN the remote story is not shown`() = runTest {
            // Arrange
            storyIsUnseen()
            coEvery { storiesV2Prefetcher.awaitPrefetch(StoryV2Type.PREDICTIONS_ONBOARDING) } returns true
            every { runOnboardingUseCase(userWalletId) } returns
                flowOf(PolymarketOnboardingProgress.Ready(isNewAccount = false))
            val model = createModel(testScope = this)
            advanceUntilIdle()

            // Act
            model.welcome().onActionClick()
            advanceUntilIdle()

            // Assert
            verify(exactly = 1) { router.replaceAll(PolymarketRoute.Main(userWalletId = userWalletId)) }
            verify(exactly = 0) { router.push(route = any(), onComplete = any()) }
            coVerify(exactly = 0) { shouldShowStoriesInteractor.neverToShow(any()) }
            model.onDestroy()
        }

        @Test
        fun `GIVEN phase two is off WHEN the gate opens THEN the remote story is not prefetched`() = runTest {
            // Arrange
            every { featureToggles.isPolymarketPhaseTwoEnabled } returns false

            // Act
            val model = createModel(testScope = this)
            advanceUntilIdle()

            // Assert
            coVerify(exactly = 0) { storiesV2Prefetcher.awaitPrefetch(any()) }
            model.onDestroy()
        }
    }

    private fun PolymarketOnboardingModel.reconnect(): PolymarketOnboardingUM.Reconnect =
        uiState.value as PolymarketOnboardingUM.Reconnect

    /** Stubs what the gate sees when it opens — the resolution that is not allowed to prompt the user. */
    private fun gateResolves(entry: PolymarketEntry) {
        coEvery { resolvePolymarketEntryInteractor.withoutPrompting(userWalletId) } returns entry.right()
    }

    private fun gateFails(error: PolymarketOnboardingError) {
        coEvery { resolvePolymarketEntryInteractor.withoutPrompting(userWalletId) } returns error.left()
    }

    private fun storyIsUnseen() {
        coEvery { shouldShowStoriesInteractor.invokeSync(STORY_ID) } returns true
    }

    private fun storyArrivesOnRelease(): CompletableDeferred<Unit> {
        val release = CompletableDeferred<Unit>()
        var delivered = false
        coEvery { getStoryContentUseCase.invokeSync(id = STORY_ID, refresh = true) } coAnswers {
            release.await()
            delivered = true
            STORY_CONTENT.right()
        }
        coEvery { shouldShowStoriesInteractor.invokeSync(STORY_ID) } answers { delivered }
        return release
    }

    private fun storyWasSeen() {
        coEvery { shouldShowStoriesInteractor.invokeSync(STORY_ID) } returns false
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class FastTrading {

        @Test
        fun `GIVEN fast orders are on WHEN Welcome is shown THEN fast trading is offered switched on`() = runTest {
            // Arrange
            every { featureToggles.isPolymarketFastOrdersEnabled } returns true
            owesOnboarding()

            // Act
            val model = createModel(testScope = this)
            advanceUntilIdle()

            // Assert
            assertThat(model.welcome().fastTrading?.isEnabled).isTrue()
            model.onDestroy()
        }

        @Test
        fun `GIVEN fast orders are off WHEN Welcome is shown THEN fast trading is not offered`() = runTest {
            // Arrange
            owesOnboarding()

            // Act
            val model = createModel(testScope = this)
            advanceUntilIdle()

            // Assert
            assertThat(model.welcome().fastTrading).isNull()
            model.onDestroy()
        }

        @Test
        fun `GIVEN Welcome with fast trading WHEN the info is tapped THEN the FAQ opens and the choice stays`() =
            runTest {
                // Arrange
                every { featureToggles.isPolymarketFastOrdersEnabled } returns true
                owesOnboarding()
                val model = createModel(testScope = this)
                advanceUntilIdle()

                // Act
                model.welcome().fastTrading?.onInfoClick?.invoke()

                // Assert
                assertThat(model.welcome().fastTrading?.isFaqShown).isTrue()
                assertThat(model.welcome().fastTrading?.isEnabled).isTrue()
                model.onDestroy()
            }

        @Test
        fun `GIVEN the FAQ is open WHEN it is dismissed THEN it closes`() = runTest {
            // Arrange
            every { featureToggles.isPolymarketFastOrdersEnabled } returns true
            owesOnboarding()
            val model = createModel(testScope = this)
            advanceUntilIdle()
            model.welcome().fastTrading?.onInfoClick?.invoke()

            // Act
            model.welcome().fastTrading?.onFaqDismiss?.invoke()

            // Assert
            assertThat(model.welcome().fastTrading?.isFaqShown).isFalse()
            model.onDestroy()
        }

        @ParameterizedTest
        @ValueSource(booleans = [true, false])
        fun `GIVEN the fast trading choice WHEN start is tapped THEN the run is asked for what is chosen`(
            isChosen: Boolean,
        ) = runTest {
            // Arrange
            every { featureToggles.isPolymarketFastOrdersEnabled } returns true
            owesOnboarding()
            every { runOnboardingUseCase(userWalletId, any()) } returns emptyFlow()
            val model = createModel(testScope = this)
            advanceUntilIdle()

            // Act
            model.welcome().fastTrading?.onToggle?.invoke(isChosen)
            model.welcome().onActionClick()
            advanceUntilIdle()

            // Assert
            assertThat(model.welcome().fastTrading?.isEnabled).isEqualTo(isChosen)
            verify(exactly = 1) { runOnboardingUseCase(userWalletId, isChosen) }
            model.onDestroy()
        }

        @Test
        fun `GIVEN a run in progress WHEN fast trading is switched off THEN the choice the run took stays`() =
            runTest {
                // Arrange
                every { featureToggles.isPolymarketFastOrdersEnabled } returns true
                owesOnboarding()
                every { runOnboardingUseCase(userWalletId, true) } returns flow {
                    emit(PolymarketOnboardingProgress.AwaitingSignature)
                    awaitCancellation()
                }
                val model = createModel(testScope = this)
                advanceUntilIdle()
                model.welcome().onActionClick()
                advanceUntilIdle()

                // Act
                model.welcome().fastTrading?.onToggle?.invoke(false)

                // Assert
                assertThat(model.welcome().fastTrading?.isEnabled).isTrue()
                model.onDestroy()
            }

        @Test
        fun `GIVEN an account to reconnect WHEN the action is tapped THEN the run is not asked for fast trading`() =
            runTest {
                // Arrange
                every { featureToggles.isPolymarketFastOrdersEnabled } returns true
                gateResolves(PolymarketEntry.Reconnect)
                every { runOnboardingUseCase(userWalletId, any()) } returns emptyFlow()
                val model = createModel(testScope = this)
                advanceUntilIdle()

                // Act
                model.reconnect().onActionClick()
                advanceUntilIdle()

                // Assert
                verify(exactly = 1) { runOnboardingUseCase(userWalletId, false) }
                model.onDestroy()
            }

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN the run is ready WHEN the feed is opened THEN what it brought for fast trading is handed over first`(
            fastTrading: PolymarketOnboardingFastTrading,
        ) = runTest {
            // Arrange
            every { featureToggles.isPolymarketFastOrdersEnabled } returns true
            owesOnboarding()
            every { runOnboardingUseCase(userWalletId, true) } returns flowOf(
                PolymarketOnboardingProgress.Ready(isNewAccount = true, fastTrading = fastTrading),
            )
            val model = createModel(testScope = this)
            advanceUntilIdle()

            // Act
            model.welcome().onActionClick()
            advanceUntilIdle()

            // Assert
            verifyOrder {
                fastTradingHandover.accept(userWalletId, fastTrading)
                router.replaceAll(PolymarketRoute.Main(userWalletId = userWalletId))
            }
            verify(exactly = 1) { fastTradingHandover.accept(any(), any()) }
            model.onDestroy()
        }

        private fun provideTestModels() = listOf(
            PolymarketOnboardingFastTrading.NotRequested,
            PolymarketOnboardingFastTrading.NotEnabled,
            PolymarketOnboardingFastTrading.Signed(SIGNED_AUTHORIZATION),
        )

        @Test
        fun `GIVEN the gate is closed during the story check WHEN the run is ready THEN fast trading is handed over`() =
            runTest {
                // Arrange
                every { featureToggles.isPolymarketFastOrdersEnabled } returns true
                owesOnboarding()
                storyArrivesOnRelease()
                val signed = PolymarketOnboardingFastTrading.Signed(SIGNED_AUTHORIZATION)
                every { runOnboardingUseCase(userWalletId, true) } returns flowOf(
                    PolymarketOnboardingProgress.Ready(isNewAccount = true, fastTrading = signed),
                )
                val model = createModel(testScope = this)
                runCurrent()

                // Act
                model.welcome().onActionClick()
                runCurrent()
                model.onDestroy()
                advanceUntilIdle()

                // Assert
                verify(exactly = 1) { fastTradingHandover.accept(userWalletId, signed) }
                verify(exactly = 0) { router.replaceAll(routes = anyVararg(), onComplete = any()) }
            }

        @Test
        fun `GIVEN the run fails WHEN it ends THEN nothing is handed over for fast trading`() = runTest {
            // Arrange
            every { featureToggles.isPolymarketFastOrdersEnabled } returns true
            owesOnboarding()
            every { runOnboardingUseCase(userWalletId, true) } returns flowOf(
                PolymarketOnboardingProgress.Failed(error = PolymarketOnboardingError.Network, isRetryable = true),
            )
            val model = createModel(testScope = this)
            advanceUntilIdle()

            // Act
            model.welcome().onActionClick()
            advanceUntilIdle()

            // Assert
            verify(exactly = 0) { fastTradingHandover.accept(any(), any()) }
            model.onDestroy()
        }
    }

    @Nested
    inner class HeroVideo {

        @Test
        fun `GIVEN the gate WHEN model created THEN the hero clip is declared at its own size`() = runTest {
            // Arrange
            gateResolves(PolymarketEntry.Undetermined)

            // Act
            createModel(testScope = this)

            // Assert
            verify(exactly = 1) {
                videoFactory.create(
                    scope = any(),
                    videoRes = PolymarketR.raw.polymarket_welcome_background,
                    frameSize = VideoFrameSize(width = 1080, height = 1632),
                    diagnosticsSubject = "Polymarket welcome video",
                    onFailed = any(),
                )
            }
        }

        @ParameterizedTest
        @ValueSource(booleans = [true, false])
        fun `GIVEN the gate WHEN the screen running state changes THEN the clip follows it`(isRunning: Boolean) =
            runTest {
                // Arrange
                gateResolves(PolymarketEntry.Undetermined)
                val model = createModel(testScope = this)

                // Act
                model.setHeroVideoRunning(isRunning = isRunning)

                // Assert
                verify(exactly = 1) { heroVideo.setRunning(isRunning = isRunning) }
            }

        @Test
        fun `GIVEN an onboarded wallet WHEN model destroyed THEN the clip is released`() = runTest {
            // Arrange
            gateResolves(PolymarketEntry.Onboarded)
            val model = createModel(testScope = this)
            advanceUntilIdle()

            // Act
            model.onDestroy()

            // Assert
            verify(exactly = 1) { heroVideo.release() }
        }
    }

    @Nested
    inner class Analytics {

        @Test
        fun `GIVEN default entry on welcome WHEN resolved THEN sends WelcomeScreenOpened with Other Source`() =
            runTest {
                // Arrange
                owesOnboarding()

                // Act
                createModel(testScope = this)
                advanceUntilIdle()

                // Assert
                verify(exactly = 1) {
                    analyticsEventHandler.send(
                        PredictionsAnalyticsEvent.WelcomeScreenOpened(source = PredictionsAnalytics.EntrySource.Other),
                    )
                }
            }

        @Test
        fun `GIVEN deeplink entry on welcome WHEN resolved THEN sends WelcomeScreenOpened with Deeplink Source`() =
            runTest {
                // Arrange
                owesOnboarding()
                val consumer = oneShotConsumer(PredictionsAnalytics.EntrySource.Deeplink)

                // Act
                createModel(testScope = this, entrySourceConsumer = consumer)
                advanceUntilIdle()

                // Assert
                verify(exactly = 1) {
                    analyticsEventHandler.send(
                        PredictionsAnalyticsEvent.WelcomeScreenOpened(
                            source = PredictionsAnalytics.EntrySource.Deeplink,
                        ),
                    )
                }
            }

        @Test
        fun `GIVEN deeplink entry on onboarded wallet WHEN resolved THEN skips welcome event and leaves source unconsumed`() =
            runTest {
                // Arrange
                gateResolves(PolymarketEntry.Onboarded)
                val consumer = oneShotConsumer(PredictionsAnalytics.EntrySource.Deeplink)

                // Act
                createModel(testScope = this, entrySourceConsumer = consumer)
                advanceUntilIdle()

                // Assert
                verify(exactly = 0) {
                    analyticsEventHandler.send(ofType(PredictionsAnalyticsEvent.WelcomeScreenOpened::class))
                }
                verify(exactly = 1) {
                    router.replaceAll(PolymarketRoute.Main(userWalletId = userWalletId), onComplete = any())
                }
                assertThat(consumer.consume()).isEqualTo(PredictionsAnalytics.EntrySource.Deeplink)
            }

        @Test
        fun `GIVEN deeplink entry on welcome WHEN onboarding succeeds THEN Main opens and next source is Onboarding`() =
            runTest {
                // Arrange
                owesOnboarding()
                val consumer = oneShotConsumer(PredictionsAnalytics.EntrySource.Deeplink)
                coEvery { runOnboardingUseCase(userWalletId, any()) } returns flowOf(
                    PolymarketOnboardingProgress.AwaitingSignature,
                    PolymarketOnboardingProgress.Working(PolymarketWalletStatus.APPROVALS_IN_PROGRESS),
                    PolymarketOnboardingProgress.Ready(isNewAccount = true),
                )
                val model = createModel(testScope = this, entrySourceConsumer = consumer)
                advanceUntilIdle()

                // Act
                (model.uiState.value as PolymarketOnboardingUM.Welcome).onActionClick()
                advanceUntilIdle()

                // Assert
                verify(exactly = 1) {
                    analyticsEventHandler.send(
                        PredictionsAnalyticsEvent.AccountSetupResult(
                            result = PredictionsAnalytics.AccountSetupResult.Success,
                            account = PredictionsAnalytics.Account.New,
                        ),
                    )
                }
                verify(exactly = 1) {
                    router.replaceAll(PolymarketRoute.Main(userWalletId = userWalletId), onComplete = any())
                }
                assertThat(consumer.consume()).isEqualTo(PredictionsAnalytics.EntrySource.Onboarding)
                assertThat(consumer.consume()).isEqualTo(PredictionsAnalytics.EntrySource.Other)
            }

        @Test
        fun `GIVEN reconnect entry WHEN resolved THEN sends WelcomeScreenOpened with Other Source`() = runTest {
            // Arrange
            gateResolves(PolymarketEntry.Reconnect)

            // Act
            createModel(testScope = this)
            advanceUntilIdle()

            // Assert
            verify(exactly = 1) {
                analyticsEventHandler.send(
                    PredictionsAnalyticsEvent.WelcomeScreenOpened(source = PredictionsAnalytics.EntrySource.Other),
                )
            }
        }

        @Test
        fun `GIVEN undetermined entry WHEN resolved THEN sends WelcomeScreenOpened with Other Source`() = runTest {
            // Arrange
            gateResolves(PolymarketEntry.Undetermined)

            // Act
            createModel(testScope = this)
            advanceUntilIdle()

            // Assert
            verify(exactly = 1) {
                analyticsEventHandler.send(
                    PredictionsAnalyticsEvent.WelcomeScreenOpened(source = PredictionsAnalytics.EntrySource.Other),
                )
            }
        }

        @Test
        fun `GIVEN resolve entry fails WHEN resolved THEN sends WelcomeScreenOpened with Other Source`() = runTest {
            // Arrange
            coEvery { resolvePolymarketEntryInteractor.withoutPrompting(userWalletId) } returns
                PolymarketOnboardingError.Network.left()

            // Act
            createModel(testScope = this)
            advanceUntilIdle()

            // Assert
            verify(exactly = 1) {
                analyticsEventHandler.send(
                    PredictionsAnalyticsEvent.WelcomeScreenOpened(source = PredictionsAnalytics.EntrySource.Other),
                )
            }
        }

        @Test
        fun `GIVEN onboarding run in progress WHEN model destroyed THEN does not send AccountSetupResult`() = runTest {
            // Arrange
            owesOnboarding()
            coEvery { runOnboardingUseCase(userWalletId, any()) } returns flow {
                emit(PolymarketOnboardingProgress.AwaitingSignature)
                awaitCancellation()
            }
            val model = createModel(testScope = this)
            advanceUntilIdle()
            (model.uiState.value as PolymarketOnboardingUM.Welcome).onActionClick()
            runCurrent()

            // Act
            model.onDestroy()
            advanceUntilIdle()

            // Assert
            verify(exactly = 0) {
                analyticsEventHandler.send(ofType(PredictionsAnalyticsEvent.AccountSetupResult::class))
            }
        }

        @Test
        fun `GIVEN region blocked WHEN start clicked THEN sends AccountSetupResult with Region Blocked`() = runTest {
            // Arrange
            owesOnboarding()
            allowsNewAccount(PolymarketNewAccountAllowance.REGION_BLOCKED)
            val model = createModel(testScope = this)
            advanceUntilIdle()

            // Act
            (model.uiState.value as PolymarketOnboardingUM.Welcome).onActionClick()
            advanceUntilIdle()

            // Assert
            verify(exactly = 1) {
                analyticsEventHandler.send(
                    PredictionsAnalyticsEvent.AccountSetupResult(
                        result = PredictionsAnalytics.AccountSetupResult.RegionBlocked,
                    ),
                )
            }
        }

        @Test
        fun `GIVEN undetermined region WHEN start clicked THEN sends AccountSetupResult with Region Unknown`() =
            runTest {
                // Arrange
                owesOnboarding()
                allowsNewAccount(PolymarketNewAccountAllowance.UNDETERMINED)
                val model = createModel(testScope = this)
                advanceUntilIdle()

                // Act
                (model.uiState.value as PolymarketOnboardingUM.Welcome).onActionClick()
                advanceUntilIdle()

                // Assert
                verify(exactly = 1) {
                    analyticsEventHandler.send(
                        PredictionsAnalyticsEvent.AccountSetupResult(
                            result = PredictionsAnalytics.AccountSetupResult.Failed,
                            errorCode = PredictionsAnalytics.AccountSetupErrorCode.RegionUnknown,
                        ),
                    )
                }
            }

        @Test
        fun `GIVEN multiple failures in one run WHEN start clicked THEN sends AccountSetupResult once`() = runTest {
            // Arrange
            owesOnboarding()
            coEvery { runOnboardingUseCase(userWalletId, any()) } returns flowOf(
                PolymarketOnboardingProgress.AwaitingSignature,
                PolymarketOnboardingProgress.Working(PolymarketWalletStatus.APPROVALS_IN_PROGRESS),
                PolymarketOnboardingProgress.Failed(
                    error = PolymarketOnboardingError.Network,
                    isRetryable = true,
                ),
                PolymarketOnboardingProgress.Failed(
                    error = PolymarketOnboardingError.Unknown,
                    isRetryable = true,
                ),
            )
            val model = createModel(testScope = this)
            advanceUntilIdle()

            // Act
            (model.uiState.value as PolymarketOnboardingUM.Welcome).onActionClick()
            advanceUntilIdle()

            // Assert
            verify(exactly = 1) {
                analyticsEventHandler.send(
                    PredictionsAnalyticsEvent.AccountSetupResult(
                        result = PredictionsAnalytics.AccountSetupResult.Failed,
                        errorCode = PredictionsAnalytics.AccountSetupErrorCode.ServerError,
                    ),
                )
            }
            verify(exactly = 1) {
                analyticsEventHandler.send(ofType(PredictionsAnalyticsEvent.AccountSetupResult::class))
            }
        }

        @Test
        fun `GIVEN run completes without terminal progress WHEN start clicked THEN sends Canceled`() = runTest {
            // Arrange
            owesOnboarding()
            coEvery { runOnboardingUseCase(userWalletId, any()) } returns flowOf(
                PolymarketOnboardingProgress.AwaitingSignature,
            )
            val model = createModel(testScope = this)
            advanceUntilIdle()

            // Act
            (model.uiState.value as PolymarketOnboardingUM.Welcome).onActionClick()
            advanceUntilIdle()

            // Assert
            verify(exactly = 1) {
                analyticsEventHandler.send(
                    PredictionsAnalyticsEvent.AccountSetupResult(
                        result = PredictionsAnalytics.AccountSetupResult.Canceled,
                    ),
                )
            }
        }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class WalletChosenOnWelcome {

        private val walletChoiceParams = PolymarketOnboardingParams(
            userWalletId = null,
            welcomeSource = AnalyticsParam.ScreensSources.AllServices,
            walletContextActivator = walletContextActivator,
        )

        @Test
        fun `GIVEN no wallet WHEN the gate opens THEN Welcome is idle AND no entry is resolved`() = runTest {
            // Act
            val model = createModel(testScope = this, params = walletChoiceParams)
            advanceUntilIdle()

            // Assert
            val state = model.welcome()
            assertThat(state.isInProgress).isFalse()
            assertThat(state.actionButtonText).isEqualTo(resourceReference(R.string.prediction_onboarding_start_button))
            coVerify(exactly = 0) { resolvePolymarketEntryInteractor.withoutPrompting(any()) }
            verify(exactly = 0) { router.replaceAll(routes = anyVararg(), onComplete = any()) }
            model.onDestroy()
        }

        @Test
        fun `GIVEN no wallet WHEN the gate opens THEN only Onboarding Screen Opened is sent with its source`() =
            runTest {
                // Act
                val model = createModel(testScope = this, params = walletChoiceParams)
                advanceUntilIdle()

                // Assert
                verify(exactly = 1) {
                    analyticsEventHandler.send(
                        PredictionsAnalyticsEvent.OnboardingScreenOpened(
                            source = AnalyticsParam.ScreensSources.AllServices,
                        ),
                    )
                }
                verify(exactly = 0) {
                    analyticsEventHandler.send(ofType(PredictionsAnalyticsEvent.WelcomeScreenOpened::class))
                }
                model.onDestroy()
            }

        @Test
        fun `GIVEN a settled wallet WHEN the gate opens THEN Onboarding Screen Opened is not sent`() = runTest {
            // Arrange
            owesOnboarding()

            // Act
            val model = createModel(testScope = this)
            advanceUntilIdle()

            // Assert
            verify(exactly = 0) {
                analyticsEventHandler.send(ofType(PredictionsAnalyticsEvent.OnboardingScreenOpened::class))
            }
            model.onDestroy()
        }

        @Test
        fun `GIVEN no wallet WHEN start is pressed THEN the wallet choice opens AND no run starts`() = runTest {
            // Arrange
            val model = createModel(testScope = this, params = walletChoiceParams)
            val sheet = FakeSlotHost(model.bottomSheetNavigation)
            advanceUntilIdle()

            // Act
            model.welcome().onActionClick()
            advanceUntilIdle()

            // Assert
            assertThat(sheet.configuration).isEqualTo(PolymarketOnboardingBottomSheetConfig.WalletChoice)
            assertThat(model.welcome().isInProgress).isFalse()
            verify(exactly = 0) { runOnboardingUseCase(any(), any()) }
            model.onDestroy()
        }

        @Test
        fun `GIVEN only an added wallet WHEN start is pressed THEN its account opens without the wallet choice`() =
            runTest {
                // Arrange
                userWallets.value = listOf(onlyWallet())
                coEvery { onboardedStore.isOnboardedSync(userWalletId) } returns true
                gateResolves(PolymarketEntry.Onboarded)
                val model = createModel(testScope = this, params = walletChoiceParams)
                val sheet = FakeSlotHost(model.bottomSheetNavigation)
                advanceUntilIdle()

                // Act
                model.welcome().onActionClick()
                advanceUntilIdle()

                // Assert
                assertThat(sheet.configuration).isNull()
                coVerifyOrder {
                    walletLinkGate.ensureLinked(userWalletId)
                    resolvePolymarketEntryInteractor.withoutPrompting(userWalletId)
                    router.replaceAll(PolymarketRoute.Main(userWalletId = userWalletId), onComplete = any())
                }
                verify(exactly = 0) { runOnboardingUseCase(any(), any()) }
                model.onDestroy()
            }

        @Test
        fun `GIVEN only a wallet without an account WHEN start is pressed THEN the account is set up without the wallet choice`() =
            runTest {
                // Arrange
                userWallets.value = listOf(onlyWallet())
                coEvery { onboardedStore.isOnboardedSync(userWalletId) } returns false
                every { runOnboardingUseCase(userWalletId, any()) } returns
                    flowOf(PolymarketOnboardingProgress.Ready(isNewAccount = false))
                val model = createModel(testScope = this, params = walletChoiceParams)
                val sheet = FakeSlotHost(model.bottomSheetNavigation)
                advanceUntilIdle()

                // Act
                model.welcome().onActionClick()
                advanceUntilIdle()

                // Assert
                assertThat(sheet.configuration).isNull()
                coVerifyOrder {
                    walletLinkGate.ensureLinked(userWalletId)
                    walletContextActivator.activateWalletContext(userWalletId)
                    runOnboardingUseCase(userWalletId, any())
                    router.replaceAll(PolymarketRoute.Main(userWalletId = userWalletId), onComplete = any())
                }
                model.onDestroy()
            }

        @Test
        fun `GIVEN no eligible wallet WHEN start is pressed THEN an error is shown AND the wallet choice does not open`() =
            runTest {
                // Arrange
                every { getEligibleWalletsUseCase.isEligible(any()) } returns false
                val model = createModel(testScope = this, params = walletChoiceParams)
                val sheet = FakeSlotHost(model.bottomSheetNavigation)
                advanceUntilIdle()

                // Act
                model.welcome().onActionClick()
                advanceUntilIdle()

                // Assert
                assertThat(sheet.configuration).isNull()
                assertThat(model.welcome().isInProgress).isFalse()
                verify(exactly = 1) {
                    messageSender.send(SnackbarMessage(resourceReference(R.string.common_something_went_wrong)))
                }
                coVerify(exactly = 0) { walletLinkGate.ensureLinked(any()) }
                model.onDestroy()
            }

        @Test
        fun `GIVEN one of several wallets is eligible WHEN start is pressed THEN the wallet choice opens`() = runTest {
            // Arrange
            val ineligibleWallet: UserWallet = mockk()
            userWallets.value = listOf(onlyWallet(), ineligibleWallet)
            every { getEligibleWalletsUseCase.isEligible(ineligibleWallet) } returns false
            val model = createModel(testScope = this, params = walletChoiceParams)
            val sheet = FakeSlotHost(model.bottomSheetNavigation)
            advanceUntilIdle()

            // Act
            model.welcome().onActionClick()
            advanceUntilIdle()

            // Assert
            assertThat(sheet.configuration).isEqualTo(PolymarketOnboardingBottomSheetConfig.WalletChoice)
            coVerify(exactly = 0) { walletLinkGate.ensureLinked(any()) }
            model.onDestroy()
        }

        /** [userWalletId] is read before the stubbing block: reading a mock's property inside one re-records it */
        private fun onlyWallet(): UserWallet {
            val id = userWalletId
            return mockk { every { walletId } returns id }
        }

        @Test
        fun `GIVEN the wallet choice is open WHEN it is dismissed THEN it closes AND the feature stays on Welcome`() =
            runTest {
                // Arrange
                val model = createModel(testScope = this, params = walletChoiceParams)
                val sheet = FakeSlotHost(model.bottomSheetNavigation)
                advanceUntilIdle()
                model.welcome().onActionClick()
                advanceUntilIdle()

                // Act
                model.onWalletChoiceDismiss()
                advanceUntilIdle()

                // Assert
                assertThat(sheet.configuration).isNull()
                assertThat(model.welcome().isInProgress).isFalse()
                verify(exactly = 0) { router.pop(onComplete = any()) }
                verify(exactly = 0) { router.replaceAll(routes = anyVararg(), onComplete = any()) }
                model.onDestroy()
            }

        @Test
        fun `GIVEN an added wallet WHEN it is chosen THEN it is linked AND its account opens without a run`() =
            runTest {
                // Arrange
                gateResolves(PolymarketEntry.Onboarded)
                val model = createModel(testScope = this, params = walletChoiceParams)
                advanceUntilIdle()
                model.welcome().onActionClick()

                // Act
                model.onWalletChosen(userWalletId = userWalletId, isAdded = true)
                advanceUntilIdle()

                // Assert
                coVerifyOrder {
                    walletLinkGate.ensureLinked(userWalletId)
                    resolvePolymarketEntryInteractor.withoutPrompting(userWalletId)
                    router.replaceAll(PolymarketRoute.Main(userWalletId = userWalletId), onComplete = any())
                }
                coVerify(exactly = 0) { checkNewAccountAllowed(any()) }
                verify(exactly = 0) { runOnboardingUseCase(any(), any()) }
                model.onDestroy()
            }

        @Test
        fun `GIVEN an added wallet the BFF wants reconnected WHEN it is chosen THEN Reconnect is shown AND Main is not`() =
            runTest {
                // Arrange
                gateResolves(PolymarketEntry.Reconnect)
                val model = createModel(testScope = this, params = walletChoiceParams)
                advanceUntilIdle()
                model.welcome().onActionClick()

                // Act
                model.onWalletChosen(userWalletId = userWalletId, isAdded = true)
                advanceUntilIdle()

                // Assert
                assertThat(model.reconnect().isInProgress).isFalse()
                verify(exactly = 0) { router.replaceAll(routes = anyVararg(), onComplete = any()) }
                verify(exactly = 0) { runOnboardingUseCase(any(), any()) }
                model.onDestroy()
            }

        @Test
        fun `GIVEN an added wallet whose entry fails to resolve WHEN it is chosen THEN Welcome is idle AND a snackbar is sent`() =
            runTest {
                // Arrange
                gateFails(PolymarketOnboardingError.Network)
                val model = createModel(testScope = this, params = walletChoiceParams)
                advanceUntilIdle()
                model.welcome().onActionClick()

                // Act
                model.onWalletChosen(userWalletId = userWalletId, isAdded = true)
                advanceUntilIdle()

                // Assert
                assertThat(model.welcome().isInProgress).isFalse()
                verify(exactly = 1) { messageSender.send(ofType(SnackbarMessage::class)) }
                verify(exactly = 0) { router.replaceAll(routes = anyVararg(), onComplete = any()) }
                model.onDestroy()
            }

        @Test
        fun `GIVEN a wallet without an account WHEN it is chosen THEN the account is set up for it AND its account opens`() =
            runTest {
                // Arrange
                every { runOnboardingUseCase(userWalletId, any()) } returns
                    flowOf(PolymarketOnboardingProgress.Ready(isNewAccount = false))
                val model = createModel(testScope = this, params = walletChoiceParams)
                advanceUntilIdle()
                model.welcome().onActionClick()

                // Act
                model.onWalletChosen(userWalletId = userWalletId, isAdded = false)
                advanceUntilIdle()

                // Assert
                coVerifyOrder {
                    walletLinkGate.ensureLinked(userWalletId)
                    walletContextActivator.activateWalletContext(userWalletId)
                    checkNewAccountAllowed(userWalletId)
                    runOnboardingUseCase(userWalletId, any())
                    router.replaceAll(PolymarketRoute.Main(userWalletId = userWalletId), onComplete = any())
                }
                verify(exactly = 1) {
                    analyticsEventHandler.send(
                        PredictionsAnalyticsEvent.AccountSetupResult(
                            result = PredictionsAnalytics.AccountSetupResult.Success,
                            account = PredictionsAnalytics.Account.Restored,
                        ),
                    )
                }
                model.onDestroy()
            }

        @Test
        fun `GIVEN a wallet without an account WHEN the run is in flight THEN Welcome stays with the button in progress`() =
            runTest {
                // Arrange
                every { runOnboardingUseCase(userWalletId, any()) } returns flow {
                    emit(PolymarketOnboardingProgress.AwaitingSignature)
                    awaitCancellation()
                }
                val model = createModel(testScope = this, params = walletChoiceParams)
                advanceUntilIdle()

                // Act
                model.onWalletChosen(userWalletId = userWalletId, isAdded = false)
                runCurrent()

                // Assert
                assertThat(model.welcome().isInProgress).isTrue()
                model.onDestroy()
            }

        @Test
        fun `GIVEN a wallet without an account in a blocked region WHEN it is chosen THEN restrictions show on Welcome`() =
            runTest {
                // Arrange
                allowsNewAccount(PolymarketNewAccountAllowance.REGION_BLOCKED)
                val model = createModel(testScope = this, params = walletChoiceParams)
                advanceUntilIdle()

                // Act
                model.onWalletChosen(userWalletId = userWalletId, isAdded = false)
                advanceUntilIdle()

                // Assert
                val state = model.welcome()
                assertThat(state.isRegionRestrictionsShown).isTrue()
                assertThat(state.isInProgress).isFalse()
                verify(exactly = 0) { runOnboardingUseCase(any(), any()) }
                model.onDestroy()
            }

        @Test
        fun `GIVEN the chosen wallet is not linked WHEN it is chosen THEN Welcome returns to idle AND nothing runs`() =
            runTest {
                // Arrange
                coEvery { walletLinkGate.ensureLinked(userWalletId) } returns false
                val model = createModel(testScope = this, params = walletChoiceParams)
                advanceUntilIdle()

                // Act
                model.onWalletChosen(userWalletId = userWalletId, isAdded = false)
                advanceUntilIdle()

                // Assert
                assertThat(model.welcome().isInProgress).isFalse()
                verify(exactly = 0) { runOnboardingUseCase(any(), any()) }
                verify(exactly = 0) { router.replaceAll(routes = anyVararg(), onComplete = any()) }
                verify(exactly = 0) { router.pop(onComplete = any()) }
                model.onDestroy()
            }
    }

    private fun allowsNewAccount(allowance: PolymarketNewAccountAllowance) {
        coEvery { checkNewAccountAllowed(userWalletId) } returns allowance
    }

    private fun owesOnboarding() {
        gateResolves(PolymarketEntry.Onboard(status = PolymarketWalletStatus.NOT_CREATED))
    }

    private fun oneShotConsumer(source: PredictionsAnalytics.EntrySource?): PredictionsEntrySourceConsumer =
        object : PredictionsEntrySourceConsumer {
            private var pending = source

            override fun consume(): PredictionsAnalytics.EntrySource =
                (pending ?: PredictionsAnalytics.EntrySource.Other).also { pending = null }

            override fun setNext(source: PredictionsAnalytics.EntrySource) {
                pending = source
            }
        }

    private fun createModel(
        testScope: TestScope,
        entrySourceConsumer: PredictionsEntrySourceConsumer = PredictionsEntrySourceConsumer.None,
        params: PolymarketOnboardingParams = PolymarketOnboardingParams(
            userWalletId = userWalletId,
            entrySourceConsumer = entrySourceConsumer,
        ),
    ): PolymarketOnboardingModel = PolymarketOnboardingModel(
        paramsContainer = MutableParamsContainer(params),
        router = router,
        urlOpener = urlOpener,
        messageSender = messageSender,
        checkNewPolymarketAccountAllowed = checkNewAccountAllowed,
        resolvePolymarketEntryInteractor = resolvePolymarketEntryInteractor,
        runPolymarketOnboardingInteractor = runOnboardingUseCase,
        shouldShowStoriesInteractor = shouldShowStoriesInteractor,
        getStoryContentUseCase = getStoryContentUseCase,
        imagePreloader = imagePreloader,
        featureToggles = featureToggles,
        fastTradingHandover = fastTradingHandover,
        remoteOnboardingStory = PolymarketRemoteOnboardingStory(
            featureToggles = featureToggles,
            storiesV2Prefetcher = storiesV2Prefetcher,
            shouldShowStoriesInteractor = shouldShowStoriesInteractor,
        ),
        analyticsEventHandler = analyticsEventHandler,
        walletLinkGate = walletLinkGate,
        onlyWalletFinder = PolymarketOnlyWalletFinder(
            userWalletsListRepository = userWalletsListRepository,
            getEligibleWalletsUseCase = getEligibleWalletsUseCase,
            onboardedStore = onboardedStore,
        ),
        videoFactory = videoFactory,
        dispatchers = testScope.createTestingCoroutineDispatcherProvider(),
    )

    private companion object {
        const val RESOLUTION_DELAY_MILLIS = 1_000L
        val STORY_ID = StoryContentIds.STORY_POLYMARKET_ONBOARDING.id
        const val STORY_SOURCE = "Onboarding"
        val SIGNED_AUTHORIZATION = PolymarketSessionKeyAuthorization(
            ownerAddress = "0x1111111111111111111111111111111111111111",
            depositWalletAddress = "0x2222222222222222222222222222222222222222",
            sessionKeyAddress = "0x5e55000000000000000000000000000000000001",
            deviceId = "device",
            deviceName = "Pixel",
            validUntil = "1804982000",
            nonce = "1",
            deadline = "1789431140",
            call = PolymarketApprovalCall(target = "0x2222222222222222222222222222222222222222", value = "0", data = "0x"),
            signature = "0xfeedbeef",
        )
        val ACCOUNT_CREATED_TOAST = SnackbarMessage(
            message = resourceReference(R.string.account_create_success_message),
            startIconId = CoreUiR.drawable.ic_success_20,
            isIconTinted = false,
        )
        val STORY_CONTENT = StoryContent(
            imageHost = "https://host/",
            story = StoryContent.Story(
                id = STORY_ID,
                title = null,
                slides = listOf(StoryContent.StorySlide(id = "first"), StoryContent.StorySlide(id = "second")),
            ),
        )
    }
}