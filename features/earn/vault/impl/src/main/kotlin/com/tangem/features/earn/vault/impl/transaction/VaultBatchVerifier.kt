package com.tangem.features.earn.vault.impl.transaction

import arrow.core.Either
import arrow.core.raise.Raise
import arrow.core.raise.either
import arrow.core.raise.ensure
import arrow.core.raise.ensureNotNull
import com.tangem.blockchain.blockchains.ethereum.tokenmethods.ApprovalERC20TokenCallData
import com.tangem.domain.earn.vault.models.EarnVaultBatch
import com.tangem.domain.earn.vault.models.EarnVaultMarket
import com.tangem.domain.earn.vault.models.EarnVaultMode
import com.tangem.domain.earn.vault.models.EarnVaultStep
import com.tangem.domain.earn.vault.models.EarnVaultStepType
import com.tangem.domain.models.equalsEvmAddress
import com.tangem.utils.logging.TangemLogger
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
    ;

    companion object {
        fun forWithdrawal(mode: EarnVaultMode): VaultBatchRule = when (mode) {
            EarnVaultMode.INSTANT -> INSTANT_WITHDRAWAL
            EarnVaultMode.QUEUED -> QUEUED_WITHDRAWAL
        }
    }
}

/** [provisioner] must be the one the vault contract names on chain, never one from the prepare response */
internal class VaultBatchVerifier @Inject constructor() {

    fun verify(
        batch: EarnVaultBatch,
        rule: VaultBatchRule,
        market: EarnVaultMarket,
        provisioner: String,
    ): Either<VaultTxError.Unverified, Unit> = either {
        ensure(batch.mode == rule.mode) { VaultTxError.Unverified("unsupported mode ${batch.mode}") }

        val finalStep = ensureNotNull(batch.steps.lastOrNull()?.takeIf { it.type in rule.finalTypes }) {
            VaultTxError.Unverified("missing final step")
        }
        val leadingSteps = batch.steps.dropLast(1)
        leadingSteps.firstOrNull { it.type !in rule.leadingTypes }?.let { unexpected ->
            raise(VaultTxError.Unverified("unexpected step type ${unexpected.type}"))
        }
        ensureTarget(finalStep, provisioner)

        leadingSteps.forEach { approval ->
            when (rule) {
                VaultBatchRule.DEPOSIT -> verifyDepositApproval(approval, market)
                VaultBatchRule.QUEUED_WITHDRAWAL -> verifyUnitApproval(approval, market, provisioner)
                VaultBatchRule.INSTANT_WITHDRAWAL -> Unit
            }
        }
    }.onLeft { error ->
        TangemLogger.e("Vault batch ${batch.batchId} for $rule rejected: ${error.reason}")
    }

    private fun Raise<VaultTxError.Unverified>.verifyDepositApproval(step: EarnVaultStep, market: EarnVaultMarket) {
        val depositToken = if (market.isWrapNative) market.wrappedTokenAddress else market.token.contractAddress
        ensure(depositToken != null && step.to.equalsEvmAddress(depositToken)) {
            VaultTxError.Unverified("unexpected target ${step.to}")
        }
        ensureSpender(step, spender = market.vaultAddress)
    }

    private fun Raise<VaultTxError.Unverified>.verifyUnitApproval(
        step: EarnVaultStep,
        market: EarnVaultMarket,
        provisioner: String,
    ) {
        ensureTarget(step, market.vaultAddress)
        ensureSpender(step, spender = provisioner)
    }

    private fun Raise<VaultTxError.Unverified>.ensureTarget(step: EarnVaultStep, target: String) {
        ensure(step.to.equalsEvmAddress(target)) { VaultTxError.Unverified("unexpected target ${step.to}") }
    }

    private fun Raise<VaultTxError.Unverified>.ensureSpender(step: EarnVaultStep, spender: String) {
        val approval = ensureNotNull(ApprovalERC20TokenCallData(step.data)) {
            VaultTxError.Unverified("unexpected call")
        }
        ensure(approval.spenderAddress.equalsEvmAddress(spender)) { VaultTxError.Unverified("unexpected spender") }
    }
}