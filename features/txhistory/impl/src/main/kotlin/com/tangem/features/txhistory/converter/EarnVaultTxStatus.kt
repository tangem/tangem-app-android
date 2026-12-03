package com.tangem.features.txhistory.converter

import com.tangem.core.ui.components.transactions.state.TransactionItemUM.Content.Status
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.wrappedList
import com.tangem.domain.txhistory.model.EarnVaultOperation
import com.tangem.domain.txhistory.model.EarnVaultOperation.Status as OpStatus
import com.tangem.domain.txhistory.model.EarnVaultOperation.Type as OpType
import com.tangem.domain.txhistory.model.EarnVaultTx
import com.tangem.features.txhistory.impl.R
import java.math.BigDecimal

/** A returned withdrawal never reached the user, so it reads as failed alongside a failed operation. */
internal fun EarnVaultOperation.toUiStatus(): Status = when (status) {
    OpStatus.SUBMITTED,
    OpStatus.WITHDRAWAL_IN_PROGRESS,
    -> Status.Unconfirmed
    OpStatus.COMPLETED -> Status.Confirmed
    OpStatus.RETURNED,
    OpStatus.FAILED,
    -> Status.Failed
}

internal fun EarnVaultOperation.toTitle(coinSymbol: String): TextReference = when (type) {
    OpType.DEPOSIT -> toUiStatus().statusAwareTitle(
        pending = R.string.common_depositing,
        confirmed = R.string.transaction_history_deposited,
        failed = R.string.transaction_history_status_deposit_failed,
    )
    OpType.WITHDRAW -> when (status) {
        OpStatus.WITHDRAWAL_IN_PROGRESS -> resourceReference(R.string.transaction_history_withdrawal_in_progress)
        OpStatus.RETURNED -> resourceReference(R.string.transaction_history_returned)
        OpStatus.SUBMITTED,
        OpStatus.COMPLETED,
        OpStatus.FAILED,
        -> toUiStatus().statusAwareTitle(
            pending = R.string.common_withdrawing,
            confirmed = R.string.transaction_history_withdrawn,
            failed = R.string.transaction_history_status_withdraw_failed,
        )
    }
    OpType.UNWRAP -> resourceReference(R.string.transaction_history_unwrapped, wrappedList(coinSymbol))
}

internal fun EarnVaultOperation.expectedByText(): TextReference? {
    val expectedBy = expectedByMillis?.takeIf { isQueued && status == OpStatus.WITHDRAWAL_IN_PROGRESS } ?: return null
    return resourceReference(R.string.transaction_history_expected_by, wrappedList(headerSubtitle(expectedBy)))
}

/** A completed withdrawal shows what actually arrived, which can differ from the requested amount. */
internal val EarnVaultTx.displayedAmount: BigDecimal
    get() = if (operation.type == OpType.WITHDRAW && operation.status == OpStatus.COMPLETED) {
        operation.receivedAmount ?: operation.amount
    } else {
        operation.amount
    }