package com.tangem.data.txhistory.type

import com.tangem.data.common.currency.CryptoCurrencyFactory
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.network.SdkToken

/**
 * Names the assets of a transaction as currencies the app can draw. The coin is the network's. A token is the one the
 * app has cached for the network, which brings its backend id and its icon; failing that it is built from what the
 * transaction says about it, as a custom token: the way the app shows any token that has no backend id.
 *
 * What a record does not say (a blank name or symbol) is replaced by the shortened contract, so that a token can always
 * be named. The decimals are never guessed: a token that nothing tells them for is not built.
 *
 * @property coin the coin of the network
 * @property isCaseSensitive whether two spellings of a contract that differ by case are two contracts: they are for a
 * Solana mint and for an issued currency of the XRP Ledger, not for an Ethereum address
 */
internal class CurrencyResolver(
    val coin: CryptoCurrency.Coin,
    private val cachedTokens: Set<CryptoCurrency.Token>,
    private val requestToken: (String) -> Unit,
    private val factory: CryptoCurrencyFactory,
    private val isCaseSensitive: Boolean = false,
) {

    /** The token a record of the transaction names: the cached one, or a custom one built from the record */
    fun tokenOf(named: SdkToken): CryptoCurrency.Token = cached(named.contractAddress) ?: custom(named)

    /**
     * The token at [contract] when the transaction itself has a record of it ([known]) or the app has it cached. A
     * token that neither knows has no decimals to read an amount with: it is asked for, and `null` is the answer until
     * it arrives.
     */
    fun tokenAt(contract: String, known: List<SdkToken>): CryptoCurrency.Token? {
        val named = known.firstOrNull { it.contractAddress.isSameContract(contract) }
        if (named != null) return tokenOf(named)

        return cached(contract) ?: run {
            requestToken(contract)
            null
        }
    }

    /**
     * The token a record names by its address only, with the decimals the record gives (a Solana balance). It is
     * asked for when the app has not cached it, as nothing else in the transaction says what it is called.
     */
    fun tokenByAddress(contract: String, decimals: Int): CryptoCurrency.Token {
        cached(contract)?.let { return it }
        requestToken(contract)

        return custom(SdkToken(name = "", symbol = "", contractAddress = contract, decimals = decimals))
    }

    private fun cached(contract: String): CryptoCurrency.Token? =
        cachedTokens.firstOrNull { it.contractAddress.isSameContract(contract) }

    private fun custom(named: SdkToken): CryptoCurrency.Token {
        val symbol = named.symbol.trim().ifEmpty { named.contractAddress.shortened() }

        return factory.createToken(
            network = coin.network,
            rawId = null,
            name = named.name.trim().ifEmpty { symbol },
            symbol = symbol,
            decimals = named.decimals.coerceAtLeast(0),
            contractAddress = named.contractAddress,
        )
    }

    private fun String.isSameContract(other: String): Boolean =
        if (isCaseSensitive) this == other else toComparableContract() == other.toComparableContract()

    private fun String.shortened(): String =
        if (length <= SHORT_LENGTH_LIMIT) this else "${take(SHORT_HEAD)}…${takeLast(SHORT_TAIL)}"

    private companion object {
        const val SHORT_LENGTH_LIMIT = 12
        const val SHORT_HEAD = 6
        const val SHORT_TAIL = 4
    }
}