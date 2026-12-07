package com.tangem.domain.jointaccount.safe

import com.tangem.domain.jointaccount.model.JointOperationTransfer
import com.tangem.domain.jointaccount.model.JointTransferIntent
import com.tangem.domain.jointaccount.model.SafeTx
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.network.Network

/**
 * Reads the transfer out of a pending operation's [SafeTx] and matches it to a currency the account holds.
 * Anything the account cannot name — a delegate call, an unreadable payload, a token that is not in the account, a
 * call the Safe makes to itself — is `null`: the operation cannot be shown, so it cannot be signed from this build.
 *

 * with, so nothing reaches the screen that [com.tangem.domain.jointaccount.verifier.JointOperationVerifier] would
 * refuse to sign.
 */
class JointOperationTransferResolver(
    private val payloadCodec: JointTransferPayloadCodec,
    private val callsReader: JointOperationCallsReader,
) {

    fun resolve(
        safeTx: SafeTx,
        currencies: List<CryptoCurrency>,
        network: Network,
        safeAddress: String,
    ): JointOperationTransfer? {
        val calls = callsReader.read(safeTx) ?: return null
        val call = calls.own.singleOrNull() ?: return null
        if (call.to.equals(safeAddress, ignoreCase = true)) return null

        // The codec reads a plain call, which is what the transfer is once the withdraw of the fee is set apart
        val transferTx = safeTx.copy(
            to = call.to,
            value = call.value,
            data = call.data,
            operation = SafeTx.OPERATION_CALL,
        )

        return when (val intent = payloadCodec.decode(transferTx)) {
            is JointTransferIntent.Native -> currencies
                .firstOrNull { it is CryptoCurrency.Coin && it.network == network }
                ?.let { coin ->
                    JointOperationTransfer(currency = coin, intent = intent, feeWithdraw = calls.feeWithdraw)
                }
            is JointTransferIntent.Erc20 -> currencies
                .filterIsInstance<CryptoCurrency.Token>()
                .firstOrNull { token ->
                    token.network == network && token.contractAddress.equals(intent.tokenContract, ignoreCase = true)
                }
                ?.let { token ->
                    JointOperationTransfer(currency = token, intent = intent, feeWithdraw = calls.feeWithdraw)
                }
            null -> null
        }
    }
}