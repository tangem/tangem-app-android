package com.tangem.features.txhistory.joint.operation.model

import com.arkivanov.decompose.router.stack.StackNavigation
import com.arkivanov.decompose.router.stack.pop
import com.arkivanov.decompose.router.stack.pushNew
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.decompose.di.ModelScoped
import com.tangem.core.decompose.model.Model
import com.tangem.core.decompose.model.ParamsContainer
import com.tangem.core.decompose.ui.UiMessageSender
import com.tangem.core.ui.clipboard.ClipboardManager
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.message.SnackbarMessage
import com.tangem.domain.balancehiding.GetBalanceHidingSettingsUseCase
import com.tangem.domain.jointaccount.model.FinishedJointOperation
import com.tangem.domain.jointaccount.model.JointOperation
import com.tangem.domain.jointaccount.model.JointOperationRejectError
import com.tangem.domain.jointaccount.model.JointOperationSignError
import com.tangem.domain.jointaccount.model.JointOperationSignerState.Answer
import com.tangem.domain.jointaccount.model.PreparedJointOperation
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.txhistory.model.JointOperationTx
import com.tangem.features.jointaccount.analytics.JointAccountAnalyticsEvent
import com.tangem.features.jointaccount.analytics.JointAccountAnalyticsEvent.BlockaidSource
import com.tangem.features.jointaccount.analytics.JointAccountAnalyticsEvent.ErrorSource
import com.tangem.features.jointaccount.analytics.JointAccountAnalyticsEvent.JointAccountError
import com.tangem.features.jointaccount.analytics.JointBlockaidAnalyticsSender
import com.tangem.features.jointaccount.blockaid.JointBlockaidSheetKind
import com.tangem.common.ui.blockaid.BlockaidSheetUM
import com.tangem.features.txhistory.converter.FiatConversion
import com.tangem.features.txhistory.converter.JointOperationTxToDetailsUMConverter
import com.tangem.features.txhistory.converter.recipientOrNull
import com.tangem.features.txhistory.entity.TxHistoryDetailsUM
import com.tangem.features.txhistory.joint.operation.JointOperationComponent
import com.tangem.features.txhistory.joint.operation.converter.JointOperationUMConverter
import com.tangem.features.txhistory.joint.operation.route.JointOperationRoutes
import com.tangem.features.txhistory.joint.operation.signers.converter.JointOperationSignersUMConverter
import com.tangem.features.txhistory.joint.operation.signers.withCosign
import com.tangem.features.txhistory.joint.operation.ui.state.JointOperationUM
import com.tangem.features.txhistory.joint.operation.model.JointOperationState.Role
import com.tangem.features.txhistory.model.ResolvedOwner
import com.tangem.features.txhistory.model.TxDetailsMenuActions
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import com.tangem.utils.logging.TangemLogger
import kotlinx.collections.immutable.ImmutableList
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNot
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject
import com.tangem.core.res.R as CoreResR
import com.tangem.core.ui.R as CoreUiR

