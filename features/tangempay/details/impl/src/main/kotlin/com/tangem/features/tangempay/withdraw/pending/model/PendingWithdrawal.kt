package com.tangem.features.tangempay.withdraw.pending.model

import com.tangem.domain.tangempay.model.OrderDetails
import com.tangem.domain.tangempay.model.OrderStep
import com.tangem.domain.tangempay.model.TangemPayOrder
import com.tangem.domain.tangempay.model.bankofframp.MoonpayOfframpOrderState
import com.tangem.domain.tangempay.model.bankofframp.MoonpayWithdrawDraft
import com.tangem.domain.tangempay.model.bankofframp.toMoonpayOfframpState
import com.tangem.features.tangempay.withdraw.bank.preview.completion.MoonpayPayout

/** Declared in banner order: what waits for the user comes first. */
internal enum class PendingWithdrawalStatus {
    READY,
    REJECTED,
    CHECKING,
    IN_PROGRESS,
}

internal data class PendingWithdrawal(
    val orderId: String,
    val status: PendingWithdrawalStatus,
    val draft: MoonpayWithdrawDraft?,
    val bankAccountId: String?,
    val createdAtMillis: Long?,
)

/**
 * In status order, newest first within a status. Only this device's draft knows the amount and can resume the
 * confirmation, so an order without one is never offered to confirm, and a rejection is news only to the device that
 * sent it. A signed transfer is already on its way and asks for nothing more.
 */
internal fun List<MoonpayPayout>.toPendingWithdrawals(): List<PendingWithdrawal> =
    mapNotNull(MoonpayPayout::toPendingWithdrawal)
        .sortedWith(
            compareBy<PendingWithdrawal> { it.status }
                .thenBy(nullsLast(reverseOrder())) { it.createdAtMillis },
        )

/** Orders that ended without the transfer and without a rejected recipient: their drafts will never be needed. */
internal fun List<MoonpayPayout>.abandonedDraftOrderIds(): List<String> = filter { payout ->
    payout.draft?.isTransferSigned == false && payout.isAbandoned()
}.map { it.order.id }

private fun MoonpayPayout.isAbandoned(): Boolean = when (order.toMoonpayOfframpState()) {
    MoonpayOfframpOrderState.Canceled -> true
    MoonpayOfframpOrderState.Failed -> isAddressIssued()
    else -> false
}

/**
 * A deposit address is issued only once the recipient is added, so an order that fails after that was not rejected for
 * its recipient: it ended unused, as an expired one does.
 */
private fun MoonpayPayout.isAddressIssued(): Boolean =
    (order.details as? OrderDetails.BankOfframpMoonpay)?.depositAddress != null

private fun MoonpayPayout.toPendingWithdrawal(): PendingWithdrawal? {
    if (draft?.isTransferSigned == true) return null
    val status = when (val state = order.toMoonpayOfframpState()) {
        is MoonpayOfframpOrderState.Processing -> PendingWithdrawalStatus.CHECKING.takeIf { isRecipientCheck(state) }
        is MoonpayOfframpOrderState.AwaitingTransfer -> if (draft != null) {
            PendingWithdrawalStatus.READY
        } else {
            PendingWithdrawalStatus.IN_PROGRESS
        }
        MoonpayOfframpOrderState.Failed ->
            PendingWithdrawalStatus.REJECTED.takeIf { draft != null && !isAddressIssued() }
        MoonpayOfframpOrderState.Canceled,
        MoonpayOfframpOrderState.Completed,
        null,
        -> null
    } ?: return null
    return PendingWithdrawal(
        orderId = order.id,
        status = status,
        draft = draft,
        bankAccountId = (order.details as? OrderDetails.BankOfframpMoonpay)?.bankAccountId,
        createdAtMillis = order.createdAt?.millis ?: draft?.createdAtMillis,
    )
}

/** An unsigned draft means the transfer was never sent, so whatever step the order is on precedes it. */
private fun MoonpayPayout.isRecipientCheck(state: MoonpayOfframpOrderState.Processing): Boolean =
    draft != null || order.status == TangemPayOrder.Status.NEW || state.step in RECIPIENT_CHECK_STEPS

private val RECIPIENT_CHECK_STEPS = setOf(
    OrderStep.STARTING,
    OrderStep.INITIALIZATION,
    OrderStep.ELIGIBILITY_CHECK,
    OrderStep.BANK_ACCOUNT_REGISTRATION,
    OrderStep.ROUTE_ISSUE,
)