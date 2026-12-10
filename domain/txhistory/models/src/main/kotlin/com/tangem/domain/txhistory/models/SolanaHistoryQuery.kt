package com.tangem.domain.txhistory.models

import com.tangem.domain.models.currency.CryptoCurrency

/**
 * What to read from the stored Solana history: the history of the wallet [address] on the network of [coin]. Nothing is
 * filtered: a transaction comes whole, with the token balances of all the token accounts it names.
 *
 * @property coin the coin of the network: its network picks the chain, its decimals read the SOL amounts
 * @property address the wallet the history was loaded for
 */
data class SolanaHistoryQuery(
    val coin: CryptoCurrency.Coin,
    val address: String,
)