package com.tangem.features.earn.vault.impl.transaction

import arrow.core.Either
import arrow.core.raise.Raise
import arrow.core.raise.either
import arrow.core.raise.ensure
import arrow.core.raise.ensureNotNull
import com.tangem.blockchain.blockchains.ethereum.earnvault.EarnVaultProvisionerCall
import com.tangem.blockchain.blockchains.ethereum.tokenmethods.ApprovalERC20TokenCallData
import com.tangem.domain.earn.vault.models.EarnVaultBatch
import com.tangem.domain.earn.vault.models.EarnVaultMarket
import com.tangem.domain.earn.vault.models.EarnVaultMode
import com.tangem.domain.earn.vault.models.EarnVaultStep
import com.tangem.domain.earn.vault.models.EarnVaultStepType
import com.tangem.domain.models.equalsEvmAddress
import com.tangem.utils.extensions.toHexString
import com.tangem.utils.logging.TangemLogger
import java.math.BigInteger
import javax.inject.Inject

internal enum class VaultBatchRule(
    val mode: EarnVaultMode,
    val finalTypes: Set<EarnVaultStepType>,
    val leadingTypes: Set<EarnVaultStepType>,
) {
    DEPOSIT(
        mode = EarnVaultMode.INSTANT,
        finalTypes = setOf(EarnVaultStepType.DEPOSIT),
        leadingTypes = setOf(EarnVaultStepType.APPROVE),
    ),
    INSTANT_WITHDRAWAL(
        mode = EarnVaultMode.INSTANT,
        finalTypes = setOf(EarnVaultStepType.REDEEM, EarnVaultStepType.WITHDRAW),
        leadingTypes = emptySet(),
    ),
    QUEUED_WITHDRAWAL(
        mode = EarnVaultMode.QUEUED,
        finalTypes = setOf(EarnVaultStepType.REQUEST_REDEEM),
        leadingTypes = setOf(EarnVaultStepType.APPROVE),
    ),
}

/** What the app asked the backend for, which the prepared calls must match; amounts are in the token's minimal units */
internal sealed interface VaultBatchExpectation {

    val owner: String
    val rule: VaultBatchRule

    data class Deposit(override val owner: String, val amount: BigInteger) : VaultBatchExpectation {
        override val rule: VaultBatchRule get() = VaultBatchRule.DEPOSIT
    }

    /** [minAmount] is the prepare's own floor: the call must not promise less */
    data class InstantWithdrawal(override val owner: String, val minAmount: BigInteger) : VaultBatchExpectation {
        override val rule: VaultBatchRule get() = VaultBatchRule.INSTANT_WITHDRAWAL
    }

    data class QueuedWithdrawal(override val owner: String) : VaultBatchExpectation {
        override val rule: VaultBatchRule get() = VaultBatchRule.QUEUED_WITHDRAWAL
    }

    companion object {
        fun withdrawal(mode: EarnVaultMode, owner: String, minAmount: BigInteger): VaultBatchExpectation = when (mode) {
            EarnVaultMode.INSTANT -> InstantWithdrawal(owner = owner, minAmount = minAmount)
            EarnVaultMode.QUEUED -> QueuedWithdrawal(owner = owner)
        }
    }
}

/** [provisioner] must be the one the vault contract names on chain, never one from the prepare response */
internal class VaultBatchVerifier @Inject constructor() {

