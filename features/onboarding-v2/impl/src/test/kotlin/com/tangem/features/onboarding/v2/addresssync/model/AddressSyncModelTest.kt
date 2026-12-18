package com.tangem.features.onboarding.v2.addresssync.model

import arrow.core.Either
import com.arkivanov.decompose.router.stack.StackNavigation
import com.tangem.common.core.TangemSdkError
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.analytics.models.AnalyticsEvent
import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.core.decompose.model.ParamsContainer
import com.tangem.core.decompose.ui.UiMessage
import com.tangem.core.decompose.ui.UiMessageSender
import com.tangem.core.res.R
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.message.DialogMessage
import com.tangem.core.ui.message.dialog.Dialogs
import com.tangem.domain.account.models.AccountList
import com.tangem.domain.account.supplier.SingleAccountListSupplier
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.wallet.ColdWalletRegistrationOutcome
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.settings.CanUseBiometryUseCase
import com.tangem.domain.settings.ShouldAskPermissionUseCase
import com.tangem.domain.settings.ShouldShowAskBiometryUseCase
import com.tangem.domain.tokens.MultiWalletAccountListFetcher
import com.tangem.domain.tokens.wallet.WalletBalanceFetcher
import com.tangem.domain.wallets.models.errors.GetUserWalletError
import com.tangem.domain.wallets.registration.WalletLinkError
import com.tangem.domain.wallets.usecase.DerivationOutcome
import com.tangem.domain.wallets.usecase.GetUserWalletUseCase
import com.tangem.domain.wallets.usecase.GetWalletLinkStatusUseCase
import com.tangem.domain.wallets.usecase.LinkWalletToDeviceUseCase
import com.tangem.features.onboarding.v2.TitleProvider
import com.tangem.features.onboarding.v2.addresssync.interactor.SyncWalletOnDeviceInteractor
import com.tangem.features.onboarding.v2.addresssync.interactor.SyncWalletOnDeviceInteractor.WalletSyncOutcome
import com.tangem.features.onboarding.v2.addresssync.navigation.AddressSyncStep
import com.tangem.features.onboarding.v2.common.analytics.OnboardingAnalyticsEvent.ExistingWallet
import com.tangem.features.onboarding.v2.common.analytics.OnboardingAnalyticsEvent.ExistingWallet.SyncFinished
import com.tangem.features.onboarding.v2.common.analytics.OnboardingAnalyticsEvent.Onboarding
import com.tangem.features.onboarding.v2.entry.impl.analytics.OnboardingEntryEvent
import com.tangem.features.onboarding.v2.multiwallet.api.OnboardingMultiWalletComponent
import com.tangem.features.onboarding.v2.multiwallet.impl.MultiWalletInnerNavigationState
import com.tangem.features.onboarding.v2.multiwallet.impl.child.MultiWalletChildParams
import com.tangem.features.onboarding.v2.title.OnboardingTitle
import com.tangem.features.pushnotifications.api.utils.PUSH_PERMISSION
import com.tangem.sdk.api.experiments.SimpleRestoreExperiments
import com.tangem.test.core.ProvideTestModels
import com.tangem.test.core.createTestingCoroutineDispatcherProvider
import com.tangem.utils.time.CurrentTimeProvider
import io.mockk.*
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource

@OptIn(ExperimentalCoroutinesApi::class)
internal class AddressSyncModelTest {

    private val shouldShowAskBiometryUseCase: ShouldShowAskBiometryUseCase = mockk()
    private val canUseBiometryUseCase: CanUseBiometryUseCase = mockk()
    private val shouldAskPermissionUseCase: ShouldAskPermissionUseCase = mockk()
    private val multiWalletAccountListFetcher: MultiWalletAccountListFetcher = mockk()
    private val singleAccountListSupplier: SingleAccountListSupplier = mockk()
    private val syncWalletOnDeviceInteractor: SyncWalletOnDeviceInteractor = mockk()
    private val getUserWalletUseCase: GetUserWalletUseCase = mockk()
    private val getWalletLinkStatusUseCase: GetWalletLinkStatusUseCase = mockk()
    private val linkWalletToDeviceUseCase: LinkWalletToDeviceUseCase = mockk()
    private val userWallet: UserWallet = mockk()
    private val paramsContainer: ParamsContainer = mockk()
    private val walletBalanceFetcher: WalletBalanceFetcher = mockk()
    private val uiMessageSender: UiMessageSender = mockk(relaxUnitFun = true)
    private val analyticsEventHandler: AnalyticsEventHandler = mockk(relaxUnitFun = true)
    private val currentTimeProvider: CurrentTimeProvider = mockk()
    private val simpleRestoreExperiments: SimpleRestoreExperiments = mockk()
    private val testInnerNavigation = MutableStateFlow(
        value = MultiWalletInnerNavigationState(
            stackSize = 0,
            stackMaxSize = 0,
        )
    )
    private val titleProvider: TitleProvider = mockk(relaxUnitFun = true)
    private val walletId = UserWalletId("011")
    private val currencies = listOf(createCurrency(), createCurrency())
    private val params: MultiWalletChildParams = mockk {
        every { innerNavigation } returns testInnerNavigation
        every { parentParams } returns mockk {
            every { titleProvider } returns this@AddressSyncModelTest.titleProvider
            every { mode } returns OnboardingMultiWalletComponent.Mode.AddressSync(
                userWalletId = walletId,
                isWalletStarted = false,
            )
        }
    }

    @BeforeEach
    fun setUp() {
        clearMocks(
            shouldShowAskBiometryUseCase,
            canUseBiometryUseCase,
            shouldAskPermissionUseCase,
            multiWalletAccountListFetcher,
            singleAccountListSupplier,
            syncWalletOnDeviceInteractor,
            getUserWalletUseCase,
            getWalletLinkStatusUseCase,
            linkWalletToDeviceUseCase,
            walletBalanceFetcher,
            uiMessageSender,
            titleProvider,
            analyticsEventHandler,
            currentTimeProvider,
            simpleRestoreExperiments,
        )
        testInnerNavigation.value = MultiWalletInnerNavigationState(stackSize = 0, stackMaxSize = 0)
        coEvery { canUseBiometryUseCase.strict() } returns false
        coEvery { shouldShowAskBiometryUseCase() } returns false
        coEvery { shouldAskPermissionUseCase(PUSH_PERMISSION) } returns false
        coEvery { multiWalletAccountListFetcher.invoke(any()) } returns Either.Right(Unit)
        coEvery { singleAccountListSupplier.getSyncOrNull(walletId) } returns
            AccountList.empty(userWalletId = walletId, cryptoCurrencies = currencies)
        coEvery { syncWalletOnDeviceInteractor.hasSomethingToSync(walletId, currencies) } returns true
        coEvery { syncWalletOnDeviceInteractor(walletId, currencies) } returns
            synced(DerivationOutcome.DERIVED)
        every { getWalletLinkStatusUseCase(walletId) } returns flowOf(true)
        every { getUserWalletUseCase(walletId) } returns Either.Right(userWallet)
        coEvery { linkWalletToDeviceUseCase(any()) } returns Either.Right(true)
        coEvery { walletBalanceFetcher(any()) } returns Either.Right(Unit)
        every { paramsContainer.require<MultiWalletChildParams>() } returns params
        coEvery { syncWalletOnDeviceInteractor.countMissingKeysByAccount(walletId, any()) } returns emptyList()
        every { simpleRestoreExperiments.isActivatedWalletSyncEnabled } returns true
        every { currentTimeProvider.nowMillis() } returnsMany listOf(START_MILLIS, START_MILLIS + DURATION_MILLIS)
    }

    @Test
    fun `GIVEN sync step enabled WHEN initConfiguration THEN stepper has 4 steps AND the flag is read once`() = runTest {
        // Act
        val model = createModel(this)
        model.initConfiguration()
        advanceUntilIdle()

        // Assert
        Assertions.assertEquals(
            MultiWalletInnerNavigationState(stackSize = 3, stackMaxSize = 4),
            testInnerNavigation.value,
        )
        verify(exactly = 1) { simpleRestoreExperiments.isActivatedWalletSyncEnabled }
    }

    @Test
    fun `GIVEN biometry allowed AND should show biometry WHEN initConfiguration THEN ASK_BIOMETRY on top`() = runTest {
        coEvery { canUseBiometryUseCase.strict() } returns true
        coEvery { shouldShowAskBiometryUseCase() } returns true
        coEvery { shouldAskPermissionUseCase(PUSH_PERMISSION) } returns false

        val model = createModel(this)
        val stack = model.stackNavigation.trackStack()

        model.initConfiguration()
        advanceUntilIdle()

        Assertions.assertEquals(listOf(AddressSyncStep.ASK_BIOMETRY), stack)
        assertStepperAndTitleFor(AddressSyncStep.ASK_BIOMETRY)
    }

