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
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.domain.collectibles.account.flow.CollectiblesAccountStatusSupplier
import com.tangem.domain.common.wallets.UserWalletsListRepository
import com.tangem.domain.models.StatusSource
import com.tangem.domain.models.account.AccountId
import com.tangem.domain.models.account.AccountStatus
import com.tangem.domain.models.account.CollectiblesAccountStatusValue
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.features.collectibles.impl.R
import com.tangem.features.commonfeatures.api.portfolioselector.PortfolioFetcher
import com.tangem.features.commonfeatures.api.portfolioselector.PortfolioSelectorController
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
import com.tangem.features.collectibles.impl.onboarding.ui.state.CollectiblesOnboardingUM
import com.tangem.features.collectibles.impl.stories.video.CollectiblesStoriesPreloader
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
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
    private val accountStatusSupplier: CollectiblesAccountStatusSupplier = mockk()
    private val portfolioFetcherFactory: PortfolioFetcher.Factory = mockk()
    private val portfolioSelectorController: PortfolioSelectorController = mockk()

    private lateinit var isWalletEnabled: MutableStateFlow<(UserWallet, AccountStatus) -> Boolean>
    private lateinit var walletBadge: MutableStateFlow<(UserWallet) -> TextReference?>
    private lateinit var selectedAccount: MutableSharedFlow<AccountId?>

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
            accountStatusSupplier,
            portfolioSelectorController,
        )
        every { storiesPreloader.isReady() } returns true
        isWalletEnabled = MutableStateFlow { _, _ -> true }
        walletBadge = MutableStateFlow { null }
        selectedAccount = MutableSharedFlow(extraBufferCapacity = 1)
        every { portfolioSelectorController.isEnabled } returns isWalletEnabled
        every { portfolioSelectorController.walletBadge } returns walletBadge
        every { portfolioSelectorController.selectedAccount } returns selectedAccount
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
        coEvery { getRegionStatusUseCase(any(), any()) } returns CollectiblesRegionStatus.Unknown(lastKnown = null)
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
    fun `GIVEN the check fails after a restriction WHEN create account clicked THEN the account is created`() =
        runTest {
            // Arrange
            coEvery { getRegionStatusUseCase(any(), any()) } returns CollectiblesRegionStatus.Unknown(
                lastKnown = CollectiblesRegionStatus.Restricted(countryCode = "US"),
            )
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

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class ChooseWallet {

        private val addedWalletId = UserWalletId("0A")
        private val newWalletId = UserWalletId("0B")
        private val addedWallet = wallet(id = addedWalletId)
        private val newWallet = wallet(id = newWalletId)
        private val chooseWalletParams = CollectiblesOnboardingComponent.Params(
            userWalletId = null,
            entrySource = CollectiblesEntrySource.AllServices,
        )

        @BeforeEach
        fun setUpWallets() {
            walletsFlow.value = listOf(addedWallet, newWallet)
            every { accountStatusSupplier(addedWalletId) } returns
                flowOf(CollectiblesAccountStatusValue.Onboarded(source = StatusSource.ACTUAL))
            every { accountStatusSupplier(newWalletId) } returns
                flowOf(CollectiblesAccountStatusValue.NotOnboarded)
        }

        @Test
        fun `GIVEN no wallet chosen WHEN model created THEN both onboarding opened events carry the entry source`() =
            runTest {
                // Act
                val model = createModel(testScope = this, params = chooseWalletParams)

                // Assert
                verify(exactly = 1) {
                    analyticsEventHandler.send(
                        CollectiblesAnalyticsEvent.PacksOnboardingScreenOpened(CollectiblesEntrySource.AllServices),
                    )
                    analyticsEventHandler.send(
                        CollectiblesAnalyticsEvent.OnboardingScreenOpened(CollectiblesEntrySource.AllServices),
                    )
                }
                model.onDestroy()
            }

        @Test
        fun `GIVEN a wallet entry WHEN model created THEN packs onboarding opened is not sent`() = runTest {
            // Act
            val model = createModel(testScope = this)

            // Assert
            verify(exactly = 0) {
                analyticsEventHandler.send(match { it is CollectiblesAnalyticsEvent.PacksOnboardingScreenOpened })
            }
            model.onDestroy()
        }

        @Test
        fun `GIVEN no wallet chosen WHEN model created THEN the CTA is neither a hold nor a card tap`() = runTest {
            // Act
            val model = createModel(testScope = this, params = chooseWalletParams)

            // Assert
            assertThat(model.uiState.value.signMode).isEqualTo(CollectiblesOnboardingUM.SignMode.None)
            model.onDestroy()
        }

        @Test
        fun `GIVEN a card wallet entry WHEN model created THEN the CTA is a card tap`() = runTest {
            // Act
            val model = createModel(testScope = this)

            // Assert
            assertThat(model.uiState.value.signMode).isEqualTo(CollectiblesOnboardingUM.SignMode.CardTap)
            model.onDestroy()
        }

        @Test
        fun `GIVEN no wallet chosen WHEN create account clicked THEN the wallet selector opens and nothing is created`() =
            runTest {
                // Arrange
                val model = createModel(testScope = this, params = chooseWalletParams)
                var shownSheet: CollectiblesOnboardingBottomSheetConfig? = null
                model.bottomSheetNavigation.subscribe { event -> shownSheet = event.transformer(shownSheet) }

                // Act
                model.uiState.value.onCreateAccountClick()
                advanceUntilIdle()

                // Assert
                assertThat(shownSheet).isEqualTo(CollectiblesOnboardingBottomSheetConfig.WalletSelector)
                assertThat(model.uiState.value.isCreatingAccount).isFalse()
                verify(exactly = 1) {
                    analyticsEventHandler.send(CollectiblesAnalyticsEvent.CreatePacksAccountClicked())
                }
                coVerify(exactly = 0) { createOrReactivateCollectiblesAccountUseCase(any()) }
                model.onDestroy()
            }

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN an account status WHEN statuses read THEN the wallet row is enabled and badged accordingly`(
            model: WalletRowModel,
        ) = runTest {
            // Arrange
            val walletId = UserWalletId("0C")
            val wallet = wallet(id = walletId, isLocked = model.isLocked)
            walletsFlow.value = listOf(wallet)
            every { accountStatusSupplier(walletId) } returns flowOf(model.status)

            // Act
            val onboardingModel = createModel(testScope = this, params = chooseWalletParams)
            advanceUntilIdle()

            // Assert
            val actual = WalletRow(
                isEnabled = isWalletEnabled.value(wallet, mockk()),
                badge = walletBadge.value(wallet),
            )
            assertThat(actual).isEqualTo(WalletRow(isEnabled = model.isEnabled, badge = model.badge))
            onboardingModel.onDestroy()
        }

        private fun provideTestModels() = listOf(
            WalletRowModel(
                status = CollectiblesAccountStatusValue.Onboarded(source = StatusSource.ACTUAL),
                isEnabled = true,
                badge = ADDED,
            ),
            WalletRowModel(
                status = CollectiblesAccountStatusValue.UpdateRequired(source = StatusSource.ACTUAL),
                isEnabled = true,
                badge = ADDED,
            ),
            WalletRowModel(
                status = CollectiblesAccountStatusValue.MissedDerivation,
                isEnabled = false,
                badge = ADDED,
            ),
            WalletRowModel(status = CollectiblesAccountStatusValue.NotOnboarded, isEnabled = true, badge = null),
            WalletRowModel(status = CollectiblesAccountStatusValue.Error.Unavailable, isEnabled = true, badge = null),
            WalletRowModel(status = CollectiblesAccountStatusValue.Loading, isEnabled = true, badge = null),
            WalletRowModel(
                status = CollectiblesAccountStatusValue.NotOnboarded,
                isLocked = true,
                isEnabled = false,
                badge = null,
            ),
        )

        @Test
        fun `GIVEN an added wallet WHEN chosen THEN its account opens without creating one`() = runTest {
            // Arrange
            val model = createModel(testScope = this, params = chooseWalletParams)
            advanceUntilIdle()

            // Act
            selectedAccount.emit(AccountId.forMainCryptoPortfolio(addedWalletId))
            advanceUntilIdle()

            // Assert
            verify(exactly = 1) {
                router.replaceAll(CollectiblesRoute.Main(userWalletId = addedWalletId), onComplete = any())
            }
            coVerify(exactly = 0) { createOrReactivateCollectiblesAccountUseCase(any()) }
            model.onDestroy()
        }

        @Test
        fun `GIVEN a wallet without an account WHEN chosen THEN the account is created for it and main opens`() =
            runTest {
                // Arrange
                coEvery { createOrReactivateCollectiblesAccountUseCase(any()) } returns Unit.right()
                val model = createModel(testScope = this, params = chooseWalletParams)
                advanceUntilIdle()

                // Act
                selectedAccount.emit(AccountId.forMainCryptoPortfolio(newWalletId))
                advanceUntilIdle()

                // Assert
                coVerify(exactly = 1) { getRegionStatusUseCase(newWalletId, true) }
                coVerify(exactly = 1) { createOrReactivateCollectiblesAccountUseCase(newWallet) }
                verify(exactly = 1) {
                    router.replaceAll(
                        CollectiblesRoute.Main(userWalletId = newWalletId),
                        CollectiblesRoute.Stories,
                        onComplete = any(),
                    )
                }
                model.onDestroy()
            }

        @Test
        fun `GIVEN only an added wallet WHEN create account clicked THEN its account opens without the selector`() =
            runTest {
                // Arrange
                walletsFlow.value = listOf(addedWallet)
                val model = createModel(testScope = this, params = chooseWalletParams)
                var shownSheet: CollectiblesOnboardingBottomSheetConfig? = null
                model.bottomSheetNavigation.subscribe { event -> shownSheet = event.transformer(shownSheet) }
                advanceUntilIdle()

                // Act
                model.uiState.value.onCreateAccountClick()
                advanceUntilIdle()

                // Assert
                assertThat(shownSheet).isNull()
                verify(exactly = 1) {
                    router.replaceAll(CollectiblesRoute.Main(userWalletId = addedWalletId), onComplete = any())
                }
                coVerify(exactly = 0) { createOrReactivateCollectiblesAccountUseCase(any()) }
                model.onDestroy()
            }

        @Test
        fun `GIVEN only a wallet without an account WHEN create account clicked THEN the account is created for it`() =
            runTest {
                // Arrange
                walletsFlow.value = listOf(newWallet)
                coEvery { createOrReactivateCollectiblesAccountUseCase(any()) } returns Unit.right()
                val model = createModel(testScope = this, params = chooseWalletParams)
                var shownSheet: CollectiblesOnboardingBottomSheetConfig? = null
                model.bottomSheetNavigation.subscribe { event -> shownSheet = event.transformer(shownSheet) }
                advanceUntilIdle()

                // Act
                model.uiState.value.onCreateAccountClick()
                advanceUntilIdle()

                // Assert
                assertThat(shownSheet).isNull()
                coVerify(exactly = 1) { createOrReactivateCollectiblesAccountUseCase(newWallet) }
                verify(exactly = 1) {
                    router.replaceAll(
                        CollectiblesRoute.Main(userWalletId = newWalletId),
                        CollectiblesRoute.Stories,
                        onComplete = any(),
                    )
                }
                model.onDestroy()
            }

        @Test
        fun `GIVEN only a wallet with a missed derivation WHEN create account clicked THEN the selector opens`() =
            runTest {
                // Arrange
                walletsFlow.value = listOf(newWallet)
                every { accountStatusSupplier(newWalletId) } returns flowOf(CollectiblesAccountStatusValue.MissedDerivation)
                val model = createModel(testScope = this, params = chooseWalletParams)
                var shownSheet: CollectiblesOnboardingBottomSheetConfig? = null
                model.bottomSheetNavigation.subscribe { event -> shownSheet = event.transformer(shownSheet) }
                advanceUntilIdle()

                // Act
                model.uiState.value.onCreateAccountClick()
                advanceUntilIdle()

                // Assert
                assertThat(shownSheet).isEqualTo(CollectiblesOnboardingBottomSheetConfig.WalletSelector)
                coVerify(exactly = 0) { createOrReactivateCollectiblesAccountUseCase(any()) }
                model.onDestroy()
            }

        @Test
        fun `GIVEN the only wallet status still loading WHEN create account clicked THEN it waits and opens its account`() =
            runTest {
                // Arrange
                val status = MutableStateFlow<CollectiblesAccountStatusValue>(CollectiblesAccountStatusValue.Loading)
                walletsFlow.value = listOf(addedWallet)
                every { accountStatusSupplier(addedWalletId) } returns status
                val model = createModel(testScope = this, params = chooseWalletParams)
                advanceUntilIdle()

                // Act
                model.uiState.value.onCreateAccountClick()
                advanceUntilIdle()
                status.value = CollectiblesAccountStatusValue.Onboarded(source = StatusSource.ACTUAL)
                advanceUntilIdle()

                // Assert
                verify(exactly = 1) {
                    router.replaceAll(CollectiblesRoute.Main(userWalletId = addedWalletId), onComplete = any())
                }
                coVerify(exactly = 0) { createOrReactivateCollectiblesAccountUseCase(any()) }
                model.onDestroy()
            }

        @Test
        fun `GIVEN a chosen wallet status still loading WHEN chosen THEN nothing is created before the status is read`() =
            runTest {
                // Arrange
                val status = MutableStateFlow<CollectiblesAccountStatusValue>(CollectiblesAccountStatusValue.Loading)
                every { accountStatusSupplier(addedWalletId) } returns status
                val model = createModel(testScope = this, params = chooseWalletParams)
                advanceUntilIdle()

                // Act
                selectedAccount.emit(AccountId.forMainCryptoPortfolio(addedWalletId))
                advanceUntilIdle()
                val isCreatingWhileLoading = model.uiState.value.isCreatingAccount
                status.value = CollectiblesAccountStatusValue.Onboarded(source = StatusSource.ACTUAL)
                advanceUntilIdle()

                // Assert
                assertThat(isCreatingWhileLoading).isTrue()
                verify(exactly = 1) {
                    router.replaceAll(CollectiblesRoute.Main(userWalletId = addedWalletId), onComplete = any())
                }
                coVerify(exactly = 0) { createOrReactivateCollectiblesAccountUseCase(any()) }
                model.onDestroy()
            }

        @Test
        fun `GIVEN the wallet selector shown WHEN dismissed THEN the onboarding stays`() = runTest {
            // Arrange
            val model = createModel(testScope = this, params = chooseWalletParams)
            var shownSheet: CollectiblesOnboardingBottomSheetConfig? = null
            model.bottomSheetNavigation.subscribe { event -> shownSheet = event.transformer(shownSheet) }
            model.uiState.value.onCreateAccountClick()

            // Act
            model.portfolioSelectorCallback.onDismiss()
            advanceUntilIdle()

            // Assert
            assertThat(shownSheet).isNull()
            verify { router wasNot Called }
            coVerify(exactly = 0) { createOrReactivateCollectiblesAccountUseCase(any()) }
            model.onDestroy()
        }

        /** [id] is taken ready-made: reading a mock's property inside a stubbing block re-records it */
        private fun wallet(id: UserWalletId, isLocked: Boolean = false): UserWallet = mockk<UserWallet.Cold> {
            every { walletId } returns id
            every { this@mockk.isLocked } returns isLocked
            every { isMultiCurrency } returns true
        }
    }

    private fun createModel(
        testScope: TestScope,
        params: CollectiblesOnboardingComponent.Params = CollectiblesOnboardingComponent.Params(
            userWalletId = coldWallet.walletId,
            entrySource = CollectiblesEntrySource.Shtorka,
        ),
    ): CollectiblesOnboardingModel {
        return CollectiblesOnboardingModel(
            analyticsEventHandler = analyticsEventHandler,
            paramsContainer = MutableParamsContainer(params),
            router = router,
            urlOpener = urlOpener,
            messageSender = messageSender,
            userWalletsListRepository = userWalletsListRepository,
            createOrReactivateCollectiblesAccountUseCase = createOrReactivateCollectiblesAccountUseCase,
            getRegionStatusUseCase = getRegionStatusUseCase,
            storiesPreloader = storiesPreloader,
            collectiblesAccountStatusSupplier = accountStatusSupplier,
            portfolioFetcherFactory = portfolioFetcherFactory,
            portfolioSelectorController = portfolioSelectorController,
            dispatchers = testScope.createTestingCoroutineDispatcherProvider(),
        )
    }

    data class OnboardingFailureModel(val error: CollectiblesAccountError, val isReported: Boolean)

    data class WalletRowModel(
        val status: CollectiblesAccountStatusValue,
        val isEnabled: Boolean,
        val badge: TextReference?,
        val isLocked: Boolean = false,
    )

    private data class WalletRow(val isEnabled: Boolean, val badge: TextReference?)

    private companion object {
        val ADDED = resourceReference(R.string.common_added)
    }
}