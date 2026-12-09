package com.tangem.features.earn.vault.impl.supplier

import com.tangem.domain.earn.vault.models.EarnVaultMarket
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.equalsEvmAddress
import javax.inject.Inject

/**
 * A coin matches only the market of the coin itself: a wrapping market takes the coin and holds the wrapped token,
 * so matching the wrapped token of the wallet too would show one position twice.
 */
internal class VaultMarketMatcher @Inject constructor() {

    fun match(currencies: List<CryptoCurrency>, markets: List<EarnVaultMarket>): List<VaultMatch> =
        currencies.flatMap { currency ->
            markets.filter { market -> market.isFor(currency) }.map { market -> VaultMatch(currency, market) }
        }

    private fun EarnVaultMarket.isFor(currency: CryptoCurrency): Boolean {
        if (id.networkId != currency.network.rawId) return false

        val marketAddress = token.contractAddress
        return when (currency) {
            is CryptoCurrency.Coin -> marketAddress == null
            is CryptoCurrency.Token -> marketAddress?.equalsEvmAddress(currency.contractAddress) == true
        }
    }
}

/** @property isDelisted the market is gone from the market list, only a position held before keeps it */
internal data class VaultMatch(
    val currency: CryptoCurrency,
    val market: EarnVaultMarket,
    val isDelisted: Boolean = false,
)