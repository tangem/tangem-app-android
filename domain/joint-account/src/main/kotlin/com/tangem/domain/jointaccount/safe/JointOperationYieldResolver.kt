package com.tangem.domain.jointaccount.safe

import com.tangem.domain.jointaccount.model.JointOperationYield
import com.tangem.domain.jointaccount.model.SafeInnerCall
import com.tangem.domain.jointaccount.model.SafeTx
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.network.Network

/**
 * Reads the Yield Mode operation out of a pending operation's [SafeTx] and matches it to a token the account holds.
 * A single call travels as a plain call, several as one batch. Anything else is `null`, the same way
 * [JointOperationTransferResolver] treats what it cannot name.
 */
class JointOperationYieldResolver(
    private val batchCodec: JointBatchPayloadCodec,
    private val yieldCodec: JointYieldPayloadCodec,
) {

    fun resolve(
        safeTx: SafeTx,
        currencies: List<CryptoCurrency>,
        network: Network,
        safeAddress: String,
    ): JointOperationYield? {
        val calls = readCalls(safeTx) ?: return null
        if (calls.any { call -> call.to.equals(safeAddress, ignoreCase = true) }) return null

        val intent = yieldCodec.decode(calls) ?: return null

        return currencies
            .filterIsInstance<CryptoCurrency.Token>()
            .firstOrNull { token ->
                token.network == network && token.contractAddress.equals(intent.tokenContract, ignoreCase = true)
            }
            ?.let { token -> JointOperationYield(currency = token, intent = intent) }
    }

    private fun readCalls(safeTx: SafeTx): List<SafeInnerCall>? = when (safeTx.operation) {
        SafeTx.OPERATION_CALL -> listOf(SafeInnerCall(to = safeTx.to, value = safeTx.value, data = safeTx.data))
        else -> batchCodec.decode(safeTx)?.takeIf { calls -> calls.size > 1 }
    }
}