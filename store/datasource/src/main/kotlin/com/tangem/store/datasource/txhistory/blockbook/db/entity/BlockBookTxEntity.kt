package com.tangem.store.datasource.txhistory.blockbook.db.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index

/**
 * A transaction of the BlockBook list of an address, as it was sent: what is common to every chain, then what only the
 * Ethereum-like chains and Tron send. Its inputs, outputs, transfers and votes are in the tables of their own, under
 * the same key.
 *
 * A transaction is in the list once, so its key is [blockchain], [address] and [txid]: a page loaded again overwrites
 * the records it holds. [address] is the address the list was asked for, not a party of the transaction: the same
 * transaction is in the lists of all its parties.
 */
@Entity(
    tableName = "blockbook_tx",
    primaryKeys = ["blockchain", "address", "txid"],
    indices = [
        Index(value = ["blockchain", "address", "block_height"]),
    ],
)
data class BlockBookTxEntity(

    /** `Blockchain.id` of the chain */
    @ColumnInfo(name = "blockchain")
    val blockchain: String,

    @ColumnInfo(name = "address", collate = ColumnInfo.NOCASE)
    val address: String,

    @ColumnInfo(name = "txid")
    val txid: String,

    @ColumnInfo(name = "block_height")
    val blockHeight: Long,

    /**
     * The place of the transaction in the list as BlockBook sent it, newest first: it keeps the order of the
     * transactions of one block, which BlockBook gives by no other field
     */
    @ColumnInfo(name = "list_position")
    val listPosition: Int,

    @ColumnInfo(name = "block_hash")
    val blockHash: String?,

    @ColumnInfo(name = "block_time_seconds")
    val blockTimeSeconds: Long,

    /** Blocks on top of the one with the transaction, as of loading: the block is not read again, so it does not grow */
    @ColumnInfo(name = "confirmations")
    val confirmations: Int,

    /** In the smallest unit of the coin */
    @ColumnInfo(name = "value")
    val value: String,

    /** Of a UTXO transaction: what its inputs hold */
    @ColumnInfo(name = "value_in")
    val valueIn: String?,

    /** What the transaction paid in fees, in the smallest unit of the coin */
    @ColumnInfo(name = "fees")
    val fees: String,

    // Ethereum-like chains and Tron: `ethereumSpecific`

    /** `1` succeeded, `0` failed, `-1` pending */
    @ColumnInfo(name = "evm_status")
    val evmStatus: Int?,

    @ColumnInfo(name = "nonce")
    val nonce: Int?,

    @ColumnInfo(name = "gas_limit")
    val gasLimit: Long?,

    @ColumnInfo(name = "gas_used")
    val gasUsed: Long?,

    @ColumnInfo(name = "gas_price")
    val gasPrice: String?,

    @ColumnInfo(name = "effective_gas_price")
    val effectiveGasPrice: String?,

    @ColumnInfo(name = "max_fee_per_gas")
    val maxFeePerGas: String?,

    @ColumnInfo(name = "max_priority_fee_per_gas")
    val maxPriorityFeePerGas: String?,

    @ColumnInfo(name = "base_fee_per_gas")
    val baseFeePerGas: String?,

    @ColumnInfo(name = "evm_type")
    val evmType: Int?,

    /** The contract the transaction created */
    @ColumnInfo(name = "created_contract")
    val createdContract: String?,

    @ColumnInfo(name = "error")
    val error: String?,

    /** The input data of the call, `0x` for a plain transfer */
    @ColumnInfo(name = "input")
    val input: String?,

    /** The selector BlockBook read from [input]; empty for a plain transfer */
    @ColumnInfo(name = "method_id")
    val methodId: String?,

    /** The name BlockBook knows the selector by; `Transfer` for a plain transfer */
    @ColumnInfo(name = "method_name")
    val methodName: String?,

    // Tron: `chainExtraData.payload`

    @ColumnInfo(name = "tron_contract_type")
    val tronContractType: String?,

    @ColumnInfo(name = "tron_operation")
    val tronOperation: String?,

    @ColumnInfo(name = "tron_resource")
    val tronResource: String?,

    @ColumnInfo(name = "tron_result")
    val tronResult: String?,

    @ColumnInfo(name = "tron_stake_amount")
    val tronStakeAmount: String?,

    @ColumnInfo(name = "tron_unstake_amount")
    val tronUnstakeAmount: String?,

    @ColumnInfo(name = "tron_delegate_amount")
    val tronDelegateAmount: String?,

    @ColumnInfo(name = "tron_delegate_to")
    val tronDelegateTo: String?,

    @ColumnInfo(name = "tron_claimed_vote_reward")
    val tronClaimedVoteReward: String?,

    @ColumnInfo(name = "tron_withdrawn_unfreeze")
    val tronWithdrawnUnfreeze: String?,

    @ColumnInfo(name = "tron_bandwidth_usage")
    val tronBandwidthUsage: String?,

    @ColumnInfo(name = "tron_bandwidth_fee")
    val tronBandwidthFee: String?,

    @ColumnInfo(name = "tron_energy_usage")
    val tronEnergyUsage: String?,

    @ColumnInfo(name = "tron_energy_usage_total")
    val tronEnergyUsageTotal: String?,

    @ColumnInfo(name = "tron_energy_fee")
    val tronEnergyFee: String?,

    @ColumnInfo(name = "tron_fee_limit")
    val tronFeeLimit: String?,

    @ColumnInfo(name = "tron_total_fee")
    val tronTotalFee: String?,
)