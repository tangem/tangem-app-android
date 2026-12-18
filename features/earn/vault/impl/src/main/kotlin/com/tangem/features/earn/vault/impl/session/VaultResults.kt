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
import com.tangem.domain.earn.vault.models.EarnVaultTransaction
import com.tangem.domain.earn.vault.models.EarnVaultTransactionStatus
import com.tangem.domain.earn.vault.models.EarnVaultTransactionType
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.network.TxInfo
import com.tangem.features.earn.product.api.product.EarnRow
import com.tangem.features.earn.product.api.product.EarnValue
import com.tangem.features.earn.product.api.rate.formatEarnPercent
import com.tangem.features.earn.product.api.session.EarnFlowExit
import com.tangem.features.earn.product.api.session.EarnResult
import com.tangem.features.earn.product.api.session.EarnResultAsset
import com.tangem.features.earn.product.api.session.EarnResultButton
import com.tangem.features.earn.product.api.session.EarnSigningStep
import com.tangem.features.earn.product.api.session.EarnStatusDetail
import com.tangem.features.earn.product.api.session.EarnTxStatus
import com.tangem.features.earn.vault.impl.product.VaultTexts
import com.tangem.features.earn.vault.impl.product.VaultUnwrapTexts
import com.tangem.utils.StringsSigns
import kotlinx.datetime.Instant
import java.math.BigDecimal

internal enum class VaultOperation { Deposit, Withdraw, Unwrap }

internal data class VaultDepositResultInfo(
    val vaultName: String,
    val accountName: TextReference,
    val rate: BigDecimal?,
)

/** @property isQueued the vault pays out later, an amount set at the settlement */
internal data class VaultWithdrawalInfo(
    val expectedBy: Instant?,
    val fee: Fee,
    val period: TextReference,
    val isQueued: Boolean = false,
)

/**
 * What only the session knows about the sent operation, which its tracked results keep showing. A withdrawal tracked
 * by another session, e.g. the background tracker, has no [withdrawal] and gets a result without it.
 */
internal data class VaultTxContext(
    val vaultName: String = VaultTexts.FALLBACK_VAULT_NAME,
    val rate: BigDecimal? = null,
    val withdrawal: VaultWithdrawalInfo? = null,
)

internal fun vaultDepositingResult(amount: BigDecimal, currency: CryptoCurrency, info: VaultDepositResultInfo) =
    EarnResult(
        title = VaultTexts.depositing(amount.format { crypto(currency) }),
        subtitle = VaultTexts.depositingSubtitle(currency.symbol, info.accountName, info.vaultName),
        chip = apyChip(info.rate),
        rows = emptyList(),
        primary = goToYieldButton(),
        secondary = goToTokenButton(),
    )

internal fun vaultWithdrawingResult(amount: BigDecimal, currency: CryptoCurrency, info: VaultWithdrawalInfo?) =
    EarnResult(
        title = withdrawalInProgress(amount = amount, currency = currency, isQueued = info?.isQueued == true),
        subtitle = null,
        chip = null,
        rows = info?.let { withdrawalRows(period = periodValue(it), fee = it.fee) }.orEmpty(),
        primary = EarnResultButton(resourceReference(R.string.common_done), EarnFlowExit.Done),
        secondary = null,
        asset = EarnResultAsset.Status(TangemStatusIcon.Kind.Checkmark, isInProgress = true),
        isExplorerShown = true,
    )

internal fun vaultUnwrappingResult(amount: BigDecimal, currency: CryptoCurrency, fee: Fee): EarnResult = EarnResult(
    title = VaultUnwrapTexts.unwrapping(
        amount.format { crypto(WRAPPED_SYMBOL, currency.decimals, ignoreSymbolPosition = true) },
    ),
    subtitle = null,
    chip = null,
    rows = listOf(feeRow(fee)),
    primary = EarnResultButton(resourceReference(R.string.common_done), EarnFlowExit.Done),
    secondary = null,
    asset = EarnResultAsset.Status(TangemStatusIcon.Kind.Checkmark, isInProgress = true),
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
    subtitle = VaultTexts.unwrapPendingSubtitle(wrappedSymbol, currency.symbol, currency.name),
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
internal fun EarnVaultTransaction.toTxStatus(currency: CryptoCurrency, context: VaultTxContext): EarnTxStatus {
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
        EarnVaultTransactionStatus.COMPLETED -> completedStatus(operation, currency, context)
        EarnVaultTransactionStatus.RETURNED -> EarnTxStatus(
            status = TxInfo.TransactionStatus.Failed,
            detail = EarnStatusDetail.Returned,
            result = when (operation) {
                VaultOperation.Withdraw -> returnedResult(amount, currency, context.vaultName)
                VaultOperation.Deposit, VaultOperation.Unwrap -> failureResult(operation)
                null -> null
            },
        )
        EarnVaultTransactionStatus.FAILED -> EarnTxStatus(
            status = TxInfo.TransactionStatus.Failed,
            detail = EarnStatusDetail.ErrorCode(errorCode.name),
            result = operation?.let { failureResult(it) },
        )
    }
}

