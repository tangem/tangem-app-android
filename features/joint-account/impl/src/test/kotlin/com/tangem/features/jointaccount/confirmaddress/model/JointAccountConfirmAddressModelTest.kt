package com.tangem.features.jointaccount.confirmaddress.model

import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.decompose.model.MutableParamsContainer
import com.tangem.core.navigation.Router
import com.tangem.core.decompose.ui.UiMessageSender
import com.tangem.core.navigation.share.ShareManager
import com.tangem.core.ui.ds2.image.TangemIconUM
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.wrappedList
import com.tangem.core.ui.message.DialogMessage
import com.tangem.domain.account.models.AccountList
import com.tangem.domain.account.supplier.SingleAccountListSupplier
import com.tangem.domain.account.supplier.SingleAccountSupplier
import com.tangem.domain.common.wallets.UserWalletsListRepository
import com.tangem.domain.feedback.GetWalletMetaInfoUseCase
import com.tangem.domain.feedback.models.WalletMetaInfo
import com.tangem.domain.jointaccount.model.JointAccount
import com.tangem.domain.jointaccount.model.JointAccountConfirmationError
import com.tangem.domain.jointaccount.model.JointAccountFlowError
import com.tangem.domain.jointaccount.polling.JointAccountPollingCoordinator
import com.tangem.domain.jointaccount.supplier.SingleJointAccountListSupplier
import com.tangem.domain.jointaccount.usecase.ConfirmJointAccountUseCase
import com.tangem.domain.jointaccount.verifier.JointAccountCompositionVerifier
import com.tangem.domain.models.StatusSource
import com.tangem.domain.models.account.Account
import com.tangem.domain.models.account.AccountId
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.wallets.models.errors.GetUserWalletError
import com.tangem.domain.wallets.usecase.EnsureWalletLinkedUseCase
import com.tangem.domain.wallets.usecase.GetUserWalletUseCase
import com.tangem.feature.usedesk.api.UsedeskFeatureEntry
import com.tangem.features.jointaccount.analytics.JointAccountAnalyticsEvent.AccountConfirmed
import com.tangem.features.jointaccount.analytics.JointAccountAnalyticsEvent.ButtonAddressDoesntMatch
import com.tangem.features.jointaccount.analytics.JointAccountAnalyticsEvent.ConfirmAddressScreenOpened
import com.tangem.features.jointaccount.analytics.JointAccountAnalyticsEvent.ErrorSource
import com.tangem.features.jointaccount.analytics.JointAccountAnalyticsEvent.JointAccountError
import com.tangem.features.jointaccount.compromised.JointAccountCompromiseCallback
import com.tangem.features.jointaccount.compromised.JointAccountCompromiseWatcher
import com.tangem.features.jointaccount.confirmaddress.JointAccountConfirmAddressComponent
import com.tangem.test.core.ProvideTestModels
import com.tangem.test.core.createTestingCoroutineDispatcherProvider
import com.tangem.test.mock.MockAccounts
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.coVerifyOrder
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource
import com.tangem.core.res.R as CoreResR
import com.tangem.core.ui.R as CoreUiR

