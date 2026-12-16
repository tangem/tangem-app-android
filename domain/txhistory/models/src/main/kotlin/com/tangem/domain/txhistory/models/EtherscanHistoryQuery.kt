package com.tangem.domain.txhistory.models

import com.tangem.domain.models.currency.CryptoCurrency

/**
 * What to read from the stored Etherscan lists: the history of [address] on the network of [coin].
 *
 * @property coin the coin of the network: its network picks the chain, its decimals read the coin amounts
 * @property address the address the lists were loaded for
 * @property tokens the tokens of that network the user has added. A transaction that moved none of them nor of
 * [sentContracts] and has no coin record of its own is left out; of every transaction that stays, all the transfers are
 * read, whatever the token
 * @property sentContracts the contracts of the tokens the address sent itself, whether or not the user still has them
 * in the app
 */
data class EtherscanHistoryQuery(
    val coin: CryptoCurrency.Coin,
    val address: String,
    val tokens: Set<CryptoCurrency.Token>,
    val sentContracts: Set<String>,
)