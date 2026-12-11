package com.tangem.domain.txhistory.models

import com.tangem.domain.models.account.AccountName
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.network.Network
import com.tangem.domain.models.wallet.UserWalletId
import kotlinx.serialization.Serializable

/**
 * What a wallet held when an export started: its networks, and in each of them the coin and the tokens the user had
 * added. It is kept apart from the wallet, so the export can go on with it after a network or a token is deleted.
 *

 */
@Serializable
data class TxHistoryDump(
    val userWalletId: UserWalletId,
    val createdAtMillis: Long,
    val networks: List<DumpedNetwork>,
)

/**
 * One network of the wallet. The derivation path is a part of the network and every account derives its own, so a
 * network belongs to one account and [addresses] holds one entry; the loading relies on that, as it loads every address
 * of the network for every entry. The coin and the tokens sit in [addresses], not here.
 *
 * @property network the network the entries belong to
 * @property addresses what the account that has the network held in it; never empty
 */
@Serializable
data class DumpedNetwork(
    val network: Network,
    val addresses: List<DumpedAddress>,
)

/**
 * What one account had in a network at the time of the dump.
 *
 * @property coin the coin of the network of that account
 * @property tokens the tokens added in that account in the network, without the coin; the account's own, none of
 * another account's
 */
@Serializable
data class DumpedAddress(
    val accountName: AccountName,
    val network: Network,
    val coin: CryptoCurrency.Coin,
    val tokens: List<CryptoCurrency.Token>,
)