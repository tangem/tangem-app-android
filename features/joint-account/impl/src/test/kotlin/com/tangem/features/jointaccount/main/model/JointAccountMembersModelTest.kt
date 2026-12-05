package com.tangem.features.jointaccount.main.model

import arrow.core.left
import arrow.core.right
import com.arkivanov.decompose.router.slot.SlotNavigation
import com.google.common.truth.Truth.assertThat
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.ui.extensions.stringReference
import com.tangem.core.ui.extensions.wrappedList
import com.tangem.common.ui.account.AccountIconUM
import com.tangem.core.decompose.model.MutableParamsContainer
import com.tangem.core.decompose.navigation.Router
import com.tangem.core.decompose.ui.UiMessageSender
import com.tangem.core.navigation.share.ShareManager
import com.tangem.core.ui.clipboard.ClipboardManager
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.message.SnackbarMessage
import com.tangem.domain.account.models.AccountList
import com.tangem.domain.account.supplier.SingleAccountListSupplier
import com.tangem.domain.account.supplier.SingleAccountSupplier
import com.tangem.domain.jointaccount.address.JointOwnerAddressResolver
import com.tangem.domain.jointaccount.fetcher.SingleJointAccountListFetcher
import com.tangem.domain.jointaccount.model.JointAccount
import com.tangem.domain.jointaccount.model.JointAccountInvite
import com.tangem.domain.jointaccount.model.JointAccountInviteIssueError
import com.tangem.domain.jointaccount.model.JointAccountIssuedInvite
import com.tangem.domain.jointaccount.polling.JointAccountPollingCoordinator
import com.tangem.domain.jointaccount.supplier.SingleJointAccountListSupplier
import com.tangem.domain.jointaccount.usecase.IssueJointAccountInviteUseCase
import com.tangem.domain.jointaccount.verifier.JointAccountCompositionVerifier
import com.tangem.domain.models.StatusSource
import com.tangem.domain.models.account.Account
import com.tangem.domain.models.account.AccountId
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.wallets.models.errors.GetUserWalletError
import com.tangem.domain.wallets.usecase.EnsureWalletLinkedUseCase
import com.tangem.domain.wallets.usecase.GetUserWalletUseCase
import com.tangem.features.jointaccount.analytics.JointAccountAnalyticsEvent
import com.tangem.features.jointaccount.analytics.JointAccountAnalyticsEvent.SlotStatus
import com.tangem.features.jointaccount.analytics.JointAccountAnalyticsEvent.ErrorSource
import com.tangem.features.jointaccount.analytics.JointAccountAnalyticsEvent.JointAccountError
import com.tangem.features.jointaccount.compromised.JointAccountCompromiseCallback
import com.tangem.features.jointaccount.compromised.JointAccountCompromiseWatcher
import com.tangem.features.jointaccount.deeplink.JointAccountInviteLinkBuilder
import com.tangem.features.jointaccount.main.JointAccountMembersUM
import com.tangem.features.jointaccount.main.state.transformers.click
import com.tangem.features.jointaccount.main.entity.JointAccountMembersSheetConfig
import com.tangem.features.jointaccount.main.navigation.JointAccountMembersRoute
import com.tangem.features.jointaccount.main.state.JointAccountMembersStateController
import com.tangem.test.core.createTestingCoroutineDispatcherProvider
import com.tangem.utils.time.CurrentTimeProvider
import com.tangem.test.mock.MockAccounts
import com.tangem.test.core.ProvideTestModels
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.coVerifyOrder
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import io.mockk.verifyOrder
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import com.tangem.core.ui.R as CoreUiR