    @Test
    fun `GIVEN biometry not needed AND notifications required WHEN initConfiguration THEN ASK_NOTIFICATIONS on top`() =
        runTest {
            coEvery { canUseBiometryUseCase.strict() } returns false
            coEvery { shouldShowAskBiometryUseCase() } returns false
            coEvery { shouldAskPermissionUseCase(PUSH_PERMISSION) } returns true

            val model = createModel(this)
            val stack = model.stackNavigation.trackStack()

            model.initConfiguration()
            advanceUntilIdle()

            Assertions.assertEquals(listOf(AddressSyncStep.ASK_NOTIFICATIONS), stack)
            assertStepperAndTitleFor(AddressSyncStep.ASK_NOTIFICATIONS)
        }

    @Test
    fun `GIVEN biometry not needed AND notifications skipped WHEN initConfiguration THEN ADDRESS_SYNC on top`() =
        runTest {
            coEvery { canUseBiometryUseCase.strict() } returns false
            coEvery { shouldShowAskBiometryUseCase() } returns false
            coEvery { shouldAskPermissionUseCase(PUSH_PERMISSION) } returns false

            val model = createModel(this)
            val stack = model.stackNavigation.trackStack()

            model.initConfiguration()
            advanceUntilIdle()

            Assertions.assertEquals(listOf(AddressSyncStep.ADDRESS_SYNC), stack)
            assertStepperAndTitleFor(AddressSyncStep.ADDRESS_SYNC)
        }

    @Test
    fun `GIVEN notifications required WHEN Next ASK_NOTIFICATIONS THEN ASK_NOTIFICATIONS on top`() = runTest {
        coEvery { shouldAskPermissionUseCase(PUSH_PERMISSION) } returns true

        val model = createModel(this)
        val stack = model.stackNavigation.trackStack()

        model.onIntent(AddressSyncIntent.Next(step = AddressSyncStep.ASK_NOTIFICATIONS))
        advanceUntilIdle()

        Assertions.assertEquals(listOf(AddressSyncStep.ASK_NOTIFICATIONS), stack)
        assertStepperAndTitleFor(AddressSyncStep.ASK_NOTIFICATIONS)
    }

