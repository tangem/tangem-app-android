package com.tangem.features.onboarding.v2.addresssync.model

import arrow.core.Either
import com.arkivanov.decompose.router.stack.StackNavigation
import com.tangem.core.decompose.model.ParamsContainer
import com.tangem.core.decompose.ui.UiMessage
import com.tangem.core.decompose.ui.UiMessageSender
import com.tangem.core.ui.message.DialogMessage
import com.tangem.core.ui.message.dialog.Dialogs
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.domain.account.models.AccountList
import com.tangem.domain.account.supplier.MultiAccountListSupplier
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.networks.multi.MultiNetworkStatusFetcher
import com.tangem.domain.settings.CanUseBiometryUseCase
import com.tangem.domain.settings.ShouldAskPermissionUseCase
import com.tangem.domain.settings.ShouldShowAskBiometryUseCase
import com.tangem.domain.staking.StakingIdFactory
import com.tangem.domain.staking.multi.MultiStakingBalanceFetcher
import com.tangem.domain.tokens.MultiWalletAccountListFetcher
import com.tangem.domain.wallets.usecase.DerivationOutcome
import com.tangem.domain.wallets.usecase.DeriveCurrencyAndOwnerKeysUseCase
import com.tangem.features.onboarding.v2.TitleProvider
import com.tangem.features.onboarding.v2.addresssync.navigation.AddressSyncStep
import com.tangem.features.onboarding.v2.multiwallet.api.OnboardingMultiWalletComponent
import com.tangem.features.onboarding.v2.multiwallet.impl.MultiWalletInnerNavigationState
import com.tangem.features.onboarding.v2.multiwallet.impl.child.MultiWalletChildParams
import com.tangem.features.onboarding.v2.title.OnboardingTitle
import com.tangem.features.pushnotifications.api.utils.PUSH_PERMISSION
import com.tangem.test.core.ProvideTestModels
import com.tangem.test.core.createTestingCoroutineDispatcherProvider
import io.mockk.*
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest

@OptIn(ExperimentalCoroutinesApi::class)
internal class AddressSyncModelTest {

