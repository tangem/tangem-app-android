package com.tangem.domain.jointaccount.safe

import com.tangem.domain.jointaccount.model.JointOperationYield
import com.tangem.domain.jointaccount.model.SafeTx
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.network.Network

/**
 * Reads the Yield Mode operation out of a pending operation's [SafeTx] and matches it to a token the account holds.
 * A single call travels as a plain call, several as one batch. Anything else is `null`, the same way
 * [JointOperationTransferResolver] treats what it cannot name.
 */
class JointOperationYieldResolver(
    private val callsReader: JointOperationCallsReader,
    private val yieldCodec: JointYieldPayloadCodec,
) {

    fun resolve(
        safeTx: SafeTx,
        currencies: List<CryptoCurrency>,
        network: Network,
        safeAddress: String,
    ): JointOperationYield? {
        val calls = callsReader.read(safeTx) ?: return null
        if (calls.own.any { call -> call.to.equals(safeAddress, ignoreCase = true) }) return null

        val intent = yieldCodec.decode(calls.own) ?: return null

        return currencies
            .filterIsInstance<CryptoCurrency.Token>()
            .firstOrNull { token ->
                token.network == network && token.contractAddress.equals(intent.tokenContract, ignoreCase = true)
            }
            ?.let { token -> JointOperationYield(currency = token, intent = intent, feeWithdraw = calls.feeWithdraw) }
    }
}