    fun verify(
        batch: EarnVaultBatch,
        market: EarnVaultMarket,
        provisioner: String,
        expectation: VaultBatchExpectation,
    ): Either<VaultTxError.Unverified, Unit> = either {
        val rule = expectation.rule
        ensure(batch.mode == rule.mode) { VaultTxError.Unverified("unsupported mode ${batch.mode}") }

        val finalStep = ensureNotNull(batch.steps.lastOrNull()?.takeIf { it.type in rule.finalTypes }) {
            VaultTxError.Unverified("missing final step")
        }
        val leadingSteps = batch.steps.dropLast(1)
        leadingSteps.firstOrNull { it.type !in rule.leadingTypes }?.let { unexpected ->
            raise(VaultTxError.Unverified("unexpected step type ${unexpected.type}"))
        }
        ensureTarget(finalStep, provisioner)
        val call = provisionerCall(finalStep, market, expectation.owner)

        when (expectation) {
            is VaultBatchExpectation.Deposit -> {
                ensure(call.spent == expectation.amount) { VaultTxError.Unverified("unexpected amount") }
                ensureApprovals(
                    steps = leadingSteps,
                    token = call.token,
                    spender = market.vaultAddress,
                    spent = call.spent,
                )
            }
            is VaultBatchExpectation.InstantWithdrawal -> {
                ensure(call.minOut >= expectation.minAmount) { VaultTxError.Unverified("unexpected amount") }
            }
            is VaultBatchExpectation.QueuedWithdrawal -> {
                ensureApprovals(
                    steps = leadingSteps,
                    token = market.vaultAddress,
                    spender = provisioner,
                    spent = call.spent,
                )
            }
        }
    }.onLeft { error ->
        TangemLogger.e("Vault batch ${batch.batchId} for ${expectation.rule} rejected: ${error.reason}")
    }

    private fun Raise<VaultTxError.Unverified>.provisionerCall(
        step: EarnVaultStep,
        market: EarnVaultMarket,
        owner: String,
    ): EarnVaultProvisionerCall {
        val method = step.type.toProvisionerMethod()
        val call = ensureNotNull(method?.let { EarnVaultProvisionerCall.decode(it, step.data.toHexString()) }) {
            VaultTxError.Unverified("unexpected call")
        }
        ensure(call.receiver.equalsEvmAddress(owner)) { VaultTxError.Unverified("unexpected receiver") }
        val token = if (market.isWrapNative) market.wrappedTokenAddress else market.token.contractAddress
        ensure(token != null && call.token.equalsEvmAddress(token)) { VaultTxError.Unverified("unexpected token") }
        return call
    }

    /**
     * An approval replaces the allowance, so the last one must cover exactly what the call spends: less reverts the
     * call, more is left to the spender. An earlier one may only reset the allowance to zero, as some tokens require.
     */
    private fun Raise<VaultTxError.Unverified>.ensureApprovals(
        steps: List<EarnVaultStep>,
        token: String,
        spender: String,
        spent: BigInteger,
    ) {
        steps.forEachIndexed { index, step ->
            val expected = if (index == steps.lastIndex) spent else BigInteger.ZERO
            ensureApproval(step = step, token = token, spender = spender, amount = expected)
        }
    }

    private fun Raise<VaultTxError.Unverified>.ensureApproval(
        step: EarnVaultStep,
        token: String,
        spender: String,
        amount: BigInteger,
    ) {
        ensureTarget(step, token)
        val approval = ensureNotNull(ApprovalERC20TokenCallData(step.data)) {
            VaultTxError.Unverified("unexpected call")
        }
        ensure(approval.spenderAddress.equalsEvmAddress(spender)) { VaultTxError.Unverified("unexpected spender") }
        // An unlimited approval comes without an amount
        val approved = approval.amount?.value
        ensure(approved != null && approved.compareTo(amount.toBigDecimal()) == 0) {
            VaultTxError.Unverified("unexpected amount")
        }
    }

    private fun Raise<VaultTxError.Unverified>.ensureTarget(step: EarnVaultStep, target: String) {
        ensure(step.to.equalsEvmAddress(target)) { VaultTxError.Unverified("unexpected target ${step.to}") }
    }

    private fun EarnVaultStepType.toProvisionerMethod(): EarnVaultProvisionerCall.Method? = when (this) {
        EarnVaultStepType.DEPOSIT -> EarnVaultProvisionerCall.Method.DEPOSIT
        EarnVaultStepType.REDEEM -> EarnVaultProvisionerCall.Method.REDEEM
        EarnVaultStepType.WITHDRAW -> EarnVaultProvisionerCall.Method.WITHDRAW
        EarnVaultStepType.REQUEST_REDEEM -> EarnVaultProvisionerCall.Method.REQUEST_REDEEM
        EarnVaultStepType.WRAP,
        EarnVaultStepType.APPROVE,
        EarnVaultStepType.UNWRAP,
        -> null
    }
}