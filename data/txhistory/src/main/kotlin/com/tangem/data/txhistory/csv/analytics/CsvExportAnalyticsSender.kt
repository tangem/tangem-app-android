package com.tangem.data.txhistory.csv.analytics

import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.domain.txhistory.models.CsvExportSource
import javax.inject.Inject

/** Sends the events of the export that the loading knows: the buttons that started it and how it ended */
internal class CsvExportAnalyticsSender @Inject constructor(
    private val analyticsEventHandler: AnalyticsEventHandler,
) {

    /** @param networksCount how many networks the export will load the history of */
    fun sendButtonTapped(source: CsvExportSource, networksCount: Int) {
        val event = when (source) {
            CsvExportSource.Upload -> CsvExportAnalyticsEvent.ButtonUploadTransactionHistory(networksCount)
            CsvExportSource.ExportAgain -> CsvExportAnalyticsEvent.ButtonExportAgain(networksCount)
        }

        analyticsEventHandler.send(event)
    }

    /**
     * @param failedNetworks the ids of the networks whose history could not be loaded, none for a complete export
     * @param failedProviders the names of the providers that could not give it
     */
    fun sendFinished(
        source: CsvExportSource,
        networksCount: Int,
        failedNetworks: List<String>,
        failedProviders: List<String>,
        durationSeconds: Long,
    ) {
        analyticsEventHandler.send(
            CsvExportAnalyticsEvent.ExportFinished(
                source = source.toAnalytics(),
                networksCount = networksCount,
                failedNetworks = failedNetworks,
                failedProviders = failedProviders,
                durationSeconds = durationSeconds,
            ),
        )
    }

    fun sendFailed(source: CsvExportSource, durationSeconds: Long) {
        analyticsEventHandler.send(
            CsvExportAnalyticsEvent.ExportFailed(source = source.toAnalytics(), durationSeconds = durationSeconds),
        )
    }

    private fun CsvExportSource.toAnalytics(): CsvExportAnalyticsEvent.Source = when (this) {
        CsvExportSource.Upload -> CsvExportAnalyticsEvent.Source.Upload
        CsvExportSource.ExportAgain -> CsvExportAnalyticsEvent.Source.ExportAgain
    }
}