@Suppress("LongParameterList")
@ModelScoped
internal class JointOperationModel @Inject constructor(
    paramsContainer: ParamsContainer,
    override val dispatchers: CoroutineDispatcherProvider,
    private val delegate: JointOperationDelegate,
    private val poller: JointOperationPoller,
    private val uiMessageSender: UiMessageSender,
    private val clipboardManager: ClipboardManager,
    private val analyticsEventHandler: AnalyticsEventHandler,
    private val menuActions: TxDetailsMenuActions,
    private val blockaidAnalyticsSender: JointBlockaidAnalyticsSender,
    getBalanceHidingSettingsUseCase: GetBalanceHidingSettingsUseCase,
) : Model() {

    private val params: JointOperationComponent.Params = paramsContainer.require()

    private val isColdWallet = delegate.isColdWallet(userWalletId = params.userWalletId)

    private val blockchain = params.currency.network.name

    private val snapshot: SharedFlow<JointOperationSnapshot> = delegate
        .observe(
            userWalletId = params.userWalletId,
            currency = params.currency,
            operationId = params.operationId,
        )
        .flowOn(dispatchers.io)
        .shareIn(modelScope, SharingStarted.Eagerly, replay = 1)

    /** What the sheet shows right now; the actions act on it, not on a cache of their own */
    private val currentState: JointOperationState?
        get() = (snapshot.replayCache.firstOrNull() as? JointOperationSnapshot.InFlight)?.state

    private val isBalanceHidden = getBalanceHidingSettingsUseCase()
        .map { it.isBalanceHidden }
        .distinctUntilChanged()

    private val isResumed = MutableStateFlow(false)

    private val isOutcomeAwaited = snapshot
        .map { it == JointOperationSnapshot.NotSynced || it is JointOperationSnapshot.InFlight && it.isHeld }
        .distinctUntilChanged()

    private val userActions = MutableStateFlow(UserActions())

    private val isHeld: Boolean
        get() = (snapshot.replayCache.firstOrNull() as? JointOperationSnapshot.InFlight)?.isHeld == true

    private val isBusy: Boolean
        get() = userActions.value.isBusy || isHeld

    private val recipient = snapshot
        .map(JointOperationSnapshot::recipientAddress)
        .distinctUntilChanged()
        .flatMapLatest { address ->
            if (address == null) return@flatMapLatest flowOf(null)

            delegate.recipient(
                userWalletId = params.userWalletId,
                recipient = address,
                network = params.currency.network,
            )
        }

    private val operationConverter = JointOperationUMConverter(
        currency = params.currency,
        onSignClick = ::onSignClick,
        onSignersClick = ::onSignersClick,
        onCopyRecipientClick = ::onCopyRecipientClick,
        onCreateContactClick = ::onCreateContactClick,
        onRefuseClick = ::onRefuseClick,
    )

    private val refusalMessages = JointOperationRefusalMessages(onConfirm = ::refuse)

    val stackNavigation = StackNavigation<JointOperationRoutes>()

    private val blockaidPrompt = MutableStateFlow<BlockaidPrompt?>(null)

    val blockaidSheet: StateFlow<BlockaidSheetUM?> = blockaidPrompt
        .map { prompt ->
            prompt?.kind?.let { kind ->
                blockaidSheetUM(
                    kind = kind,
                    isColdWallet = isColdWallet,
                    onSignAnyway = ::onSignAnywayClick,
                    onDecline = ::onBlockaidDeclineClick,
                    onClose = ::closeBlockaid,
                )
            }
        }
        .stateIn(modelScope, SharingStarted.Eagerly, initialValue = null)

    val uiState: StateFlow<JointOperationUM> = combine(
        flow = snapshot,
        flow2 = userActions,
        flow3 = recipient,
        flow4 = isBalanceHidden,
        flow5 = delegate.fiat(userWalletId = params.userWalletId, currency = params.currency),
    ) { snapshot, actions, recipient, isBalanceHidden, fiat ->
        if (actions.isGone) return@combine JointOperationUM.Gone

        val state = when (snapshot) {
            JointOperationSnapshot.NotSynced -> return@combine JointOperationUM.Loading
            JointOperationSnapshot.Unreadable -> return@combine JointOperationUM.Gone
            is JointOperationSnapshot.Finished -> {
                // An operation that switches Yield Mode has no recipient to wait for
                if (recipient == null && snapshot.tx.recipientOrNull() != null) return@combine JointOperationUM.Loading
                return@combine snapshot.toContent(
                    currency = params.currency,
                    recipient = recipient,
                    menu = finishedMenu(tx = snapshot.tx, recipient = recipient),
                    isBalanceHidden = isBalanceHidden,
                    fiat = fiat,
                    onCopyAddress = ::copyAddress,
                    onSignersClick = ::onSignersClick,
                )
            }
            is JointOperationSnapshot.InFlight -> snapshot.state
        }
        val answered = state.withOwnAnswer(answeredLocally = actions.answer)
        val isHeld = (snapshot as? JointOperationSnapshot.InFlight)?.isHeld == true
        val isAwaitingCancellation = actions.isDeleted || isHeld ||
            !answered.isReachable && !answered.isSending
        // An operation that switches Yield Mode has no recipient to wait for
        if (recipient == null && answered.recipient != null) return@combine JointOperationUM.Loading

        answered.toContent(
            operationConverter = operationConverter,
            actions = actions,
            isAwaitingCancellation = isAwaitingCancellation,
            recipient = recipient,
            isBalanceHidden = isBalanceHidden,
            isColdWallet = isColdWallet,
            fiat = fiat,
        )
    }
        .stateIn(modelScope, SharingStarted.WhileSubscribed(), initialValue = JointOperationUM.Loading)

    init {
        modelScope.launch {
            val end = combine(isResumed, isOutcomeAwaited) { resumed, awaited -> resumed && awaited }
                .distinctUntilChanged()
                .transformLatest { shouldPoll ->
                    if (shouldPoll) {
                        emit(
                            poller.poll(
                                userWalletId = params.userWalletId,
                                operationId = params.operationId,
                            ),
                        )
                    }
                }
                .first()
            if (end == JointOperationPoller.End.GONE) userActions.update { it.withOutcome(Outcome.Gone) }
        }
        snapshot
            .filterNot(JointOperationSnapshot::isSignable)
            .onEach { closeBlockaid() }
            .launchIn(modelScope)
    }

    fun onResume() {
        isResumed.value = true
    }

    fun onPause() {
        isResumed.value = false
    }

    fun onSignClick() {
        val operation = currentState ?: return
        if (!operation.canSign || isBusy) return

        launchSigning {
            if (delegate.ensureWalletLinked(userWalletId = params.userWalletId)) {
                delegate.prepareSigning(
                    state = operation,
                    network = params.currency.network,
                    operationId = params.operationId,
                )
                    .onRight { prepared -> onSigningPrepared(operation = operation, prepared = prepared) }
                    .onLeft(::onSignFailed)
            }
        }
    }

    private suspend fun onSigningPrepared(operation: JointOperationState, prepared: PreparedJointOperation.Signing) {
        blockaidAnalyticsSender.sendCheck(BlockaidSource.Sign, prepared.verdict, blockchain)
        val prompt = when (JointBlockaidSheetKind.of(prepared.verdict)) {
            null -> return submitSigning(operation = operation, prepared = prepared)
            JointBlockaidSheetKind.RISKY -> BlockaidPrompt.Risky(PendingSigning(operation, prepared))
            JointBlockaidSheetKind.MALICIOUS -> BlockaidPrompt.Malicious
        }
        showBlockaid(prompt)
    }

    private suspend fun submitSigning(operation: JointOperationState, prepared: PreparedJointOperation.Signing) {
        delegate.submitSigning(prepared = prepared)
            .onRight { signedOperation ->
                userActions.update { it.withOutcome(Outcome.Answered(Answer.SIGNED)) }
                poller.refresh()
                signedOperation?.let {
                    analyticsEventHandler.send(operationSignedEvent(operation, it, params.currency))
                }
            }
            .onLeft(::onSignFailed)
    }

    private fun onSignFailed(error: JointOperationSignError) {
        if (error == JointOperationSignError.Malicious) showBlockaid(BlockaidPrompt.Malicious)
        if (error.isStaleOperation()) poller.refresh()
        showSignError(error)
    }

    private fun showBlockaid(prompt: BlockaidPrompt) {
        blockaidPrompt.value = prompt
        blockaidAnalyticsSender.sendSheetShown(
            source = BlockaidSource.Sign,
            kind = prompt.kind,
            blockchain = blockchain,
        )
    }

    private fun onSignAnywayClick() {
        val pending = (blockaidPrompt.value as? BlockaidPrompt.Risky)?.pending ?: return
        closeBlockaid()
        blockaidAnalyticsSender.sendSignAnyway(source = BlockaidSource.Sign, blockchain = blockchain)

        launchSigning { submitSigning(operation = pending.operation, prepared = pending.prepared) }
    }

    private fun launchSigning(block: suspend () -> Unit) {
        modelScope.launch {
            userActions.update { it.copy(progress = Progress.SIGNING) }
            try {
                block()
            } finally {
                userActions.update { it.copy(progress = Progress.IDLE) }
            }
        }
    }

    private fun onBlockaidDeclineClick() {
        if (blockaidPrompt.value == null || currentState == null || isBusy) return
        closeBlockaid()
        refuse()
    }

    private fun closeBlockaid() {
        blockaidPrompt.value = null
    }

    fun onRefuseClick() {
        val operation = currentState ?: return
        if (isBusy || !operation.canRefuse || userActions.value.answer == Answer.DECLINED) return

        uiMessageSender.send(refusalMessages.confirmation(isInitiator = operation.role == Role.INITIATOR))
    }

    fun onCreateContactClick() {
        currentState?.recipient?.let(::createContact)
    }

    private fun createContact(address: String) {
        delegate.openContactCreation(address = address, network = params.currency.network)
    }

    fun onSignersClick() {
        stackNavigation.pushNew(JointOperationRoutes.Signers)
    }

    fun onBackClick() {
        stackNavigation.pop()
    }

    fun onCopyRecipientClick() {
        val recipient = currentState?.recipient ?: return

        copyAddress(recipient)
    }

    private fun copyAddress(address: String) {
        clipboardManager.setText(text = address, isSensitive = false)
    }

    private fun finishedMenu(tx: JointOperationTx, recipient: JointOperationRecipient?) = menuActions.menu(
        txInfo = tx,
        currency = params.currency,
        onAddContact = tx.recipientOrNull()
            ?.takeIf { recipient?.canCreateContact == true }
            ?.let { address -> { createContact(address) } },
    )

    /** The use case tolerates a failed refresh, so a deletion (or an operation already gone) is recorded locally too */
    private fun refuse() {
        val operation = currentState ?: return
        if (isBusy) return

        modelScope.launch {
            userActions.update { it.copy(progress = Progress.REFUSING) }
            try {
                if (delegate.ensureWalletLinked(userWalletId = params.userWalletId)) {
                    delegate.reject(
                        state = operation,
                        network = params.currency.network,
                        operationId = params.operationId,
                    )
                        .onRight {
                            onRefused(operation)
                            poller.refresh()
                        }
                        .onLeft { error ->
                            if (error.isStaleOperation()) poller.refresh()
                            showRejectError(error = error, role = operation.role)
                        }
                }
            } finally {
                userActions.update { it.copy(progress = Progress.IDLE) }
            }
        }
    }

    private fun onRefused(operation: JointOperationState) {
        when (operation.role) {
            Role.INITIATOR -> {
                userActions.update { it.withOutcome(Outcome.Deleted) }
                uiMessageSender.send(canceledSnackbar)
            }
            Role.MEMBER -> userActions.update { it.withOutcome(Outcome.Answered(Answer.DECLINED)) }
            Role.UNKNOWN -> Unit
        }
    }

    private fun showSignError(error: JointOperationSignError) {
        val message = JointOperationErrorMessage(onSupportClick = ::onSupportClick).convert(error)
            ?: return

        TangemLogger.e("Unable to sign the joint operation: $error")
        analyticsEventHandler.send(error.toAnalyticsEvent())
        uiMessageSender.send(message)
    }

    private fun onSupportClick() {
        modelScope.launch { delegate.openSupport(userWalletId = params.userWalletId) }
    }

    private fun showRejectError(error: JointOperationRejectError, role: Role) {
        val message = refusalMessages.error(error) ?: return

        TangemLogger.e("Unable to reject the joint operation: $error")
        analyticsEventHandler.send(error.toAnalyticsEvent(role))
        uiMessageSender.send(message)
    }
}

