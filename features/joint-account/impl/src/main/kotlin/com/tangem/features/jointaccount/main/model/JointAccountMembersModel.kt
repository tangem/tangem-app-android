package com.tangem.features.jointaccount.main.model

import androidx.compose.runtime.Stable
import com.arkivanov.decompose.router.slot.SlotNavigation
import com.arkivanov.decompose.router.slot.activate
import com.arkivanov.decompose.router.slot.dismiss
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.decompose.di.ModelScoped
import com.tangem.core.decompose.model.Model
import com.tangem.core.decompose.model.ParamsContainer
import com.tangem.core.navigation.Router
import com.tangem.core.decompose.ui.UiMessageSender
import com.tangem.core.ui.clipboard.ClipboardManager
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.message.SnackbarMessage
import com.tangem.domain.account.supplier.SingleAccountSupplier
import com.tangem.domain.jointaccount.address.JointOwnerAddressResolver
import com.tangem.domain.jointaccount.fetcher.SingleJointAccountListFetcher
import com.tangem.domain.jointaccount.model.JointAccount
import com.tangem.domain.jointaccount.model.JointAccountInviteIssueError
import com.tangem.domain.jointaccount.polling.JointAccountPollingCoordinator
import com.tangem.domain.jointaccount.supplier.SingleJointAccountListSupplier
import com.tangem.domain.jointaccount.usecase.IssueJointAccountInviteUseCase
import com.tangem.domain.models.account.AccountId
import com.tangem.domain.models.account.AccountName
import com.tangem.domain.models.account.CryptoPortfolioIcon
import com.tangem.domain.models.account.OwnerKeyIndex
import com.tangem.domain.wallets.usecase.EnsureWalletLinkedUseCase
import com.tangem.domain.wallets.usecase.GetUserWalletUseCase
import com.tangem.features.jointaccount.analytics.JointAccountAnalyticsEvent
import com.tangem.features.jointaccount.analytics.JointAccountAnalyticsEvent.ErrorSource
import com.tangem.features.jointaccount.analytics.JointAccountAnalyticsEvent.JointAccountError
import com.tangem.features.jointaccount.compromised.JointAccountCompromiseWatcher
import com.tangem.features.jointaccount.main.JointAccountMembersUM
import com.tangem.features.jointaccount.main.JointAccountMembersUM.SlotStatusUM
import com.tangem.features.jointaccount.main.converter.JointAccountToMembersUMConverter
import com.tangem.features.jointaccount.main.entity.JointAccountMembersSheetConfig
import com.tangem.features.jointaccount.main.entity.MemberCardConfig
import com.tangem.features.jointaccount.main.navigation.JointAccountMembersRoute
import com.tangem.features.jointaccount.main.state.JointAccountMembersStateController
import com.tangem.features.jointaccount.main.state.transformers.ClearMembersAccountTransformer
import com.tangem.features.jointaccount.main.state.transformers.UpdateMembersAccountTransformer
import com.tangem.features.jointaccount.main.state.transformers.UpdateMembersInitialStateTransformer
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import com.tangem.utils.time.CurrentTimeProvider
import com.tangem.utils.logging.TangemLogger
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.runningFold
import kotlinx.coroutines.launch
import javax.inject.Inject
import com.tangem.core.res.R as CoreResR
import com.tangem.core.ui.R as CoreUiR

