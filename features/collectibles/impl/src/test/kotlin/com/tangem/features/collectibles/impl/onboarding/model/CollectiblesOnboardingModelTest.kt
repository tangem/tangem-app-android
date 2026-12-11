package com.tangem.features.collectibles.impl.onboarding.model

import com.tangem.features.collectibles.api.CollectiblesEntrySource
import com.tangem.core.analytics.api.AnalyticsEventHandler
import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.common.test.domain.wallet.MockUserWalletFactory
import com.tangem.core.decompose.model.MutableParamsContainer
import com.tangem.core.navigation.Router
import com.tangem.core.decompose.ui.UiMessage
import com.tangem.core.decompose.ui.UiMessageSender
import com.tangem.core.ui.message.DialogMessage
import com.tangem.core.navigation.url.UrlOpener
import com.tangem.domain.collectibles.models.CollectiblesRegionStatus
import com.tangem.domain.collectibles.usecase.CreateOrReactivateCollectiblesAccountUseCase
import com.tangem.domain.collectibles.usecase.GetCollectiblesRegionStatusUseCase
import com.tangem.domain.collectibles.CollectiblesAccountError
import com.tangem.domain.collectibles.vault.GachaVaultError
import com.tangem.domain.common.wallets.UserWalletsListRepository
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.features.collectibles.impl.CollectiblesRoute
import com.tangem.features.collectibles.impl.common.analytics.CollectiblesAnalyticsEvent
import com.tangem.features.collectibles.impl.common.analytics.CollectiblesAnalyticsEvent.ErrorSource
import com.tangem.features.collectibles.impl.common.analytics.CollectiblesAnalyticsEvent.RegionRestrictionSource
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import com.tangem.features.collectibles.impl.onboarding.CollectiblesOnboardingBottomSheetConfig
import com.tangem.features.collectibles.impl.onboarding.CollectiblesOnboardingComponent
import com.tangem.test.core.createTestingCoroutineDispatcherProvider
import io.mockk.Called
import com.tangem.features.collectibles.impl.stories.video.CollectiblesStoriesPreloader
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

@OptIn(ExperimentalCoroutinesApi::class)
internal class CollectiblesOnboardingModelTest {

    private val analyticsEventHandler: AnalyticsEventHandler = mockk(relaxed = true)

    private val router: Router = mockk(relaxed = true)
    private val urlOpener: UrlOpener = mockk(relaxed = true)
    private val messageSender: UiMessageSender = mockk(relaxed = true)
    private val userWalletsListRepository: UserWalletsListRepository = mockk()
    private val createOrReactivateCollectiblesAccountUseCase: CreateOrReactivateCollectiblesAccountUseCase = mockk()
    private val getRegionStatusUseCase: GetCollectiblesRegionStatusUseCase = mockk()
    private val storiesPreloader: CollectiblesStoriesPreloader = mockk(relaxUnitFun = true)

    private val coldWallet = MockUserWalletFactory.create()

    private lateinit var walletsFlow: MutableStateFlow<List<UserWallet>?>

    @BeforeEach
    fun resetMocks() {
        clearMocks(
            analyticsEventHandler,
            router,
            urlOpener,
            messageSender,
            userWalletsListRepository,
            createOrReactivateCollectiblesAccountUseCase,
            getRegionStatusUseCase,
            storiesPreloader,
        )
        every { storiesPreloader.isReady() } returns true
        coEvery { getRegionStatusUseCase(any(), any()) } returns CollectiblesRegionStatus.Allowed
        walletsFlow = MutableStateFlow(listOf(coldWallet))
        every { userWalletsListRepository.userWallets } returns walletsFlow
    }

    @Test
    fun `GIVEN onboarding screen WHEN model created THEN the story clips are preloaded`() = runTest {
        // Act
        val model = createModel(testScope = this)

        // Assert
        verify(exactly = 1) { storiesPreloader.preload() }
        model.onDestroy()
    }

