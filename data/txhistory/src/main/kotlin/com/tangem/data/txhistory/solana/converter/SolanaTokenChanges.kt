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

private fun SolanaTokenBalanceEntity.signedAmount(): BigInteger {
    val units = amount?.toBigIntegerOrNull() ?: BigInteger.ZERO

    return if (isPost) units else units.negate()
}