    private val shouldShowAskBiometryUseCase: ShouldShowAskBiometryUseCase = mockk()
    private val canUseBiometryUseCase: CanUseBiometryUseCase = mockk()
    private val shouldAskPermissionUseCase: ShouldAskPermissionUseCase = mockk()
    private val multiWalletAccountListFetcher: MultiWalletAccountListFetcher = mockk()
    private val multiAccountListSupplier: MultiAccountListSupplier = mockk()
    private val deriveCurrencyAndOwnerKeysUseCase: DeriveCurrencyAndOwnerKeysUseCase = mockk()
    private val paramsContainer: ParamsContainer = mockk()
    private val multiNetworkStatusFetcher: MultiNetworkStatusFetcher = mockk()
    private val multiStakingBalanceFetcher: MultiStakingBalanceFetcher = mockk()
    private val stakingIdFactory: StakingIdFactory = mockk()
    private val uiMessageSender: UiMessageSender = mockk(relaxUnitFun = true)
    private val testInnerNavigation = MutableStateFlow(
        value = MultiWalletInnerNavigationState(
            stackSize = 0,
            stackMaxSize = 0,
        )
    )
    private val titleProvider: TitleProvider = mockk(relaxUnitFun = true)
    private val walletId = UserWalletId("011")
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
        coEvery { canUseBiometryUseCase.strict() } returns false
        coEvery { shouldShowAskBiometryUseCase() } returns false
        coEvery { shouldAskPermissionUseCase(PUSH_PERMISSION) } returns false
        coEvery { multiWalletAccountListFetcher.invoke(any()) } returns Either.Right(Unit)
        coEvery { deriveCurrencyAndOwnerKeysUseCase(any(), any()) } returns Either.Right(DerivationOutcome.DERIVED)
        every { multiAccountListSupplier() } returns flowOf(
            listOf(AccountList.empty(userWalletId = walletId)),
        )
        every { paramsContainer.require<MultiWalletChildParams>() } returns params
    }

    @Test
    fun `WHEN model is created THEN inner navigation stack size and max size are set`() = runTest {
        createModel(this)

        val state = testInnerNavigation.value
        Assertions.assertEquals(AddressSyncStep.ASK_BIOMETRY.pageNumber, state.stackSize)
        Assertions.assertEquals(4, state.stackMaxSize)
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

    @Test
    fun `GIVEN multiAccountListSupplier emits no currencies WHEN model is created THEN state is Exit`() = runTest {
        every { multiAccountListSupplier() } returns flowOf(
            listOf(
                AccountList.empty(
                    userWalletId = walletId,
                    cryptoCurrencies = emptyList(),
                ),
            ),
        )

        val model = createModel(this)
        advanceUntilIdle()

        coVerify {
            multiWalletAccountListFetcher.invoke(
                params = MultiWalletAccountListFetcher.Params(userWalletId = walletId)
            )
        }
        Assertions.assertEquals(AddressSyncState.Exit, model.state.value)
    }

    @Test
    fun `GIVEN multiAccountListSupplier emits currencies WHEN model is created THEN state is Success`() = runTest {
        val currencies = listOf<CryptoCurrency>(mockk(), mockk(), mockk())
        every { multiAccountListSupplier() } returns flowOf(
            listOf(
                AccountList.empty(
                    userWalletId = walletId,
                    cryptoCurrencies = currencies,
                ),
            ),
        )

        val model = createModel(this)
        advanceUntilIdle()

        coVerify {
            multiWalletAccountListFetcher.invoke(
                params = MultiWalletAccountListFetcher.Params(userWalletId = walletId)
            )
        }
        Assertions.assertEquals(
            AddressSyncState.Success(currencies),
            model.state.value,
        )
    }

    @Test
    fun `WHEN multiWalletAccountListFetcher emits error WHEN model is created THEN get Exit state`() = runTest {
        val currencies = listOf<CryptoCurrency>(mockk(), mockk(), mockk())
        coEvery { multiWalletAccountListFetcher.invoke(any()) } returns Either.Left(
            value = IllegalStateException("Test")
        )

        every { multiAccountListSupplier() } returns flowOf(
            listOf(
                AccountList.empty(
                    userWalletId = walletId,
                    cryptoCurrencies = currencies,
                ),
            ),
        )

        val model = createModel(this)
        advanceUntilIdle()

        coVerify {
            multiWalletAccountListFetcher.invoke(
                params = MultiWalletAccountListFetcher.Params(userWalletId = walletId)
            )
        }
        Assertions.assertEquals(
            AddressSyncState.Exit,
            model.state.value,
        )
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN success state WHEN Sync AND the card derives keys THEN SUCCESS step is on top`(
        outcome: DerivationOutcome,
    ) = runTest {
        val currencies = listOf<CryptoCurrency>(
            mockk { every { network } returns mockk() },
            mockk { every { network } returns mockk() },
            mockk { every { network } returns mockk() },
        )
        every { multiAccountListSupplier() } returns flowOf(
            listOf(
                AccountList.empty(
                    userWalletId = walletId,
                    cryptoCurrencies = currencies,
                ),
            ),
        )
        coEvery { deriveCurrencyAndOwnerKeysUseCase(walletId, currencies) } returns Either.Right(outcome)
        coEvery { multiNetworkStatusFetcher.invoke(any()) } returns Either.Right(Unit)
        coEvery {
            stakingIdFactory.create(userWalletId = walletId, cryptoCurrency = any())
        } returns Either.Right(mockk())
        coEvery { multiStakingBalanceFetcher(any()) } returns Either.Right(Unit)

        val model = createModel(this)
        val stack = model.stackNavigation.trackStack()
        advanceUntilIdle()

        model.onIntent(AddressSyncIntent.Sync)
        advanceUntilIdle()

        coVerify { deriveCurrencyAndOwnerKeysUseCase(walletId, currencies) }
        coVerify { multiNetworkStatusFetcher.invoke(any()) }
        coVerify { multiStakingBalanceFetcher(any()) }
        verify(exactly = 0) { uiMessageSender.send(any()) }
        Assertions.assertEquals(listOf(AddressSyncStep.SUCCESS), stack)
        Assertions.assertEquals(AddressSyncStep.SUCCESS.pageNumber, testInnerNavigation.value.stackSize)
    }

    @Test
    fun `GIVEN success state WHEN Sync AND derive fails THEN button loading is reset`() = runTest {
        val currencies = listOf<CryptoCurrency>(mockk(), mockk(), mockk())
        every { multiAccountListSupplier() } returns flowOf(
            listOf(
                AccountList.empty(
                    userWalletId = walletId,
                    cryptoCurrencies = currencies,
                ),
            ),
        )
        coEvery { deriveCurrencyAndOwnerKeysUseCase(walletId, currencies) } returns Either.Left(
            value = IllegalStateException("Test"),
        )

        val model = createModel(this)
        advanceUntilIdle()

        model.onIntent(AddressSyncIntent.Sync)
        advanceUntilIdle()

        coVerify { deriveCurrencyAndOwnerKeysUseCase(walletId, currencies) }
        Assertions.assertEquals(
            AddressSyncState.Success(currencies = currencies, isButtonLoading = false),
            model.state.value,
        )
    }

    @Test
    fun `GIVEN success state WHEN Sync AND the card derives nothing THEN the wrong card dialog is shown`() = runTest {
        // Arrange
        val currencies = listOf<CryptoCurrency>(mockk(), mockk(), mockk())
        every { multiAccountListSupplier() } returns flowOf(
            listOf(AccountList.empty(userWalletId = walletId, cryptoCurrencies = currencies)),
        )
        coEvery { deriveCurrencyAndOwnerKeysUseCase(walletId, currencies) } returns
            Either.Right(DerivationOutcome.NOTHING_DERIVED)
        val message = slot<UiMessage>()

        val model = createModel(this)
        advanceUntilIdle()

        // Act
        model.onIntent(AddressSyncIntent.Sync)
        advanceUntilIdle()

        // Assert
        verify(exactly = 1) { uiMessageSender.send(capture(message)) }
        Assertions.assertEquals(Dialogs.wrongWalletTapped().message, (message.captured as DialogMessage).message)
        Assertions.assertEquals(
            AddressSyncState.Success(currencies = currencies, isButtonLoading = false),
            model.state.value,
        )
        coVerify(exactly = 0) { multiNetworkStatusFetcher.invoke(any()) }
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

    private fun StackNavigation<AddressSyncStep>.trackStack(): List<AddressSyncStep> {
        val tracked = mutableListOf<AddressSyncStep>()
        subscribe { event ->
            val newStack = event.transformer(tracked.toList())
            tracked.clear()
            tracked.addAll(newStack)
        }
        return tracked
    }

    private fun createModel(testScope: TestScope): AddressSyncModel {
        return AddressSyncModel(
            dispatchers = testScope.createTestingCoroutineDispatcherProvider(),
            shouldShowAskBiometryUseCase = shouldShowAskBiometryUseCase,
            canUseBiometryUseCase = canUseBiometryUseCase,
            shouldAskPermissionUseCase = shouldAskPermissionUseCase,
            multiWalletAccountListFetcher = multiWalletAccountListFetcher,
            multiAccountListSupplier = multiAccountListSupplier,
            deriveCurrencyAndOwnerKeysUseCase = deriveCurrencyAndOwnerKeysUseCase,
            multiNetworkStatusFetcher = multiNetworkStatusFetcher,
            multiStakingBalanceFetcher = multiStakingBalanceFetcher,
            stakingIdFactory = stakingIdFactory,
            uiMessageSender = uiMessageSender,
            paramsContainer = paramsContainer,
        )
    }

    companion object {

        @JvmStatic
        fun provideTestModels() = listOf(DerivationOutcome.DERIVED, DerivationOutcome.NOTHING_MISSING)
    }
}