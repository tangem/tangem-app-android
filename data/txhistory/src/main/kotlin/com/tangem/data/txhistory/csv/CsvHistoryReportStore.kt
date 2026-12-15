package com.tangem.data.txhistory.csv

import android.content.Context
import com.tangem.data.txhistory.csv.blockpit.BlockpitCsv
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale
import javax.inject.Inject

/**
 * Keeps the CSV reports in a folder of their own in the private files of the app, not in its cache: the system clears
 * the cache by itself, and a report that vanished would leave the stored state saying the export is completed. The
 * folder is shared through the `FileProvider` of the app (`provider_paths.xml`), so a report can be handed to other apps
 * as it is. A report is removed with the export that made it.
 *
 * The files are written on the calling thread, so call it off the main one.
 */
internal class CsvHistoryReportStore @Inject constructor(
    @ApplicationContext private val applicationContext: Context,
) {

    private val reportsDir get() = File(applicationContext.filesDir, REPORTS_DIR_NAME)

    /**
     * Creates a report that holds the header of the Blockpit file and no rows, so a report of a wallet with nothing to
     * export is a file Blockpit reads, not an empty one. It is named after the wallet and the moment its history was
     * dumped: `<wallet name>_<UTC date and time>.csv`. A report that has the same name is replaced.
     */
    fun create(walletName: String, createdAtMillis: Long): File {
        reportsDir.mkdirs()

        return File(reportsDir, fileName(walletName, createdAtMillis)).apply {
            writeText(BlockpitCsv.HEADER + BlockpitCsv.LINE_SEPARATOR)
        }
    }

    /** Deletes every report, so the next loading starts from a new empty one. No reports is no error. */
    fun clear() {
        reportsDir.deleteRecursively()
    }

    private fun fileName(walletName: String, createdAtMillis: Long): String {
        val name = walletName
            .replace(FORBIDDEN_NAME_CHARS, "_")
            .take(MAX_NAME_LENGTH)
            .trim()
            .ifBlank { FALLBACK_NAME }

        return "${name}_${DATE_FORMATTER.format(Instant.ofEpochMilli(createdAtMillis))}.csv"
    }

    private companion object {
        const val REPORTS_DIR_NAME = "csv_history_reports"
        const val FALLBACK_NAME = "wallet"
        const val MAX_NAME_LENGTH = 64

        val FORBIDDEN_NAME_CHARS = Regex("""[\\/:*?"<>|\p{Cntrl}]""")
        val DATE_FORMATTER: DateTimeFormatter = DateTimeFormatter
            .ofPattern("yyyy-MM-dd_HH-mm-ss", Locale.ROOT)
            .withZone(ZoneOffset.UTC)
    }
}