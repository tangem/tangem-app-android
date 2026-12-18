package com.tangem.features.tangempay.withdraw.pending.model

import androidx.compose.runtime.Stable
import com.tangem.core.decompose.di.ModelScoped
import com.tangem.core.decompose.model.Model
import com.tangem.core.decompose.model.ParamsContainer
import com.tangem.core.decompose.ui.UiMessageSender
import com.tangem.domain.balancehiding.GetBalanceHidingSettingsUseCase
import com.tangem.domain.moneyaccount.analytics.MoneyAccountAnalyticsEvents.RecipientCheckResult
import com.tangem.domain.moneyaccount.analytics.MoneyAccountAnalyticsEvents.RecipientCheckScreen
import com.tangem.domain.tangempay.model.bankofframp.BankRail
import com.tangem.domain.tangempay.usecase.bankofframp.GetBankAccountsUseCase
import com.tangem.features.tangempay.TangemPayFeatureToggles
import com.tangem.features.tangempay.common.TangemPayMessagesFactory
import com.tangem.features.tangempay.components.TangemPayPendingWithdrawalsComponent
import com.tangem.features.tangempay.withdraw.bank.preview.completion.MoonpayWithdrawOrders
import com.tangem.features.tangempay.withdraw.bank.preview.completion.RecipientCheckAnalyticsSender
import com.tangem.features.tangempay.withdraw.pending.state.TangemPayPendingWithdrawalsUM
import com.tangem.features.tangempay.withdraw.pending.state.TangemPayPendingWithdrawalsUMFactory
import com.tangem.features.tangempay.withdraw.toFullName
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import com.tangem.utils.coroutines.JobHolder
import com.tangem.utils.coroutines.saveIn
import com.tangem.utils.logging.TangemLogger
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/**
 * Polls only while the banners are on screen, and only until no recipient check is left; a withdrawal in progress is
 * watched for a minute, since a cancel the backend has accepted still reads as in progress for a while. A failed read
 * keeps the banners already shown: the host screen owns the recovery of an expired session.
 */