private fun EarnVaultTransactionType.toOperation(): VaultOperation? = when (this) {
    EarnVaultTransactionType.DEPOSIT -> VaultOperation.Deposit
    EarnVaultTransactionType.WITHDRAW -> VaultOperation.Withdraw
    EarnVaultTransactionType.UNWRAP -> VaultOperation.Unwrap
    EarnVaultTransactionType.UNKNOWN -> null
}

private fun EarnVaultTransaction.completedStatus(
    operation: VaultOperation?,
    currency: CryptoCurrency,
    context: VaultTxContext,
): EarnTxStatus = when (operation) {
    VaultOperation.Deposit -> EarnTxStatus(
        status = TxInfo.TransactionStatus.Confirmed,
        result = depositDoneResult(amount, currency, context),
    )
    VaultOperation.Withdraw -> {
        val received = receivedAmount ?: amount
        EarnTxStatus(
            status = TxInfo.TransactionStatus.Confirmed,
            detail = EarnStatusDetail.Received(received),
            result = withdrawDoneResult(
                amount = received,
                currency = currency,
                info = context.withdrawal,
                isQueued = context.withdrawal?.isQueued ?: isQueued,
            ),
        )
    }
    VaultOperation.Unwrap -> EarnTxStatus(
        status = TxInfo.TransactionStatus.Confirmed,
        result = unwrapDoneResult(amount, currency),
    )
    null -> EarnTxStatus(status = TxInfo.TransactionStatus.Confirmed)
}

private fun depositDoneResult(amount: BigDecimal, currency: CryptoCurrency, context: VaultTxContext) = EarnResult(
    title = resourceReference(R.string.lending_deposited_title, wrappedList(amount.format { crypto(currency) })),
    subtitle = VaultTexts.depositedSubtitle(context.vaultName),
    chip = apyChip(context.rate),
    rows = emptyList(),
    primary = goToYieldButton(),
    secondary = goToTokenButton(),
)

private fun apyChip(rate: BigDecimal?): TextReference? =
    rate?.let { resourceReference(R.string.lending_current_apy_value, wrappedList(it.formatEarnPercent())) }

private fun goToYieldButton() =
    EarnResultButton(resourceReference(R.string.yield_module_claim_go_to_yield_button), EarnFlowExit.ToYield)

private fun goToTokenButton() = EarnResultButton(resourceReference(R.string.common_go_to_token), EarnFlowExit.ToToken)

private fun withdrawDoneResult(
    amount: BigDecimal,
    currency: CryptoCurrency,
    info: VaultWithdrawalInfo?,
    isQueued: Boolean,
) = EarnResult(
    title = resourceReference(
        id = R.string.earn_withdrawal_result_withdrawn,
        formatArgs = wrappedList(
            withdrawnAmountText(amount = amount, currency = currency, isQueued = isQueued, isInProgress = false),
        ),
    ),
    subtitle = null,
    chip = null,
    rows = info?.let { withdrawalRows(period = periodValue(it), fee = it.fee) }.orEmpty(),
    primary = EarnResultButton(resourceReference(R.string.common_done), EarnFlowExit.Done),
    secondary = null,
    asset = EarnResultAsset.Status(TangemStatusIcon.Kind.Checkmark),
    isExplorerShown = true,
)

internal fun withdrawalInProgress(amount: BigDecimal, currency: CryptoCurrency, isQueued: Boolean): TextReference =
    resourceReference(
        id = R.string.earn_withdrawal_result_in_progress,
        formatArgs = wrappedList(
            withdrawnAmountText(amount = amount, currency = currency, isQueued = isQueued, isInProgress = true),
        ),
    )

/**
 * A queued withdrawal of a coin is settled in its wrapped token, and its amount is known only at the settlement. A
 * transaction without the session's context takes the mode the backend reported.
 */