    @Test
    fun `GIVEN notifications skipped WHEN Next ASK_NOTIFICATIONS THEN ADDRESS_SYNC on top`() = runTest {
        coEvery { shouldAskPermissionUseCase(PUSH_PERMISSION) } returns false

        val model = createModel(this)
        val stack = model.stackNavigation.trackStack()

        model.onIntent(AddressSyncIntent.Next(step = AddressSyncStep.ASK_NOTIFICATIONS))
        advanceUntilIdle()

        Assertions.assertEquals(listOf(AddressSyncStep.ADDRESS_SYNC), stack)
        assertStepperAndTitleFor(AddressSyncStep.ADDRESS_SYNC)
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class CheckSyncRequired {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN sync and link state WHEN on the sync step THEN Ready only when something is missing`(
            model: SyncRequiredModel,
        ) = runTest {
            // Arrange
            coEvery { syncWalletOnDeviceInteractor.hasSomethingToSync(walletId, currencies) } returns
                model.hasSomethingToSync
            every { getWalletLinkStatusUseCase(walletId) } returns flowOf(model.isLinked)

            // Act
            val addressSyncModel = createModel(this)
            addressSyncModel.onIntent(AddressSyncIntent.Next(step = AddressSyncStep.ADDRESS_SYNC))
            advanceUntilIdle()

            // Assert
            Assertions.assertEquals(model.expected, addressSyncModel.state.value)
        }

        @Test
        fun `GIVEN nothing to sync AND permission screens WHEN the flow reaches the sync step THEN SUCCESS is on top`() =
            runTest {
                // Arrange
                coEvery { canUseBiometryUseCase.strict() } returns true
                coEvery { shouldShowAskBiometryUseCase() } returns true
                every { getWalletLinkStatusUseCase(walletId) } returns flowOf(true)
                coEvery { syncWalletOnDeviceInteractor.hasSomethingToSync(walletId, currencies) } returns
                    false
                val model = createModel(this)
                val stack = model.stackNavigation.trackStack()
                model.initConfiguration()
                advanceUntilIdle()
                val stackOnBiometry = stack.toList()

                // Act
                model.onIntent(AddressSyncIntent.Next(step = AddressSyncStep.ADDRESS_SYNC))
                advanceUntilIdle()

                // Assert
                Assertions.assertEquals(listOf(AddressSyncStep.ASK_BIOMETRY), stackOnBiometry)
                Assertions.assertEquals(listOf(AddressSyncStep.SUCCESS), stack)
                assertStepperAndTitleFor(AddressSyncStep.SUCCESS)
            }

        @Test
        fun `GIVEN account list fetch fails WHEN the flow reaches the sync step THEN a non-dismissable dialog is shown`() =
            runTest {
                // Arrange
                coEvery { multiWalletAccountListFetcher.invoke(any()) } returns
                    Either.Left(IllegalStateException("Test"))
                val message = slot<UiMessage>()
                val model = createModel(this)

                // Act
                model.initConfiguration()
                advanceUntilIdle()

                // Assert
                verify(exactly = 1) { uiMessageSender.send(capture(message)) }
                val dialog = message.captured as DialogMessage
                Assertions.assertEquals(
                    listOf(
                        resourceReference(R.string.common_something_went_wrong),
                        resourceReference(R.string.alert_button_try_again),
                        resourceReference(R.string.common_later),
                    ),
                    listOf(dialog.title, dialog.firstAction.title, dialog.secondAction?.title),
                )
                Assertions.assertFalse(dialog.isDismissable)
                Assertions.assertEquals(AddressSyncState.Loading, model.state.value)
                coVerify(exactly = 0) { syncWalletOnDeviceInteractor.hasSomethingToSync(any(), any()) }
            }

        @Test
        fun `GIVEN account list fetch failed WHEN Try again THEN the check runs again`() = runTest {
            // Arrange
            coEvery { multiWalletAccountListFetcher.invoke(any()) } returnsMany listOf(
                Either.Left(IllegalStateException("Test")),
                Either.Right(Unit),
            )
            val message = slot<UiMessage>()
            val model = createModel(this)
            model.initConfiguration()
            advanceUntilIdle()
            verify { uiMessageSender.send(capture(message)) }

            // Act
            (message.captured as DialogMessage).firstAction.onClick()
            advanceUntilIdle()

            // Assert
            coVerify(exactly = 2) { multiWalletAccountListFetcher.invoke(any()) }
            Assertions.assertEquals(AddressSyncState.Ready(), model.state.value)
        }

        @Test
        fun `GIVEN account list fetch failed WHEN Later THEN SUCCESS is on top`() = runTest {
            // Arrange
            coEvery { multiWalletAccountListFetcher.invoke(any()) } returns Either.Left(IllegalStateException("Test"))
            val message = slot<UiMessage>()
            val model = createModel(this)
            val stack = model.stackNavigation.trackStack()
            model.initConfiguration()
            advanceUntilIdle()
            verify { uiMessageSender.send(capture(message)) }

            // Act
            requireNotNull((message.captured as DialogMessage).secondAction).onClick()
            advanceUntilIdle()

            // Assert
            Assertions.assertEquals(listOf(AddressSyncStep.SUCCESS), stack)
            coVerify(exactly = 1) { multiWalletAccountListFetcher.invoke(any()) }
        }

        @Test
        fun `GIVEN the wallet has no account list WHEN model is created THEN only owner keys are checked`() = runTest {
            // Arrange
            coEvery { singleAccountListSupplier.getSyncOrNull(walletId) } returns null
            coEvery { syncWalletOnDeviceInteractor.hasSomethingToSync(walletId, emptyList()) } returns
                true

            // Act
            val model = createModel(this)
            advanceUntilIdle()

            // Assert
            coVerify(exactly = 1) { syncWalletOnDeviceInteractor.hasSomethingToSync(walletId, emptyList()) }
            Assertions.assertEquals(AddressSyncState.Ready(), model.state.value)
        }

        private fun provideTestModels() = listOf(
            SyncRequiredModel(hasSomethingToSync = true, isLinked = true, expected = AddressSyncState.Ready()),
            SyncRequiredModel(
                hasSomethingToSync = false,
                isLinked = false,
                expected = AddressSyncState.Ready(),
            ),
        )

        @Test
        fun `GIVEN fetch fails AND biometry is shown WHEN the sync step is reached THEN the dialog waits for it`() =
            runTest {
                // Arrange
                coEvery { canUseBiometryUseCase.strict() } returns true
                coEvery { shouldShowAskBiometryUseCase() } returns true
                coEvery { multiWalletAccountListFetcher.invoke(any()) } returns
                    Either.Left(IllegalStateException("Test"))
                val model = createModel(this)
                model.initConfiguration()
                advanceUntilIdle()
                verify(exactly = 0) { uiMessageSender.send(any()) }

                // Act
                model.onIntent(AddressSyncIntent.Next(step = AddressSyncStep.ADDRESS_SYNC))
                advanceUntilIdle()

                // Assert
                verify(exactly = 1) { uiMessageSender.send(any()) }
            }

        @Test
        fun `GIVEN account list fetch failed WHEN Try again fails too THEN the dialog is shown again`() = runTest {
            // Arrange
            coEvery { multiWalletAccountListFetcher.invoke(any()) } returns Either.Left(IllegalStateException("Test"))
            val message = slot<UiMessage>()
            val model = createModel(this)
            model.initConfiguration()
            advanceUntilIdle()
            verify { uiMessageSender.send(capture(message)) }

            // Act
            (message.captured as DialogMessage).firstAction.onClick()
            advanceUntilIdle()

            // Assert
            coVerify(exactly = 2) { multiWalletAccountListFetcher.invoke(any()) }
            verify(exactly = 2) { uiMessageSender.send(any()) }
            Assertions.assertEquals(AddressSyncState.Loading, model.state.value)
        }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class AccountListLoadFailedRecreation {

        @Test
        fun `GIVEN the load failed dialog WHEN the component is recreated THEN the dialog is shown again`() = runTest {
            // Arrange
            coEvery { multiWalletAccountListFetcher.invoke(any()) } returnsMany listOf(
                Either.Left(IllegalStateException("Test")),
                Either.Right(Unit),
            )
            val messages = mutableListOf<UiMessage>()
            val model = createModel(this)
            model.initConfiguration()
            advanceUntilIdle()

            // Act
            model.initConfiguration()
            advanceUntilIdle()
            verify(exactly = 2) { uiMessageSender.send(capture(messages)) }
            (messages.last() as DialogMessage).firstAction.onClick()
            advanceUntilIdle()

            // Assert
            Assertions.assertFalse((messages.last() as DialogMessage).isDismissable)
            Assertions.assertEquals(AddressSyncState.Ready(), model.state.value)
        }

        @ParameterizedTest
        @MethodSource("provideAnsweredModels")
        fun `GIVEN the load failed dialog was answered WHEN the component is recreated THEN the dialog is not shown`(
            model: AnsweredDialogModel,
        ) = runTest {
            // Arrange
            coEvery { multiWalletAccountListFetcher.invoke(any()) } returnsMany listOf(
                Either.Left(IllegalStateException("Test")),
                Either.Right(Unit),
            )
            val message = slot<UiMessage>()
            val addressSyncModel = createModel(this)
            addressSyncModel.initConfiguration()
            advanceUntilIdle()
            verify { uiMessageSender.send(capture(message)) }
            model.answer(message.captured as DialogMessage)
            advanceUntilIdle()

            // Act
            addressSyncModel.initConfiguration()
            advanceUntilIdle()

            // Assert
            verify(exactly = 1) { uiMessageSender.send(any()) }
        }

        private fun provideAnsweredModels() = listOf(
            AnsweredDialogModel(name = "Try again") { it.firstAction.onClick() },
            AnsweredDialogModel(name = "Later") { requireNotNull(it.secondAction).onClick() },
        )
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class Recreation {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN a step was reached WHEN the component is recreated THEN the same step is shown`(
            model: RecreationModel,
        ) = runTest {
            // Arrange
            every { simpleRestoreExperiments.isActivatedWalletSyncEnabled } returns model.isSyncStepEnabled
            model.arrange()
            val addressSyncModel = createModel(this)
            addressSyncModel.initConfiguration()
            advanceUntilIdle()
            model.reach(addressSyncModel)
            advanceUntilIdle()
            val recreatedStack = addressSyncModel.stackNavigation.trackStack(initial = listOf(AddressSyncStep.LOADING))

            // Act
            addressSyncModel.initConfiguration()
            advanceUntilIdle()

            // Assert
            Assertions.assertEquals(listOf(model.expected), recreatedStack)
            coVerify(exactly = 1) { canUseBiometryUseCase.strict() }
        }

        private fun provideTestModels() = listOf(
            RecreationModel(
                name = "nothing to sync",
                expected = AddressSyncStep.SUCCESS,
                arrange = {
                    coEvery { syncWalletOnDeviceInteractor.hasSomethingToSync(walletId, currencies) } returns false
                },
            ),
            RecreationModel(
                name = "synced",
                expected = AddressSyncStep.SUCCESS,
                reach = { it.onIntent(AddressSyncIntent.Sync) },
            ),
            RecreationModel(
                name = "account list fetch failed, Later",
                expected = AddressSyncStep.SUCCESS,
                arrange = {
                    coEvery { multiWalletAccountListFetcher.invoke(any()) } returns
                        Either.Left(IllegalStateException("Test"))
                },
                reach = {
                    val message = slot<UiMessage>()
                    verify { uiMessageSender.send(capture(message)) }
                    requireNotNull((message.captured as DialogMessage).secondAction).onClick()
                },
            ),
            RecreationModel(name = "sync step disabled", expected = AddressSyncStep.SUCCESS, isSyncStepEnabled = false),
            RecreationModel(name = "sync required", expected = AddressSyncStep.ADDRESS_SYNC),
        )
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class SyncStepDisabled {

        @BeforeEach
        fun disableSyncStep() {
            every { simpleRestoreExperiments.isActivatedWalletSyncEnabled } returns false
        }

        @Test
        fun `GIVEN sync step disabled WHEN model is created THEN stepper has 3 steps AND sync is not checked`() =
            runTest {
                // Act
                createModel(this)
                advanceUntilIdle()

                // Assert
                Assertions.assertEquals(
                    MultiWalletInnerNavigationState(stackSize = 1, stackMaxSize = 3),
                    testInnerNavigation.value,
                )
                coVerify(exactly = 0) { multiWalletAccountListFetcher.invoke(any()) }
                coVerify(exactly = 0) { syncWalletOnDeviceInteractor.hasSomethingToSync(any(), any()) }
                verify(exactly = 1) { simpleRestoreExperiments.isActivatedWalletSyncEnabled }
            }

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN sync step disabled WHEN permissions are done THEN SUCCESS is on top as the last step`(
            model: SyncStepDisabledModel,
        ) = runTest {
            // Arrange
            coEvery { shouldAskPermissionUseCase(PUSH_PERMISSION) } returns false
            val addressSyncModel = createModel(this)
            val stack = addressSyncModel.stackNavigation.trackStack()

            // Act
            model.act(addressSyncModel)
            advanceUntilIdle()

            // Assert
            Assertions.assertEquals(listOf(AddressSyncStep.SUCCESS), stack)
            Assertions.assertEquals(
                MultiWalletInnerNavigationState(stackSize = 3, stackMaxSize = 3),
                testInnerNavigation.value,
            )
        }

        private fun provideTestModels() = listOf(
            SyncStepDisabledModel(name = "no permission screens") { it.initConfiguration() },
            SyncStepDisabledModel(name = "notifications answered") {
                it.onIntent(AddressSyncIntent.Next(step = AddressSyncStep.ADDRESS_SYNC))
            },
            SyncStepDisabledModel(name = "notifications skipped") {
                it.onIntent(AddressSyncIntent.Next(step = AddressSyncStep.ASK_NOTIFICATIONS))
            },
        )
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class SyncSuccess {

        @Test
        fun `GIVEN Ready WHEN keys are derived THEN SUCCESS step is on top AND the wallet balance is refreshed`() =
            runTest {
                // Arrange
                val model = createModel(this)
                val stack = model.stackNavigation.trackStack()
                advanceUntilIdle()

                // Act
                model.onIntent(AddressSyncIntent.Sync)
                advanceUntilIdle()

                // Assert
                coVerify(exactly = 1) { syncWalletOnDeviceInteractor(walletId, currencies) }
                coVerify(exactly = 0) { linkWalletToDeviceUseCase(any()) }
                coVerify(exactly = 1) { walletBalanceFetcher(WalletBalanceFetcher.Params(userWalletId = walletId)) }
                verify(exactly = 0) { uiMessageSender.send(any()) }
                Assertions.assertEquals(listOf(AddressSyncStep.SUCCESS), stack)
                Assertions.assertEquals(AddressSyncStep.SUCCESS.pageNumber, testInnerNavigation.value.stackSize)
            }

        @Test
        fun `GIVEN the balance refresh is slow WHEN keys are derived THEN SUCCESS step does not wait for it`() =
            runTest {
                // Arrange
                val balance = CompletableDeferred<Either<Throwable, Unit>>()
                coEvery { walletBalanceFetcher(any()) } coAnswers { balance.await() }
                val model = createModel(this)
                val stack = model.stackNavigation.trackStack()
                advanceUntilIdle()

                // Act
                model.onIntent(AddressSyncIntent.Sync)
                advanceUntilIdle()

                // Assert
                Assertions.assertEquals(listOf(AddressSyncStep.SUCCESS), stack)
                balance.complete(Either.Right(Unit))
            }

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN no missing keys WHEN Sync THEN the wallet is linked only when needed AND SUCCESS step is on top`(
            model: LinkSuccessModel,
        ) = runTest {
            // Arrange
            coEvery { syncWalletOnDeviceInteractor(walletId, currencies) } returns
                synced(DerivationOutcome.NOTHING_MISSING)
            every { getWalletLinkStatusUseCase(walletId) } returns flowOf(model.isLinked)
            coEvery { linkWalletToDeviceUseCase(userWallet) } returns model.link
            val addressSyncModel = createModel(this)
            val stack = addressSyncModel.stackNavigation.trackStack()
            advanceUntilIdle()

            // Act
            addressSyncModel.onIntent(AddressSyncIntent.Sync)
            advanceUntilIdle()

            // Assert
            coVerify(exactly = model.expectedLinkCalls) { linkWalletToDeviceUseCase(userWallet) }
            verify(exactly = 0) { uiMessageSender.send(any()) }
            Assertions.assertEquals(listOf(AddressSyncStep.SUCCESS), stack)
        }

        @ParameterizedTest
        @MethodSource("provideRegistrationModels")
        fun `GIVEN a card tap WHEN Sync THEN the tap registration decides whether to link again`(
            model: RegistrationSuccessModel,
        ) = runTest {
            // Arrange
            coEvery { syncWalletOnDeviceInteractor(walletId, currencies) } returns
                synced(model.derivation, model.registration)
            every { getWalletLinkStatusUseCase(walletId) } returns flowOf(model.isLinked)
            val addressSyncModel = createModel(this)
            val stack = addressSyncModel.stackNavigation.trackStack()
            advanceUntilIdle()

            // Act
            addressSyncModel.onIntent(AddressSyncIntent.Sync)
            advanceUntilIdle()

            // Assert
            coVerify(exactly = model.expectedLinkCalls) { linkWalletToDeviceUseCase(userWallet) }
            verify(exactly = 0) { uiMessageSender.send(any()) }
            Assertions.assertEquals(listOf(AddressSyncStep.SUCCESS), stack)
        }

        private fun provideRegistrationModels() = listOf(
            RegistrationSuccessModel(ColdWalletRegistrationOutcome.Registered, isLinked = false, expectedLinkCalls = 0),
            RegistrationSuccessModel(ColdWalletRegistrationOutcome.Skipped, isLinked = true, expectedLinkCalls = 0),
            RegistrationSuccessModel(ColdWalletRegistrationOutcome.Skipped, isLinked = false, expectedLinkCalls = 1),
            RegistrationSuccessModel(
                registration = ColdWalletRegistrationOutcome.Failed(reason = "Test"),
                isLinked = true,
                expectedLinkCalls = 0,
            ),
            RegistrationSuccessModel(
                registration = ColdWalletRegistrationOutcome.Registered,
                isLinked = false,
                expectedLinkCalls = 0,
                derivation = DerivationOutcome.NOTHING_MISSING,
            ),
            RegistrationSuccessModel(
                registration = ColdWalletRegistrationOutcome.Failed(reason = "Test"),
                isLinked = true,
                expectedLinkCalls = 0,
                derivation = DerivationOutcome.NOTHING_MISSING,
            ),
        )

        @Test
        fun `GIVEN a sync in progress WHEN Sync is tapped again THEN sync runs once`() = runTest {
            // Arrange
            val result = CompletableDeferred<Either<Throwable, WalletSyncOutcome>>()
            coEvery { syncWalletOnDeviceInteractor(walletId, currencies) } coAnswers { result.await() }
            val model = createModel(this)
            advanceUntilIdle()
            model.onIntent(AddressSyncIntent.Sync)
            advanceUntilIdle()

            // Act
            model.onIntent(AddressSyncIntent.Sync)
            advanceUntilIdle()
            val stateWhileSyncing = model.state.value
            result.complete(synced(DerivationOutcome.DERIVED))
            advanceUntilIdle()

            // Assert
            Assertions.assertEquals(AddressSyncState.Ready(isSyncing = true), stateWhileSyncing)
            coVerify(exactly = 1) { syncWalletOnDeviceInteractor(walletId, currencies) }
        }

        private fun provideTestModels() = listOf(
            LinkSuccessModel(isLinked = true, link = Either.Right(true), expectedLinkCalls = 0),
            LinkSuccessModel(isLinked = false, link = Either.Right(true), expectedLinkCalls = 1),
            LinkSuccessModel(isLinked = false, link = Either.Left(WalletLinkError.NotSupported), expectedLinkCalls = 1),
        )
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class SyncFailure {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN Ready WHEN sync does not complete THEN button is idle AND only the expected dialog is shown`(
            model: SyncFailureModel,
        ) = runTest {
            // Arrange
            coEvery { syncWalletOnDeviceInteractor(walletId, currencies) } returns model.derivation
            every { getWalletLinkStatusUseCase(walletId) } returns flowOf(false)
            every { getUserWalletUseCase(walletId) } returns model.userWallet
            coEvery { linkWalletToDeviceUseCase(any()) } returns model.link
            val messages = mutableListOf<UiMessage>()
            val addressSyncModel = createModel(this)
            advanceUntilIdle()

            // Act
            addressSyncModel.onIntent(AddressSyncIntent.Sync)
            advanceUntilIdle()

            // Assert
            verify(exactly = model.expectedDialogTitles.size) { uiMessageSender.send(capture(messages)) }
            Assertions.assertEquals(model.expectedDialogTitles, messages.map { (it as DialogMessage).title })
            Assertions.assertEquals(AddressSyncState.Ready(isSyncing = false), addressSyncModel.state.value)
            coVerify(exactly = 0) { walletBalanceFetcher(any()) }
        }

        @Test
        fun `GIVEN sync fails WHEN the dialog is shown THEN it matches the design`() = runTest {
            // Arrange
            coEvery { syncWalletOnDeviceInteractor(walletId, currencies) } returns
                Either.Left(IllegalStateException("Test"))
            val message = slot<UiMessage>()
            val model = createModel(this)
            advanceUntilIdle()

            // Act
            model.onIntent(AddressSyncIntent.Sync)
            advanceUntilIdle()

            // Assert
            verify(exactly = 1) { uiMessageSender.send(capture(message)) }
            val dialog = message.captured as DialogMessage
            Assertions.assertEquals(
                listOf(
                    resourceReference(R.string.common_something_went_wrong),
                    resourceReference(R.string.common_try_again_later),
                    resourceReference(R.string.alert_button_try_again),
                    resourceReference(R.string.common_later),
                ),
                listOf(dialog.title, dialog.message, dialog.firstAction.title, dialog.secondAction?.title),
            )
        }

        @Test
        fun `GIVEN the failed dialog WHEN Try again THEN sync runs again`() = runTest {
            // Arrange
            coEvery { syncWalletOnDeviceInteractor(walletId, currencies) } returnsMany listOf(
                Either.Left(IllegalStateException("Test")),
                synced(DerivationOutcome.DERIVED),
            )
            val message = slot<UiMessage>()
            val model = createModel(this)
            val stack = model.stackNavigation.trackStack()
            advanceUntilIdle()
            model.onIntent(AddressSyncIntent.Sync)
            advanceUntilIdle()
            verify { uiMessageSender.send(capture(message)) }

            // Act
            (message.captured as DialogMessage).firstAction.onClick()
            advanceUntilIdle()

            // Assert
            coVerify(exactly = 2) { syncWalletOnDeviceInteractor(walletId, currencies) }
            Assertions.assertEquals(listOf(AddressSyncStep.SUCCESS), stack)
        }

        @Test
        fun `GIVEN the failed dialog WHEN Later THEN SUCCESS step is on top`() = runTest {
            // Arrange
            coEvery { syncWalletOnDeviceInteractor(walletId, currencies) } returns
                Either.Left(IllegalStateException("Test"))
            val message = slot<UiMessage>()
            val model = createModel(this)
            val stack = model.stackNavigation.trackStack()
            advanceUntilIdle()
            model.onIntent(AddressSyncIntent.Sync)
            advanceUntilIdle()
            verify { uiMessageSender.send(capture(message)) }

            // Act
            requireNotNull((message.captured as DialogMessage).secondAction).onClick()
            advanceUntilIdle()

            // Assert
            Assertions.assertEquals(listOf(AddressSyncStep.SUCCESS), stack)
            coVerify(exactly = 1) { syncWalletOnDeviceInteractor(walletId, currencies) }
        }

        private fun provideTestModels() = listOf(
            SyncFailureModel(derivation = Either.Left(TangemSdkError.UserCancelled()), expectedDialogTitles = emptyList()),
            SyncFailureModel(derivation = Either.Left(TangemSdkError.WalletNotFound()), expectedDialogTitles = emptyList()),
            SyncFailureModel(
                derivation = Either.Left(IllegalStateException("Test")),
                expectedDialogTitles = listOf(syncFailedTitle),
            ),
            SyncFailureModel(
                derivation = synced(DerivationOutcome.NOTHING_DERIVED),
                expectedDialogTitles = listOf(Dialogs.wrongWalletTapped().title),
            ),
            SyncFailureModel(link = Either.Left(WalletLinkError.Cancelled), expectedDialogTitles = emptyList()),
            SyncFailureModel(link = Either.Left(WalletLinkError.WrongCard), expectedDialogTitles = emptyList()),
            SyncFailureModel(
                link = Either.Left(WalletLinkError.Failed(WalletLinkError.Failed.Stage.Submit, reason = "Test")),
                expectedDialogTitles = listOf(syncFailedTitle),
            ),
            SyncFailureModel(
                derivation = synced(DerivationOutcome.DERIVED, ColdWalletRegistrationOutcome.Failed(reason = "Test")),
                expectedDialogTitles = listOf(syncFailedTitle),
            ),
            SyncFailureModel(
                derivation = synced(
                    DerivationOutcome.NOTHING_MISSING,
                    ColdWalletRegistrationOutcome.Failed(reason = "Test"),
                ),
                expectedDialogTitles = listOf(syncFailedTitle),
            ),
            SyncFailureModel(
                userWallet = Either.Left(GetUserWalletError.UserWalletNotFound),
                expectedDialogTitles = listOf(syncFailedTitle),
            ),
            SyncFailureModel(
                derivation = tapped(DerivationOutcome.DERIVED, isTangemPaySynced = false),
                expectedDialogTitles = listOf(syncFailedTitle),
            ),
            SyncFailureModel(
                derivation = tapped(DerivationOutcome.NOTHING_MISSING, isTangemPaySynced = false),
                expectedDialogTitles = listOf(syncFailedTitle),
            ),
            SyncFailureModel(
                derivation = tapped(DerivationOutcome.NOTHING_DERIVED, isTangemPaySynced = false),
                expectedDialogTitles = listOf(Dialogs.wrongWalletTapped().title),
            ),
        )

        private val syncFailedTitle = resourceReference(R.string.common_something_went_wrong)
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class ExistingWalletEvents {

        @Test
        fun `GIVEN biometry is asked WHEN initConfiguration THEN Biometric Screen Opened is sent once`() = runTest {
            // Arrange
            coEvery { canUseBiometryUseCase.strict() } returns true
            coEvery { shouldShowAskBiometryUseCase() } returns true
            val model = createModel(this)

            // Act
            model.initConfiguration()
            advanceUntilIdle()
            model.initConfiguration()
            advanceUntilIdle()

            // Assert
            Assertions.assertEquals(
                listOf(OnboardingEntryEvent.BiometricScreenOpened(AnalyticsParam.ScreensSources.ExistingWallet)),
                sentEvents(),
            )
        }

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN biometry screen WHEN answered THEN Biometry is sent AND notifications are next`(
            model: BiometryAnswerModel,
        ) = runTest {
            // Arrange
            coEvery { shouldAskPermissionUseCase(PUSH_PERMISSION) } returns true
            val addressSyncModel = createModel(this)
            val stack = addressSyncModel.stackNavigation.trackStack()

            // Act
            addressSyncModel.onIntent(AddressSyncIntent.BiometryAnswered(isAllowed = model.isAllowed))
            advanceUntilIdle()

            // Assert
            verify(exactly = 1) {
                analyticsEventHandler.send(
                    OnboardingEntryEvent.Biometric(model.state, AnalyticsParam.ScreensSources.ExistingWallet),
                )
            }
            Assertions.assertEquals(listOf(AddressSyncStep.ASK_NOTIFICATIONS), stack)
        }

        @Test
        fun `GIVEN sync is required WHEN the sync step is shown AND recreated THEN Sync Screen Opened is sent once`() =
            runTest {
                // Arrange
                val model = createModel(this)

                // Act
                model.initConfiguration()
                advanceUntilIdle()
                model.initConfiguration()
                advanceUntilIdle()

                // Assert
                Assertions.assertEquals(listOf(ExistingWallet.SyncScreenOpened()), sentEvents())
            }

        @Test
        fun `GIVEN sync is required AND biometry screen WHEN the check ends THEN Sync Screen Opened waits for the step`() =
            runTest {
                // Arrange
                coEvery { canUseBiometryUseCase.strict() } returns true
                coEvery { shouldShowAskBiometryUseCase() } returns true
                val model = createModel(this)
                model.initConfiguration()
                advanceUntilIdle()
                verify(exactly = 0) { analyticsEventHandler.send(ofType<ExistingWallet.SyncScreenOpened>()) }

                // Act
                model.onIntent(AddressSyncIntent.Next(step = AddressSyncStep.ADDRESS_SYNC))
                advanceUntilIdle()

                // Assert
                verify(exactly = 1) { analyticsEventHandler.send(ExistingWallet.SyncScreenOpened()) }
            }

        @ParameterizedTest
        @MethodSource("provideDoneModels")
        fun `GIVEN a way to Done WHEN Done is shown AND recreated THEN Done Screen Opened is sent once with Synced`(
            model: DoneModel,
        ) = runTest {
            // Arrange
            every { simpleRestoreExperiments.isActivatedWalletSyncEnabled } returns model.isSyncStepEnabled
            model.arrange()
            val addressSyncModel = createModel(this)
            addressSyncModel.initConfiguration()
            advanceUntilIdle()

            // Act
            model.reach(this, addressSyncModel)
            advanceUntilIdle()
            addressSyncModel.initConfiguration()
            advanceUntilIdle()

            // Assert
            verify(exactly = 1) { analyticsEventHandler.send(ofType<ExistingWallet.DoneScreenOpened>()) }
            verify(exactly = 1) { analyticsEventHandler.send(ExistingWallet.DoneScreenOpened(model.isSynced)) }
        }

        @Test
        fun `GIVEN nothing to sync WHEN the check ends THEN Sync Screen Opened is not sent`() = runTest {
            // Arrange
            coEvery { syncWalletOnDeviceInteractor.hasSomethingToSync(walletId, currencies) } returns false
            val model = createModel(this)

            // Act
            model.initConfiguration()
            advanceUntilIdle()

            // Assert
            verify(exactly = 0) { analyticsEventHandler.send(ofType<ExistingWallet.SyncScreenOpened>()) }
        }

        @Test
        fun `GIVEN a sync in progress WHEN Sync is tapped again THEN Button Sync Wallet is sent once`() = runTest {
            // Arrange
            val result = CompletableDeferred<Either<Throwable, WalletSyncOutcome>>()
            coEvery { syncWalletOnDeviceInteractor(walletId, currencies) } coAnswers { result.await() }
            val model = createModel(this)
            advanceUntilIdle()

            // Act
            model.onIntent(AddressSyncIntent.Sync)
            advanceUntilIdle()
            model.onIntent(AddressSyncIntent.Sync)
            advanceUntilIdle()
            result.complete(synced(DerivationOutcome.DERIVED))
            advanceUntilIdle()

            // Assert
            verify(exactly = 1) { analyticsEventHandler.send(ExistingWallet.ButtonSyncWallet()) }
        }

        @Test
        fun `GIVEN sync fails twice WHEN Try again AND then Later THEN the buttons carry the failed attempt`() = runTest {
            // Arrange
            coEvery { syncWalletOnDeviceInteractor(walletId, currencies) } returns
                Either.Left(IllegalStateException("Test"))
            val messages = mutableListOf<UiMessage>()
            val model = createModel(this)
            advanceUntilIdle()
            model.onIntent(AddressSyncIntent.Sync)
            advanceUntilIdle()
            verify { uiMessageSender.send(capture(messages)) }

            // Act
            (messages.last() as DialogMessage).firstAction.onClick()
            advanceUntilIdle()
            verify { uiMessageSender.send(capture(messages)) }
            requireNotNull((messages.last() as DialogMessage).secondAction).onClick()
            advanceUntilIdle()

            // Assert
            Assertions.assertEquals(
                listOf(
                    ExistingWallet.ButtonSyncWallet(),
                    ExistingWallet.ButtonTryAgain(attempt = 1),
                    ExistingWallet.ButtonLater(attempt = 2),
                ),
                sentEvents().filter { it is ExistingWallet.ButtonSyncWallet || it.isRetryButton() },
            )
            verify(exactly = 1) { analyticsEventHandler.send(ExistingWallet.ButtonSyncWallet()) }
        }

        @Test
        fun `GIVEN account list fetch failed WHEN Try again AND Later THEN no retry button event is sent`() = runTest {
            // Arrange
            coEvery { multiWalletAccountListFetcher.invoke(any()) } returns Either.Left(IllegalStateException("Test"))
            val messages = mutableListOf<UiMessage>()
            val model = createModel(this)
            model.initConfiguration()
            advanceUntilIdle()
            verify { uiMessageSender.send(capture(messages)) }

            // Act
            (messages.last() as DialogMessage).firstAction.onClick()
            advanceUntilIdle()
            verify { uiMessageSender.send(capture(messages)) }
            requireNotNull((messages.last() as DialogMessage).secondAction).onClick()
            advanceUntilIdle()

            // Assert
            Assertions.assertEquals(emptyList<AnalyticsEvent>(), sentEvents().filter { it.isRetryButton() })
        }

        @ParameterizedTest
        @MethodSource("provideIncompleteModels")
        fun `GIVEN the wallet still needs linking WHEN Sync THEN Sync Incomplete is sent only after a card tap`(
            model: SyncIncompleteModel,
        ) = runTest {
            // Arrange
            coEvery { syncWalletOnDeviceInteractor(walletId, currencies) } returns model.derivation
            every { getWalletLinkStatusUseCase(walletId) } returns flowOf(false)
            every { getUserWalletUseCase(walletId) } returns Either.Right(mockk<UserWallet.Cold>())
            coEvery { linkWalletToDeviceUseCase(any()) } returns model.link
            val addressSyncModel = createModel(this)
            advanceUntilIdle()

            // Act
            addressSyncModel.onIntent(AddressSyncIntent.Sync)
            advanceUntilIdle()

            // Assert
            verify(exactly = model.expectedCount) { analyticsEventHandler.send(ExistingWallet.SyncIncomplete(1)) }
            verify(exactly = model.expectedCount) {
                analyticsEventHandler.send(ofType<ExistingWallet.SyncIncomplete>())
            }
        }

        @ParameterizedTest
        @MethodSource("provideDoneModels")
        fun `GIVEN a way to Done WHEN Finish is tapped THEN Button Finish carries Synced AND Onboarding Finished`(
            model: DoneModel,
        ) = runTest {
            // Arrange
            val addressSyncModel = reachDone(model)
            clearMocks(analyticsEventHandler, answers = false)

            // Act
            addressSyncModel.onIntent(AddressSyncIntent.Finish)

            // Assert
            Assertions.assertEquals(
                listOf(
                    ExistingWallet.ButtonFinish(model.isSynced),
                    Onboarding.Finished(AnalyticsParam.ScreensSources.ExistingWallet),
                ),
                sentEvents(),
            )
        }

        @ParameterizedTest
        @MethodSource("provideLeaveDoneModels")
        fun `GIVEN Done WHEN it is left more than once THEN each event is sent once`(model: LeaveDoneModel) = runTest {
            // Arrange
            val addressSyncModel = reachDone(provideDoneModels().first { it.isSynced && it.isSyncStepEnabled })
            clearMocks(analyticsEventHandler, answers = false)

            // Act
            model.intents.forEach(addressSyncModel::onIntent)

            // Assert
            Assertions.assertEquals(model.expected, sentEvents())
        }

        @Test
        fun `GIVEN two sync attempts with a second tap WHEN both end THEN Sync Incomplete carries each attempt`() =
            runTest {
                // Arrange
                coEvery { syncWalletOnDeviceInteractor(walletId, currencies) } returns
                    tapped(DerivationOutcome.NOTHING_MISSING)
                every { getWalletLinkStatusUseCase(walletId) } returns flowOf(false)
                every { getUserWalletUseCase(walletId) } returns Either.Right(mockk<UserWallet.Cold>())
                coEvery { linkWalletToDeviceUseCase(any()) } returnsMany listOf(
                    Either.Left(WalletLinkError.WrongCard),
                    Either.Right(true),
                )
                val model = createModel(this)
                advanceUntilIdle()
                model.onIntent(AddressSyncIntent.Sync)
                advanceUntilIdle()

                // Act
                model.onIntent(AddressSyncIntent.Sync)
                advanceUntilIdle()

                // Assert
                Assertions.assertEquals(
                    listOf(ExistingWallet.SyncIncomplete(attempt = 1), ExistingWallet.SyncIncomplete(attempt = 2)),
                    sentEvents().filterIsInstance<ExistingWallet.SyncIncomplete>(),
                )
            }

        @Test
        fun `GIVEN biometry is asked WHEN initConfiguration runs twice before the first step THEN it is shown once`() =
            runTest {
                // Arrange
                coEvery { canUseBiometryUseCase.strict() } returns true
                coEvery { shouldShowAskBiometryUseCase() } returns true
                val model = createModel(this)

                // Act
                model.initConfiguration()
                model.initConfiguration()
                advanceUntilIdle()

                // Assert
                coVerify(exactly = 1) { canUseBiometryUseCase.strict() }
                verify(exactly = 1) {
                    analyticsEventHandler.send(
                        OnboardingEntryEvent.BiometricScreenOpened(AnalyticsParam.ScreensSources.ExistingWallet),
                    )
                }
            }

        private fun TestScope.reachDone(model: DoneModel): AddressSyncModel {
            every { simpleRestoreExperiments.isActivatedWalletSyncEnabled } returns model.isSyncStepEnabled
            model.arrange()
            val addressSyncModel = createModel(this)
            addressSyncModel.initConfiguration()
            advanceUntilIdle()
            model.reach(this, addressSyncModel)
            advanceUntilIdle()
            return addressSyncModel
        }

        private fun provideLeaveDoneModels() = listOf(
            LeaveDoneModel(
                name = "Finish twice",
                intents = listOf(AddressSyncIntent.Finish, AddressSyncIntent.Finish),
                expected = listOf(
                    ExistingWallet.ButtonFinish(isSynced = true),
                    Onboarding.Finished(AnalyticsParam.ScreensSources.ExistingWallet),
                ),
            ),
            LeaveDoneModel(
                name = "Finish, then back",
                intents = listOf(AddressSyncIntent.Finish, AddressSyncIntent.ExitFromDone),
                expected = listOf(
                    ExistingWallet.ButtonFinish(isSynced = true),
                    Onboarding.Finished(AnalyticsParam.ScreensSources.ExistingWallet),
                ),
            ),
            LeaveDoneModel(
                name = "back, then Finish",
                intents = listOf(AddressSyncIntent.ExitFromDone, AddressSyncIntent.Finish),
                expected = listOf(Onboarding.Finished(AnalyticsParam.ScreensSources.ExistingWallet)),
            ),
            LeaveDoneModel(
                name = "back",
                intents = listOf(AddressSyncIntent.ExitFromDone),
                expected = listOf(Onboarding.Finished(AnalyticsParam.ScreensSources.ExistingWallet)),
            ),
        )

        private fun provideTestModels() = listOf(
            BiometryAnswerModel(isAllowed = true, state = OnboardingEntryEvent.Biometric.State.On),
            BiometryAnswerModel(isAllowed = false, state = OnboardingEntryEvent.Biometric.State.Off),
        )

        private fun provideDoneModels() = listOf(
            DoneModel(
                name = "nothing to sync",
                isSynced = true,
                arrange = {
                    coEvery { syncWalletOnDeviceInteractor.hasSomethingToSync(walletId, currencies) } returns false
                },
            ),
            DoneModel(name = "synced", isSynced = true, reach = { it.onIntent(AddressSyncIntent.Sync) }),
            DoneModel(
                name = "sync failed, Later",
                isSynced = false,
                arrange = {
                    coEvery { syncWalletOnDeviceInteractor(walletId, currencies) } returns
                        Either.Left(IllegalStateException("Test"))
                },
                reach = {
                    val message = slot<UiMessage>()
                    it.onIntent(AddressSyncIntent.Sync)
                    advanceUntilIdle()
                    verify { uiMessageSender.send(capture(message)) }
                    requireNotNull((message.captured as DialogMessage).secondAction).onClick()
                },
            ),
            DoneModel(name = "sync step disabled", isSynced = false, isSyncStepEnabled = false),
        )

        private fun provideIncompleteModels() = listOf(
            SyncIncompleteModel(
                name = "tapped, linking needed",
                derivation = tapped(DerivationOutcome.NOTHING_MISSING),
                expectedCount = 1,
            ),
            SyncIncompleteModel(
                name = "tapped, the second tap is cancelled",
                derivation = tapped(DerivationOutcome.NOTHING_MISSING),
                link = Either.Left(WalletLinkError.Cancelled),
                expectedCount = 1,
            ),
            SyncIncompleteModel(
                name = "tapped, already registered without a tap",
                derivation = tapped(DerivationOutcome.NOTHING_MISSING),
                link = Either.Right(false),
                expectedCount = 0,
            ),
            SyncIncompleteModel(
                name = "tapped, nonce request failed before the tap",
                derivation = tapped(DerivationOutcome.NOTHING_MISSING),
                link = Either.Left(WalletLinkError.Failed(WalletLinkError.Failed.Stage.Nonce, reason = "Test")),
                expectedCount = 0,
            ),
            SyncIncompleteModel(
                name = "no tap before linking",
                derivation = synced(DerivationOutcome.NOTHING_MISSING),
                expectedCount = 0,
            ),
            SyncIncompleteModel(
                name = "registered on the tap",
                derivation = synced(DerivationOutcome.DERIVED, ColdWalletRegistrationOutcome.Registered),
                expectedCount = 0,
            ),
        )
    }

    private fun sentEvents(): List<AnalyticsEvent> {
        val events = mutableListOf<AnalyticsEvent>()
        verify(atLeast = 0) { analyticsEventHandler.send(capture(events)) }
        return events
    }

    private fun AnalyticsEvent.isRetryButton(): Boolean =
        this is ExistingWallet.ButtonTryAgain || this is ExistingWallet.ButtonLater

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class SyncFinishedAnalytics {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN a sync attempt WHEN it ends THEN Sync Finished is sent with its result and taps`(
            model: SyncResultModel,
        ) = runTest {
            // Arrange
            coEvery { syncWalletOnDeviceInteractor(walletId, currencies) } returns model.derivation
            every { getWalletLinkStatusUseCase(walletId) } returns flowOf(model.isLinked)
            every { getUserWalletUseCase(walletId) } returns Either.Right(model.userWallet)
            coEvery { linkWalletToDeviceUseCase(any()) } returns model.link
            val addressSyncModel = createModel(this)
            advanceUntilIdle()

            // Act
            addressSyncModel.onIntent(AddressSyncIntent.Sync)
            advanceUntilIdle()

            // Assert
            verify(exactly = 1) { analyticsEventHandler.send(model.expected) }
        }

        @Test
        fun `GIVEN the user cancels the card tap WHEN Sync THEN nothing is sent`() = runTest {
            // Arrange
            coEvery { syncWalletOnDeviceInteractor(walletId, currencies) } returns
                Either.Left(TangemSdkError.UserCancelled())
            val addressSyncModel = createModel(this)
            advanceUntilIdle()

            // Act
            addressSyncModel.onIntent(AddressSyncIntent.Sync)
            advanceUntilIdle()

            // Assert
            verify(exactly = 0) { analyticsEventHandler.send(ofType<SyncFinished>()) }
        }

        @Test
        fun `GIVEN the user cancels linking WHEN Sync THEN nothing is sent`() = runTest {
            // Arrange
            coEvery { syncWalletOnDeviceInteractor(walletId, currencies) } returns
                synced(DerivationOutcome.NOTHING_MISSING)
            every { getWalletLinkStatusUseCase(walletId) } returns flowOf(false)
            every { getUserWalletUseCase(walletId) } returns Either.Right(mockk<UserWallet.Cold>())
            coEvery { linkWalletToDeviceUseCase(any()) } returns Either.Left(WalletLinkError.Cancelled)
            val addressSyncModel = createModel(this)
            advanceUntilIdle()

            // Act
            addressSyncModel.onIntent(AddressSyncIntent.Sync)
            advanceUntilIdle()

            // Assert
            verify(exactly = 0) { analyticsEventHandler.send(ofType<SyncFinished>()) }
        }

        @ParameterizedTest
        @MethodSource("provideCountModels")
        fun `GIVEN missing keys before and after WHEN Sync THEN counts and result follow what is left`(
            model: SyncCountsModel,
        ) = runTest {
            // Arrange
            coEvery { syncWalletOnDeviceInteractor.countMissingKeysByAccount(walletId, any()) } returnsMany
                listOf(listOf(3, 2), model.missingKeysAfter)
            coEvery { syncWalletOnDeviceInteractor(walletId, currencies) } returns model.derivation
            val addressSyncModel = createModel(this)
            advanceUntilIdle()

            // Act
            addressSyncModel.onIntent(AddressSyncIntent.Sync)
            advanceUntilIdle()

            // Assert
            verify(exactly = 1) { analyticsEventHandler.send(model.expected) }
        }

        @Test
        fun `GIVEN the event is still being prepared WHEN Try again THEN sync runs again`() = runTest {
            // Arrange
            val missingKeysAfter = CompletableDeferred<List<Int>>()
            var countCalls = 0
            coEvery { syncWalletOnDeviceInteractor.countMissingKeysByAccount(walletId, any()) } coAnswers {
                if (++countCalls == 2) missingKeysAfter.await() else emptyList()
            }
            coEvery { syncWalletOnDeviceInteractor(walletId, currencies) } returnsMany listOf(
                Either.Left(IllegalStateException("Test")),
                synced(DerivationOutcome.DERIVED),
            )
            val message = slot<UiMessage>()
            val addressSyncModel = createModel(this)
            advanceUntilIdle()
            addressSyncModel.onIntent(AddressSyncIntent.Sync)
            advanceUntilIdle()
            verify { uiMessageSender.send(capture(message)) }

            // Act
            (message.captured as DialogMessage).firstAction.onClick()
            advanceUntilIdle()

            // Assert
            coVerify(exactly = 2) { syncWalletOnDeviceInteractor(walletId, currencies) }
            missingKeysAfter.complete(emptyList())
        }

        @Test
        fun `GIVEN a failed attempt WHEN Sync again THEN taps and Tangem Pay are counted from the new attempt only`() =
            runTest {
                // Arrange
                coEvery { syncWalletOnDeviceInteractor(walletId, currencies) } returnsMany listOf(
                    tapped(DerivationOutcome.NOTHING_DERIVED, isTangemPaySynced = false),
                    synced(DerivationOutcome.DERIVED),
                )
                val addressSyncModel = createModel(this)
                advanceUntilIdle()
                addressSyncModel.onIntent(AddressSyncIntent.Sync)
                advanceUntilIdle()
                clearMocks(analyticsEventHandler, answers = false)

                // Act
                addressSyncModel.onIntent(AddressSyncIntent.Sync)
                advanceUntilIdle()

                // Assert
                verify(exactly = 1) {
                    analyticsEventHandler.send(syncFinished(SyncFinished.Result.Success, durationMillis = 0))
                }
            }

        private fun provideTestModels(): List<SyncResultModel> {
            val coldWallet = mockk<UserWallet.Cold>()
            val sdkError = TangemSdkError.WalletNotFound()
            val unknownError = TangemSdkError.ExceptionError(null)
            return listOf(
                SyncResultModel(
                    derivation = tapped(DerivationOutcome.DERIVED),
                    expected = syncFinished(SyncFinished.Result.Success, taps = 1),
                ),
                SyncResultModel(
                    derivation = Either.Left(sdkError),
                    expected = syncFinished(SyncFinished.Result.Failed, taps = 1, errorCode = sdkError.code),
                ),
                SyncResultModel(
                    derivation = Either.Left(unknownError),
                    expected = syncFinished(SyncFinished.Result.Failed, taps = 1, errorCode = unknownError.code),
                ),
                SyncResultModel(
                    derivation = Either.Left(IllegalStateException()),
                    expected = syncFinished(SyncFinished.Result.Failed),
                ),
                SyncResultModel(
                    derivation = tapped(DerivationOutcome.NOTHING_DERIVED),
                    expected = syncFinished(SyncFinished.Result.Failed, taps = 1),
                ),
                SyncResultModel(
                    derivation = synced(DerivationOutcome.DERIVED, ColdWalletRegistrationOutcome.Failed("reason")),
                    isLinked = false,
                    expected = syncFinished(SyncFinished.Result.Failed),
                ),
                SyncResultModel(
                    derivation = synced(DerivationOutcome.NOTHING_MISSING),
                    isLinked = false,
                    userWallet = coldWallet,
                    link = Either.Right(true),
                    expected = syncFinished(SyncFinished.Result.Success, taps = 1),
                ),
                SyncResultModel(
                    derivation = synced(DerivationOutcome.NOTHING_MISSING),
                    isLinked = false,
                    userWallet = coldWallet,
                    link = Either.Right(false),
                    expected = syncFinished(SyncFinished.Result.Success),
                ),
                SyncResultModel(
                    derivation = synced(DerivationOutcome.NOTHING_MISSING),
                    isLinked = false,
                    userWallet = coldWallet,
                    link = Either.Left(WalletLinkError.WrongCard),
                    expected = syncFinished(SyncFinished.Result.Failed, taps = 1),
                ),
                SyncResultModel(
                    derivation = synced(DerivationOutcome.NOTHING_MISSING),
                    isLinked = false,
                    userWallet = coldWallet,
                    link = Either.Left(WalletLinkError.Failed(WalletLinkError.Failed.Stage.Nonce, "reason")),
                    expected = syncFinished(SyncFinished.Result.Failed),
                ),
                SyncResultModel(
                    derivation = synced(DerivationOutcome.NOTHING_MISSING),
                    isLinked = false,
                    userWallet = coldWallet,
                    link = Either.Left(WalletLinkError.Failed(WalletLinkError.Failed.Stage.Submit, "reason")),
                    expected = syncFinished(SyncFinished.Result.Failed, taps = 1),
                ),
                SyncResultModel(
                    derivation = synced(DerivationOutcome.NOTHING_MISSING),
                    isLinked = false,
                    userWallet = coldWallet,
                    link = Either.Left(WalletLinkError.NotSupported),
                    expected = syncFinished(SyncFinished.Result.Success),
                ),
                SyncResultModel(
                    derivation = synced(DerivationOutcome.NOTHING_MISSING),
                    isLinked = false,
                    userWallet = mockk<UserWallet.Hot>(),
                    link = Either.Right(true),
                    expected = syncFinished(SyncFinished.Result.Success),
                ),
            )
        }

        private fun provideCountModels() = listOf(
            SyncCountsModel(
                derivation = tapped(DerivationOutcome.DERIVED, isTangemPaySynced = true),
                missingKeysAfter = listOf(0, 0),
                expected = syncFinished(SyncFinished.Result.Success, taps = 1, tokens = 5, isTangemPaySynced = true),
            ),
            SyncCountsModel(
                derivation = tapped(DerivationOutcome.DERIVED),
                missingKeysAfter = listOf(0, 1),
                expected = syncFinished(SyncFinished.Result.Partial, taps = 1, tokens = 4, failedAccounts = 1),
            ),
            SyncCountsModel(
                derivation = tapped(DerivationOutcome.DERIVED, isTangemPaySynced = false),
                missingKeysAfter = listOf(0, 0),
                expected = syncFinished(SyncFinished.Result.Partial, taps = 1, tokens = 5, isTangemPaySynced = false),
            ),
            SyncCountsModel(
                derivation = tapped(DerivationOutcome.NOTHING_MISSING, isTangemPaySynced = false),
                missingKeysAfter = listOf(0, 0),
                expected = syncFinished(SyncFinished.Result.Partial, taps = 1, tokens = 5, isTangemPaySynced = false),
            ),
            SyncCountsModel(
                derivation = tapped(DerivationOutcome.NOTHING_DERIVED, isTangemPaySynced = false),
                missingKeysAfter = listOf(3, 2),
                expected = syncFinished(SyncFinished.Result.Failed, taps = 1, failedAccounts = 2, isTangemPaySynced = false),
            ),
            SyncCountsModel(
                derivation = Either.Left(IllegalStateException()),
                missingKeysAfter = listOf(3, 2),
                expected = syncFinished(SyncFinished.Result.Failed, failedAccounts = 2),
            ),
        )
    }

    private fun assertStepperAndTitleFor(step: AddressSyncStep) {
        Assertions.assertEquals(step.pageNumber, testInnerNavigation.value.stackSize)
        verify {
            titleProvider.changeTitle(
                title = OnboardingTitle(
                    text = resourceReference(step.stringId!!),
                    shouldForceTitle = true,
                ),
            )
        }
    }

    private fun StackNavigation<AddressSyncStep>.trackStack(
        initial: List<AddressSyncStep> = emptyList(),
    ): List<AddressSyncStep> {
        val tracked = initial.toMutableList()
        subscribe { event ->
            val newStack = event.transformer(tracked.toList())
            tracked.clear()
            tracked.addAll(newStack)
        }
        return tracked
    }

    private fun createCurrency(): CryptoCurrency = mockk {
        every { network } returns mockk()
        every { id.rawCurrencyId } returns null
    }

    private fun createModel(testScope: TestScope): AddressSyncModel {
        return AddressSyncModel(
            dispatchers = testScope.createTestingCoroutineDispatcherProvider(),
            shouldShowAskBiometryUseCase = shouldShowAskBiometryUseCase,
            canUseBiometryUseCase = canUseBiometryUseCase,
            shouldAskPermissionUseCase = shouldAskPermissionUseCase,
            multiWalletAccountListFetcher = multiWalletAccountListFetcher,
            singleAccountListSupplier = singleAccountListSupplier,
            syncWalletOnDeviceInteractor = syncWalletOnDeviceInteractor,
            getUserWalletUseCase = getUserWalletUseCase,
            getWalletLinkStatusUseCase = getWalletLinkStatusUseCase,
            linkWalletToDeviceUseCase = linkWalletToDeviceUseCase,
            walletBalanceFetcher = walletBalanceFetcher,
            uiMessageSender = uiMessageSender,
            analyticsEventHandler = analyticsEventHandler,
            currentTimeProvider = currentTimeProvider,
            simpleRestoreExperiments = simpleRestoreExperiments,
            paramsContainer = paramsContainer,
        )
    }

    internal data class SyncRequiredModel(
        val hasSomethingToSync: Boolean,
        val isLinked: Boolean,
        val expected: AddressSyncState,
    )

    internal data class BiometryAnswerModel(val isAllowed: Boolean, val state: OnboardingEntryEvent.Biometric.State)

    internal class DoneModel(
        private val name: String,
        val isSynced: Boolean,
        val isSyncStepEnabled: Boolean = true,
        val arrange: () -> Unit = {},
        val reach: TestScope.(AddressSyncModel) -> Unit = {},
    ) {
        override fun toString(): String = name
    }

    internal class AnsweredDialogModel(private val name: String, val answer: (DialogMessage) -> Unit) {
        override fun toString(): String = name
    }

    internal class LeaveDoneModel(
        private val name: String,
        val intents: List<AddressSyncIntent>,
        val expected: List<AnalyticsEvent>,
    ) {
        override fun toString(): String = name
    }

    internal class SyncIncompleteModel(
        private val name: String,
        val derivation: Either<Throwable, WalletSyncOutcome>,
        val expectedCount: Int,
        val link: Either<WalletLinkError, Boolean> = Either.Right(true),
    ) {
        override fun toString(): String = name
    }

    internal class RecreationModel(
        private val name: String,
        val expected: AddressSyncStep,
        val isSyncStepEnabled: Boolean = true,
        val arrange: () -> Unit = {},
        val reach: (AddressSyncModel) -> Unit = {},
    ) {
        override fun toString(): String = name
    }

    internal class SyncStepDisabledModel(private val name: String, val act: (AddressSyncModel) -> Unit) {
        override fun toString(): String = name
    }

    internal data class LinkSuccessModel(
        val isLinked: Boolean,
        val link: Either<WalletLinkError, Boolean>,
        val expectedLinkCalls: Int,
    )

    internal data class RegistrationSuccessModel(
        val registration: ColdWalletRegistrationOutcome,
        val isLinked: Boolean,
        val expectedLinkCalls: Int,
        val derivation: DerivationOutcome = DerivationOutcome.DERIVED,
    )

    internal data class SyncResultModel(
        val derivation: Either<Throwable, WalletSyncOutcome>,
        val expected: SyncFinished,
        val isLinked: Boolean = true,
        val userWallet: UserWallet = mockk(),
        val link: Either<WalletLinkError, Boolean> = Either.Right(true),
    )

    internal data class SyncCountsModel(
        val derivation: Either<Throwable, WalletSyncOutcome>,
        val missingKeysAfter: List<Int>,
        val expected: SyncFinished,
    )

    internal data class SyncFailureModel(
        val derivation: Either<Throwable, WalletSyncOutcome> = synced(DerivationOutcome.NOTHING_MISSING),
        val userWallet: Either<GetUserWalletError, UserWallet> = Either.Right(mockk()),
        val link: Either<WalletLinkError, Boolean> = Either.Right(true),
        val expectedDialogTitles: List<TextReference?>,
    )
}

private fun synced(
    derivation: DerivationOutcome,
    registration: ColdWalletRegistrationOutcome? = null,
): Either<Throwable, WalletSyncOutcome> = Either.Right(WalletSyncOutcome(derivation, registration))

private fun tapped(
    derivation: DerivationOutcome,
    isTangemPaySynced: Boolean? = null,
): Either<Throwable, WalletSyncOutcome> = Either.Right(
    WalletSyncOutcome(
        derivation = derivation,
        registration = null,
        isCardTapped = true,
        isTangemPaySynced = isTangemPaySynced,
    ),
)

@Suppress("LongParameterList")
private fun syncFinished(
    result: SyncFinished.Result,
    taps: Int = 0,
    tokens: Int = 0,
    failedAccounts: Int = 0,
    isTangemPaySynced: Boolean? = null,
    errorCode: Int? = null,
    durationMillis: Long = DURATION_MILLIS,
) = SyncFinished(
    result = result,
    tapsCount = taps,
    durationMillis = durationMillis,
    tokensCount = tokens,
    failedAccountsCount = failedAccounts,
    isTangemPaySynced = isTangemPaySynced,
    errorCode = errorCode,
)

private const val START_MILLIS = 1_000L
private const val DURATION_MILLIS = 15_300L