private data class PendingSigning(
    val operation: JointOperationState,
    val prepared: PreparedJointOperation.Signing,
)

private sealed interface BlockaidPrompt {

    val kind: JointBlockaidSheetKind

    data class Risky(val pending: PendingSigning) : BlockaidPrompt {
        override val kind = JointBlockaidSheetKind.RISKY
    }

    data object Malicious : BlockaidPrompt {
        override val kind = JointBlockaidSheetKind.MALICIOUS
    }
}

private data class UserActions(
    val progress: Progress = Progress.IDLE,
    val outcome: Outcome = Outcome.None,
) {

    val isGone: Boolean get() = outcome == Outcome.Gone

    val isDeleted: Boolean get() = outcome == Outcome.Deleted

    val answer: Answer? get() = (outcome as? Outcome.Answered)?.answer

    val isBusy: Boolean get() = progress != Progress.IDLE || isDeleted

    fun withOutcome(next: Outcome): UserActions = if (isGone) this else copy(outcome = next)
}

private enum class Progress { IDLE, SIGNING, REFUSING }

private sealed interface Outcome {
    data object None : Outcome
    data class Answered(val answer: Answer) : Outcome
    data object Deleted : Outcome
    data object Gone : Outcome
}

@Suppress("LongParameterList")
private fun JointOperationSnapshot.Finished.toContent(
    currency: CryptoCurrency,
    recipient: JointOperationRecipient?,
    menu: ImmutableList<TxHistoryDetailsUM.MenuItemUM>,
    isBalanceHidden: Boolean,
    fiat: JointOperationFiat,
    onCopyAddress: (String) -> Unit,
    onSignersClick: () -> Unit,
): JointOperationUM.Content = JointOperationUM.Content(
    operation = JointOperationTxToDetailsUMConverter(
        currency = currency,
        onCopyAddress = onCopyAddress,
        menu = menu,
        isBalanceHidden = isBalanceHidden,
        resolveRecipient = { address -> recipient?.owner ?: ResolvedOwner.External(address = address) },
        fiatConversion = FiatConversion(rate = fiat.rate, appCurrency = fiat.appCurrency),
    )
        .convert(tx)
        .withCosign(
            signatures = signatures,
            isCancelled = tx.operation.status == FinishedJointOperation.Status.CANCELLED,
            onSignersClick = onSignersClick,
        ),
    signers = signatures.signers,
)