private fun withdrawnAmountText(
    amount: BigDecimal,
    currency: CryptoCurrency,
    isQueued: Boolean,
    isInProgress: Boolean,
): String {
    val formatted = if (isQueued && currency is CryptoCurrency.Coin) {
        amount.format { crypto(WRAPPED_SYMBOL, currency.decimals) }
    } else {
        amount.format { crypto(currency) }
    }
    return if (isQueued && isInProgress) "${StringsSigns.APPROXIMATE} $formatted" else formatted
}

/** Names the coin received, as the history row does */
private fun unwrapDoneResult(amount: BigDecimal, currency: CryptoCurrency) = EarnResult(
    title = VaultUnwrapTexts.unwrapped(
        amount.format { crypto(currency.symbol, currency.decimals, ignoreSymbolPosition = true) },
    ),
    subtitle = null,
    chip = null,
    rows = emptyList(),
    primary = EarnResultButton(resourceReference(R.string.common_done), EarnFlowExit.Done),
    secondary = null,
    asset = EarnResultAsset.Status(TangemStatusIcon.Kind.Checkmark),
    isExplorerShown = true,
)

/**
 * A step before the main one failed: the batch never reached the vault, so the backend has nothing to report on, while
 * the steps already sent make a retry of the whole plan unsafe
 */
internal fun vaultPartlySent(operation: VaultOperation, lastSentHash: String): EarnSigningStep.PartlySent =
    when (operation) {
        VaultOperation.Deposit -> EarnSigningStep.PartlySent(
            lastSentHash = lastSentHash,
            title = resourceReference(R.string.common_something_went_wrong),
            message = VaultTexts.depositFailedMessage,
        )
        VaultOperation.Withdraw -> EarnSigningStep.PartlySent(
            lastSentHash = lastSentHash,
            title = VaultTexts.withdrawalFailedTitle,
            message = VaultTexts.withdrawalFailedMessage,
        )
        VaultOperation.Unwrap -> EarnSigningStep.PartlySent(
            lastSentHash = lastSentHash,
            title = VaultUnwrapTexts.failedTitle,
            message = VaultUnwrapTexts.failedSubtitle(WRAPPED_SYMBOL),
        )
    }

/** No hash came back, so the support email names the batch */
internal fun vaultOutcomeUnknown(batchId: String): EarnSigningStep.PartlySent = EarnSigningStep.PartlySent(
    lastSentHash = batchId,
    title = resourceReference(R.string.common_something_went_wrong),
    message = VaultTexts.outcomeUnknownMessage,
)

/** The push of a returned withdrawal reads the same: the ETH is back in the vault, nothing is lost */
private fun returnedResult(amount: BigDecimal, currency: CryptoCurrency, vaultName: String) = EarnResult(
    title = VaultTexts.withdrawalReturnedTitle,
    subtitle = VaultTexts.withdrawalReturned(amount.format { crypto(currency) }, vaultName),
    chip = null,
    rows = emptyList(),
    primary = EarnResultButton(resourceReference(R.string.common_support), EarnFlowExit.Support),
    secondary = EarnResultButton(resourceReference(R.string.common_close), EarnFlowExit.Done),
    asset = EarnResultAsset.Status(TangemStatusIcon.Kind.Info),
)

private fun failureResult(operation: VaultOperation): EarnResult {
    val title: TextReference
    val subtitle: TextReference
    when (operation) {
        VaultOperation.Deposit -> {
            title = resourceReference(R.string.common_something_went_wrong)
            subtitle = VaultTexts.depositFailedMessage
        }
        VaultOperation.Withdraw -> {
            title = VaultTexts.withdrawalFailedTitle
            subtitle = VaultTexts.withdrawalFailedMessage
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

private fun periodValue(info: VaultWithdrawalInfo): EarnValue.Text = EarnValue.Text(
    info.expectedBy
        ?.let { stringReference(it.toEpochMilliseconds().toTimeFormat(DateTimeFormatters.dateFormatter)) }
        ?: info.period,
)

private fun withdrawalRows(period: EarnValue.Text, fee: Fee): List<EarnRow> = listOf(
    EarnRow(label = resourceReference(R.string.earn_withdrawal_result_period), value = period),
    feeRow(fee),
)

private fun feeRow(fee: Fee) = EarnRow(
    label = resourceReference(R.string.common_network_fee_title),
    value = EarnValue.Text(
        stringReference(fee.amount.value.format { crypto(fee.amount.currencySymbol, fee.amount.decimals).fee() }),
    ),
)