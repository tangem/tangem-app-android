package com.tangem.store.datasource.txhistory.db.entity.earnvault

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index

@Entity(
    tableName = "earn_vault_transaction",
    primaryKeys = ["id", "user_wallet_id"],
    indices = [Index("user_wallet_id", "network_id", "address", "submitted_at")],
)
data class EarnVaultTransactionEntity(

    @ColumnInfo("id")
    val id: String,

    @ColumnInfo("user_wallet_id")
    val userWalletId: String,

    @ColumnInfo("network_id")
    val networkId: String,

    /** Lower-case, so lookups by address do not depend on the checksum casing */
    @ColumnInfo("address")
    val address: String,

    @ColumnInfo("vault_id")
    val vaultId: String,

    @ColumnInfo("type")
    val type: String,

    @ColumnInfo("status")
    val status: String,

    @ColumnInfo("error_code")
    val errorCode: String?,

    /** In minimal units */
    @ColumnInfo("amount")
    val amount: String,

    @ColumnInfo("received_amount")
    val receivedAmount: String?,

    @ColumnInfo("tx_hash")
    val txHash: String?,

    /** [HASH_SEPARATOR]-joined hashes; an empty string means none */
    @ColumnInfo("step_tx_hashes")
    val stepTxHashes: String,

    @ColumnInfo("settlement_tx_hash")
    val settlementTxHash: String?,

    @ColumnInfo("withdraw_mode")
    val withdrawMode: String?,

    @ColumnInfo("submitted_at")
    val submittedAtMillis: Long,

    @ColumnInfo("expected_by")
    val expectedByMillis: Long?,

    @ColumnInfo("token_contract_address")
    val tokenContractAddress: String?,

    @ColumnInfo("wrapped_token_address")
    val wrappedTokenAddress: String?,

    @ColumnInfo("token_decimals")
    val tokenDecimals: Int,
) {

    companion object {
        const val HASH_SEPARATOR = ","
    }
}