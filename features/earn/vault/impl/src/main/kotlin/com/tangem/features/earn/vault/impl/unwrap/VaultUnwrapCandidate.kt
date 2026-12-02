package com.tangem.features.earn.vault.impl.unwrap

import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.features.earn.vault.impl.supplier.VaultMarketState
import com.tangem.features.earn.vault.impl.supplier.VaultPositionState
import com.tangem.features.earn.vault.impl.supplier.VaultSnapshot
import java.math.BigDecimal
import java.math.BigInteger

internal data class VaultUnwrapCandidate(
    val state: VaultMarketState,
    val owed: BigDecimal,
    val wrappedToken: String,
    val unwrapGasLimit: BigInteger,
) {

    val dismissKey: String
        get() = listOf(state.market.id.networkId, state.address.orEmpty().lowercase(), wrappedToken.lowercase())
            .joinToString(separator = ":")
}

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

private fun candidateOf(state: VaultMarketState): VaultUnwrapCandidate? {
    val market = state.market
    val position = (state.position as? VaultPositionState.Loaded)?.position
    val wrappedToken = market.wrappedTokenAddress
    val unwrapGasLimit = market.unwrapGasLimit
    if (!market.isWrapNative || state.address == null) return null
    if (position == null || position.isStale) return null
    if (wrappedToken == null || unwrapGasLimit == null) return null
    return VaultUnwrapCandidate(
        state = state,
        owed = position.wrappedOwed,
        wrappedToken = wrappedToken,
        unwrapGasLimit = unwrapGasLimit,
    )
}