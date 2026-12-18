package com.tangem.domain.txhistory.models

import com.tangem.domain.models.currency.CryptoCurrency

/**
 * What to read from the stored Solana history: the history of the wallet [address] on the network of [coin]. A
 * transaction comes whole, with the token balances of all the token accounts it names.
 *
 * @property coin the coin of the network: its network picks the chain, its decimals read the SOL amounts
 * @property address the wallet the history was loaded for
 * @property tokens the tokens of that network the user has added. A transaction that did nothing to the wallet but
 * change the amount of other tokens than these and [sentMints] (an airdrop of a made-up token) is left out; one that
 * the wallet signed or that changed its SOL balance stays
 * @property sentMints the mints of the tokens the wallet sent itself, whether or not the user still has them in the app
 */
data class SolanaHistoryQuery(
    val coin: CryptoCurrency.Coin,
    val address: String,
    val tokens: Set<CryptoCurrency.Token>,
    val sentMints: Set<String>,
)