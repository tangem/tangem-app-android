package com.tangem.domain.txhistory.models

import com.tangem.domain.models.wallet.UserWalletId
import java.io.File

/** Where the loading of the history for the CSV export of a wallet stands */
sealed interface CsvHistoryLoadState {

    /** No loading has been started since the wallet appeared */
    data object NotStarted : CsvHistoryLoadState

    /**
     * The loading is running, or it was interrupted and a new start goes on from where it stopped.
     *
     * @property userWalletId the wallet whose history is being loaded
     */
    data class InProgress(val userWalletId: UserWalletId) : CsvHistoryLoadState

    /**

     *
     * @property userWalletId the wallet the report is made for
     * @property file the CSV report; it lies in the private storage of the app, so other apps get it through a
     * `FileProvider`, not as a plain file URI

     */
    data class Completed(
        val userWalletId: UserWalletId,
        val file: File,
        val completedAtMillis: Long,
    ) : CsvHistoryLoadState
}