/**
 * Mapping the account onto the screen (title/progress/members/activation offered or not) is covered by
 * [com.tangem.features.jointaccount.main.converter.JointAccountToMembersUMConverterTest]. This suite only
 * covers what the Model itself does: switching between the account-present and account-cleared state,
 * wiring callbacks into their side effects, activation signing, and archiving.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class JointAccountMembersModelTest {

    private val router: Router = mockk(relaxed = true)
    private val closeFlow: () -> Unit = mockk(relaxed = true)
    private val onActivated: () -> Unit = mockk(relaxed = true)
    private val clipboardManager: ClipboardManager = mockk(relaxed = true)
    private val uiMessageSender: UiMessageSender = mockk(relaxed = true)
    private val shareManager: ShareManager = mockk(relaxed = true)
    private val supplier: SingleJointAccountListSupplier = mockk()
    private val jointAccountListFetcher: SingleJointAccountListFetcher = mockk(relaxed = true)
    private val pollingCoordinator: JointAccountPollingCoordinator = mockk()
    private val issueJointAccountInviteUseCase: IssueJointAccountInviteUseCase = mockk()
    private val analyticsEventHandler: AnalyticsEventHandler = mockk(relaxed = true)
    private val getUserWalletUseCase: GetUserWalletUseCase = mockk()
    private val ensureWalletLinkedUseCase: EnsureWalletLinkedUseCase = mockk()
    private val userWallet: UserWallet = mockk()
    private val ownerAddressResolver: JointOwnerAddressResolver = mockk()
    private val clock = FakeCurrentTimeProvider()
    private val singleAccountSupplier: SingleAccountSupplier = mockk()
    private val compositionVerifier: JointAccountCompositionVerifier = mockk()
    private val singleAccountListSupplier: SingleAccountListSupplier = mockk()
    private val compromiseCallback: JointAccountCompromiseCallback = mockk(relaxed = true)
    private val pushPermissionPrompt: JointAccountPushPermissionPrompt = mockk(relaxed = true)

    @BeforeEach
    fun resetMocks() {
        clock.nowMillis = NOW
        clearMocks(
            router,
            closeFlow,
            onActivated,
            clipboardManager,
            uiMessageSender,
            shareManager,
            supplier,
            jointAccountListFetcher,
            pollingCoordinator,
            issueJointAccountInviteUseCase,
            analyticsEventHandler,
            getUserWalletUseCase,
            ensureWalletLinkedUseCase,
            ownerAddressResolver,
            singleAccountSupplier,
            compositionVerifier,
            compromiseCallback,
            singleAccountListSupplier,
            pushPermissionPrompt,
        )
        val localAccount = mockk<Account.Joint> {
            every { accountId } returns AccountId.forJointAccount(USER_WALLET_ID, ACCOUNT_ID).getOrNull()!!
            every { ownerKeyIndex } returns MockAccounts.createJointAccount(userWalletId = USER_WALLET_ID).ownerKeyIndex
        }
        every { singleAccountListSupplier(USER_WALLET_ID) } returns
            flowOf(mockk<AccountList> { every { accounts } returns listOf(localAccount) })
        coEvery { compositionVerifier.isVerified(account = any(), jointAccount = any()) } returns
            true
        every { pollingCoordinator.poll(walletId = any(), isFormingAccountShown = any()) } returns emptyFlow()
        every { singleAccountSupplier.filterJointAccount(accountId = any()) } returns emptyFlow()
        coEvery { ownerAddressResolver.resolve(userWalletId = any(), ownerKeyIndex = any()) } returns null.right()
        every { getUserWalletUseCase(USER_WALLET_ID) } returns userWallet.right()
        coEvery { ensureWalletLinkedUseCase(userWallet) } returns true
    }

    @Test
    fun `GIVEN account for this wallet WHEN model created THEN state is built from it`() = runTest {
        // Arrange
        stub(account = pendingAccount(members = listOf(creator)))

        // Act
        val state = createModel().uiState.value

        // Assert
        assertThat(state.header).isNotNull()
        assertThat(state.joined).isNotEmpty()
    }

    /**
     * The supplier only reads the store, so the composition on screen is as old as the last fetch. The screen
     * asks for one on open and renders what arrives — a member who joined meanwhile shows up without a restart.
     */
    @Test
    fun `GIVEN the store fills after the refresh WHEN model created THEN it ran for this wallet and the account shows`() =
        runTest {
            // Arrange
            val stored = MutableStateFlow(emptyList<JointAccount>())
            every { supplier.invoke(userWalletId = USER_WALLET_ID) } returns stored
            coEvery { jointAccountListFetcher.invoke(params = any()) } coAnswers {
                stored.value = listOf(pendingAccount(members = listOf(creator)))
                Unit.right()
            }

            // Act
            val model = createModel()
            advanceUntilIdle()

            // Assert
            coVerify(exactly = 1) {
                jointAccountListFetcher.invoke(params = SingleJointAccountListFetcher.Params(USER_WALLET_ID))
            }
            assertThat(model.uiState.value.header).isNotNull()
            assertThat(model.uiState.value.joined).isNotEmpty()
        }

    @Test
    fun `GIVEN own owner address of a joined member WHEN model created THEN own row is labelled You`() = runTest {
        // Arrange
        stub(account = pendingAccount(members = listOf(creator, member)))
        val jointAccount = MockAccounts.createJointAccount(userWalletId = USER_WALLET_ID)
        every { singleAccountSupplier.filterJointAccount(accountId = any()) } returns flowOf(jointAccount)
        coEvery {
            ownerAddressResolver.resolve(userWalletId = USER_WALLET_ID, ownerKeyIndex = jointAccount.ownerKeyIndex)
        } returns member.address.right()

        // Act
        val state = createModel().uiState.value

        // Assert
        assertThat(state.joined.map { it.isYou }).containsExactly(false, true).inOrder()
    }

    @Test
    fun `GIVEN accounts record WHEN model created THEN summary card shows its name and icon`() = runTest {
        // Arrange
        stub(account = pendingAccount(members = listOf(creator)))
        val jointAccount = MockAccounts.createJointAccount(name = "Family savings", userWalletId = USER_WALLET_ID)
        every { singleAccountSupplier.filterJointAccount(accountId = any()) } returns flowOf(jointAccount)

        // Act
        val card = createModel().uiState.value.summaryCard

        // Assert
        assertThat(card?.name).isEqualTo(stringReference("Family savings"))
        assertThat(card?.icon).isEqualTo(
            AccountIconUM.CryptoPortfolio(value = jointAccount.icon.value, color = jointAccount.icon.color),
        )
    }

    @Test
    fun `GIVEN summary card WHEN approvals info clicked THEN about signatures sheet opens with the rule`() = runTest {
        // Arrange
        stub(account = pendingAccount(members = listOf(creator)))
        every { singleAccountSupplier.filterJointAccount(accountId = any()) } returns
            flowOf(MockAccounts.createJointAccount(userWalletId = USER_WALLET_ID))
        val model = createModel()
        val openedSheets = model.bottomSheetNavigation.trackSlot()

        // Act
        model.uiState.value.summaryCard!!.onApprovalsInfoClick()

        // Assert
        assertThat(openedSheets.last()).isEqualTo(JointAccountMembersSheetConfig.AboutSignatures(threshold = 2, total = THREE_SLOTS))
    }

    @Test
    fun `GIVEN accounts record arrives late WHEN model created THEN own row turns into You once it does`() = runTest {
        // Arrange
        stub(account = pendingAccount(members = listOf(creator, member)))
        val jointAccount = MockAccounts.createJointAccount(userWalletId = USER_WALLET_ID)
        val accounts = MutableSharedFlow<Account.Joint>()
        every { singleAccountSupplier.filterJointAccount(accountId = any()) } returns accounts
        coEvery {
            ownerAddressResolver.resolve(userWalletId = USER_WALLET_ID, ownerKeyIndex = jointAccount.ownerKeyIndex)
        } returns member.address.right()
        val model = createModel()
        val before = model.uiState.value.joined.map { it.isYou }

        // Act
        accounts.emit(jointAccount)
        advanceUntilIdle()

        // Assert
        assertThat(before).containsExactly(false, false).inOrder()
        assertThat(model.uiState.value.joined.map { it.isYou }).containsExactly(false, true).inOrder()
    }

    @Test
    fun `GIVEN another wallet's account in the list WHEN model created THEN it is ignored`() = runTest {
        // Arrange
        val other = pendingAccount(members = listOf(member)).copy(cryptoAccountId = OTHER_ACCOUNT_ID)
        every { supplier.invoke(userWalletId = USER_WALLET_ID) } returns flowOf(listOf(other))

        // Act
        val state = createModel().uiState.value

        // Assert
        assertThat(state.header).isNull()
        assertThat(state.joined).isEmpty()
    }

    @Test
    fun `GIVEN free slot WHEN invite clicked THEN an invite of that slot is issued and its sheet opens`() = runTest {
        // Arrange
        stub(account = pendingAccount(members = listOf(creator)))
        stubAccountRecord()
        coEvery { issueJointAccountInviteUseCase(accountId = any(), slot = any()) } returns ISSUED_INVITE.right()
        val model = createModel()
        val openedSheets = model.bottomSheetNavigation.trackSlot()
        val expected = JointAccountMembersSheetConfig.InviteMember(
            message = resourceReference(
                id = CoreUiR.string.joint_account_invite_member_message,
                formatArgs = wrappedList(
                    stringReference(ACCOUNT_NAME),
                    JointAccountInviteLinkBuilder.build(inviteId = INVITE_ID),
                ),
            ),
        )

        // Act
        model.uiState.value.freeSlots.first().action.click()
        advanceUntilIdle()

        // Assert
        coVerify(exactly = 1) {
            issueJointAccountInviteUseCase(
                accountId = AccountId.forJointAccount(USER_WALLET_ID, ACCOUNT_ID).getOrNull()!!,
                slot = 1,
            )
        }
        assertThat(openedSheets).containsExactly(expected)
        verify(exactly = 0) { shareManager.shareTrackedText(text = any()) }
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN slot status WHEN its invite is issued THEN Invite Issued reports the status before the click`(
        model: InviteIssuedModel,
    ) = runTest {
        // Arrange
        stub(account = pendingAccount(members = listOf(creator)).copy(invites = model.invites))
        stubAccountRecord()
        coEvery { issueJointAccountInviteUseCase(accountId = any(), slot = any()) } returns ISSUED_INVITE.right()
        val membersModel = createModel()

        // Act
        membersModel.uiState.value.freeSlots.first().action.click()
        advanceUntilIdle()

        // Assert
        verify(exactly = 1) { analyticsEventHandler.send(JointAccountAnalyticsEvent.InviteIssued(model.expected)) }
    }

    data class InviteIssuedModel(val invites: List<JointAccountInvite>, val expected: SlotStatus)

    private fun provideTestModels() = listOf(
        InviteIssuedModel(invites = emptyList(), expected = SlotStatus.NotInvited),
        InviteIssuedModel(
            invites = listOf(JointAccountInvite(slot = 1, expiresAtMillis = NOW + 1)),
            expected = SlotStatus.Invited,
        ),
        InviteIssuedModel(
            invites = listOf(JointAccountInvite(slot = 1, expiresAtMillis = NOW)),
            expected = SlotStatus.InviteExpired,
        ),
    )

    @Test
    fun `GIVEN linked wallet WHEN invite clicked THEN the link is ensured before the invite is issued`() = runTest {
        // Arrange
        stub(account = pendingAccount(members = listOf(creator)))
        stubAccountRecord()
        coEvery { issueJointAccountInviteUseCase(accountId = any(), slot = any()) } returns ISSUED_INVITE.right()
        val model = createModel()

        // Act
        model.uiState.value.freeSlots.first().action.click()
        advanceUntilIdle()

        // Assert
        coVerifyOrder {
            ensureWalletLinkedUseCase(userWallet)
            issueJointAccountInviteUseCase(accountId = any(), slot = 1)
        }
    }

    @Test
    fun `GIVEN wallet link refused WHEN invite clicked THEN no invite is issued and the button is back`() = runTest {
        // Arrange
        stub(account = pendingAccount(members = listOf(creator)))
        stubAccountRecord()
        coEvery { ensureWalletLinkedUseCase(userWallet) } returns false
        val model = createModel()
        val openedSheets = model.bottomSheetNavigation.trackSlot()

        // Act
        model.uiState.value.freeSlots.first().action.click()
        advanceUntilIdle()

        // Assert
        coVerify(exactly = 0) { issueJointAccountInviteUseCase(accountId = any(), slot = any()) }
        verify(exactly = 0) { uiMessageSender.send(any()) }
        verify(exactly = 0) { analyticsEventHandler.send(any()) }
        assertThat(openedSheets).isEmpty()
        assertThat(model.uiState.value.freeSlots.first().action?.isLoading).isFalse()
    }

    @Test
    fun `GIVEN wallet link sheet is open WHEN any slot is clicked again THEN it is ignored and the slot shows a loader`() =
        runTest {
            // Arrange
            stub(account = pendingAccount(members = listOf(creator)))
            stubAccountRecord()
            val linking = CompletableDeferred<Boolean>()
            coEvery { ensureWalletLinkedUseCase(userWallet) } coAnswers { linking.await() }
            val model = createModel()
            val (firstSlot, secondSlot) = model.uiState.value.freeSlots.map { it.action }

            // Act
            firstSlot.click()
            runCurrent()
            firstSlot.click()
            secondSlot.click()
            runCurrent()

            // Assert
            assertThat(model.uiState.value.freeSlots.map { it.action?.isLoading }).containsExactly(true, false).inOrder()
            coVerify(exactly = 1) { ensureWalletLinkedUseCase(userWallet) }
            linking.complete(false)
        }

    @Test
    fun `GIVEN wallet not found WHEN invite clicked THEN the invite is issued without the link check`() = runTest {
        // Arrange
        stub(account = pendingAccount(members = listOf(creator)))
        stubAccountRecord()
        every { getUserWalletUseCase(USER_WALLET_ID) } returns GetUserWalletError.UserWalletNotFound.left()
        coEvery { issueJointAccountInviteUseCase(accountId = any(), slot = any()) } returns ISSUED_INVITE.right()
        val model = createModel()

        // Act
        model.uiState.value.freeSlots.first().action.click()
        advanceUntilIdle()

        // Assert
        coVerify(exactly = 1) { issueJointAccountInviteUseCase(accountId = any(), slot = 1) }
        coVerify(exactly = 0) { ensureWalletLinkedUseCase(any()) }
    }

    @Test
    fun `GIVEN an invite being issued WHEN any slot is clicked again THEN it is ignored and the slot shows a loader`() =
        runTest {
            // Arrange
            stub(account = pendingAccount(members = listOf(creator)))
            stubAccountRecord()
            val answer = CompletableDeferred<Unit>()
            coEvery {
                issueJointAccountInviteUseCase(accountId = any(), slot = any())
            } coAnswers {
                answer.await()
                ISSUED_INVITE.right()
            }
            val model = createModel()
            val (firstSlot, secondSlot) = model.uiState.value.freeSlots.map { it.action }

            // Act
            firstSlot.click()
            runCurrent()
            firstSlot.click()
            secondSlot.click()
            runCurrent()

            // Assert
            assertThat(model.uiState.value.freeSlots.map { it.action?.isLoading }).containsExactly(true, false).inOrder()
            coVerify(exactly = 1) {
                issueJointAccountInviteUseCase(accountId = any(), slot = any())
            }
            answer.complete(Unit)
        }

    @Test
    fun `GIVEN the invite is issued WHEN the answer arrives THEN the slot offers a button again`() = runTest {
        // Arrange
        stub(account = pendingAccount(members = listOf(creator)))
        stubAccountRecord()
        val answer = CompletableDeferred<Unit>()
        coEvery {
            issueJointAccountInviteUseCase(accountId = any(), slot = any())
        } coAnswers {
            answer.await()
            ISSUED_INVITE.right()
        }
        val model = createModel()
        model.uiState.value.freeSlots.first().action.click()
        runCurrent()
        val whileIssuing = model.uiState.value.freeSlots.first().action

        // Act
        answer.complete(Unit)
        advanceUntilIdle()

        // Assert
        assertThat(whileIssuing?.isLoading).isTrue()
        assertThat(model.uiState.value.freeSlots.first().action?.isLoading).isFalse()
    }

    @Test
    fun `GIVEN issuing fails WHEN invite clicked THEN error snackbar, no sheet and the button is back`() =
        runTest {
            // Arrange
            val failure = IllegalStateException("offline")
            stub(account = pendingAccount(members = listOf(creator)))
            stubAccountRecord()
            coEvery {
                issueJointAccountInviteUseCase(accountId = any(), slot = any())
            } returns JointAccountInviteIssueError.Failed(cause = failure).left()
            val model = createModel()
            val openedSheets = model.bottomSheetNavigation.trackSlot()
            val message = slot<SnackbarMessage>()

            // Act
            model.uiState.value.freeSlots.first().action.click()
            advanceUntilIdle()

            // Assert
            verify(exactly = 1) { uiMessageSender.send(capture(message)) }
            assertThat(message.captured.copy(onDismissRequest = NO_OP)).isEqualTo(
                SnackbarMessage(
                    message = resourceReference(CoreUiR.string.common_unknown_error),
                    onDismissRequest = NO_OP,
                ),
            )
            verify(exactly = 1) {
                analyticsEventHandler.send(JointAccountError(source = ErrorSource.Invite, cause = failure))
            }
            verify(exactly = 0) {
                analyticsEventHandler.send(ofType<JointAccountAnalyticsEvent.InviteIssued>())
            }
            assertThat(openedSheets).isEmpty()
            assertThat(model.uiState.value.freeSlots.first().action)
                .isInstanceOf(JointAccountMembersUM.SlotActionUM.Invite::class.java)
        }

    @Test
    fun `GIVEN the slot is no longer available WHEN invite clicked THEN nothing is shown`() = runTest {
        // Arrange
        stub(account = pendingAccount(members = listOf(creator)))
        stubAccountRecord()
        coEvery {
            issueJointAccountInviteUseCase(accountId = any(), slot = any())
        } returns JointAccountInviteIssueError.SlotUnavailable(cause = IllegalStateException("taken")).left()
        val model = createModel()
        val openedSheets = model.bottomSheetNavigation.trackSlot()

        // Act
        model.uiState.value.freeSlots.first().action.click()
        advanceUntilIdle()

        // Assert
        verify(exactly = 0) { uiMessageSender.send(any()) }
        verify(exactly = 0) { analyticsEventHandler.send(any()) }
        assertThat(openedSheets).isEmpty()
        assertThat(model.uiState.value.freeSlots.first().action)
            .isInstanceOf(JointAccountMembersUM.SlotActionUM.Invite::class.java)
    }

    @Test
    fun `GIVEN account record not arrived yet WHEN model created THEN no slot can be invited`() = runTest {
        // Arrange
        stub(account = pendingAccount(members = listOf(creator)))

        // Act
        val slots = createModel().uiState.value.freeSlots

        // Assert
        assertThat(slots.map { it.action }).containsExactly(null, null)
    }

    @Test
    fun `GIVEN invite sheet WHEN share clicked THEN the message is shared and the sheet closes`() = runTest {
        // Arrange
        stub(account = pendingAccount(members = listOf(creator)))
        val model = createModel()
        val sheets = model.bottomSheetNavigation.trackSlot()

        // Act
        model.onShareInviteClick(message = INVITE_MESSAGE)

        // Assert
        verify(exactly = 1) { shareManager.shareTrackedText(text = INVITE_MESSAGE) }
        assertThat(sheets).containsExactly(null)
    }

    @Test
    fun `GIVEN account WHEN model created but not resumed THEN polling does not start`() = runTest {
        // Arrange
        stub(account = pendingAccount(members = listOf(creator)))

        // Act
        createModel()

        // Assert
        verify(exactly = 0) { pollingCoordinator.poll(walletId = any(), isFormingAccountShown = any()) }
    }

    @ParameterizedTest
    @EnumSource(JointAccount.Status::class)
    fun `GIVEN account WHEN resumed THEN the wallet is polled at the forming pace only while it forms`(
        status: JointAccount.Status,
    ) = runTest {
        // Arrange
        stub(account = pendingAccount(members = listOf(creator, member)).copy(status = status))
        val model = createModel()
        val isForming = status == JointAccount.Status.PENDING || status == JointAccount.Status.CONFIRMING

        // Act
        model.onResume()
        advanceUntilIdle()

        // Assert
        verify(exactly = 1) {
            pollingCoordinator.poll(walletId = USER_WALLET_ID, isFormingAccountShown = isForming)
        }
        verify(exactly = 0) {
            pollingCoordinator.poll(walletId = USER_WALLET_ID, isFormingAccountShown = !isForming)
        }
    }

    @Test
    fun `GIVEN resumed with a confirming account WHEN it gets activated THEN polling drops to the usual pace`() =
        runTest {
            // Arrange
            val accounts = MutableStateFlow(listOf(confirmingAccount()))
            every { supplier.invoke(userWalletId = USER_WALLET_ID) } returns accounts
            val model = createModel()
            model.onResume()
            advanceUntilIdle()

            // Act
            accounts.value = listOf(confirmingAccount().copy(status = JointAccount.Status.ACTIVE))
            advanceUntilIdle()

            // Assert
            verifyOrder {
                pollingCoordinator.poll(walletId = USER_WALLET_ID, isFormingAccountShown = true)
                pollingCoordinator.poll(walletId = USER_WALLET_ID, isFormingAccountShown = false)
            }
        }

    /**
     * The whole point of polling is to discover state the client doesn't know about yet — an active account with
     * no in-flight operations locally cached can still gain one on the backend (another member creates an
     * operation) at any moment, so polling must not be gated on the currently-known status.
     */
    @Test
    fun `GIVEN active account with no known pending operations WHEN resumed THEN polling still starts`() = runTest {
        // Arrange
        val active = pendingAccount(members = listOf(creator, member)).copy(
            status = JointAccount.Status.ACTIVE,
            safeAddress = SAFE_ADDRESS,
        )
        stub(account = active)
        val model = createModel()

        // Act
        model.onResume()
        advanceUntilIdle()

        // Assert
        verify(exactly = 1) { pollingCoordinator.poll(walletId = USER_WALLET_ID) }
    }

    /**
     * An empty store isn't proof there's nothing to find — offline, a cold start, or a failed [refreshAccounts]
     * all look the same locally. Gating polling on a resolved account would make the screen unable to recover
     * from any of them on its own, so [subscribePolling] doesn't wait for one.
     */
    @Test
    fun `GIVEN no account resolved yet WHEN resumed THEN polling still starts`() = runTest {
        // Arrange
        every { supplier.invoke(userWalletId = USER_WALLET_ID) } returns flowOf(emptyList())
        val model = createModel()

        // Act
        model.onResume()
        advanceUntilIdle()

        // Assert
        verify(exactly = 1) { pollingCoordinator.poll(walletId = USER_WALLET_ID) }
    }

    @Test
    fun `GIVEN resumed with an account WHEN paused THEN polling stops`() = runTest {
        // Arrange
        stub(account = pendingAccount(members = listOf(creator)))
        val pollCancelled = MutableStateFlow(false)
        every { pollingCoordinator.poll(walletId = USER_WALLET_ID, isFormingAccountShown = true) } returns flow {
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

    @Test
    fun `GIVEN confirming account WHEN confirm tapped THEN the confirm address route is pushed`() = runTest {
        // Arrange
        stub(account = pendingAccount(members = listOf(creator, member)).copy(status = JointAccount.Status.CONFIRMING))
        val model = createModel()

        // Act
        (model.uiState.value.footer as JointAccountMembersUM.FooterUM.Confirm).button.onClick()

        // Assert
        verify(exactly = 1) { router.push(JointAccountMembersRoute.ConfirmAddress(cryptoAccountId = ACCOUNT_ID)) }
    }

    @Test
    fun `GIVEN two live invites WHEN their deadlines pass while the screen is on top THEN each slot reads Expired in turn`() =
        runTest {
            // Arrange
            val invites = listOf(
                JointAccountInvite(slot = 1, expiresAtMillis = NOW + FIRST_DEADLINE_IN_MILLIS),
                JointAccountInvite(slot = 2, expiresAtMillis = NOW + SECOND_DEADLINE_IN_MILLIS),
            )
            stub(account = pendingAccount(members = listOf(creator)).copy(invites = invites))
            val model = createModel()
            model.onResume()
            runCurrent()
            val before = model.uiState.value.freeSlots.map { it.status }

            // Act
            advanceClock(byMillis = FIRST_DEADLINE_IN_MILLIS)
            val afterFirst = model.uiState.value.freeSlots.map { it.status }
            advanceClock(byMillis = SECOND_DEADLINE_IN_MILLIS - FIRST_DEADLINE_IN_MILLIS)
            val afterSecond = model.uiState.value.freeSlots.map { it.status }

            // Assert
            assertThat(before.map { it.javaClass }).containsExactly(
                JointAccountMembersUM.SlotStatusUM.Invited::class.java,
                JointAccountMembersUM.SlotStatusUM.Invited::class.java,
            ).inOrder()
            assertThat(afterFirst.map { it.javaClass }).containsExactly(
                JointAccountMembersUM.SlotStatusUM.Expired::class.java,
                JointAccountMembersUM.SlotStatusUM.Invited::class.java,
            ).inOrder()
            assertThat(afterSecond).containsExactly(
                JointAccountMembersUM.SlotStatusUM.Expired,
                JointAccountMembersUM.SlotStatusUM.Expired,
            ).inOrder()
        }
    private fun stubAccountRecord() {
        every { singleAccountSupplier.filterJointAccount(accountId = any()) } returns
            flowOf(MockAccounts.createJointAccount(name = ACCOUNT_NAME, userWalletId = USER_WALLET_ID))
    }

    @Test
    fun `GIVEN an invite expired while the screen was paused WHEN resumed THEN the slot reads Expired`() = runTest {
        // Arrange
        val invite = JointAccountInvite(slot = 1, expiresAtMillis = NOW + FIRST_DEADLINE_IN_MILLIS)
        stub(account = pendingAccount(members = listOf(creator)).copy(invites = listOf(invite)))
        val model = createModel()
        model.onResume()
        runCurrent()
        model.onPause()
        runCurrent()
        clock.nowMillis = NOW + SECOND_DEADLINE_IN_MILLIS
        val whilePaused = model.uiState.value.freeSlots.first().status

        // Act
        model.onResume()
        runCurrent()

        // Assert
        assertThat(whilePaused).isInstanceOf(JointAccountMembersUM.SlotStatusUM.Invited::class.java)
        assertThat(model.uiState.value.freeSlots.first().status).isEqualTo(JointAccountMembersUM.SlotStatusUM.Expired)
    }

    /** The fake clock and the test scheduler move together, as the wall clock and `delay` do in production */
    private fun TestScope.advanceClock(byMillis: Long) {
        clock.nowMillis += byMillis
        advanceTimeBy(byMillis)
        runCurrent()
    }

    private fun <C : Any> SlotNavigation<C>.trackSlot(): List<C?> {
        val tracked = mutableListOf<C?>()
        subscribe { event -> tracked.add(event.transformer(tracked.lastOrNull())) }
        return tracked
    }

    @Test
    fun `GIVEN a member joins after the first load WHEN the account updates THEN a status change is emitted`() =
        runTest {
            // Arrange
            val accounts = MutableStateFlow(listOf(pendingAccount(members = listOf(creator))))
            every { supplier.invoke(userWalletId = USER_WALLET_ID) } returns accounts
            val model = createModel()
            model.onResume()
            val changes = mutableListOf<Unit>()
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { model.memberStatusChanges.collect { changes += it } }
            runCurrent()

            // Act
            accounts.value = listOf(pendingAccount(members = listOf(creator, member)))
            advanceUntilIdle()

            // Assert
            assertThat(changes).hasSize(1)
        }

    @Test
    fun `GIVEN a member confirms WHEN the account updates THEN a status change is emitted`() = runTest {
        // Arrange
        val confirming = pendingAccount(members = listOf(creator, member)).copy(status = JointAccount.Status.CONFIRMING)
        val accounts = MutableStateFlow(listOf(confirming))
        every { supplier.invoke(userWalletId = USER_WALLET_ID) } returns accounts
        val model = createModel()
        model.onResume()
        val changes = mutableListOf<Unit>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { model.memberStatusChanges.collect { changes += it } }
        runCurrent()

        // Act
        accounts.value = listOf(confirming.copy(members = listOf(creator, member.copy(signature = "0xsigned"))))
        advanceUntilIdle()

        // Assert
        assertThat(changes).hasSize(1)
    }

    @Test
    fun `GIVEN paused screen WHEN a member joins THEN no status change is emitted`() = runTest {
        // Arrange
        val accounts = MutableStateFlow(listOf(pendingAccount(members = listOf(creator))))
        every { supplier.invoke(userWalletId = USER_WALLET_ID) } returns accounts
        val model = createModel()
        model.onResume()
        model.onPause()
        val changes = mutableListOf<Unit>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { model.memberStatusChanges.collect { changes += it } }
        runCurrent()

        // Act
        accounts.value = listOf(pendingAccount(members = listOf(creator, member)))
        advanceUntilIdle()

        // Assert
        assertThat(changes).isEmpty()
    }

    @Test
    fun `GIVEN first load and a refresh without changes WHEN the account arrives THEN no status change is emitted`() =
        runTest {
            // Arrange
            val accounts = MutableStateFlow(listOf(pendingAccount(members = listOf(creator, member))))
            every { supplier.invoke(userWalletId = USER_WALLET_ID) } returns accounts
            val changes = mutableListOf<Unit>()

            // Act
            val model = createModel()
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { model.memberStatusChanges.collect { changes += it } }
            runCurrent()
            accounts.value = listOf(pendingAccount(members = listOf(creator, member)).copy(source = StatusSource.CACHE))
            advanceUntilIdle()

            // Assert
            assertThat(changes).isEmpty()
        }

    @Test
    fun `GIVEN the composition does not verify WHEN the screen opens THEN it is reported and stays empty`() = runTest {
        // Arrange
        stub(account = pendingAccount(members = listOf(creator)))
        coEvery {
            compositionVerifier.isVerified(account = any(), jointAccount = any())
        } returns false

        // Act
        val model = createModel()

        // Assert
        verify(exactly = 1) { compromiseCallback.onCompromised() }
        verify(exactly = 0) { closeFlow() }
        verify(exactly = 0) { router.pop() }
        assertThat(model.uiState.value.joined).isEmpty()
    }

    @Test
    fun `GIVEN confirming account on screen WHEN the next fetch reports it active THEN the flow is left as activated`() =
        runTest {
            // Arrange
            val confirming = confirmingAccount()
            val accounts = MutableStateFlow(listOf(confirming))
            every { supplier.invoke(userWalletId = USER_WALLET_ID) } returns accounts
            createModel()

            // Act
            accounts.value = listOf(confirming.copy(status = JointAccount.Status.ACTIVE))
            advanceUntilIdle()

            // Assert
            verify(exactly = 1) { onActivated() }
            verify(exactly = 0) { closeFlow() }
        }

    @Test
    fun `GIVEN screen paused under confirm address WHEN the account turns active THEN the flow is left as activated`() =
        runTest {
            // Arrange
            val confirming = confirmingAccount()
            val accounts = MutableStateFlow(listOf(confirming))
            every { supplier.invoke(userWalletId = USER_WALLET_ID) } returns accounts
            val model = createModel()
            model.onResume()
            model.onPause()

            // Act
            accounts.value = listOf(confirming.copy(status = JointAccount.Status.ACTIVE))
            advanceUntilIdle()

            // Assert
            verify(exactly = 1) { onActivated() }
        }

    @Test
    fun `GIVEN account already active WHEN the screen opens and refreshes THEN it stays open`() = runTest {
        // Arrange
        val active = confirmingAccount().copy(status = JointAccount.Status.ACTIVE)
        val accounts = MutableStateFlow(listOf(active))
        every { supplier.invoke(userWalletId = USER_WALLET_ID) } returns accounts
        createModel()

        // Act
        accounts.value = listOf(active.copy(source = StatusSource.CACHE))
        advanceUntilIdle()

        // Assert
        verify(exactly = 0) { onActivated() }
    }

    @Test
    fun `GIVEN confirming account WHEN another member confirms but it is not active yet THEN the screen stays open`() =
        runTest {
            // Arrange
            val confirming = confirmingAccount()
            val accounts = MutableStateFlow(listOf(confirming))
            every { supplier.invoke(userWalletId = USER_WALLET_ID) } returns accounts
            createModel()

            // Act
            accounts.value = listOf(confirming.copy(members = listOf(creator, member.copy(signature = "0xsigned"))))
            advanceUntilIdle()

            // Assert
            verify(exactly = 0) { onActivated() }
        }

    @Test
    fun `GIVEN account updated twice WHEN model created THEN push permission is prompted once for it`() = runTest {
        // Arrange
        val accounts = MutableStateFlow(listOf(pendingAccount(members = listOf(creator))))
        every { supplier.invoke(userWalletId = USER_WALLET_ID) } returns accounts
        createModel()

        // Act
        accounts.value = listOf(pendingAccount(members = listOf(creator, member)))
        advanceUntilIdle()

        // Assert
        coVerify(exactly = 1) { pushPermissionPrompt.promptOnce(userWalletId = any(), cryptoAccountId = any()) }
        coVerify(exactly = 1) {
            pushPermissionPrompt.promptOnce(userWalletId = USER_WALLET_ID, cryptoAccountId = ACCOUNT_ID)
        }
    }

    @Test
    fun `GIVEN no account id in params WHEN account resolved THEN push permission is prompted for its id`() = runTest {
        // Arrange
        stub(account = pendingAccount(members = listOf(creator)))

        // Act
        createModel(cryptoAccountId = null)

        // Assert
        coVerify(exactly = 1) {
            pushPermissionPrompt.promptOnce(userWalletId = USER_WALLET_ID, cryptoAccountId = ACCOUNT_ID)
        }
    }

    @Test
    fun `GIVEN no account WHEN model created THEN push permission is not prompted`() = runTest {
        // Arrange
        every { supplier.invoke(userWalletId = USER_WALLET_ID) } returns flowOf(emptyList())

        // Act
        createModel()

        // Assert
        coVerify(exactly = 0) { pushPermissionPrompt.promptOnce(userWalletId = any(), cryptoAccountId = any()) }
    }

    @Test
    fun `GIVEN permission result WHEN passed to model THEN prompt receives it`() = runTest {
        // Arrange
        stub(account = pendingAccount(members = listOf(creator)))
        val model = createModel()

        // Act
        model.onPushPermissionResult(PushPermissionResult.Blocked)
        advanceUntilIdle()

        // Assert
        coVerify(exactly = 1) { pushPermissionPrompt.onSystemRequestResult(PushPermissionResult.Blocked) }
    }

    private fun confirmingAccount() = pendingAccount(members = listOf(creator, member))
        .copy(status = JointAccount.Status.CONFIRMING, membersCount = 2, safeAddress = SAFE_ADDRESS)

    private fun stub(account: JointAccount) {
        every { supplier.invoke(userWalletId = USER_WALLET_ID) } returns flowOf(listOf(account))
    }

    private fun pendingAccount(members: List<JointAccount.Member>) = JointAccount(
        cryptoAccountId = ACCOUNT_ID,
        membersCount = THREE_SLOTS,
        threshold = 2,
        safeAddress = null,
        status = JointAccount.Status.PENDING,
        members = members,
        source = StatusSource.ACTUAL,
    )

    private fun TestScope.createModel(cryptoAccountId: String? = ACCOUNT_ID): JointAccountMembersModel {
        val model = JointAccountMembersModel(
            paramsContainer = MutableParamsContainer(
                JointAccountMembersListParams(
                    userWalletId = USER_WALLET_ID,
                    cryptoAccountId = cryptoAccountId,
                    onCloseFlow = closeFlow,
                    compromiseCallback = compromiseCallback,
                    onActivated = onActivated,
                ),
            ),
            dispatchers = createTestingCoroutineDispatcherProvider(),
            router = router,
            clipboardManager = clipboardManager,
            uiMessageSender = uiMessageSender,
            jointAccountListSupplier = supplier,
            jointAccountListFetcher = jointAccountListFetcher,
            pollingCoordinator = pollingCoordinator,
            issueJointAccountInviteUseCase = issueJointAccountInviteUseCase,
            analyticsEventHandler = analyticsEventHandler,
            getUserWalletUseCase = getUserWalletUseCase,
            ensureWalletLinkedUseCase = ensureWalletLinkedUseCase,
            ownerAddressResolver = ownerAddressResolver,
            singleAccountSupplier = singleAccountSupplier,
            stateController = JointAccountMembersStateController(),
            inviteSharing = JointAccountInviteSharing(shareManager = shareManager),
            currentTimeProvider = clock,
            pushPermissionPrompt = pushPermissionPrompt,
            compromiseWatcher = JointAccountCompromiseWatcher(
                singleAccountListSupplier = singleAccountListSupplier,
                compositionVerifier = compositionVerifier,
            ),
        )
        advanceUntilIdle()

        return model
    }

    private companion object {
        val USER_WALLET_ID = UserWalletId("011")
        val ACCOUNT_ID = "a1".repeat(n = 32)
        val OTHER_ACCOUNT_ID = "b2".repeat(n = 32)
        const val THREE_SLOTS = 3
        const val NOW = 1_700_000_000_000L
        const val FIRST_DEADLINE_IN_MILLIS = 60_000L
        const val SECOND_DEADLINE_IN_MILLIS = 120_000L
        const val INVITE_ID = "invite-a"
        const val INVITE_MESSAGE = "Join my joint account “Family savings” in Tangem\n" +
            "https://tangem.com/joint-account/join/invite-a"
        const val ACCOUNT_NAME = "Family savings"
        const val SAFE_ADDRESS = "0x5afe000000000000000000000000000000000001"

        val creator = JointAccount.Member(
            name = "Ivan",
            address = "0xC0FFEE",
            role = JointAccount.Role.CREATOR,
            slot = JointAccount.CREATOR_SLOT,
        )
        val member = JointAccount.Member(
            name = "Dasha",
            address = "0xDA5HA",
            role = JointAccount.Role.MEMBER,
            slot = 1,
        )

        val ISSUED_INVITE = JointAccountIssuedInvite(id = INVITE_ID, slot = 1, expiresAtMillis = 1_000L)
        val NO_OP: () -> Unit = {}
    }
}

private class FakeCurrentTimeProvider(var nowMillis: Long = 1_700_000_000_000L) : CurrentTimeProvider {
    override fun nowMillis(): Long = nowMillis
}