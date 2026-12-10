package com.tangem.domain.txhistory.models

import com.tangem.domain.models.currency.CryptoCurrency

/**
 * What to read from the stored BlockBook list: the history of [address] on the network of [coin]. Nothing is
 * filtered: BlockBook lists the transactions of an address whole, token transfers included.
 *
 * @property coin the coin of the network: its network picks the chain, its decimals read the coin amounts
 * @property address the address the list was loaded for
 */
data class BlockBookHistoryQuery(
    val coin: CryptoCurrency.Coin,
    val address: String,
)