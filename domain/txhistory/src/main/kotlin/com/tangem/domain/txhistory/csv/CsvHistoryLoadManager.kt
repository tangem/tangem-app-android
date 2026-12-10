package com.tangem.domain.txhistory.csv

import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.txhistory.models.CsvHistoryLoadState
import kotlinx.coroutines.flow.Flow

/**
 * Loads the history of a wallet that the CSV export is made from, one wallet at a time.
 */
interface CsvHistoryLoadManager {

    /** Where the loading stands. The completed state carries the report file */
    val state: Flow<CsvHistoryLoadState>

    /**
     * Loads the history of the wallet and returns when all of it is loaded. Returns at once when a loading is running
     * already. When the previous loading was completed, what it loaded is cleared and the loading begins anew.
     *
     * It runs in the scope of the caller: cancelling the caller interrupts the loading, and the next call goes on
     * from where it stopped.
     */
    suspend fun start(userWalletId: UserWalletId)
}