private fun JointOperationSignError.isStaleOperation(): Boolean =
    this == JointOperationSignError.OperationNotFound || this == JointOperationSignError.ThresholdReached

private fun JointOperationRejectError.isStaleOperation(): Boolean =
    this == JointOperationRejectError.OperationNotFound || this == JointOperationRejectError.ThresholdReached

private fun operationSignedEvent(
    state: JointOperationState,
    signedOperation: JointOperation,
    currency: CryptoCurrency,
): JointAccountAnalyticsEvent.OperationSigned {
    val signedBy = signedOperation.signatures
        .filter { it.state == JointOperation.MemberSignature.State.SIGNED }
        .map(JointOperation.MemberSignature::address)
        .plus(listOfNotNull(signedOperation.initiator ?: state.initiator))
        .distinct()

    return JointAccountAnalyticsEvent.OperationSigned(
        signaturesCollected = signedBy.size,
        membersCount = state.membersCount,
        threshold = state.threshold,
        // An operation executed or failed right after this signature comes back with an unknown status
        isThresholdReached = signedBy.size >= state.threshold,
        blockchain = currency.network.name,
        token = currency.symbol,
    )
}

private fun JointOperationSignError.toAnalyticsEvent(): JointAccountError = when (this) {
    is JointOperationSignError.Failed -> JointAccountError(source = ErrorSource.Sign, cause = cause)
    else -> JointAccountError(source = ErrorSource.Sign, errorMessage = toString())
}

