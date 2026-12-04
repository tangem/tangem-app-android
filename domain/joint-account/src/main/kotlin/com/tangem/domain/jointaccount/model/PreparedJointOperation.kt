package com.tangem.domain.jointaccount.model

import com.tangem.domain.jointaccount.blockaid.JointOperationBlockaidGate
import com.tangem.domain.models.account.Account
import com.tangem.domain.models.network.Network

sealed interface PreparedJointOperation {

    val account: Account.Joint
    val network: Network
    val safeTx: SafeTx
    val verdict: JointOperationBlockaidGate.Verdict

    /**
     * @property call what the operation carries on its own: a single call, or the `multiSend` of [innerCalls]
     * @property innerCalls the calls [call] packs when the operation is a batch; empty for a single call
     * @property feeModuleAddress the Yield Module the fee is withdrawn from: [safeTx] then carries [call] followed
     * by that withdraw
     * @property isGasSimulated the gas of a single [call] comes from the simulation; kept for a rebuild
     */
    data class Creation(
        override val account: Account.Joint,
        override val network: Network,
        override val safeTx: SafeTx,
        override val verdict: JointOperationBlockaidGate.Verdict,
        val jointAccount: JointAccount,
        val call: SafeInnerCall,
        val gasToken: SafeGasToken,
        val chainId: Long,
        val safeAddress: String,
        val ownerAddress: String,
        val innerCalls: List<SafeInnerCall> = emptyList(),
        val feeModuleAddress: String? = null,
        val isGasSimulated: Boolean = false,
        val isRebuilt: Boolean = false,
    ) : PreparedJointOperation

    data class Signing(
        override val account: Account.Joint,
        override val network: Network,
        override val safeTx: SafeTx,
        override val verdict: JointOperationBlockaidGate.Verdict,
        val operationId: String,
        val chainId: Long,
        val safeAddress: String,
    ) : PreparedJointOperation
}