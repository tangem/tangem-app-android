package com.tangem.features.earn.vault.impl.session

import com.tangem.blockchain.common.transaction.Fee
import com.tangem.core.res.R
import com.tangem.core.ui.ds2.statusscreen.TangemStatusIcon
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.stringReference
import com.tangem.core.ui.extensions.wrappedList
import com.tangem.core.ui.format.bigdecimal.crypto
import com.tangem.core.ui.format.bigdecimal.fee
import com.tangem.core.ui.format.bigdecimal.format
import com.tangem.core.ui.utils.DateTimeFormatters
import com.tangem.core.ui.utils.toTimeFormat
import com.tangem.domain.earn.vault.models.EarnVaultMode
import com.tangem.domain.earn.vault.models.EarnVaultTransaction
import com.tangem.domain.earn.vault.models.EarnVaultTransactionStatus
import com.tangem.domain.earn.vault.models.EarnVaultTransactionType
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.network.TxInfo
import com.tangem.features.earn.product.api.product.EarnRow
import com.tangem.features.earn.product.api.product.EarnValue
import com.tangem.features.earn.product.api.session.EarnFlowExit
import com.tangem.features.earn.product.api.session.EarnResult
import com.tangem.features.earn.product.api.session.EarnResultAsset
import com.tangem.features.earn.product.api.session.EarnResultButton
import com.tangem.features.earn.product.api.session.EarnStatusDetail
import com.tangem.features.earn.product.api.session.EarnTxStatus
import com.tangem.features.earn.vault.impl.product.VaultTexts
import com.tangem.features.earn.vault.impl.product.VaultUnwrapTexts
import kotlinx.datetime.Instant
import java.math.BigDecimal

internal enum class VaultOperation { Deposit, Withdraw, Unwrap }

internal fun vaultDepositingResult(amount: BigDecimal, currency: CryptoCurrency): EarnResult = EarnResult(
    title = VaultTexts.depositing(amount.format { crypto(currency) }),
    subtitle = VaultTexts.depositInProgressSubtitle,
    chip = null,
    rows = emptyList(),
    primary = EarnResultButton(resourceReference(R.string.common_got_it), EarnFlowExit.Done),
    secondary = EarnResultButton(resourceReference(R.string.common_go_to_token), EarnFlowExit.ToToken),
)

internal fun vaultWithdrawingResult(
    amount: BigDecimal,
    currency: CryptoCurrency,
    mode: EarnVaultMode,
    expectedBy: Instant?,
    fee: Fee,
): EarnResult = EarnResult(
    title = resourceReference(
        id = R.string.earn_withdrawal_result_in_progress,
        formatArgs = wrappedList(amount.format { crypto(currency) }),
    ),
    subtitle = null,
    chip = null,
    rows = withdrawalRows(period = periodValue(mode, expectedBy), fee = fee),
    primary = EarnResultButton(resourceReference(R.string.common_done), EarnFlowExit.Done),
    secondary = null,
    isExplorerShown = true,
)

internal fun vaultUnwrappingResult(amount: BigDecimal, currency: CryptoCurrency): EarnResult = EarnResult(
    title = VaultUnwrapTexts.unwrapping(
        amount.format { crypto(WRAPPED_SYMBOL, currency.decimals, ignoreSymbolPosition = true) },
    ),
    subtitle = VaultUnwrapTexts.inProgressSubtitle(currency.symbol),
    chip = null,
    rows = emptyList(),
    primary = EarnResultButton(resourceReference(R.string.common_done), EarnFlowExit.Done),
    secondary = null,
    isExplorerShown = true,
)

internal fun vaultUnwrapPendingResult(
    amount: BigDecimal,
    currency: CryptoCurrency,
    wrappedSymbol: String,
    fee: Fee,
): EarnResult = EarnResult(
    title = resourceReference(
        id = R.string.earn_withdrawal_result_withdrawn,
        formatArgs = wrappedList(amount.format { crypto(wrappedSymbol, currency.decimals) }),
    ),
    subtitle = VaultTexts.unwrapPendingSubtitle(wrappedSymbol),
    chip = null,
    rows = withdrawalRows(
        period = EarnValue.Text(resourceReference(R.string.earn_product_details_usually_instant)),
        fee = fee,
    ),
    primary = EarnResultButton(resourceReference(R.string.common_done), EarnFlowExit.Done),
    secondary = null,
    asset = EarnResultAsset.Status(TangemStatusIcon.Kind.Checkmark),
    isExplorerShown = true,
)

/**
 * A null [EarnTxStatus.result] keeps what the screen shows. The operation and its amount come from the transaction:

 */
internal fun EarnVaultTransaction.toTxStatus(currency: CryptoCurrency): EarnTxStatus {
    val operation = type.toOperation()
    return when (status) {
        EarnVaultTransactionStatus.SUBMITTED,
        EarnVaultTransactionStatus.REPLACED,
        EarnVaultTransactionStatus.UNKNOWN,
        -> EarnTxStatus(status = TxInfo.TransactionStatus.Unconfirmed)
        EarnVaultTransactionStatus.WITHDRAWAL_IN_PROGRESS -> EarnTxStatus(
            status = TxInfo.TransactionStatus.Unconfirmed,
            detail = EarnStatusDetail.AwaitingSettlement(expectedBy),
        )
        EarnVaultTransactionStatus.COMPLETED -> completedStatus(operation, currency)
        EarnVaultTransactionStatus.RETURNED -> EarnTxStatus(
            status = TxInfo.TransactionStatus.Failed,
            detail = EarnStatusDetail.Returned,
            result = operation?.let(::errorResult),
        )
        EarnVaultTransactionStatus.FAILED -> EarnTxStatus(
            status = TxInfo.TransactionStatus.Failed,
            detail = EarnStatusDetail.ErrorCode(errorCode.name),
            result = operation?.let(::errorResult),
        )
    }
}

