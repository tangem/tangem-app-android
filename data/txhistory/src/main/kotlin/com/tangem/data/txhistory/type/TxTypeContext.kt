package com.tangem.data.txhistory.type

import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.wallet.UserWalletId
import kotlinx.coroutines.CoroutineScope

/**
 * What a detector needs to know about the account its transactions were loaded for: one detector serves one account
 * on one network.
 *
 * @property address the address the transactions were loaded for, the Safe when the account is a joint one
 * @property coin coin of the network: it names the coin amounts and tells a joint account
 * @property userWalletId wallet the account belongs to: the yield module and the token cache are the wallet's
 * @property tokens the tokens the user has in the account on the network: what the app calls them goes before anything
 * else that names the same contract
 */
internal data class TxTypeContext(
    val address: String,
    val coin: CryptoCurrency.Coin,
    val userWalletId: UserWalletId,
    val scope: CoroutineScope,
    val tokens: List<CryptoCurrency.Token> = emptyList(),
)