private fun JointOperationRejectError.toAnalyticsEvent(role: Role): JointAccountError {
    val source = if (role == Role.INITIATOR) ErrorSource.Cancel else ErrorSource.Decline
    return when (this) {
        is JointOperationRejectError.Failed -> JointAccountError(source = source, cause = cause)
        else -> JointAccountError(source = source, errorMessage = toString())
    }
}

private fun blockaidSheetUM(
    kind: JointBlockaidSheetKind,
    isColdWallet: Boolean,
    onSignAnyway: () -> Unit,
    onDecline: () -> Unit,
    onClose: () -> Unit,
): BlockaidSheetUM {
    val decline = BlockaidSheetUM.ButtonUM(
        text = resourceReference(CoreResR.string.joint_blockaid_decline_transaction),
        onClick = onDecline,
    )

    return when (kind) {
        JointBlockaidSheetKind.RISKY -> BlockaidSheetUM.risky(
            primaryButton = BlockaidSheetUM.ButtonUM(
                text = resourceReference(CoreResR.string.joint_blockaid_sign_anyway),
                hasTangemIcon = isColdWallet,
                onClick = onSignAnyway,
            ),
            secondaryButton = decline,
            onClose = onClose,
        )
        JointBlockaidSheetKind.MALICIOUS -> BlockaidSheetUM.malicious(primaryButton = decline, onClose = onClose)
    }
}

private fun JointOperationSnapshot.isSignable(): Boolean =
    this is JointOperationSnapshot.InFlight && !isHeld && state.canSign

private fun JointOperationSnapshot.recipientAddress(): String? = when (this) {
    is JointOperationSnapshot.InFlight -> state.recipient
    is JointOperationSnapshot.Finished -> tx.recipientOrNull()
    JointOperationSnapshot.NotSynced, JointOperationSnapshot.Unreadable -> null
}

@Suppress("LongParameterList")
private fun JointOperationState.toContent(
    operationConverter: JointOperationUMConverter,
    actions: UserActions,
    isAwaitingCancellation: Boolean,
    recipient: JointOperationRecipient?,
    isBalanceHidden: Boolean,
    isColdWallet: Boolean,
    fiat: JointOperationFiat,
): JointOperationUM.Content = JointOperationUM.Content(
    operation = operationConverter.convert(
        value = JointOperationUMConverter.Input(
            state = this,
            isSigning = actions.progress == Progress.SIGNING,
            isRefusing = actions.progress == Progress.REFUSING || isAwaitingCancellation,
            hasAnswered = actions.answer != null,
            recipient = recipient,
            isBalanceHidden = isBalanceHidden,
            isColdWallet = isColdWallet,
            fiat = fiat,
        ),
    ),
    signers = signersConverter.convert(
        value = JointOperationSignersUMConverter.Input(
            membersCount = membersCount,
            signers = signers,
            isVotingClosed = isVotingClosed,
        ),
    ),
)

private val canceledSnackbar = SnackbarMessage(
    message = resourceReference(CoreResR.string.joint_operation_cancelled_snackbar),
    startIconId = CoreUiR.drawable.ic_trash_24,
)

private val signersConverter = JointOperationSignersUMConverter()