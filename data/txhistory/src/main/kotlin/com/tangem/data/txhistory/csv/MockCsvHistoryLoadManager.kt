package com.tangem.data.txhistory.csv

import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.txhistory.csv.CsvHistoryLoadManager
import com.tangem.domain.txhistory.models.CsvHistoryLoadState
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import com.tangem.utils.time.CurrentTimeProvider
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject

/**
 * Stands in for the real loading of the history until it is merged: it is in progress for a few seconds and then
 * reports a file with no transactions in it. Replace its binding with the real manager.
 */
internal class MockCsvHistoryLoadManager @Inject constructor(
    private val currentTimeProvider: CurrentTimeProvider,
    private val dispatchers: CoroutineDispatcherProvider,
) : CsvHistoryLoadManager {

    override val state: Flow<CsvHistoryLoadState>
        field = MutableStateFlow<CsvHistoryLoadState>(CsvHistoryLoadState.NotStarted)

    override suspend fun start(userWalletId: UserWalletId) {
        if (state.value is CsvHistoryLoadState.InProgress) return

        state.value = CsvHistoryLoadState.InProgress(userWalletId)
        delay(LOADING_MILLIS)

        val file = withContext(dispatchers.io) { createReport() }
        state.value = CsvHistoryLoadState.Completed(
            userWalletId = userWalletId,
            file = file,
            completedAtMillis = currentTimeProvider.nowMillis(),
        )
    }

    private fun createReport(): File = File.createTempFile(REPORT_PREFIX, REPORT_SUFFIX).apply {
        writeText(REPORT_CONTENT)
    }

    private companion object {
        const val LOADING_MILLIS = 3_000L
        const val REPORT_PREFIX = "transaction_history_"
        const val REPORT_SUFFIX = ".csv"
        const val REPORT_CONTENT = "Mock transaction history export\n"
    }
}