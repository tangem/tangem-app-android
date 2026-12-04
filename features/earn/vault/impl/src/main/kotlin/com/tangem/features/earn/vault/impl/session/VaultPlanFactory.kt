package com.tangem.features.earn.vault.impl.session

import arrow.core.Either
import arrow.core.raise.either
import arrow.core.raise.ensureNotNull
import com.tangem.blockchain.common.transaction.Fee
import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.transaction.models.TransactionFeeExtended
import com.tangem.features.earn.product.api.session.EarnFlowAction
import com.tangem.features.earn.product.api.session.EarnSessionError
import com.tangem.features.earn.vault.impl.product.VaultTexts
import com.tangem.features.earn.vault.impl.product.lockText
import com.tangem.features.earn.vault.impl.supplier.VaultMarketState
import com.tangem.features.earn.vault.impl.transaction.VaultTransactions
import com.tangem.features.earn.vault.impl.transaction.VaultTxError

internal class VaultPlanFactory(
    private val transactions: VaultTransactions,
    private val currency: CryptoCurrency,
) {

    /** Only a withdrawal takes Smart Gas */
    @Suppress("LongParameterList")
    fun create(
        action: EarnFlowAction,
        state: VaultMarketState,
        preparation: VaultPreparation,
        fee: Fee.Ethereum,
        feeType: AnalyticsParam.FeeType,
        gaslessFee: TransactionFeeExtended?,
    ): Either<EarnSessionError, VaultPlan> = either {
        when (preparation) {
            is VaultPreparation.Deposit -> {
                val steps = transactions.build(preparation.batch, fee).mapLeft(VaultTxError::toSessionError).bind()
                VaultPlan(
                    fee = fee,
                    feeType = feeType,
                    expectedAmount = preparation.amount,
                    rows = vaultDepositRows(state, preparation.amount),
                    withdrawMode = null,
                    notice = state.market.lockText()?.let(VaultTexts::withdrawAfterDeposit),
                    isEstimate = false,
                    action = action,
                    amount = preparation.amount,
                    batch = preparation.batch,
                    transactions = steps,
                    preparedAt = preparation.preparedAt,
                    withdrawal = null,
                )
            }
            is VaultPreparation.Unwrap -> {
                val steps = transactions.build(preparation.batch, fee).mapLeft(VaultTxError::toSessionError).bind()
                vaultUnwrapPlan(
                    action = action,
                    preparation = preparation,
                    steps = steps,
                    fee = fee,
                    feeType = feeType,
                    currency = currency,
                )
            }
            is VaultPreparation.Withdrawal -> {
                val stepsFee = if (gaslessFee != null) {
                    ensureNotNull(gaslessFee.callGasLimits) { EarnSessionError.Failed() }
                    ensureNotNull(gaslessFee.nativeFee?.normal as? Fee.Ethereum) { EarnSessionError.Failed() }
                } else {
                    fee
                }
                val steps = transactions.build(preparation.batch, stepsFee).mapLeft(VaultTxError::toSessionError).bind()
                vaultWithdrawalPlan(
                    action = action,
                    preparation = preparation,
                    steps = steps,
                    fee = fee,
                    feeType = feeType,
                    state = state,
                    gaslessFee = gaslessFee,
                )
            }
        }
    }
}