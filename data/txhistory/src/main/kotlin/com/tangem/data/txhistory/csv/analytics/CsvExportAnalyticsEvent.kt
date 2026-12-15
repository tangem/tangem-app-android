package com.tangem.data.txhistory.csv.analytics

import com.tangem.core.analytics.models.AnalyticsEvent

private const val WALLET_SETTINGS_CATEGORY = "Settings / Wallet Settings"
private const val TRANSACTION_HISTORY_CATEGORY = "Transaction History"
private const val NETWORKS_COUNT = "Networks Count"
private const val SOURCE = "Source"
private const val RESULT = "Result"
private const val FAILED_NETWORKS = "Failed Networks"
private const val FAILED_PROVIDERS = "Failed Providers"
private const val DURATION = "Duration"

/** The events of the export of the transaction history to a CSV file that the loading sends, see the sender */
internal sealed class CsvExportAnalyticsEvent(
    category: String,
    event: String,
    params: Map<String, String> = emptyMap(),
) : AnalyticsEvent(category, event, params) {

    /** The tap on the button that starts the export of a wallet that was not exported yet */
    class ButtonUploadTransactionHistory(networksCount: Int) : CsvExportAnalyticsEvent(
        category = WALLET_SETTINGS_CATEGORY,
        event = "Button - Upload Transaction History",
        params = mapOf(NETWORKS_COUNT to networksCount.toString()),
    )

    /** The tap on the button that starts another export of the wallet, after a finished or a failed one */
    class ButtonExportAgain(networksCount: Int) : CsvExportAnalyticsEvent(
        category = WALLET_SETTINGS_CATEGORY,
        event = "Button - Export Again",
        params = mapOf(NETWORKS_COUNT to networksCount.toString()),
    )

    /**
     * The file is made. The export is partial when some network could not be loaded: [failedNetworks] and
     * [failedProviders] name them, and they are left out of an export that succeeded.
     */
    class ExportFinished(
        source: Source,
        networksCount: Int,
        failedNetworks: List<String>,
        failedProviders: List<String>,
        durationSeconds: Long,
    ) : CsvExportAnalyticsEvent(
        category = TRANSACTION_HISTORY_CATEGORY,
        event = "Export Finished",
        params = buildMap {
            put(SOURCE, source.title)
            put(RESULT, if (failedNetworks.isEmpty()) "Success" else "Partial")
            put(NETWORKS_COUNT, networksCount.toString())
            if (failedNetworks.isNotEmpty()) put(FAILED_NETWORKS, failedNetworks.joinToString(separator = ","))
            if (failedProviders.isNotEmpty()) put(FAILED_PROVIDERS, failedProviders.joinToString(separator = ","))
            put(DURATION, durationSeconds.toString())
        },
    )

    /** Nothing could be loaded, not even a part of it */
    class ExportFailed(source: Source, durationSeconds: Long) : CsvExportAnalyticsEvent(
        category = TRANSACTION_HISTORY_CATEGORY,
        event = "Export Failed",
        params = mapOf(SOURCE to source.title, DURATION to durationSeconds.toString()),
    )

    /** Which button started the export, by the name the analytics gives it */
    enum class Source(val title: String) {
        Upload("Upload"),
        ExportAgain("Export Again"),
    }
}