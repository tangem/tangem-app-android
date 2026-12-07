package com.tangem.domain.jointaccount.safe

import com.tangem.domain.jointaccount.model.JointYieldIntent
import com.tangem.domain.jointaccount.model.SafeInnerCall
import com.tangem.domain.jointaccount.model.SafeTx
import com.tangem.utils.extensions.addHexPrefix

/**
 * Reads the calls a pending operation's [SafeTx] carries and sets the withdraw of the fee apart from the calls of
 * the operation itself, so a transfer paid with a token in Yield Mode still reads as a transfer.
 */
class JointOperationCallsReader(
    private val batchCodec: JointBatchPayloadCodec,
    private val yieldCodec: JointYieldPayloadCodec,
) {

    /** `null` for anything but a plain call or a batch of several calls */
    fun read(safeTx: SafeTx): Calls? {
        if (safeTx.operation == SafeTx.OPERATION_CALL) {
            return Calls(own = listOf(SafeInnerCall(to = safeTx.to, value = safeTx.value, data = safeTx.data)))
        }

        val calls = batchCodec.decode(safeTx)?.takeIf { it.size > 1 } ?: return null
        // A withdraw of another token is not the fee: such a batch stays unread
        val feeWithdraw = (yieldCodec.decode(calls.takeLast(n = 1)) as? JointYieldIntent.Withdraw)
            ?.takeIf { withdraw -> withdraw.tokenContract.isSameAddress(safeTx.gasToken) }
            ?: return Calls(own = calls)

        return Calls(own = calls.dropLast(n = 1), feeWithdraw = feeWithdraw)
    }

    /**
     * What [safeTx] would carry had the Safe paid the fee from what it holds: the call itself, or the batch without
     * the withdraw of the fee. The amount of that withdraw follows the gas of the moment, so two attempts to create
     * the same operation differ in nothing else.
     */
    fun readOwnCall(safeTx: SafeTx): SafeInnerCall? {
        val calls = read(safeTx) ?: return null
        if (calls.feeWithdraw == null) return SafeInnerCall(to = safeTx.to, value = safeTx.value, data = safeTx.data)

        return calls.own.singleOrNull() ?: batchCodec.encode(calls.own)
    }

    // The backend may spell an address without the prefix, as the verifier and the gas token lookup allow
    private fun String.isSameAddress(other: String): Boolean {
        return lowercase().addHexPrefix() == other.lowercase().addHexPrefix()
    }

    /** @property own the calls of the operation itself, in order */
    data class Calls(val own: List<SafeInnerCall>, val feeWithdraw: JointYieldIntent.Withdraw? = null)
}