@OptIn(ExperimentalCoroutinesApi::class)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class JointAccountConfirmAddressModelTest {

    private val router: Router = mockk(relaxed = true)
    private val onActivated: () -> Unit = mockk(relaxed = true)
    private val compromiseCallback: JointAccountCompromiseCallback = mockk(relaxed = true)
    private val uiMessageSender: UiMessageSender = mockk(relaxed = true)
    private val shareManager: ShareManager = mockk(relaxed = true)
    private val supplier: SingleJointAccountListSupplier = mockk()
    private val singleAccountSupplier: SingleAccountSupplier = mockk()
    private val confirmUseCase: ConfirmJointAccountUseCase = mockk()
    private val getUserWalletUseCase: GetUserWalletUseCase = mockk()
    private val ensureWalletLinkedUseCase: EnsureWalletLinkedUseCase = mockk()
    private val userWallet: UserWallet = mockk()
    private val userWalletsListRepository: UserWalletsListRepository = mockk()
    private val getWalletMetaInfoUseCase: GetWalletMetaInfoUseCase = mockk()
    private val pollingCoordinator: JointAccountPollingCoordinator = mockk()
    private val analyticsEventHandler: AnalyticsEventHandler = mockk(relaxed = true)
    private val compositionVerifier: JointAccountCompositionVerifier = mockk()
    private val singleAccountListSupplier: SingleAccountListSupplier = mockk()

    private val jointAccount = MockAccounts.createJointAccount(userWalletId = USER_WALLET_ID)

    @BeforeEach
    fun resetMocks() {
        clearMocks(
            analyticsEventHandler,
            router,
            onActivated,
            uiMessageSender,
            shareManager,
            supplier,
            singleAccountSupplier,
            confirmUseCase,
            getUserWalletUseCase,
            ensureWalletLinkedUseCase,
            userWalletsListRepository,
            getWalletMetaInfoUseCase,
            pollingCoordinator,
            compromiseCallback,
            compositionVerifier,
            singleAccountListSupplier,
        )
        every { pollingCoordinator.poll(walletId = any()) } returns emptyFlow()
        val localAccount = mockk<Account.Joint> {
            every { accountId } returns AccountId.forJointAccount(USER_WALLET_ID, ACCOUNT_ID).getOrNull()!!
        }
        every { singleAccountListSupplier(USER_WALLET_ID) } returns
            flowOf(mockk<AccountList> { every { accounts } returns listOf(localAccount) })
        coEvery { compositionVerifier.isVerified(account = any(), jointAccount = any()) } returns true
        val coldWallet = mockk<UserWallet.Cold> {
            every { walletId } returns USER_WALLET_ID
        }
        every { userWalletsListRepository.userWallets } returns MutableStateFlow(listOf(coldWallet))
        every { supplier.invoke(userWalletId = USER_WALLET_ID) } returns flowOf(listOf(confirmingAccount()))
        every { singleAccountSupplier.filterJointAccount(accountId = any()) } returns flowOf(jointAccount)
        every { getUserWalletUseCase(USER_WALLET_ID) } returns userWallet.right()
        coEvery { ensureWalletLinkedUseCase(userWallet) } returns true
    }

    @Test
    fun `GIVEN confirming account WHEN model created THEN the safe address is shown`() = runTest {
        // Act
        val model = createModel()

        // Assert
        assertThat(model.uiState.value.address).isEqualTo(SAFE_ADDRESS)
    }

    @Test
    fun `GIVEN no safe address yet WHEN model created THEN no address and no share message`() = runTest {
        // Arrange
        every { supplier.invoke(userWalletId = USER_WALLET_ID) } returns
            flowOf(listOf(confirmingAccount().copy(safeAddress = null)))

        // Act
        val model = createModel()

        // Assert
        assertThat(model.uiState.value.address).isNull()
        assertThat(model.uiState.value.shareMessage).isNull()
    }

    @Test
    fun `GIVEN the composition does not verify WHEN model created THEN no address is shown and it is reported`() =
        runTest {
            // Arrange
            coEvery { compositionVerifier.isVerified(account = any(), jointAccount = any()) } returns false

            // Act
            val model = createModel()

            // Assert
            assertThat(model.uiState.value.address).isNull()
            assertThat(model.uiState.value.shareMessage).isNull()
            verify(exactly = 1) { compromiseCallback.onCompromised() }
        }

    @ParameterizedTest
    @MethodSource("provideCompromisedUpdates")
    fun `GIVEN shown address WHEN an update does not verify THEN the address stays and it is reported once`(
        update: JointAccount,
    ) = runTest {
        // Arrange
        val shown = confirmingAccount()
        val accounts = MutableStateFlow(listOf(shown))
        every { supplier.invoke(userWalletId = USER_WALLET_ID) } returns accounts
        coEvery { compositionVerifier.isVerified(account = any(), jointAccount = update) } returns false
        val model = createModel()

        // Act
        accounts.value = listOf(update)
        advanceUntilIdle()
        accounts.value = listOf(shown)
        advanceUntilIdle()

        // Assert
        assertThat(model.uiState.value.address).isEqualTo(SAFE_ADDRESS)
        verify(exactly = 1) { compromiseCallback.onCompromised() }
    }

    private fun provideCompromisedUpdates() = listOf(
        confirmingAccount().copy(safeAddress = "0x5afe000000000000000000000000000000000002"),
        confirmingAccount().copy(members = confirmingAccount().members.dropLast(n = 1)),
    )

    @Test
    fun `GIVEN cold wallet WHEN model created THEN the confirm button carries the card icon`() = runTest {
        // Act
        val model = createModel()

        // Assert
        assertThat(model.uiState.value.buttonIcon).isEqualTo(TangemIconUM.Icon(iconRes = CoreUiR.drawable.ic_tangem_24))
    }

    @Test
    fun `GIVEN hot wallet WHEN model created THEN the confirm button carries no icon`() = runTest {
        // Arrange
        val hotWallet = mockk<UserWallet.Hot> {
            every { walletId } returns USER_WALLET_ID
        }
        every { userWalletsListRepository.userWallets } returns MutableStateFlow(listOf(hotWallet))

        // Act
        val model = createModel()

        // Assert
        assertThat(model.uiState.value.buttonIcon).isNull()
    }

    @Test
    fun `GIVEN address WHEN model created THEN share message asks to confirm the address`() = runTest {
        // Act
        val model = createModel()

        // Assert
        assertThat(model.uiState.value.shareMessage).isEqualTo(
            resourceReference(
                id = CoreResR.string.joint_account_confirm_address_share_message,
                formatArgs = wrappedList(SAFE_ADDRESS),
            ),
        )
    }

    @Test
    fun `GIVEN address WHEN share clicked THEN the message is shared`() = runTest {
        // Arrange
        val model = createModel()

        // Act
        model.uiState.value.onShareClick(SHARE_MESSAGE)

        // Assert
        verify(exactly = 1) { shareManager.shareText(text = SHARE_MESSAGE) }
    }

    @Test
    fun `GIVEN wallet WHEN mismatch clicked THEN the support chat opens`() = runTest {
        // Arrange
        val metaInfo = WalletMetaInfo(userWalletId = USER_WALLET_ID)
        coEvery { getWalletMetaInfoUseCase(USER_WALLET_ID) } returns metaInfo.right()
        val model = createModel()

        // Act
        model.uiState.value.onMismatchClick()
        advanceUntilIdle()

        // Assert
        verify(exactly = 1) { router.push(UsedeskFeatureEntry(walletMetaInfo = metaInfo)) }
    }

    @Test
    fun `GIVEN signing in flight WHEN mismatch clicked THEN the support chat does not open`() = runTest {
        // Arrange
        val signing = CompletableDeferred<Unit>()
        coEvery { confirmUseCase(account = jointAccount, onConfirmed = any()) } coAnswers {
            signing.await()
            confirmingAccount().right()
        }
        coEvery { getWalletMetaInfoUseCase(USER_WALLET_ID) } returns WalletMetaInfo(USER_WALLET_ID).right()
        val model = createModel()
        model.uiState.value.onConfirmClick()
        advanceUntilIdle()

        // Act
        model.uiState.value.onMismatchClick()
        advanceUntilIdle()

        // Assert
        verify(exactly = 0) { router.push(any()) }
        verify(exactly = 0) { analyticsEventHandler.send(ofType<ButtonAddressDoesntMatch>()) }
        signing.complete(Unit)
    }

    @Test
    fun `GIVEN chat lookup pending WHEN confirm clicked before it resolves THEN the support chat does not open`() =
        runTest {
            // Arrange
            val lookup = CompletableDeferred<Unit>()
            val signing = CompletableDeferred<Unit>()
            coEvery { getWalletMetaInfoUseCase(USER_WALLET_ID) } coAnswers {
                lookup.await()
                WalletMetaInfo(USER_WALLET_ID).right()
            }
            coEvery { confirmUseCase(account = jointAccount, onConfirmed = any()) } coAnswers {
                signing.await()
                confirmingAccount().right()
            }
            val model = createModel()
            model.uiState.value.onMismatchClick()
            advanceUntilIdle()
            model.uiState.value.onConfirmClick()
            advanceUntilIdle()

            // Act
            lookup.complete(Unit)
            advanceUntilIdle()

            // Assert
            verify(exactly = 0) { router.push(any()) }
            signing.complete(Unit)
        }

    @Test
    fun `GIVEN the last signature activates the account WHEN confirm clicked THEN the flow is left as activated`() =
        runTest {
            // Arrange
            coEvery { confirmUseCase(account = jointAccount, onConfirmed = any()) } returns
                confirmingAccount().copy(status = JointAccount.Status.ACTIVE).right()
            val model = createModel()

            // Act
            model.uiState.value.onConfirmClick()
            advanceUntilIdle()

            // Assert
            verify(exactly = 1) { onActivated() }
            verify(exactly = 0) { router.pop() }
            verify(exactly = 0) { uiMessageSender.send(any()) }
            assertThat(model.uiState.value.isConfirming).isFalse()
        }

    @Test
    fun `GIVEN linked wallet WHEN confirm clicked THEN the link is ensured before confirming`() = runTest {
        // Arrange
        coEvery { confirmUseCase(account = jointAccount, onConfirmed = any()) } returns confirmingAccount().right()
        val model = createModel()

        // Act
        model.uiState.value.onConfirmClick()
        advanceUntilIdle()

        // Assert
        coVerifyOrder {
            ensureWalletLinkedUseCase(userWallet)
            confirmUseCase(account = jointAccount, onConfirmed = any())
        }
    }

    @Test
    fun `GIVEN wallet link refused WHEN confirm clicked THEN nothing is signed and the button stops loading`() =
        runTest {
            // Arrange
            coEvery { ensureWalletLinkedUseCase(userWallet) } returns false
            val model = createModel()

            // Act
            model.uiState.value.onConfirmClick()
            advanceUntilIdle()

            // Assert
            coVerify(exactly = 0) { confirmUseCase(account = any(), onConfirmed = any()) }
            verify(exactly = 0) { uiMessageSender.send(any()) }
            verify(exactly = 0) { router.pop() }
            verify(exactly = 0) { onActivated() }
            assertThat(model.uiState.value.isConfirming).isFalse()
        }

    @Test
    fun `GIVEN wallet link sheet is open WHEN confirm clicked again THEN the button loads and the link is asked once`() =
        runTest {
            // Arrange
            val linking = CompletableDeferred<Boolean>()
            coEvery { ensureWalletLinkedUseCase(userWallet) } coAnswers { linking.await() }
            val model = createModel()

            // Act
            model.uiState.value.onConfirmClick()
            advanceUntilIdle()
            model.uiState.value.onConfirmClick()
            advanceUntilIdle()

            // Assert
            assertThat(model.uiState.value.isConfirming).isTrue()
            coVerify(exactly = 1) { ensureWalletLinkedUseCase(userWallet) }
            linking.complete(false)
        }

    @Test
    fun `GIVEN wallet not found WHEN confirm clicked THEN the account is confirmed without the link check`() = runTest {
        // Arrange
        every { getUserWalletUseCase(USER_WALLET_ID) } returns GetUserWalletError.UserWalletNotFound.left()
        coEvery { confirmUseCase(account = jointAccount, onConfirmed = any()) } returns confirmingAccount().right()
        val model = createModel()

        // Act
        model.uiState.value.onConfirmClick()
        advanceUntilIdle()

        // Assert
        coVerify(exactly = 1) { confirmUseCase(account = jointAccount, onConfirmed = any()) }
        coVerify(exactly = 0) { ensureWalletLinkedUseCase(any()) }
    }

    @Test
    fun `GIVEN others are still to confirm WHEN confirm clicked THEN the screen pops without a snackbar`() = runTest {
        // Arrange — the members screen behind shows who is still due, a toast would only duplicate it
        coEvery { confirmUseCase(account = jointAccount, onConfirmed = any()) } returns confirmingAccount().right()
        val model = createModel()

        // Act
        model.uiState.value.onConfirmClick()
        advanceUntilIdle()

        // Assert
        verify(exactly = 0) { uiMessageSender.send(any()) }
        verify(exactly = 1) { router.pop() }
        verify(exactly = 0) { onActivated() }
        assertThat(model.uiState.value.isConfirming).isFalse()
    }

    @Test
    fun `GIVEN signing in flight WHEN confirm clicked again THEN the button loads and signs once`() = runTest {
        // Arrange
        val signing = CompletableDeferred<Unit>()
        coEvery { confirmUseCase(account = jointAccount, onConfirmed = any()) } coAnswers {
            signing.await()
            confirmingAccount().right()
        }
        val model = createModel()

        // Act
        model.uiState.value.onConfirmClick()
        model.uiState.value.onConfirmClick()
        advanceUntilIdle()

        // Assert
        assertThat(model.uiState.value.isConfirming).isTrue()
        coVerify(exactly = 1) { confirmUseCase(account = jointAccount, onConfirmed = any()) }
        signing.complete(Unit)
    }

    @Test
    fun `GIVEN signing dismissed WHEN confirm clicked THEN no dialog and the loader stops`() = runTest {
        // Arrange
        coEvery { confirmUseCase(account = jointAccount, onConfirmed = any()) } returns JointAccountFlowError.UserCancelled.left()
        val model = createModel()

        // Act
        model.uiState.value.onConfirmClick()
        advanceUntilIdle()

        // Assert
        verify(exactly = 0) { uiMessageSender.send(any()) }
        verify(exactly = 0) { router.pop() }
        assertThat(model.uiState.value.isConfirming).isFalse()
    }

    @Test
    fun `GIVEN confirmation fails WHEN confirm clicked THEN error dialog is shown`() = runTest {
        // Arrange
        coEvery { confirmUseCase(account = jointAccount, onConfirmed = any()) } returns JointAccountConfirmationError.NotMember.left()
        val model = createModel()

        // Act
        model.uiState.value.onConfirmClick()
        advanceUntilIdle()

        // Assert
        verify(exactly = 1) { uiMessageSender.send(any<DialogMessage>()) }
        verify(exactly = 1) {
            analyticsEventHandler.send(JointAccountError(source = ErrorSource.Confirm, errorMessage = "NotMember"))
        }
        verify(exactly = 0) { router.pop() }
    }

    @Test
    fun `GIVEN backend refuses the confirmation WHEN confirm clicked THEN error is reported with its cause`() =
        runTest {
            // Arrange
            val cause = IllegalStateException("offline")
            coEvery { confirmUseCase(account = jointAccount, onConfirmed = any()) } returns JointAccountFlowError.Failed(cause).left()
            val model = createModel()

            // Act
            model.uiState.value.onConfirmClick()
            advanceUntilIdle()

            // Assert
            verify(exactly = 1) {
                analyticsEventHandler.send(JointAccountError(source = ErrorSource.Confirm, cause = cause))
            }
        }

    @Test
    fun `GIVEN user cancels the signing WHEN confirm clicked THEN no error is reported`() = runTest {
        // Arrange
        coEvery { confirmUseCase(account = jointAccount, onConfirmed = any()) } returns JointAccountFlowError.UserCancelled.left()
        val model = createModel()

        // Act
        model.uiState.value.onConfirmClick()
        advanceUntilIdle()

        // Assert
        verify(exactly = 0) { analyticsEventHandler.send(ofType<JointAccountError>()) }
        verify(exactly = 0) { analyticsEventHandler.send(ofType<AccountConfirmed>()) }
    }

    @Test
    fun `GIVEN account not in the store WHEN confirm clicked THEN error dialog without signing`() = runTest {
        // Arrange
        every { singleAccountSupplier.filterJointAccount(accountId = any()) } returns emptyFlow()
        val model = createModel()

        // Act
        model.uiState.value.onConfirmClick()
        advanceUntilIdle()

        // Assert
        verify(exactly = 1) { uiMessageSender.send(any<DialogMessage>()) }
        verify(exactly = 1) {
            analyticsEventHandler.send(JointAccountError(source = ErrorSource.Confirm, errorMessage = "No account"))
        }
        coVerify(exactly = 0) { confirmUseCase(account = any(), onConfirmed = any()) }
    }

    @Test
    fun `GIVEN confirming account WHEN model created THEN the screen opening is reported once`() = runTest {
        // Act
        createModel()
        advanceUntilIdle()

        // Assert
        verify(exactly = 1) {
            analyticsEventHandler.send(ConfirmAddressScreenOpened(membersCount = 2, threshold = 2))
        }
    }

    @Test
    fun `GIVEN the account is not read yet WHEN model created THEN the screen opening is not reported`() = runTest {
        // Arrange
        every { supplier.invoke(userWalletId = USER_WALLET_ID) } returns flowOf(emptyList())

        // Act
        createModel()
        advanceUntilIdle()

        // Assert
        verify(exactly = 0) { analyticsEventHandler.send(any()) }
    }

    @Test
    fun `GIVEN shown address WHEN mismatch clicked THEN the click is reported`() = runTest {
        // Arrange
        coEvery { getWalletMetaInfoUseCase(USER_WALLET_ID) } returns WalletMetaInfo(USER_WALLET_ID).right()
        val model = createModel()
        advanceUntilIdle()

        // Act
        model.uiState.value.onMismatchClick()
        advanceUntilIdle()

        // Assert
        verify(exactly = 1) {
            analyticsEventHandler.send(ButtonAddressDoesntMatch(membersCount = 2, threshold = 2))
        }
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN backend accepts the confirmation WHEN confirm clicked THEN it is reported with the activation`(
        model: ConfirmedModel,
    ) = runTest {
        // Arrange
        val confirmed = confirmingAccount().copy(status = model.status)
        coEvery { confirmUseCase(account = jointAccount, onConfirmed = any()) } coAnswers {
            secondArg<(JointAccount) -> Unit>().invoke(confirmed)
            confirmed.right()
        }
        val confirmAddressModel = createModel()

        // Act
        confirmAddressModel.uiState.value.onConfirmClick()
        advanceUntilIdle()

        // Assert
        verify(exactly = 1) {
            analyticsEventHandler.send(
                AccountConfirmed(membersCount = 2, threshold = 2, isAccountActivated = model.expectedActivated),
            )
        }
    }

    @Test
    fun `GIVEN the flow closes while the list refreshes WHEN confirm clicked THEN the activation is still reported`() =
        runTest {
            // Arrange — the refreshed list makes the members screen close the flow before the use case returns
            val confirmed = confirmingAccount().copy(status = JointAccount.Status.ACTIVE)
            coEvery { confirmUseCase(account = jointAccount, onConfirmed = any()) } coAnswers {
                secondArg<(JointAccount) -> Unit>().invoke(confirmed)
                awaitCancellation()
            }
            val model = createModel()

            // Act
            model.uiState.value.onConfirmClick()
            advanceUntilIdle()
            model.onDestroy()
            advanceUntilIdle()

            // Assert
            verify(exactly = 1) {
                analyticsEventHandler.send(AccountConfirmed(membersCount = 2, threshold = 2, isAccountActivated = true))
            }
            verify(exactly = 0) { onActivated() }
        }

    data class ConfirmedModel(val status: JointAccount.Status, val expectedActivated: Boolean)

    private fun provideTestModels() = listOf(
        ConfirmedModel(status = JointAccount.Status.ACTIVE, expectedActivated = true),
        ConfirmedModel(status = JointAccount.Status.CONFIRMING, expectedActivated = false),
    )

    @Test
    fun `GIVEN model created WHEN resumed THEN the joint accounts are polled for the wallet`() = runTest {
        // Arrange
        val model = createModel()
        verify(exactly = 0) { pollingCoordinator.poll(walletId = any()) }

        // Act
        model.onResume()
        advanceUntilIdle()

        // Assert
        verify(exactly = 1) { pollingCoordinator.poll(walletId = USER_WALLET_ID) }
    }

    @Test
    fun `GIVEN resumed model WHEN paused THEN polling stops`() = runTest {
        // Arrange
        val pollCancelled = MutableStateFlow(false)
        every { pollingCoordinator.poll(walletId = USER_WALLET_ID) } returns flow {
            try {
                awaitCancellation()
            } finally {
                pollCancelled.value = true
            }
        }
        val model = createModel()
        model.onResume()
        advanceUntilIdle()

        // Act
        model.onPause()
        advanceUntilIdle()

        // Assert
        assertThat(pollCancelled.value).isTrue()
    }

    private fun confirmingAccount() = JointAccount(
        cryptoAccountId = ACCOUNT_ID,
        membersCount = 2,
        threshold = 2,
        safeAddress = SAFE_ADDRESS,
        status = JointAccount.Status.CONFIRMING,
        members = listOf(
            JointAccount.Member(name = "Ivan", address = "0xC0FFEE", role = JointAccount.Role.CREATOR),
            JointAccount.Member(name = "Dasha", address = "0xDA5HA", role = JointAccount.Role.MEMBER),
        ),
        source = StatusSource.ACTUAL,
    )

    private fun TestScope.createModel(): JointAccountConfirmAddressModel {
        val model = JointAccountConfirmAddressModel(
            paramsContainer = MutableParamsContainer(
                JointAccountConfirmAddressComponent.Params(
                    userWalletId = USER_WALLET_ID,
                    cryptoAccountId = ACCOUNT_ID,
                    onActivated = onActivated,
                    compromiseCallback = compromiseCallback,
                ),
            ),
            compromiseWatcher = JointAccountCompromiseWatcher(
                singleAccountListSupplier = singleAccountListSupplier,
                compositionVerifier = compositionVerifier,
            ),
            dispatchers = createTestingCoroutineDispatcherProvider(),
            router = router,
            uiMessageSender = uiMessageSender,
            shareManager = shareManager,
            jointAccountListSupplier = supplier,
            singleAccountSupplier = singleAccountSupplier,
            confirmJointAccountUseCase = confirmUseCase,
            getUserWalletUseCase = getUserWalletUseCase,
            ensureWalletLinkedUseCase = ensureWalletLinkedUseCase,
            userWalletsListRepository = userWalletsListRepository,
            analyticsEventHandler = analyticsEventHandler,
            getWalletMetaInfoUseCase = getWalletMetaInfoUseCase,
            pollingCoordinator = pollingCoordinator,
        )
        advanceUntilIdle()

        return model
    }

    private companion object {
        val USER_WALLET_ID = UserWalletId("011")
        val ACCOUNT_ID = "a1".repeat(n = 32)
        const val SAFE_ADDRESS = "0x5afe000000000000000000000000000000000001"
        const val SHARE_MESSAGE = "Please confirm shared address: 0xSafe"
    }
}