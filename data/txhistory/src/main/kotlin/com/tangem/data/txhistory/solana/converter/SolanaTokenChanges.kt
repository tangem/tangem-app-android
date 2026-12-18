package com.tangem.data.txhistory.solana.converter

import com.tangem.store.datasource.txhistory.solana.db.entity.SolanaTokenBalanceEntity
import java.math.BigInteger

/**
 * How much of each token the token accounts of [owner] gained in one transaction, by the mint and in the smallest unit
 * of the token, negative when they lost. A token whose amount did not change is left out.
 *
 * The receiver is the token balances of one transaction.
 */
internal fun List<SolanaTokenBalanceEntity>.tokenChangesOf(owner: String): Map<String, BigInteger> =
    filter { it.owner == owner }
        .groupBy(SolanaTokenBalanceEntity::mint)
        .mapValues { (_, balances) -> balances.sumOf { it.signedAmount() } }
        .filterValues { it.signum() != 0 }

/**
 * The mints [owner] had less of after the transaction. An NFT is left out, the report has no place for it. The node
 * does not tell one from a token, so one piece of a token that has no decimals is taken for it.
 */
internal fun List<SolanaTokenBalanceEntity>.sentMintsOf(owner: String): Set<String> {
    val mintsWithoutDecimals = filter { it.decimals == 0 }.mapTo(hashSetOf(), SolanaTokenBalanceEntity::mint)

    return tokenChangesOf(owner)
        .filter { (mint, change) -> change.signum() < 0 && (mint !in mintsWithoutDecimals || change != ONE_PIECE_SENT) }
        .keys
}

private val ONE_PIECE_SENT: BigInteger = BigInteger.ONE.negate()

private fun SolanaTokenBalanceEntity.signedAmount(): BigInteger {
    val units = amount?.toBigIntegerOrNull() ?: BigInteger.ZERO

    return if (isPost) units else units.negate()
}