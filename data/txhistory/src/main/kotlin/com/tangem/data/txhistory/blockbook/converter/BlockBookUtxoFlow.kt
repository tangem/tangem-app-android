package com.tangem.data.txhistory.blockbook.converter

import com.tangem.domain.txhistory.models.BlockBookTransaction
import java.math.BigDecimal

/**
 * What a UTXO transaction did to one address, from its inputs and outputs: how much of the inputs and of the outputs
 * is the address's, in whole units of the coin.
 *
 * @property fee what the transaction paid; the address paid it only when [areAllInputsOwn], otherwise nobody knows its
 * share
 * @property areAllInputsOwn the address funded the whole transaction
 * @property recipient the first address that is not the address's among the outputs, `null` when everything went back
 * @property foreignRecipients every address among the outputs that is not the address's, each once
 * @property foreignSenders every address among the inputs that is not the address's, each once
 */
internal data class BlockBookUtxoFlow(
    val inputsCount: Int,
    val ownInputsCount: Int,
    val outputsCount: Int,
    val ownOutputsCount: Int,
    val ownIn: BigDecimal,
    val ownOut: BigDecimal,
    val fee: BigDecimal?,
    val areAllInputsOwn: Boolean,
    val recipient: String?,
    val foreignRecipients: List<String> = emptyList(),
    val foreignSenders: List<String> = emptyList(),
) {

    /** The address signed the transaction: some input is its own */
    val isOutgoing: Boolean get() = ownInputsCount > 0

    /** What went to other addresses: the own inputs less what came back to the address and less the fee it paid */
    val sent: BigDecimal
        get() = (ownIn - ownOut - paidFee.orZero()).max(BigDecimal.ZERO)

    /** What the address paid, `null` when it did not sign the transaction or did not fund all of it */
    val paidFee: BigDecimal? get() = fee.takeIf { isOutgoing && areAllInputsOwn }

    companion object {

        fun of(transaction: BlockBookTransaction, address: String): BlockBookUtxoFlow {
            val ownInputs = transaction.inputs.filter { it.isOwnedBy(address) }
            val ownOutputs = transaction.outputs.filter { it.isOwnedBy(address) }

            return BlockBookUtxoFlow(
                inputsCount = transaction.inputs.size,
                ownInputsCount = ownInputs.size,
                outputsCount = transaction.outputs.size,
                ownOutputsCount = ownOutputs.size,
                ownIn = ownInputs.sumOf { it.value.orZero() },
                ownOut = ownOutputs.sumOf { it.value.orZero() },
                fee = transaction.fee,
                areAllInputsOwn = transaction.inputs.isNotEmpty() && ownInputs.size == transaction.inputs.size,
                recipient = transaction.outputs
                    .firstOrNull { output -> output.isAddress != false && !output.isOwnedBy(address) }
                    ?.addresses?.firstOrNull(),
                foreignRecipients = transaction.outputs
                    .filter { output -> output.isAddress != false && !output.isOwnedBy(address) }
                    .flatMap { it.addresses }
                    .distinct(),
                foreignSenders = transaction.inputs
                    .filterNot { input -> input.isOwnedBy(address) }
                    .flatMap { it.addresses }
                    .distinct(),
            )
        }

        private fun BigDecimal?.orZero(): BigDecimal = this ?: BigDecimal.ZERO

        private fun BlockBookTransaction.Input.isOwnedBy(address: String): Boolean =
            isOwn == true || addresses.any { it.equals(address, ignoreCase = true) }

        private fun BlockBookTransaction.Output.isOwnedBy(address: String): Boolean =
            isOwn == true || addresses.any { it.equals(address, ignoreCase = true) }
    }
}