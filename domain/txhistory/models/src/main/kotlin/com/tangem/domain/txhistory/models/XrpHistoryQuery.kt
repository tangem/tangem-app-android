package com.tangem.domain.txhistory.models

import com.tangem.domain.models.currency.CryptoCurrency

/**
 * What to read from the stored XRP Ledger history: the history of [address] on the network of [coin]. Nothing is
 * filtered: a transaction comes whole, with what it did to the objects of the account.
 *
 * @property coin the coin of the network: its network picks the chain, its decimals read the XRP amounts
 * @property address the account the history was loaded for
 */
data class XrpHistoryQuery(
    val coin: CryptoCurrency.Coin,
    val address: String,
)