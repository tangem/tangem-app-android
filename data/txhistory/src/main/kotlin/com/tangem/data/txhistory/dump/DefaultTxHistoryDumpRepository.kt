package com.tangem.data.txhistory.dump

import com.tangem.domain.account.models.AccountList
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.txhistory.models.TxHistoryDump
import javax.inject.Inject

/**
 * Takes a dump of a whole wallet when an export starts and keeps it, one per wallet. The dump holds its own copy of
 * the networks and the tokens, so it stays readable when they are no longer in the wallet, or the wallet is gone.
 */
internal class DefaultTxHistoryDumpRepository @Inject constructor(
    private val taker: TxHistoryDumpTaker,
    private val store: TxHistoryDumpStore,
) {

    /**
     * Dumps the networks, the coins and the tokens of every personal account of the wallet and stores the dump in place
     * of the previous one. A joint account is left out: its address is a Safe contract the wallet does not know.
     */
    suspend fun takeDump(accountList: AccountList): TxHistoryDump {
        val dump = taker.take(accountList)

        store.store(accountList.userWalletId, dump)
        return dump
    }

    /** The stored dump; `null` when there is none, or when it can no longer be decoded */
    suspend fun getDump(userWalletId: UserWalletId): TxHistoryDump? = store.get(userWalletId)

    suspend fun clearDump(userWalletId: UserWalletId) {
        store.remove(userWalletId)
    }
}