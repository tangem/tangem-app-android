package com.tangem.features.earn.vault.impl.session

import com.tangem.blockchain.common.transaction.Fee
import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.core.ui.extensions.TextReference
import com.tangem.domain.transaction.models.TransactionFeeExtended
import com.tangem.features.earn.product.api.product.EarnRow
import com.tangem.features.earn.product.api.session.EarnFlowAction
import com.tangem.features.earn.product.api.session.EarnPlan
import com.tangem.features.earn.product.api.session.VerifiedPlan
import com.tangem.features.earn.product.api.session.WithdrawMode
import com.tangem.features.earn.vault.impl.transaction.VaultStepTransaction
import com.tangem.features.earn.vault.impl.transaction.VerifiedVaultBatch
import com.tangem.lib.crypto.ethGasLimit
import com.tangem.lib.crypto.isSameTransactionAs
import kotlinx.datetime.Instant
import java.math.BigDecimal
import java.math.BigInteger
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/**
 * @property transactions [batch] built for the gas price of [fee], or of the coin's fee [gaslessFee] was quoted against
 * @property preparedAt   when the backend prepared [batch]: its quote holds for [quoteTtl]
 * @property gaslessFee   the Smart Gas quote [fee] comes from
 */
internal data class VaultPlan(
    override val fee: Fee,
    val feeType: AnalyticsParam.FeeType,
    override val expectedAmount: BigDecimal?,
    override val rows: List<EarnRow>,
    override val withdrawMode: WithdrawMode?,
    override val notice: TextReference?,
    override val isEstimate: Boolean,
    val action: EarnFlowAction,
    val amount: BigDecimal?,
    val batch: VerifiedVaultBatch,
    val transactions: List<VaultStepTransaction>,
    val preparedAt: Instant,
    val withdrawal: VaultWithdrawalInfo?,
    val gaslessFee: TransactionFeeExtended? = null,
    override val amountSymbol: String? = null,
) : EarnPlan {

    override val quoteTtl: Duration = QUOTE_TTL

    val totalGasLimit: BigInteger?
        get() = transactions.fold<VaultStepTransaction, BigInteger?>(BigInteger.ZERO) { total, step ->
            step.transaction.ethGasLimit?.let { total?.add(it) }
        }

    /** [toWithdrawalAmount] leaves the amount out when the withdrawal takes the whole position */
    val isEntireWithdrawal: Boolean
        get() = batch is VerifiedVaultBatch.Withdrawal && amount == null

    /** The Smart Gas quote signs a gas limit per step, and a step given less gas than it needs reverts */
    val isGaslessQuoteShort: Boolean
        get() {
            val signedLimits = gaslessFee?.callGasLimits ?: return false
            if (signedLimits.size != transactions.size) return true
            return transactions.zip(signedLimits).any { (step, signed) ->
                val needed = step.transaction.ethGasLimit ?: return true
                needed > signed
            }
        }

    /**
     * The steps take their gas limits from the batch and the gas price from [fee]: a deposit fee estimated from a batch
     * for another amount can cover less gas than the batch sends
     */
    val isFeeBelowEstimate: Boolean
        get() {
            if (batch !is VerifiedVaultBatch.Deposit || gaslessFee != null) return false
            val batchGas = totalGasLimit ?: return false
            return (fee as? Fee.Ethereum)?.let { it.gasLimit < batchGas } == true
        }

    fun hasSameCallsAs(other: VaultPlan, networkId: String): Boolean = transactions.size == other.transactions.size &&
        transactions.zip(other.transactions).all { (step, otherStep) ->
            step.type == otherStep.type && step.transaction.isSameTransactionAs(otherStep.transaction, networkId)
        }

    companion object {
        val QUOTE_TTL = 60.seconds
    }
}

internal data class VaultVerifiedPlan(override val plan: VaultPlan) : VerifiedPlan