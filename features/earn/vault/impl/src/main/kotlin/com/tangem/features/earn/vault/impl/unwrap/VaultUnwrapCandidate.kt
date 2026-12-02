package com.tangem.features.earn.vault.impl.unwrap

import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.features.earn.vault.impl.supplier.VaultMarketState
import com.tangem.features.earn.vault.impl.supplier.VaultPositionState
import com.tangem.features.earn.vault.impl.supplier.VaultSnapshot
import java.math.BigDecimal
import java.math.BigInteger

/**
 * Only what decides whether the notice is shown: equal candidates must not request the fee again, so quotes, APY and
 * network balances stay out of it
 */
internal data class VaultUnwrapCandidate(
    val vaultId: String,
    val dismissKey: String,
    val owed: BigDecimal,
    val unwrapGasLimit: BigInteger,
    val hasPendingTx: Boolean,
)

/**
 * The market owing the most goes first: the fee threshold depends only on the owed amount, so if it hides that market
 * it hides every other one. A market owing nothing still counts, so a remembered dismissal can be dropped once the
 * wrapped coin is gone
 */
internal fun VaultSnapshot.unwrapCandidate(currency: CryptoCurrency): VaultUnwrapCandidate? {
    if (currency !is CryptoCurrency.Coin) return null
    return markets.values
        .filter { it.currency.id == currency.id }
        .mapNotNull(::candidateOf)
        .maxByOrNull { it.owed }
}

/** Every market of one currency reads the same quote */
internal fun VaultSnapshot.fiatRate(currency: CryptoCurrency): BigDecimal? =
    markets.values.firstOrNull { it.currency.id == currency.id }?.fiatRate

private fun candidateOf(state: VaultMarketState): VaultUnwrapCandidate? {
    val market = state.market
    val position = (state.position as? VaultPositionState.Loaded)?.position
    val address = state.address
    val wrappedToken = market.wrappedTokenAddress
    val unwrapGasLimit = market.unwrapGasLimit
    if (!market.isWrapNative || address == null) return null
    if (position == null || position.isStale) return null
    if (wrappedToken == null || unwrapGasLimit == null) return null
    return VaultUnwrapCandidate(
        vaultId = market.id.vaultId,
        dismissKey = listOf(market.id.networkId, address.lowercase(), wrappedToken.lowercase()).joinToString(":"),
        owed = position.wrappedOwed,
        unwrapGasLimit = unwrapGasLimit,
        hasPendingTx = state.hasPendingTx,
    )
}