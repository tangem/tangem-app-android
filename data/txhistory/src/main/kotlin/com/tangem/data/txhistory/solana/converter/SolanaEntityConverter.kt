package com.tangem.data.txhistory.solana.converter

import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import com.tangem.blockchain.transactionhistory.blockchains.solana.network.SolanaAddressTransaction
import com.tangem.store.datasource.txhistory.solana.db.entity.SolanaAccountEntity
import com.tangem.store.datasource.txhistory.solana.db.entity.SolanaInstructionEntity
import com.tangem.store.datasource.txhistory.solana.db.entity.SolanaTokenBalanceEntity
import com.tangem.store.datasource.txhistory.solana.db.entity.SolanaTxEntity
import com.tangem.utils.logging.TangemLogger

/** A transaction as the tables hold it: the row of the transaction and the rows of its parts */
internal data class SolanaTxRows(
    val tx: SolanaTxEntity,
    val accounts: List<SolanaAccountEntity>,
    val instructions: List<SolanaInstructionEntity>,
    val tokenBalances: List<SolanaTokenBalanceEntity>,
)

/** Separates the accounts of an instruction the node did not read */
internal const val ACCOUNT_SEPARATOR = ","

private const val EMPTY_REWARDS = "[]"

/** The lines of the log of a transaction, kept in one column as a JSON array */
internal object SolanaLogMessagesJson {

    private val adapter = Moshi.Builder().build()
        .adapter<List<String>>(Types.newParameterizedType(List::class.java, String::class.java))

    fun encode(messages: List<String>?): String? = messages?.let(adapter::toJson)

    fun decode(json: String?): List<String> = json?.let(adapter::fromJson).orEmpty()
}

/**
 * A transaction is stored as the node sent it. It is `null` here only when the node sent no body for it: without the
 * signature and the meta there is nothing to tell what the transaction did.
 *
 * A transaction is stored under [address], the wallet the history is loaded for, and not under the account the node
 * was asked about: the wallet and its token accounts list the same transaction, and it is one record.
 *
 * @param address the wallet the history is loaded for: it keys the rows
 */
internal fun SolanaAddressTransaction.toRows(blockchain: String, address: String): SolanaTxRows? {
    val body = transaction ?: return null
    val signature = body.signatures.firstOrNull() ?: return null
    val message = body.message ?: return null
    val meta = meta ?: return null

    return SolanaTxRows(
        tx = SolanaTxEntity(
            blockchain = blockchain,
            address = address,
            signature = signature,
            slot = slot,
            transactionIndex = transactionIndex ?: 0,
            blockTimeSeconds = blockTime,
            version = version,
            fee = meta.fee,
            err = meta.err,
            computeUnitsConsumed = meta.computeUnitsConsumed,
            costUnits = meta.costUnits,
            logMessages = SolanaLogMessagesJson.encode(meta.logMessages),
            rewards = meta.rewards?.takeUnless { it == EMPTY_REWARDS },
        ),
        accounts = message.accountKeys.mapIndexed { position, key ->
            SolanaAccountEntity(
                blockchain = blockchain,
                address = address,
                signature = signature,
                position = position,
                pubkey = key.pubkey,
                isSigner = key.isSigner,
                isWritable = key.isWritable,
                source = key.source,
                preBalance = meta.preBalances?.getOrNull(position),
                postBalance = meta.postBalances?.getOrNull(position),
            )
        },
        instructions = toInstructionEntities(
            blockchain = blockchain,
            address = address,
            signature = signature,
            message = message,
            meta = meta,
        ),
        tokenBalances = meta.preTokenBalances.orEmpty().map {
            it.toEntity(blockchain = blockchain, address = address, signature = signature, isPost = false)
        } + meta.postTokenBalances.orEmpty().map {
            it.toEntity(blockchain = blockchain, address = address, signature = signature, isPost = true)
        },
    )
}

/** Every transaction of the page that the node sent whole; the others are left out and logged */
internal fun List<SolanaAddressTransaction>.toRows(blockchain: String, address: String): List<SolanaTxRows> {
    val rows = mapNotNull { it.toRows(blockchain = blockchain, address = address) }
    val unreadableCount = size - rows.size
    if (unreadableCount > 0) {
        TangemLogger.e("Solana: $unreadableCount transactions came without a body and are not stored")
    }
    return rows
}

private fun toInstructionEntities(
    blockchain: String,
    address: String,
    signature: String,
    message: SolanaAddressTransaction.Message,
    meta: SolanaAddressTransaction.Meta,
): List<SolanaInstructionEntity> {
    val topLevel = message.instructions.mapIndexed { index, instruction ->
        instruction.toEntity(
            blockchain = blockchain,
            address = address,
            signature = signature,
            instructionIndex = index,
            innerIndex = SolanaInstructionEntity.TOP_LEVEL,
        )
    }
    val inner = meta.innerInstructions.orEmpty().flatMap { group ->
        group.instructions.mapIndexed { innerIndex, instruction ->
            instruction.toEntity(
                blockchain = blockchain,
                address = address,
                signature = signature,
                instructionIndex = group.index,
                innerIndex = innerIndex,
            )
        }
    }

    return topLevel + inner
}

private fun SolanaAddressTransaction.Instruction.toEntity(
    blockchain: String,
    address: String,
    signature: String,
    instructionIndex: Int,
    innerIndex: Int,
) = SolanaInstructionEntity(
    blockchain = blockchain,
    address = address,
    signature = signature,
    instructionIndex = instructionIndex,
    innerIndex = innerIndex,
    programId = programId,
    program = program,
    parsed = parsed,
    accounts = accounts?.joinToString(ACCOUNT_SEPARATOR),
    data = data,
    stackHeight = stackHeight,
)

private fun SolanaAddressTransaction.TokenBalance.toEntity(
    blockchain: String,
    address: String,
    signature: String,
    isPost: Boolean,
) = SolanaTokenBalanceEntity(
    blockchain = blockchain,
    address = address,
    signature = signature,
    isPost = isPost,
    accountIndex = accountIndex,
    mint = mint,
    owner = owner,
    programId = programId,
    amount = uiTokenAmount?.amount,
    decimals = uiTokenAmount?.decimals,
    uiAmountString = uiTokenAmount?.uiAmountString,
)