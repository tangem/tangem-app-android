package com.tangem.features.earn.vault.impl.session

import com.tangem.blockchain.common.transaction.Fee
import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.core.ui.format.bigdecimal.crypto
import com.tangem.core.ui.format.bigdecimal.format
import com.tangem.domain.earn.vault.models.EarnVaultMode
import com.tangem.domain.earn.vault.models.EarnVaultStepType
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.transaction.models.TransactionFeeExtended
import com.tangem.features.earn.product.api.session.EarnAmount
import com.tangem.features.earn.product.api.session.EarnFlowAction
import com.tangem.features.earn.product.api.session.EarnResult
import com.tangem.features.earn.product.api.session.WithdrawMode
import com.tangem.features.earn.vault.impl.product.toWholeHoursUp
import com.tangem.features.earn.vault.impl.supplier.VaultMarketState
import com.tangem.features.earn.vault.impl.transaction.VaultStepTransaction
import com.tangem.features.earn.vault.impl.transaction.VerifiedVaultBatch
import java.math.BigDecimal

internal val WITHDRAWAL_MAIN_STEPS = setOf(
    EarnVaultStepType.REDEEM,
    EarnVaultStepType.WITHDRAW,
    EarnVaultStepType.REQUEST_REDEEM,
)

/** The market carries no symbol of its wrapped token; the only wrap-native market wraps ETH */
internal const val WRAPPED_SYMBOL = "WETH"

/** Null asks the backend for the whole position: an amount from the position up would leave dust in the vault */
internal fun EarnAmount?.toWithdrawalAmount(position: BigDecimal): BigDecimal? = when (this) {
    is EarnAmount.Exact -> value.takeIf { it < position }
    EarnAmount.Entire, null -> null
}

@Suppress("LongParameterList")
internal fun vaultWithdrawalPlan(
    action: EarnFlowAction,
    preparation: VaultPreparation.Withdrawal,
    steps: List<VaultStepTransaction>,
    fee: Fee.Ethereum,
    feeType: AnalyticsParam.FeeType,
    state: VaultMarketState,
    gaslessFee: TransactionFeeExtended?,
): VaultPlan {
    val withdrawal = preparation.batch.preparation
    val mode = withdrawal.batch.mode
    val confirmation = vaultWithdrawRows(
        mode = mode,
        withdrawalHours = state.market.withdrawalPeriod.toWholeHoursUp(),
        expectedAmount = withdrawal.expectedAmount.format { crypto(state.currency) },
    )
    return VaultPlan(
        fee = fee,
        feeType = feeType,
        expectedAmount = withdrawal.expectedAmount,
        rows = confirmation.rows,
        withdrawMode = when (mode) {
            EarnVaultMode.INSTANT -> WithdrawMode.Instant
            EarnVaultMode.QUEUED -> WithdrawMode.Queued(expectedBy = null)
        },
        notice = confirmation.notice,
        isEstimate = mode == EarnVaultMode.QUEUED,
        action = action,
        amount = preparation.amount,
        batch = preparation.batch,
        transactions = steps,
        preparedAt = preparation.preparedAt,
        withdrawal = VaultWithdrawalInfo(
            expectedBy = null,
            fee = fee,
            period = confirmation.period,
            isQueued = mode == EarnVaultMode.QUEUED,
        ),
        gaslessFee = gaslessFee,
    )
}

internal fun VaultPlan.withdrawingResult(batch: VerifiedVaultBatch.Withdrawal, currency: CryptoCurrency): EarnResult =
    vaultWithdrawingResult(amount = withdrawnAmount(batch), currency = currency, info = withdrawal)

/** The withdrawal itself went through and paid out the wrapped token; only its unwrap is left to the user */
internal fun VaultPlan.unwrapPendingResult(batch: VerifiedVaultBatch.Withdrawal, currency: CryptoCurrency): EarnResult =
    vaultUnwrapPendingResult(
        amount = batch.preparation.unwrapAmount ?: withdrawnAmount(batch),
        currency = currency,
        wrappedSymbol = WRAPPED_SYMBOL,
        fee = fee,
    )

private fun VaultPlan.withdrawnAmount(batch: VerifiedVaultBatch.Withdrawal): BigDecimal =
    amount ?: batch.preparation.expectedAmount