    @Test
    fun `GIVEN story clips not downloaded WHEN account prepared THEN only main opens`() = runTest {
        // Arrange
        every { storiesPreloader.isReady() } returns false
        coEvery { createOrReactivateCollectiblesAccountUseCase(any()) } returns Unit.right()
        val model = createModel(testScope = this)

        // Act
        model.uiState.value.onCreateAccountClick()
        advanceUntilIdle()

        // Assert
        verify(exactly = 1) {
            router.replaceAll(CollectiblesRoute.Main(userWalletId = coldWallet.walletId), onComplete = any())
        }
        model.onDestroy()
    }

    @Test
    fun `GIVEN account prepared WHEN create account clicked THEN onboarding passed is reported`() = runTest {
        // Arrange
        coEvery { createOrReactivateCollectiblesAccountUseCase(any()) } returns Unit.right()
        val model = createModel(testScope = this)

        // Act
        model.uiState.value.onCreateAccountClick()
        advanceUntilIdle()

        // Assert
        verify(exactly = 1) { analyticsEventHandler.send(CollectiblesAnalyticsEvent.OnboardingPassed()) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN account prepared WHEN create account clicked THEN stories open on top of main`() = runTest {
        // Arrange
        coEvery { createOrReactivateCollectiblesAccountUseCase(any()) } returns Unit.right()
        val model = createModel(testScope = this)

        // Act
        model.uiState.value.onCreateAccountClick()
        advanceUntilIdle()

        // Assert
        verify(exactly = 1) {
            router.replaceAll(
                CollectiblesRoute.Main(userWalletId = coldWallet.walletId),
                CollectiblesRoute.Stories,
                onComplete = any(),
            )
        }
        assertThat(model.uiState.value.isCreatingAccount).isFalse()
        model.onDestroy()
    }

    @Test
    fun `GIVEN the settled wallet is gone WHEN create account clicked THEN a dialog is shown over the screen`() =
        runTest {
            // Arrange
            walletsFlow.value = emptyList()
            val model = createModel(testScope = this)
            val message = slot<UiMessage>()

            // Act
            model.uiState.value.onCreateAccountClick()
            advanceUntilIdle()

            // Assert
            verify(exactly = 1) { messageSender.send(capture(message)) }
            assertThat(message.captured).isInstanceOf(DialogMessage::class.java)
            verify { router wasNot Called }
            coVerify(exactly = 0) { createOrReactivateCollectiblesAccountUseCase(any()) }
            model.onDestroy()
        }

    @Test
    fun `GIVEN card prompt dismissed WHEN create account clicked THEN the screen is kept for a retry`() = runTest {
        // Arrange
        coEvery { createOrReactivateCollectiblesAccountUseCase(any()) } returns CollectiblesAccountError.Cancelled.left()
        val model = createModel(testScope = this)

        // Act
        model.uiState.value.onCreateAccountClick()
        advanceUntilIdle()

        // Assert
        verify(exactly = 0) { messageSender.send(any()) }
        verify { router wasNot Called }
        assertThat(model.uiState.value.isCreatingAccount).isFalse()
        model.onDestroy()
    }

    @Test
    fun `GIVEN the card reported the failure WHEN create account clicked THEN no message is shown`() = runTest {
        // Arrange
        coEvery { createOrReactivateCollectiblesAccountUseCase(any()) } returns
            CollectiblesAccountError.CardError(code = 40002, message = "wallet not found").left()
        val model = createModel(testScope = this)

        // Act
        model.uiState.value.onCreateAccountClick()
        advanceUntilIdle()

        // Assert
        verify(exactly = 0) { messageSender.send(any()) }
        verify { router wasNot Called }
        assertThat(model.uiState.value.isCreatingAccount).isFalse()
        model.onDestroy()
    }

    @Test
    fun `GIVEN the chain refuses WHEN create account clicked THEN a message is shown and the screen is kept`() =
        runTest {
            // Arrange
                coEvery { createOrReactivateCollectiblesAccountUseCase(any()) } returns
                CollectiblesAccountError.Vault(GachaVaultError.WalletUnavailable).left()
            val model = createModel(testScope = this)

            // Act
            model.uiState.value.onCreateAccountClick()
            advanceUntilIdle()

            // Assert
            verify(exactly = 1) { messageSender.send(any()) }
            verify { router wasNot Called }
            model.onDestroy()
        }

    @Test
    fun `GIVEN a click is in flight WHEN clicked again THEN the use case runs once`() = runTest {
        // Arrange
        coEvery { createOrReactivateCollectiblesAccountUseCase(any()) } returns Unit.right()
        val model = createModel(testScope = this)

        // Act
        model.uiState.value.onCreateAccountClick()
        model.uiState.value.onCreateAccountClick()
        advanceUntilIdle()

        // Assert
        coVerify(exactly = 1) { createOrReactivateCollectiblesAccountUseCase(any()) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN an allowed region WHEN create account clicked THEN the region is asked past the cache`() = runTest {
        // Arrange
        coEvery { createOrReactivateCollectiblesAccountUseCase(any()) } returns Unit.right()
        val model = createModel(testScope = this)

        // Act
        model.uiState.value.onCreateAccountClick()
        advanceUntilIdle()

        // Assert
        coVerify(exactly = 1) { getRegionStatusUseCase(coldWallet.walletId, skipCache = true) }
        coVerify(exactly = 1) { createOrReactivateCollectiblesAccountUseCase(coldWallet) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN a restricted region WHEN create account clicked THEN the restriction is shown instead of creation`() =
        runTest {
            // Arrange
            coEvery { getRegionStatusUseCase(any(), any()) } returns CollectiblesRegionStatus.Restricted(countryCode = "US")
            val model = createModel(testScope = this)
            var shownSheet: CollectiblesOnboardingBottomSheetConfig? = null
            model.bottomSheetNavigation.subscribe { event -> shownSheet = event.transformer(shownSheet) }

            // Act
            model.uiState.value.onCreateAccountClick()
            advanceUntilIdle()

            // Assert
            assertThat(shownSheet).isEqualTo(CollectiblesOnboardingBottomSheetConfig.RegionRestricted(countryCode = "US"))
            coVerify(exactly = 0) { createOrReactivateCollectiblesAccountUseCase(any()) }
            verify { router wasNot Called }
            assertThat(model.uiState.value.isCreatingAccount).isFalse()
            model.onDestroy()
        }

    @Test
    fun `GIVEN the region check fails WHEN create account clicked THEN the account is created`() = runTest {
        // Arrange
        coEvery { getRegionStatusUseCase(any(), any()) } returns CollectiblesRegionStatus.Unknown
        coEvery { createOrReactivateCollectiblesAccountUseCase(any()) } returns Unit.right()
        val model = createModel(testScope = this)

        // Act
        model.uiState.value.onCreateAccountClick()
        advanceUntilIdle()

        // Assert
        coVerify(exactly = 1) { createOrReactivateCollectiblesAccountUseCase(coldWallet) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN model created WHEN close clicked THEN pops the stack`() = runTest {
        // Arrange
        val model = createModel(testScope = this)

        // Act
        model.uiState.value.onCloseClick()

        // Assert
        verify(exactly = 1) { router.pop(onComplete = any()) }
        model.onDestroy()
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class Analytics {

        @Test
        fun `GIVEN onboarding opened from shtorka WHEN model created THEN screen opened is sent`() = runTest {
            // Act
            val model = createModel(testScope = this)

            // Assert
            verify(exactly = 1) {
                analyticsEventHandler.send(
                    CollectiblesAnalyticsEvent.OnboardingScreenOpened(CollectiblesEntrySource.Shtorka),
                )
            }
            model.onDestroy()
        }

        @Test
        fun `GIVEN onboarding WHEN create account clicked THEN create packs account clicked is sent`() = runTest {
            // Arrange
            coEvery { createOrReactivateCollectiblesAccountUseCase(any()) } returns Unit.right()
            val model = createModel(testScope = this)

            // Act
            model.uiState.value.onCreateAccountClick()
            advanceUntilIdle()

            // Assert
            verify(exactly = 1) { analyticsEventHandler.send(CollectiblesAnalyticsEvent.CreatePacksAccountClicked()) }
            model.onDestroy()
        }

        @Test
        fun `GIVEN a click is in flight WHEN create account clicked again THEN the click is sent once`() = runTest {
            // Arrange
            coEvery { createOrReactivateCollectiblesAccountUseCase(any()) } returns Unit.right()
            val model = createModel(testScope = this)

            // Act
            model.uiState.value.onCreateAccountClick()
            model.uiState.value.onCreateAccountClick()
            advanceUntilIdle()

            // Assert
            verify(exactly = 1) { analyticsEventHandler.send(CollectiblesAnalyticsEvent.CreatePacksAccountClicked()) }
            model.onDestroy()
        }

        @Test
        fun `GIVEN a restricted region WHEN create account clicked THEN region restrictions shown is sent`() = runTest {
            // Arrange
            coEvery { getRegionStatusUseCase(any(), any()) } returns CollectiblesRegionStatus.Restricted(countryCode = "US")
            val model = createModel(testScope = this)

            // Act
            model.uiState.value.onCreateAccountClick()
            advanceUntilIdle()

            // Assert
            verify(exactly = 1) {
                analyticsEventHandler.send(
                    CollectiblesAnalyticsEvent.RegionRestrictionsShown(
                        countryCode = "US",
                        source = RegionRestrictionSource.Onboarding,
                    ),
                )
            }
            model.onDestroy()
        }

        @Test
        fun `GIVEN an allowed region WHEN create account clicked THEN no region restrictions event is sent`() =
            runTest {
                // Arrange
                coEvery { createOrReactivateCollectiblesAccountUseCase(any()) } returns Unit.right()
                val model = createModel(testScope = this)

                // Act
                model.uiState.value.onCreateAccountClick()
                advanceUntilIdle()

                // Assert
                verify(exactly = 0) {
                    analyticsEventHandler.send(match { it is CollectiblesAnalyticsEvent.RegionRestrictionsShown })
                }
                model.onDestroy()
            }

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN account creation fails WHEN create account clicked THEN only an unexplained failure is reported`(
            model: OnboardingFailureModel,
        ) = runTest {
            // Arrange
            coEvery { createOrReactivateCollectiblesAccountUseCase(any()) } returns model.error.left()
            val onboardingModel = createModel(testScope = this)

            // Act
            onboardingModel.uiState.value.onCreateAccountClick()
            advanceUntilIdle()

            // Assert
            verify(exactly = if (model.isReported) 1 else 0) {
                analyticsEventHandler.send(CollectiblesAnalyticsEvent.SomethingWentWrong(ErrorSource.Onboarding))
            }
            onboardingModel.onDestroy()
        }

        private fun provideTestModels() = listOf(
            OnboardingFailureModel(
                error = CollectiblesAccountError.Vault(GachaVaultError.WalletUnavailable),
                isReported = true,
            ),
            OnboardingFailureModel(
                error = CollectiblesAccountError.CardError(code = 40002, message = "wallet not found"),
                isReported = false,
            ),
            OnboardingFailureModel(error = CollectiblesAccountError.Cancelled, isReported = false),
        )

        @Test
        fun `GIVEN the settled wallet is gone WHEN create account clicked THEN something went wrong is sent`() =
            runTest {
                // Arrange
                walletsFlow.value = emptyList()
                val model = createModel(testScope = this)

                // Act
                model.uiState.value.onCreateAccountClick()
                advanceUntilIdle()

                // Assert
                verify(exactly = 1) {
                    analyticsEventHandler.send(CollectiblesAnalyticsEvent.SomethingWentWrong(ErrorSource.Onboarding))
                }
                model.onDestroy()
            }
    }

    private fun createModel(testScope: TestScope): CollectiblesOnboardingModel {
        return CollectiblesOnboardingModel(
            analyticsEventHandler = analyticsEventHandler,
            paramsContainer = MutableParamsContainer(
                CollectiblesOnboardingComponent.Params(userWalletId = coldWallet.walletId, entrySource = CollectiblesEntrySource.Shtorka),
            ),
            router = router,
            urlOpener = urlOpener,
            messageSender = messageSender,
            userWalletsListRepository = userWalletsListRepository,
            createOrReactivateCollectiblesAccountUseCase = createOrReactivateCollectiblesAccountUseCase,
            getRegionStatusUseCase = getRegionStatusUseCase,
            storiesPreloader = storiesPreloader,
            dispatchers = testScope.createTestingCoroutineDispatcherProvider(),
        )
    }

    data class OnboardingFailureModel(val error: CollectiblesAccountError, val isReported: Boolean)
}