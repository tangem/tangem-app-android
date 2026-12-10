package com.tangem.domain.txhistory.models

import com.tangem.domain.models.network.SdkToken
import com.tangem.domain.models.network.TxInfo
import java.math.BigDecimal
import java.math.BigInteger

/**
 * A transaction of an address as BlockBook says it, put together from what was stored. A transaction is whole: what
 * moved is in its [inputs] and [outputs], its [tokenTransfers] and [internalTransfers]; what the call was is in [call]
 * (Ethereum-like chains and Tron) and [tron].
 *
 * Amounts are in whole units of the coin or the token, `null` where the stored amount cannot be read. The transfers
 * are those of the address the history was loaded for: BlockBook lists the transfers between other addresses too, and
 * they are not stored.
 *
 * @property value what the transaction carries in the coin
 * @property fee what the transaction paid in fees, whoever paid them
 * @property call `null` on a UTXO chain
 * @property tron `null` on every chain but Tron
 */
@Suppress("LongParameterList")
data class BlockBookTransaction(
    val txid: String,
    val blockHeight: Long,
    val timestampMillis: Long,
    val confirmations: Int,
    val value: BigDecimal?,
    val fee: BigDecimal?,
    val inputs: List<Input>,
    val outputs: List<Output>,
    val tokenTransfers: List<TokenTransfer>,
    val internalTransfers: List<InternalTransfer>,
    val call: Call?,
    val tron: Tron?,
) {

    /**
     * An input. An Ethereum-like or Tron transaction has one: its sender.
     *
     * @property addresses more than one for a bare multisig script, none for a coinbase
     * @property isOwn the input is of the address the history was loaded for
     * @property previousTxid the transaction whose output the input spends, on a UTXO chain
     */
    data class Input(
        val n: Int,
        val addresses: List<String>,
        val isAddress: Boolean?,
        val isOwn: Boolean?,
        val value: BigDecimal?,
        val previousTxid: String?,
        val previousVout: Int?,
    )

    /**
     * An output. An Ethereum-like or Tron transaction has one: its recipient and the coin sent to it, none for a
     * contract creation.
     *
     * @property isOwn the output is of the address the history was loaded for
     * @property isSpent a UTXO chain says whether the output was spent
     */
    data class Output(
        val n: Int,
        val addresses: List<String>,
        val isAddress: Boolean?,
        val isOwn: Boolean?,
        val value: BigDecimal?,
        val isSpent: Boolean?,
    )

    /**
     * A token transfer of the address.
     *
     * @property standard `ERC20`, `ERC721`, `ERC1155`, `TRC20`
     * @property amount `null` for a token that is not fungible: an NFT moves by its id, not by an amount
     * @property multiTokenValues what an ERC-1155 transfer moved
     */
    data class TokenTransfer(
        val from: String,
        val to: String,
        val token: SdkToken,
        val standard: String?,
        val amount: BigDecimal?,
        val multiTokenValues: List<MultiTokenValue>,
        val isOutgoing: Boolean,
    )

    data class MultiTokenValue(val id: String, val value: BigInteger?)

    /**
     * Coin a contract moved to or from the address.
     *
     * @property type `0` call, `1` create, `2` selfdestruct
     */
    data class InternalTransfer(
        val from: String,
        val to: String,
        val amount: BigDecimal?,
        val type: Int,
        val isOutgoing: Boolean,
    )

    /**
     * The call of an Ethereum-like or Tron transaction. The prices are in the smallest unit of the coin.
     *
     * @property status how the transaction ended
     * @property methodId the selector BlockBook read from [callData], `null` for a plain transfer
     * @property methodName the name BlockBook knows the selector by
     * @property callData the input of the call, `null` for a plain transfer
     * @property type the type of the transaction, as the chain numbers it

     */
    @Suppress("LongParameterList")
    data class Call(
        val status: TxInfo.TransactionStatus,
        val error: String?,
        val nonce: Int?,
        val gasLimit: Long?,
        val gasUsed: Long?,
        val gasPrice: BigInteger?,
        val effectiveGasPrice: BigInteger?,
        val maxFeePerGas: BigInteger?,
        val maxPriorityFeePerGas: BigInteger?,
        val baseFeePerGas: BigInteger?,
        val type: Int?,
        val createdContract: String?,
        val methodId: String?,
        val methodName: String?,
        val callData: String?,
    )

    /**
     * What Tron says about a transaction beyond the call: its contract type, the resources it used, and what it staked,
     * delegated or voted for. Amounts of coin are in whole TRX; the usage of bandwidth and energy is in their own units.
     */
    @Suppress("LongParameterList")
    data class Tron(
        val contractType: String?,
        val operation: String?,
        val resource: String?,
        val result: String?,
        val stakeAmount: BigDecimal?,
        val unstakeAmount: BigDecimal?,
        val delegateAmount: BigDecimal?,
        val delegateTo: String?,
        val claimedVoteReward: BigDecimal?,
        val withdrawnUnfreeze: BigDecimal?,
        val bandwidthUsage: Long?,
        val bandwidthFee: BigDecimal?,
        val energyUsage: Long?,
        val energyUsageTotal: Long?,
        val energyFee: BigDecimal?,
        val feeLimit: BigDecimal?,
        val totalFee: BigDecimal?,
        val votes: List<Vote>,
    ) {

        data class Vote(val validatorAddress: String?, val count: Long?)
    }
}