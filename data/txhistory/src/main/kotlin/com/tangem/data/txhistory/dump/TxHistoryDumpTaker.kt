package com.tangem.data.txhistory.dump

import com.tangem.blockchainsdk.utils.ExcludedBlockchains
import com.tangem.data.common.currency.CryptoCurrencyFactory
import com.tangem.domain.account.models.AccountList
import com.tangem.domain.models.account.Account
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.txhistory.models.DumpedAddress
import com.tangem.domain.txhistory.models.DumpedNetwork
import com.tangem.domain.txhistory.models.TxHistoryDump
import com.tangem.utils.time.CurrentTimeProvider
import javax.inject.Inject

/**
 * Reads what a whole wallet holds right now, account by account: for every network of an account, the coin and the
 * tokens of that same account. Nothing is stored here.
 */
internal class TxHistoryDumpTaker @Inject constructor(
    private val currentTimeProvider: CurrentTimeProvider,
    excludedBlockchains: ExcludedBlockchains,
) {

    private val cryptoCurrencyFactory = CryptoCurrencyFactory(excludedBlockchains)

    fun take(accountList: AccountList): TxHistoryDump {
        val addresses = accountList.accounts
            .filterIsInstance<Account.Personal>()
            .flatMap { account -> dumpAccount(account) }

        return TxHistoryDump(
            userWalletId = accountList.userWalletId,
            createdAtMillis = currentTimeProvider.nowMillis(),
            networks = addresses
                .groupBy { it.coin.network }
                .map { (network, networkAddresses) -> DumpedNetwork(network = network, addresses = networkAddresses) },
        )
    }

    private fun dumpAccount(account: Account.Personal): List<DumpedAddress> {
        return account.cryptoCurrencies.groupBy(CryptoCurrency::network).map { (network, currencies) ->
            DumpedAddress(
                accountName = account.accountName,
                network = network,
                coin = currencies.filterIsInstance<CryptoCurrency.Coin>().firstOrNull()
                    ?: cryptoCurrencyFactory.createCoin(network),
                tokens = currencies.filterIsInstance<CryptoCurrency.Token>().distinctBy(CryptoCurrency::id),
            )
        }
    }
}