@Suppress("LongParameterList")
@Stable
@ModelScoped
internal class TangemPayPendingWithdrawalsModel @Inject constructor(
    paramsContainer: ParamsContainer,
    override val dispatchers: CoroutineDispatcherProvider,
    private val orders: MoonpayWithdrawOrders,
    private val getBankAccountsUseCase: GetBankAccountsUseCase,
    private val uiMessageSender: UiMessageSender,
    private val recipientCheckAnalytics: RecipientCheckAnalyticsSender,
    private val tangemPayFeatureToggles: TangemPayFeatureToggles,
    getBalanceHidingSettingsUseCase: GetBalanceHidingSettingsUseCase,
) : Model() {

    private val params = paramsContainer.require<TangemPayPendingWithdrawalsComponent.Params>()

    private val umFactory = TangemPayPendingWithdrawalsUMFactory(onDetailsClick = ::onDetailsClick)

    private val withdrawals = MutableStateFlow<List<PendingWithdrawal>>(emptyList())

    private val recipientNames = MutableStateFlow<Map<String, String>>(emptyMap())

    private val pollingJobHolder = JobHolder()

    private val reportedRecipientChecks = mutableSetOf<String>()

    private val lookedUpRecipientIds = mutableSetOf<String>()

    private val canceledOrderIds = mutableSetOf<String>()

    private var isCancelling = false

    private var isVisible = false

    val uiState: StateFlow<TangemPayPendingWithdrawalsUM>
        field = MutableStateFlow(TangemPayPendingWithdrawalsUM())

    init {
        combine(
            withdrawals,
            recipientNames,
            getBalanceHidingSettingsUseCase.isBalanceHidden(),
        ) { withdrawals, recipientNames, isBalanceHidden ->
            umFactory.create(
                withdrawals = withdrawals,
                recipientNames = recipientNames,
                isBalanceHidden = isBalanceHidden,
            )
        }
            .onEach { uiState.value = it }
            .launchIn(modelScope)
        params.refreshRequests
            .onEach { if (isVisible) startPolling() }
            .launchIn(modelScope)
    }

    fun onVisibilityChanged(isVisible: Boolean) {
        this.isVisible = isVisible
        if (isVisible) startPolling() else pollingJobHolder.cancel()
    }

    private fun startPolling() {
        if (!tangemPayFeatureToggles.isEurBankWithdrawEnabled) return
        modelScope.launch { poll() }.saveIn(pollingJobHolder)
    }

    private suspend fun poll() {
        var inProgressWatch = IN_PROGRESS_WATCH
        while (true) {
            val isLoaded = refresh()
            val statuses = withdrawals.value.map(PendingWithdrawal::status)
            val isChecking = PendingWithdrawalStatus.CHECKING in statuses
            val isInProgressWatched = PendingWithdrawalStatus.IN_PROGRESS in statuses && inProgressWatch.isPositive()
            if (isLoaded && !isChecking && !isInProgressWatched) return
            delay(POLL_INTERVAL)
            inProgressWatch -= POLL_INTERVAL
        }
    }

    private suspend fun refresh(): Boolean {
        val payouts = orders.findPayouts(
            userWalletId = params.userWalletId,
            productInstanceId = params.productInstanceId,
        ) ?: return false
        payouts.abandonedDraftOrderIds().forEach { orderId -> orders.discardDraft(params.userWalletId, orderId) }
        val pending = payouts.toPendingWithdrawals().filterNot { it.orderId in canceledOrderIds }
        withdrawals.value = pending
        reportRecipientChecks(pending)
        loadMissingRecipientNames(pending)
        return true
    }

    /**
     * Ready and rejected need this device's draft, so only orders sent from here are reported. MoonPay pays out over
     * SEPA only.
     */
    private fun reportRecipientChecks(pending: List<PendingWithdrawal>) {
        pending.forEach { withdrawal ->
            val result = when (withdrawal.status) {
                PendingWithdrawalStatus.READY -> RecipientCheckResult.READY
                PendingWithdrawalStatus.REJECTED -> RecipientCheckResult.REFUSED
                PendingWithdrawalStatus.CHECKING,
                PendingWithdrawalStatus.IN_PROGRESS,
                -> return@forEach
            }
            val createdAtMillis = withdrawal.createdAtMillis ?: return@forEach
            if (!reportedRecipientChecks.add(withdrawal.orderId)) return@forEach
            recipientCheckAnalytics.send(
                orderId = withdrawal.orderId,
                orderCreatedAtMillis = createdAtMillis,
                rail = BankRail.SEPA,
                result = result,
                shownOn = RecipientCheckScreen.BANNER,
            )
        }
    }

    /** A withdrawal started on another device has no draft: only the saved recipient can name whom it pays. */
    private suspend fun loadMissingRecipientNames(pending: List<PendingWithdrawal>) {
        val missingIds = pending.mapNotNullTo(mutableSetOf()) { withdrawal ->
            withdrawal.bankAccountId?.takeIf { id ->
                withdrawal.draft == null && id !in recipientNames.value && id !in lookedUpRecipientIds
            }
        }
        if (missingIds.isEmpty()) return
        getBankAccountsUseCase(
            userWalletId = params.userWalletId,
            includeSpeiRecipients = false,
            rail = BankRail.SEPA,
        )
            .onLeft { logger.e("Recipients of pending withdrawals cannot be read: $it") }
            .onRight { accounts ->
                lookedUpRecipientIds += missingIds
                recipientNames.value = accounts.associate { it.id to it.details.beneficiary.toFullName() }
            }
    }

    private fun onDetailsClick(orderId: String) {
        val withdrawal = withdrawals.value.firstOrNull { it.orderId == orderId } ?: return
        when (withdrawal.status) {
            PendingWithdrawalStatus.READY -> params.callback.onConfirmTransferClick(orderId)
            PendingWithdrawalStatus.IN_PROGRESS -> uiMessageSender.send(
                TangemPayMessagesFactory.createActiveWithdrawalMessage(onCancelTransferClick = { cancel(orderId) }),
            )
            PendingWithdrawalStatus.REJECTED -> showRejected(withdrawal)
            PendingWithdrawalStatus.CHECKING -> Unit
        }
    }

    private fun showRejected(withdrawal: PendingWithdrawal) {
        if (withdrawal.draft?.recipient != null) {
            params.callback.onRejectedTransferClick(withdrawal.orderId)
        } else {
            uiMessageSender.send(
                TangemPayMessagesFactory.createRejectedWithdrawalMessage(onDismissed = { dismiss(withdrawal.orderId) }),
            )
        }
    }

    private fun cancel(orderId: String) {
        if (isCancelling) return
        isCancelling = true
        modelScope.launch {
            orders.cancel(userWalletId = params.userWalletId, orderId = orderId)
                .onLeft { uiMessageSender.send(TangemPayMessagesFactory.createGenericError()) }
                .onRight {
                    canceledOrderIds += orderId
                    remove(orderId)
                }
            isCancelling = false
        }
    }

    private fun dismiss(orderId: String) {
        remove(orderId)
        modelScope.launch { orders.discardDraft(userWalletId = params.userWalletId, orderId = orderId) }
    }

    private fun remove(orderId: String) {
        withdrawals.update { pending -> pending.filterNot { it.orderId == orderId } }
    }

    private companion object {
        val logger = TangemLogger.withTag("TangemPayPendingWithdrawalsModel")
        val POLL_INTERVAL = 10.seconds
        val IN_PROGRESS_WATCH = 1.minutes
    }
}