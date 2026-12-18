package com.tangem.data.txhistory.type

import com.tangem.data.common.currency.CryptoCurrencyFactory
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.network.SdkToken

/**
 * Names the assets of a transaction as currencies the app can draw. The coin is the network's. A token is the one the
 * app knows: the user's own, then the one cached for the network, which brings its backend id and its icon. Failing
 * that it is built from what the transaction says about it, as a custom token: the way the app shows any token that has
 * no backend id. So a contract has one name, whatever each provider calls it.
 *
 * What a record does not say (a blank name or symbol) is replaced by the contract, so that a token can always be named.
 * It is the whole contract: a report names the asset in a cell, and a cut address is no name of anything. The decimals are never guessed: a token that nothing tells them for is not built.
 *
 * @property coin the coin of the network
 * @property knownTokens the tokens the app can name; when two of them have one contract, the first one names it
 * @property isCaseSensitive whether two spellings of a contract that differ by case are two contracts: they are for a
 * Solana mint and for an issued currency of the XRP Ledger, not for an Ethereum address
 */
internal class CurrencyResolver(
    val coin: CryptoCurrency.Coin,
    private val knownTokens: Set<CryptoCurrency.Token>,
    private val requestToken: (String) -> Unit,
    private val factory: CryptoCurrencyFactory,
    private val isCaseSensitive: Boolean = false,
) {

    /** The token a record of the transaction names: the known one, or a custom one built from the record */
    fun tokenOf(named: SdkToken): CryptoCurrency.Token = knownToken(named.contractAddress) ?: custom(named)

    /** The symbol of the known token at [contract], `null` when the app does not know it */
    fun symbolOf(contract: String): String? = knownToken(contract)?.symbol

    /**
     * The token at [contract] when the transaction itself has a record of it ([known]) or the app knows it. A
     * token that neither knows has no decimals to read an amount with: it is asked for, and `null` is the answer until
     * it arrives.
     */
    fun tokenAt(contract: String, known: List<SdkToken>): CryptoCurrency.Token? {
        val named = known.firstOrNull { it.contractAddress.isSameContract(contract) }
        if (named != null) return tokenOf(named)

        return knownToken(contract) ?: run {
            requestToken(contract)
            null
        }
    }

    /**
     * The token a record names by its address only, with the decimals the record gives (a Solana balance). It is
     * asked for when the app does not know it, as nothing else in the transaction says what it is called.
     */
    fun tokenByAddress(contract: String, decimals: Int): CryptoCurrency.Token {
        knownToken(contract)?.let { return it }
        requestToken(contract)

        return custom(SdkToken(name = "", symbol = "", contractAddress = contract, decimals = decimals))
    }

    private fun knownToken(contract: String): CryptoCurrency.Token? =
        knownTokens.firstOrNull { it.contractAddress.isSameContract(contract) }

    private fun custom(named: SdkToken): CryptoCurrency.Token {
        val symbol = named.symbol.trim().ifEmpty { named.contractAddress }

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
}