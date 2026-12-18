package com.tangem.data.txhistory.csv.blockpit

import com.tangem.data.txhistory.csv.blockpit.BlockpitCsv.toCsvLine
import com.tangem.data.txhistory.type.TxTypeResult
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.txhistory.models.EtherscanHistoryCursor
import com.tangem.domain.txhistory.models.EtherscanTransaction
import com.tangem.domain.txhistory.models.EtherscanTransactionsPage
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import javax.inject.Inject

/**
 * One page of the stored history of an address, newest first, and where the next one starts.
 *
 * @param T a transaction as its provider's model has it
 * @param C where a page starts, as the provider's storage says it
 */
internal data class BlockpitPage<T, C>(
    val transactions: List<T>,
    val nextCursor: C?,
)

/**
 * Appends the transactions of one address to a Blockpit file, the oldest first: Blockpit takes a file from its oldest
 * row on, and skips what is not newer than the latest transaction it already has. The history is read from the newest
 * page back, so the rows of the address wait in a temporary file and go to the file in reverse, the rows of one
 * transaction in their own order. The header goes in first when the file is empty, so several addresses can share a
 * file.
 */
internal class BlockpitCsvWriter @Inject constructor(
    private val dispatchers: CoroutineDispatcherProvider,
) {

    /**
     * @param fromSeconds the start of the period: a page that holds an older transaction is the last one, and its
     * older transactions are left out; `null` for the whole history
     * @param integrationName the Integration Name column of every row
     * @param address the address the transactions belong to, the Address column of every row
     * @param detectType names what a transaction did and how it was paid for
     * @param symbolOf what the app calls the token at a contract, `null` leaves it to the record of the transaction
     * @param isWalletToken whether a contract is of a token of the wallet
     * @param readPage one page of the stored history, starting at the cursor
     */
    @Suppress("LongParameterList")
    suspend fun append(
        file: File,
        coin: CryptoCurrency.Coin,
        fromSeconds: Long?,
        integrationName: String,
        address: String,
        detectType: suspend (EtherscanTransaction) -> TxTypeResult,
        symbolOf: (contract: String) -> String? = { null },
        isWalletToken: (contract: String) -> Boolean = { true },
        readPage: suspend (cursor: EtherscanHistoryCursor?) -> EtherscanTransactionsPage,
    ) {
        val converter = BlockpitRowConverter(
            coin = coin,
            integrationName = integrationName,
            address = address,
            isWalletToken = isWalletToken,
        )

        appendRows(
            file = file,
            fromSeconds = fromSeconds,
            timestampMillisOf = EtherscanTransaction::timestampMillis,
            toRows = { tx ->
                val (type, feeType) = detectType(tx)
                converter.convert(tx = tx, type = type, feeType = feeType, symbolOf = symbolOf)
            },
        ) { cursor: EtherscanHistoryCursor? ->
            val page = readPage(cursor)
            BlockpitPage(transactions = page.transactions, nextCursor = page.nextCursor)
        }
    }

    /**
     * The same for any provider: it reads the pages, turns each transaction into its row and writes the rows.
     *
     * @param timestampMillisOf the time of a transaction, `null` when the provider did not give it: such a transaction
     * has no date for a row, so it is left out, and it does not tell that the period is over
     * @param toRows the rows of a transaction: none when it has nothing to report, several when it moved several assets
     * or a withdrawal from yield came with it
     * @param readPage one page of the stored history, starting at the cursor
     */
    suspend fun <T, C> appendRows(
        file: File,
        fromSeconds: Long?,
        timestampMillisOf: (T) -> Long?,
        toRows: suspend (T) -> List<BlockpitRow>,
        readPage: suspend (cursor: C?) -> BlockpitPage<T, C>,
    ) {
        val fromMillis = fromSeconds?.let { it * MILLIS_IN_SECOND }

        withContext(dispatchers.io) {
            val staging = File.createTempFile(STAGING_PREFIX, STAGING_SUFFIX, file.absoluteFile.parentFile)

            try {
                val sizes = stageNewestFirst(
                    staging = staging,
                    fromMillis = fromMillis,
                    timestampMillisOf = timestampMillisOf,
                    toRows = toRows,
                    readPage = readPage,
                )

                appendOldestFirst(file, staging, sizes)
            } finally {
                staging.delete()
            }
        }
    }

    /** Writes the rows of every transaction in the order they are read, and returns how many bytes each one took */
    private suspend fun <T, C> stageNewestFirst(
        staging: File,
        fromMillis: Long?,
        timestampMillisOf: (T) -> Long?,
        toRows: suspend (T) -> List<BlockpitRow>,
        readPage: suspend (cursor: C?) -> BlockpitPage<T, C>,
    ): List<Int> {
        val sizes = mutableListOf<Int>()

        FileOutputStream(staging).buffered().use { out ->
            var cursor: C? = null
            do {
                val page = readPage(cursor)
                val dated = page.transactions.mapNotNull { tx ->
                    timestampMillisOf(tx)?.let { timestamp -> tx to timestamp }
                }
                val inPeriod = dated.filter { (_, timestamp) -> fromMillis == null || timestamp >= fromMillis }

                inPeriod.forEach { (tx, _) ->
                    val rows = toRows(tx).joinToString(separator = "") { it.toCsvLine() + BlockpitCsv.LINE_SEPARATOR }
                    val bytes = rows.toByteArray(Charsets.UTF_8)

                    if (bytes.isNotEmpty()) {
                        out.write(bytes)
                        sizes += bytes.size
                    }
                }
                cursor = if (inPeriod.size < dated.size) null else page.nextCursor
            } while (cursor != null)
        }

        return sizes
    }

    /** Copies the transactions of the staging file to the end of the file from the last one to the first */
    private fun appendOldestFirst(file: File, staging: File, sizes: List<Int>) {
        val isEmpty = !file.exists() || file.length() == 0L

        FileOutputStream(file, true).buffered().use { out ->
            if (isEmpty) out.write((BlockpitCsv.HEADER + BlockpitCsv.LINE_SEPARATOR).toByteArray(Charsets.UTF_8))

            RandomAccessFile(staging, "r").use { source ->
                var end = source.length()

                for (size in sizes.asReversed()) {
                    val bytes = ByteArray(size)

                    source.seek(end - size)
                    source.readFully(bytes)
                    out.write(bytes)
                    end -= size
                }
            }
        }
    }

    private companion object {
        const val MILLIS_IN_SECOND = 1_000L
        const val STAGING_PREFIX = "blockpit-rows"
        const val STAGING_SUFFIX = ".part"
    }
}