@OptIn(ExperimentalCoroutinesApi::class)
@Stable
@ModelScoped
@Suppress("LongParameterList")
internal class JointAccountMembersModel @Inject constructor(
    paramsContainer: ParamsContainer,
    compromiseWatcher: JointAccountCompromiseWatcher,
    override val dispatchers: CoroutineDispatcherProvider,
    private val router: Router,
    private val clipboardManager: ClipboardManager,
    private val uiMessageSender: UiMessageSender,
    private val jointAccountListSupplier: SingleJointAccountListSupplier,
    private val jointAccountListFetcher: SingleJointAccountListFetcher,
    private val pollingCoordinator: JointAccountPollingCoordinator,
    private val singleAccountSupplier: SingleAccountSupplier,
    private val issueJointAccountInviteUseCase: IssueJointAccountInviteUseCase,
    private val getUserWalletUseCase: GetUserWalletUseCase,
    private val ensureWalletLinkedUseCase: EnsureWalletLinkedUseCase,
    private val ownerAddressResolver: JointOwnerAddressResolver,
    private val stateController: JointAccountMembersStateController,
    private val inviteSharing: JointAccountInviteSharing,
    private val currentTimeProvider: CurrentTimeProvider,
    private val pushPermissionPrompt: JointAccountPushPermissionPrompt,
    private val analyticsEventHandler: AnalyticsEventHandler,
) : Model() {

    private val params = paramsContainer.require<JointAccountMembersListParams>()

    val uiState: StateFlow<JointAccountMembersUM>
        get() = stateController.uiState

    val bottomSheetNavigation: SlotNavigation<JointAccountMembersSheetConfig> = SlotNavigation()

    /** Fires when a member joined or confirmed between two updates while the screen is resumed; silent on the first render */
    val memberStatusChanges: Flow<Unit>
        field = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    val pushPermissionRequests: Flow<Unit>
        get() = pushPermissionPrompt.systemRequests

    private val isResumed = MutableStateFlow(false)

    private var isPushPromptStarted = false

    /** One invite is issued at a time */
    private val issuingSlot = MutableStateFlow<Int?>(null)

    private var lastSeenStatus: JointAccount.Status? = null

    private val isAccountForming = MutableStateFlow(false)

    private val resolvedAccountFlow: Flow<JointAccount?> = compromiseWatcher.verified(
        userWalletId = params.userWalletId,
        accounts = jointAccountListSupplier(userWalletId = params.userWalletId)
            .map { accounts ->
                accounts.firstOrNull { params.cryptoAccountId == null || it.cryptoAccountId == params.cryptoAccountId }
            }
            .distinctUntilChanged(),
        onCompromised = params.compromiseCallback::onCompromised,
    )

    private val converterCallbacks = JointAccountToMembersUMConverter.Callbacks(
        onMemberInfoClick = ::onMemberInfoClick,
        onInviteClick = ::onInviteClick,
        onConfirmAddressClick = ::onConfirmAddressClick,
        onApprovalsInfoClick = ::onApprovalsInfoClick,
        onCloseClick = ::onCloseClick,
    )

    init {
        stateController.update(UpdateMembersInitialStateTransformer(onCloseClick = ::onCloseClick))
        observeAccount()
        subscribePolling()
        refreshAccounts()
    }

    fun onResume() {
        isResumed.value = true
    }

    fun onPushPermissionResult(result: PushPermissionResult) {
        modelScope.launch { pushPermissionPrompt.onSystemRequestResult(result) }
    }

    fun onPause() {
        isResumed.value = false
    }

    // region Subscriptions
    private fun observeAccount() {
        resolvedAccountFlow
            .onEach(::leaveOnActivation)
            .onEach { account -> isAccountForming.value = account?.status in FORMING_STATUSES }
            .onEach(::promptPushPermissionOnce)
            .flatMapLatest { account ->
                if (account == null) return@flatMapLatest flowOf(null)

                combine(
                    flow = ownJointAccountFlow(cryptoAccountId = account.cryptoAccountId),
                    flow2 = issuingSlot,
                    flow3 = expiryTicks(account = account),
                ) { ownAccount, issuingSlot, _ ->
                    ResolvedAccount(
                        account = account,
                        ownAddress = ownAccount?.ownAddress,
                        name = ownAccount?.name,
                        icon = ownAccount?.icon,
                        issuingSlot = issuingSlot,
                    )
                }
            }
            .onEach { resolved ->
                val previous = uiState.value.memberStatuses()
                stateController.update(resolved.toTransformer())
                val next = uiState.value.memberStatuses()

                val isChanged = previous.isNotEmpty() && next.isNotEmpty() && previous != next
                if (isChanged && isResumed.value) memberStatusChanges.tryEmit(Unit)
            }
            .launchIn(modelScope)
    }

    private fun leaveOnActivation(account: JointAccount?) {
        val status = account?.status ?: return
        val previous = lastSeenStatus
        lastSeenStatus = status

        if (previous != null && previous != JointAccount.Status.ACTIVE && status == JointAccount.Status.ACTIVE) {
            params.onActivated()
        }
    }

    private fun promptPushPermissionOnce(account: JointAccount?) {
        if (account == null || isPushPromptStarted) return
        isPushPromptStarted = true
        modelScope.launch {
            pushPermissionPrompt.promptOnce(
                userWalletId = params.userWalletId,
                cryptoAccountId = account.cryptoAccountId,
            )
        }
    }

    private fun ResolvedAccount?.toTransformer() = if (this == null) {
        ClearMembersAccountTransformer()
    } else {
        UpdateMembersAccountTransformer(
            account = account,
            ownAddress = ownAddress,
            callbacks = converterCallbacks,
            accountName = name,
            accountIcon = icon,
            nowMillis = currentTimeProvider.nowMillis(),
            issuingSlot = issuingSlot,
        )
    }

    private fun JointAccountMembersUM.memberStatuses(): List<Pair<String, JointAccountMembersUM.MemberStatusUM>> =
        joined.map { member -> member.id to member.status }

    /**
     * An expiring invite changes nothing in the account, so the screen re-renders by itself: on every resume and
     * each time a deadline passes while it is on top.
     */
    private fun expiryTicks(account: JointAccount): Flow<Unit> = isResumed.flatMapLatest { resumed ->
        flow {
            emit(Unit)
            if (!resumed) return@flow

            val deadlines = account.invites.map { it.expiresAtMillis }.sorted()
            for (deadline in deadlines) {
                val wait = deadline - currentTimeProvider.nowMillis()
                if (wait <= 0) continue
                delay(timeMillis = wait)
                emit(Unit)
            }
        }
    }

    /**
     * The account's `/accounts` record as this wallet sees it. Starts with `null` so the screen renders before the
     * record arrives (the create and join flows refresh the two lists concurrently); the own address is derived
     * once per key index.
     */
    private fun ownJointAccountFlow(cryptoAccountId: String): Flow<OwnJointAccount?> {
        val accountId = AccountId
            .forJointAccount(userWalletId = params.userWalletId, value = cryptoAccountId)
            .getOrNull()
            ?: return flowOf(null)

        return singleAccountSupplier.filterJointAccount(accountId = accountId)
            .map { account ->
                OwnJointAccount(
                    ownerKeyIndex = account.ownerKeyIndex,
                    name = account.accountName,
                    icon = account.icon,
                    ownAddress = null,
                )
            }
            .distinctUntilChanged()
            .runningFold<OwnJointAccount, OwnJointAccount?>(initial = null) { previous, next ->
                val ownAddress = if (previous?.ownerKeyIndex == next.ownerKeyIndex) {
                    previous.ownAddress
                } else {
                    resolveOwnAddress(ownerKeyIndex = next.ownerKeyIndex)
                }
                next.copy(ownAddress = ownAddress)
            }
    }

    private suspend fun resolveOwnAddress(ownerKeyIndex: OwnerKeyIndex): String? = ownerAddressResolver
        .resolve(userWalletId = params.userWalletId, ownerKeyIndex = ownerKeyIndex)
        .onLeft { TangemLogger.e("Unable to resolve the own owner address of the joint account", it) }
        .getOrNull()

    /**
     * The backend does not push joint-account changes, so the screen polls while on top. An empty store (offline,
     * cold start, a failed refresh) must poll too, or it could never recover; [pollingCoordinator] paces itself.
     */
    private fun subscribePolling() {
        combine(isResumed, isAccountForming, ::Pair)
            .flatMapLatest { (resumed, isForming) ->
                if (resumed) {
                    pollingCoordinator.poll(walletId = params.userWalletId, isFormingAccountShown = isForming)
                } else {
                    emptyFlow()
                }
            }
            .launchIn(modelScope)
    }

    private fun refreshAccounts() {
        modelScope.launch {
            jointAccountListFetcher(
                params = SingleJointAccountListFetcher.Params(userWalletId = params.userWalletId),
            )
        }
    }
    // endregion

    // region Clicks
    fun onShareInviteClick(message: String) {
        inviteSharing.share(message = message)
        bottomSheetNavigation.dismiss()
    }

    fun onCopyAddressClick(address: String) {
        clipboardManager.setText(text = address, isSensitive = false)
        uiMessageSender.send(
            SnackbarMessage(
                message = resourceReference(CoreResR.string.wallet_notification_address_copied),
                startIconId = CoreUiR.drawable.ic_check_24,
            ),
        )
    }

    private fun onMemberInfoClick(avatar: JointAccountMembersUM.MemberAvatarUM, name: TextReference, address: String) {
        bottomSheetNavigation.activate(
            JointAccountMembersSheetConfig.MemberCard(
                card = MemberCardConfig(avatar = avatar, name = name, address = address),
            ),
        )
    }

    /** A live invite is reissued too: the backend retires the old code. A refused slot only redraws from the list */
    private fun onInviteClick(
        cryptoAccountId: String,
        slot: Int,
        accountName: TextReference,
        slotStatus: SlotStatusUM,
    ) {
        val accountId = AccountId
            .forJointAccount(userWalletId = params.userWalletId, value = cryptoAccountId)
            .getOrNull()
            ?: return
        if (!issuingSlot.compareAndSet(expect = null, update = slot)) return

        modelScope.launch {
            if (ensureWalletLinked()) {
                issueInvite(accountId = accountId, slot = slot, accountName = accountName, slotStatus = slotStatus)
            }
            issuingSlot.value = null
        }
    }

    private suspend fun ensureWalletLinked(): Boolean {
        val userWallet = getUserWalletUseCase(params.userWalletId).getOrNull() ?: return true

        return ensureWalletLinkedUseCase(userWallet)
    }

    private suspend fun issueInvite(
        accountId: AccountId,
        slot: Int,
        accountName: TextReference,
        slotStatus: SlotStatusUM,
    ) {
        issueJointAccountInviteUseCase(accountId = accountId, slot = slot)
            .onRight { invite ->
                slotStatus.toAnalytics()?.let { status ->
                    analyticsEventHandler.send(JointAccountAnalyticsEvent.InviteIssued(slotStatus = status))
                }
                bottomSheetNavigation.activate(
                    JointAccountMembersSheetConfig.InviteMember(
                        message = inviteSharing.message(inviteId = invite.id, accountName = accountName),
                    ),
                )
            }
            .onLeft { error ->
                TangemLogger.e("Failed to issue the invite of slot $slot", error.cause)
                if (error is JointAccountInviteIssueError.Failed) {
                    analyticsEventHandler.send(JointAccountError(source = ErrorSource.Invite, cause = error.cause))
                    uiMessageSender.send(
                        SnackbarMessage(message = resourceReference(CoreResR.string.common_unknown_error)),
                    )
                }
            }
    }

    private fun onConfirmAddressClick(cryptoAccountId: String) {
        router.push(JointAccountMembersRoute.ConfirmAddress(cryptoAccountId = cryptoAccountId))
    }

    private fun onApprovalsInfoClick(threshold: Int, total: Int) {
        bottomSheetNavigation.activate(
            JointAccountMembersSheetConfig.AboutSignatures(threshold = threshold, total = total),
        )
    }

    private fun onCloseClick() {
        params.onCloseFlow()
    }
    // endregion

    // region Models
    private data class ResolvedAccount(
        val account: JointAccount,
        val ownAddress: String?,
        val name: AccountName?,
        val icon: CryptoPortfolioIcon?,
        val issuingSlot: Int?,
    )

    private data class OwnJointAccount(
        val ownerKeyIndex: OwnerKeyIndex,
        val name: AccountName,
        val icon: CryptoPortfolioIcon,
        val ownAddress: String?,
    )
    // endregion

    private companion object {
        val FORMING_STATUSES = setOf(JointAccount.Status.PENDING, JointAccount.Status.CONFIRMING)
    }
}

/** A member's slot offers no invite, so it has no status to report */
private fun SlotStatusUM.toAnalytics(): JointAccountAnalyticsEvent.SlotStatus? = when (this) {
    SlotStatusUM.NotInvited -> JointAccountAnalyticsEvent.SlotStatus.NotInvited
    is SlotStatusUM.Invited -> JointAccountAnalyticsEvent.SlotStatus.Invited
    SlotStatusUM.Expired -> JointAccountAnalyticsEvent.SlotStatus.InviteExpired
    SlotStatusUM.WaitingToJoin -> null
}