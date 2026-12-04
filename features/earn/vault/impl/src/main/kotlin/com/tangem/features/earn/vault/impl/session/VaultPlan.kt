package com.tangem.features.earn.vault.impl.session

import com.tangem.blockchain.common.transaction.Fee
import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.core.ui.extensions.TextReference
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
 * @property transactions [batch] built for the gas price of [fee]
 * @property preparedAt   when the backend prepared [batch]: its quote holds for [quoteTtl]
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
) : EarnPlan {

    override val quoteTtl: Duration = QUOTE_TTL

    val totalGasLimit: BigInteger?
        get() = transactions.fold<VaultStepTransaction, BigInteger?>(BigInteger.ZERO) { total, step ->
            step.transaction.ethGasLimit?.let { total?.add(it) }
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