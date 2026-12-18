package com.tangem.data.txhistory.csv.blockpit

import com.tangem.data.txhistory.type.toComparableContract
import com.tangem.domain.models.currency.CryptoCurrency

/**
 * Tells whether a contract is of a token the history of an address was read for: one the user has added, or one the
 * address sent itself. For the Ethereum networks and Tron, where the case of a contract does not matter.
 */
internal fun walletTokensOf(tokens: Set<CryptoCurrency.Token>, sentContracts: Set<String>): (String) -> Boolean {
    val contracts = (tokens.map(CryptoCurrency.Token::contractAddress) + sentContracts)
        .mapTo(hashSetOf(), String::toComparableContract)

    return { contract -> contract.toComparableContract() in contracts }
}