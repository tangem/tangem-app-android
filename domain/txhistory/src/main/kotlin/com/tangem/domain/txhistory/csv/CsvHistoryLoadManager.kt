package com.tangem.domain.txhistory.csv

import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.txhistory.models.CsvExportSource
import com.tangem.domain.txhistory.models.CsvHistoryLoadState
import kotlinx.coroutines.flow.Flow

/**
 * Loads the history of a wallet that the CSV export is made from, one wallet at a time.
 *
 * The loading belongs to the manager, not to whoever started it: it runs in the scope of the app and only while the
 * app is on the screen. When the app goes to the background the loading stops, and when it comes back it goes on from
 * where it stopped. When the app was closed or killed, [resumeIfInterrupted] goes on with it.
 */
interface CsvHistoryLoadManager {

    /**
     * Where the loading stands. The completed state carries the report file. The state is kept when the app is closed or
     * killed, and a completed one is dropped when its report file is gone
     */
    val state: Flow<CsvHistoryLoadState>

    /**
     * Starts loading the history of the wallet and returns at once; [state] tells how it goes. Does nothing when a
     * loading is running already. When the previous loading was completed, what it loaded is cleared and the loading
     * begins anew; after one that failed or was interrupted it goes on from where it stopped.
     *
     * @param source which button started it
     */
    fun start(userWalletId: UserWalletId, source: CsvExportSource)

    /**
     * Goes on with the loading that was left unfinished when the app was closed or killed: the wallet is the one the
     * manager stored, so it needs no argument. It is for the moment the main screen opens. Does nothing when no loading
     * was left, when one is running already, or when the export is off.
     */
    fun resumeIfInterrupted()
}