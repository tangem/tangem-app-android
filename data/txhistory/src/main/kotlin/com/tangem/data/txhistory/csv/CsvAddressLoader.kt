package com.tangem.data.txhistory.csv

import java.io.File

/** Loads the history of one address from its provider and writes what it loaded to the report of the export */
internal interface CsvAddressLoader {

    /**
     * Loads the history, or goes on with what an earlier loading left, and returns when it is all loaded.
     *
     * @throws com.tangem.data.txhistory.retry.LoadGaveUpException when a request failed on every try; what was stored
     * stays, and a new call goes on from there
     */
    suspend fun load()

    /**
     * Appends the stored history of the address to [file], one row for each transaction that has something to report.
     *
     * @param walletName the name of the wallet the address belongs to, a part of the Integration Name of the rows
     */
    suspend fun writeBlockpitCsv(file: File, walletName: String)
}