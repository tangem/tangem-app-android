package com.tangem.domain.txhistory.models

import com.tangem.domain.models.currency.CryptoCurrency

/**
 * What to read from the stored BlockBook list: the history of [address] on the network of [coin].
 *
 * @property coin the coin of the network: its network picks the chain, its decimals read the coin amounts
 * @property address the address the list was loaded for
 * @property tokens the tokens of that network the user has added. A transaction whose only record of the address is a
 * transfer of some other token (an airdrop of a made-up token, a fake of a real one) is left out; one that has a
 * record of the address of its own (it sent it, it paid the address in coin, a contract moved coin to it) stays, and so
 * does one that moved a token of the user, with all the transfers of the address it made, whatever the token
 */
data class BlockBookHistoryQuery(
    val coin: CryptoCurrency.Coin,
    val address: String,
    val tokens: Set<CryptoCurrency.Token>,
)