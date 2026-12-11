package com.tangem.features.txhistory.joint.operation.model

import com.arkivanov.decompose.router.stack.StackNavigation
import com.arkivanov.decompose.router.stack.pop
import com.arkivanov.decompose.router.stack.pushNew
import com.tangem.common.ui.blockaid.BlockaidSheetUM
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.decompose.di.ModelScoped
import com.tangem.core.decompose.model.Model
import com.tangem.core.decompose.model.ParamsContainer
import com.tangem.core.decompose.ui.UiMessageSender
import com.tangem.core.ui.clipboard.ClipboardManager
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.message.SnackbarMessage
import com.tangem.domain.balancehiding.GetBalanceHidingSettingsUseCase
import com.tangem.domain.jointaccount.model.JointOperationRejectError
import com.tangem.domain.jointaccount.model.JointOperationSignError
import com.tangem.domain.jointaccount.model.JointOperationSignerState.Answer
import com.tangem.domain.txhistory.model.JointOperationTx
import com.tangem.features.jointaccount.analytics.JointBlockaidAnalyticsSender
import com.tangem.features.txhistory.converter.recipientOrNull
import com.tangem.features.txhistory.joint.operation.JointOperationComponent
import com.tangem.features.txhistory.joint.operation.converter.JointOperationContentFactory
import com.tangem.features.txhistory.joint.operation.converter.JointOperationUMConverter
import com.tangem.features.txhistory.joint.operation.model.JointOperationBlockaidPrompt.PendingSigning
import com.tangem.features.txhistory.joint.operation.model.JointOperationState.Role
import com.tangem.features.txhistory.joint.operation.model.JointOperationUserActions.Outcome
import com.tangem.features.txhistory.joint.operation.model.JointOperationUserActions.Progress
import com.tangem.features.txhistory.joint.operation.route.JointOperationRoutes
import com.tangem.features.txhistory.joint.operation.ui.state.JointOperationUM
import com.tangem.features.txhistory.model.TxDetailsMenuActions
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import com.tangem.utils.logging.TangemLogger
import kotlinx.coroutines.flow.Flow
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
    blockaidAnalyticsSender: JointBlockaidAnalyticsSender,
    getBalanceHidingSettingsUseCase: GetBalanceHidingSettingsUseCase,
) : Model() {

    private val params: JointOperationComponent.Params = paramsContainer.require()

    private val isColdWallet = delegate.isColdWallet(userWalletId = params.userWalletId)

    private val snapshot: SharedFlow<JointOperationSnapshot> = delegate
        .observe(
            userWalletId = params.userWalletId,
            currency = params.currency,
            operationId = params.operationId,
        )
        .flowOn(dispatchers.io)
        .shareIn(modelScope, SharingStarted.Eagerly, replay = 1)

    private val inFlightSnapshot: JointOperationSnapshot.InFlight?
        get() = snapshot.replayCache.firstOrNull() as? JointOperationSnapshot.InFlight

    /** What the sheet shows right now; the actions act on it, not on a cache of their own */
    private val currentState: JointOperationState?
        get() = inFlightSnapshot?.state

    private val userActions = MutableStateFlow(JointOperationUserActions())

    private val isBusy: Boolean
        get() = userActions.value.isBusy || inFlightSnapshot?.isHeld == true

    private val isResumed = MutableStateFlow(false)

    private val refusalMessages = JointOperationRefusalMessages(onConfirm = ::refuse)

    private val blockaid = JointOperationBlockaidPrompt(
        analyticsSender = blockaidAnalyticsSender,
        blockchain = params.currency.network.name,
        isColdWallet = isColdWallet,
    )

    private val contentFactory = JointOperationContentFactory(
        currency = params.currency,
        isColdWallet = isColdWallet,
        inFlightConverter = JointOperationUMConverter(
            currency = params.currency,
            onSignClick = ::onSignClick,
            onSignersClick = ::onSignersClick,
            onCopyRecipientClick = ::onCopyRecipientClick,
            onCreateContactClick = ::onCreateContactClick,
            onRefuseClick = ::onRefuseClick,
        ),
        finishedMenu = ::finishedMenu,
        onCopyAddress = ::copyAddress,
        onSignersClick = ::onSignersClick,
    )

    val stackNavigation = StackNavigation<JointOperationRoutes>()

    val blockaidSheet: StateFlow<BlockaidSheetUM?> = blockaid
        .sheet(onSignAnyway = ::onSignAnywayClick, onDecline = ::onBlockaidDeclineClick)
        .stateIn(modelScope, SharingStarted.Eagerly, initialValue = null)

    val uiState: StateFlow<JointOperationUM> = combine(
        flow = snapshot,
        flow2 = userActions,
        flow3 = observeRecipient(),
        flow4 = getBalanceHidingSettingsUseCase().map { it.isBalanceHidden }.distinctUntilChanged(),
        flow5 = delegate.fiat(userWalletId = params.userWalletId, currency = params.currency),
        transform = JointOperationContentFactory::Input,
    )
        .map(contentFactory::create)
        .stateIn(modelScope, SharingStarted.WhileSubscribed(), initialValue = JointOperationUM.Loading)

    init {
        pollWhileOutcomeAwaited()
        closeBlockaidOnceUnsignable()
    }

    private fun observeRecipient(): Flow<JointOperationRecipient?> = snapshot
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

    /** The backend is asked about the operation only while the sheet is on screen and its outcome is not known */
    private fun pollWhileOutcomeAwaited() {
        val isOutcomeAwaited = snapshot.map(JointOperationSnapshot::isOutcomeAwaited).distinctUntilChanged()

        modelScope.launch {
            val end = combine(isResumed, isOutcomeAwaited) { resumed, awaited -> resumed && awaited }
                .distinctUntilChanged()
                .transformLatest { shouldPoll ->
                    if (shouldPoll) {
                        emit(poller.poll(userWalletId = params.userWalletId, operationId = params.operationId))
                    }
                }
                .first()
            if (end == JointOperationPoller.End.GONE) userActions.update { it.withOutcome(Outcome.Gone) }
        }
    }

    private fun closeBlockaidOnceUnsignable() {
        snapshot
            .filterNot(JointOperationSnapshot::isSignable)
            .onEach { blockaid.close() }
            .launchIn(modelScope)
    }

    fun onResume() {
        isResumed.value = true
    }

    fun onPause() {
        isResumed.value = false
    }

    fun onSignersClick() {
        stackNavigation.pushNew(JointOperationRoutes.Signers)
    }

    fun onBackClick() {
        stackNavigation.pop()
    }

    fun onCopyRecipientClick() {
        currentState?.recipient?.let(::copyAddress)
    }

    private fun copyAddress(address: String) {
        clipboardManager.setText(text = address, isSensitive = false)
    }

    fun onCreateContactClick() {
        currentState?.recipient?.let(::createContact)
    }

    private fun createContact(address: String) {
        delegate.openContactCreation(address = address, network = params.currency.network)
    }

    private fun finishedMenu(tx: JointOperationTx, recipient: JointOperationRecipient?) = menuActions.menu(
        txInfo = tx,
        currency = params.currency,
        onAddContact = tx.recipientOrNull()
            ?.takeIf { recipient?.canCreateContact == true }
            ?.let { address -> { createContact(address) } },
    )

    // region Signing

    fun onSignClick() {
        val operation = currentState ?: return
        if (!operation.canSign || isBusy) return

        launchSigning { prepareSigning(operation) }
    }

    private fun launchSigning(block: suspend () -> Unit) {
        launchWithProgress(progress = Progress.SIGNING, block = block)
    }

    private suspend fun prepareSigning(operation: JointOperationState) {
        if (!delegate.ensureWalletLinked(userWalletId = params.userWalletId)) return

        delegate
            .prepareSigning(state = operation, network = params.currency.network, operationId = params.operationId)
            .onRight { prepared -> submitUnlessStopped(PendingSigning(operation = operation, prepared = prepared)) }
            .onLeft(::onSignFailed)
    }

    private suspend fun submitUnlessStopped(signing: PendingSigning) {
        if (!blockaid.stop(signing)) submitSigning(signing)
    }

    private suspend fun submitSigning(signing: PendingSigning) {
        delegate.submitSigning(prepared = signing.prepared)
            .onRight { signedOperation ->
                userActions.update { it.withOutcome(Outcome.Answered(Answer.SIGNED)) }
                poller.refresh()
                signedOperation?.let { signed ->
                    analyticsEventHandler.send(operationSignedEvent(signing.operation, signed, params.currency))
                }
            }
            .onLeft(::onSignFailed)
    }

    private fun onSignFailed(error: JointOperationSignError) {
        if (error == JointOperationSignError.Malicious) blockaid.showMalicious()
        if (error.isStaleOperation()) poller.refresh()
        showSignError(error)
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

    private fun onSignAnywayClick() {
        val pending = blockaid.signAnyway() ?: return

        launchSigning { submitSigning(pending) }
    }

    private fun onBlockaidDeclineClick() {
        if (!blockaid.isShown || currentState == null || isBusy) return
        blockaid.close()
        refuse()
    }

    // endregion

    // region Refusal

    fun onRefuseClick() {
        val operation = currentState ?: return
        if (isBusy || !operation.canRefuse || userActions.value.answer == Answer.DECLINED) return

        uiMessageSender.send(refusalMessages.confirmation(isInitiator = operation.role == Role.INITIATOR))
    }

    private fun refuse() {
        val operation = currentState ?: return
        if (isBusy) return

        launchWithProgress(progress = Progress.REFUSING) { reject(operation) }
    }

    private suspend fun reject(operation: JointOperationState) {
        if (!delegate.ensureWalletLinked(userWalletId = params.userWalletId)) return

        delegate
            .reject(state = operation, network = params.currency.network, operationId = params.operationId)
            .onRight {
                onRefused(operation)
                poller.refresh()
            }
            .onLeft { error ->
                if (error.isStaleOperation()) poller.refresh()
                showRejectError(error = error, role = operation.role)
            }
    }

    /** The use case tolerates a failed refresh, so a deletion (or an operation already gone) is recorded locally too */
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

    private fun showRejectError(error: JointOperationRejectError, role: Role) {
        val message = refusalMessages.error(error) ?: return

        TangemLogger.e("Unable to reject the joint operation: $error")
        analyticsEventHandler.send(error.toAnalyticsEvent(role))
        uiMessageSender.send(message)
    }

    // endregion

    private fun launchWithProgress(progress: Progress, block: suspend () -> Unit) {
        modelScope.launch {
            userActions.update { it.copy(progress = progress) }
            try {
                block()
            } finally {
                userActions.update { it.copy(progress = Progress.IDLE) }
            }
        }
    }
}

private fun JointOperationSnapshot.recipientAddress(): String? = when (this) {
    is JointOperationSnapshot.InFlight -> state.recipient
    is JointOperationSnapshot.Finished -> tx.recipientOrNull()
    JointOperationSnapshot.NotSynced, JointOperationSnapshot.Unreadable -> null
}

private fun JointOperationSnapshot.isOutcomeAwaited(): Boolean =
    this == JointOperationSnapshot.NotSynced || this is JointOperationSnapshot.InFlight && isHeld

private fun JointOperationSnapshot.isSignable(): Boolean =
    this is JointOperationSnapshot.InFlight && !isHeld && state.canSign

private fun JointOperationSignError.isStaleOperation(): Boolean =
    this == JointOperationSignError.OperationNotFound || this == JointOperationSignError.ThresholdReached

private fun JointOperationRejectError.isStaleOperation(): Boolean =
    this == JointOperationRejectError.OperationNotFound || this == JointOperationRejectError.ThresholdReached

private val canceledSnackbar = SnackbarMessage(
    message = resourceReference(CoreResR.string.joint_operation_cancelled_snackbar),
    startIconId = CoreUiR.drawable.ic_trash_24,
)