private fun EarnVaultTransactionType.toOperation(): VaultOperation? = when (this) {
    EarnVaultTransactionType.DEPOSIT -> VaultOperation.Deposit
    EarnVaultTransactionType.WITHDRAW -> VaultOperation.Withdraw
    EarnVaultTransactionType.UNWRAP -> VaultOperation.Unwrap
    EarnVaultTransactionType.UNKNOWN -> null
}

private fun EarnVaultTransaction.completedStatus(operation: VaultOperation?, currency: CryptoCurrency): EarnTxStatus =
    when (operation) {
        VaultOperation.Deposit -> EarnTxStatus(
            status = TxInfo.TransactionStatus.Confirmed,
            result = depositDoneResult(amount, currency),
        )
        VaultOperation.Withdraw -> {
            val received = receivedAmount ?: amount
            EarnTxStatus(
                status = TxInfo.TransactionStatus.Confirmed,
                detail = EarnStatusDetail.Received(received),
                result = withdrawDoneResult(received, currency),
            )
        }
        VaultOperation.Unwrap -> EarnTxStatus(
            status = TxInfo.TransactionStatus.Confirmed,
            result = unwrapDoneResult(amount, currency),
        )
        null -> EarnTxStatus(status = TxInfo.TransactionStatus.Confirmed)
    }

private fun depositDoneResult(amount: BigDecimal, currency: CryptoCurrency) = EarnResult(
    title = resourceReference(R.string.lending_deposited_title, wrappedList(amount.format { crypto(currency) })),
    subtitle = VaultTexts.depositDoneSubtitle,
    chip = null,
    rows = emptyList(),
    primary = EarnResultButton(resourceReference(R.string.common_got_it), EarnFlowExit.Done),
    secondary = EarnResultButton(resourceReference(R.string.common_go_to_token), EarnFlowExit.ToToken),
)

private fun withdrawDoneResult(amount: BigDecimal, currency: CryptoCurrency) = EarnResult(
    title = resourceReference(
        id = R.string.earn_withdrawal_result_withdrawn,
        formatArgs = wrappedList(amount.format { crypto(currency) }),
    ),
    subtitle = null,
    chip = null,
    rows = emptyList(),
    primary = EarnResultButton(resourceReference(R.string.common_done), EarnFlowExit.Done),
    secondary = null,
    asset = EarnResultAsset.Status(TangemStatusIcon.Kind.Checkmark),
    isExplorerShown = true,
)

private fun unwrapDoneResult(amount: BigDecimal, currency: CryptoCurrency) = EarnResult(
    title = VaultUnwrapTexts.unwrapped(
        amount.format { crypto(WRAPPED_SYMBOL, currency.decimals, ignoreSymbolPosition = true) },
    ),
    subtitle = null,
    chip = null,
    rows = emptyList(),
    primary = EarnResultButton(resourceReference(R.string.common_done), EarnFlowExit.Done),
    secondary = null,
    asset = EarnResultAsset.Status(TangemStatusIcon.Kind.Checkmark),
    isExplorerShown = true,
)

private fun errorResult(operation: VaultOperation): EarnResult =
    failureResult(operation = operation, withdrawalSubtitle = VaultTexts.withdrawalFailedSubtitle)

/** A step before the main one failed: the batch never reached the vault, so the backend has nothing to report on */
internal fun vaultStepFailedResult(operation: VaultOperation): EarnResult =
    failureResult(operation = operation, withdrawalSubtitle = VaultTexts.withdrawalStepFailedSubtitle)

private fun failureResult(operation: VaultOperation, withdrawalSubtitle: TextReference): EarnResult {
    val title: TextReference
    val subtitle: TextReference
    when (operation) {
        VaultOperation.Deposit -> {
            title = resourceReference(R.string.common_something_went_wrong)
            subtitle = resourceReference(R.string.lending_deposit_failed_message)
        }
        VaultOperation.Withdraw -> {
            title = VaultTexts.withdrawalFailedTitle
            subtitle = withdrawalSubtitle
        }
        VaultOperation.Unwrap -> {
            title = VaultUnwrapTexts.failedTitle
            subtitle = VaultUnwrapTexts.failedSubtitle(WRAPPED_SYMBOL)
        }
    }
    return EarnResult(
        title = title,
        subtitle = subtitle,
        chip = null,
        rows = emptyList(),
        primary = EarnResultButton(resourceReference(R.string.common_support), EarnFlowExit.Support),
        secondary = EarnResultButton(resourceReference(R.string.common_close), EarnFlowExit.Done),
        asset = EarnResultAsset.Status(TangemStatusIcon.Kind.HeartBroken),
    )
}

private fun periodValue(mode: EarnVaultMode, expectedBy: Instant?): EarnValue.Text = EarnValue.Text(
    when (mode) {
        EarnVaultMode.INSTANT -> resourceReference(R.string.earn_product_details_usually_instant)
        EarnVaultMode.QUEUED -> expectedBy?.let {
            stringReference(it.toEpochMilliseconds().toTimeFormat(DateTimeFormatters.dateFormatter))
        } ?: VaultTexts.withdrawalQueuedPeriod
    },
)

private fun withdrawalRows(period: EarnValue.Text, fee: Fee): List<EarnRow> = listOf(
    EarnRow(label = resourceReference(R.string.earn_withdrawal_result_period), value = period),
    EarnRow(
        label = resourceReference(R.string.common_network_fee_title),
        value = EarnValue.Text(
            stringReference(fee.amount.value.format { crypto(fee.amount.currencySymbol, fee.amount.decimals).fee() }),
        ),
    ),
)