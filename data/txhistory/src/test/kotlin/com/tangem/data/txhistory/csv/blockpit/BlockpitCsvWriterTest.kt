package com.tangem.data.txhistory.csv.blockpit

import com.google.common.truth.Truth.assertThat
import com.tangem.blockchain.common.Blockchain
import com.tangem.data.txhistory.dump.DumpFixtures
import com.tangem.data.txhistory.type.TxTypeResult
import com.tangem.data.txhistory.type.coinAmount
import com.tangem.data.txhistory.type.result
import com.tangem.data.txhistory.type.transferType
import com.tangem.domain.txhistory.models.EtherscanHistoryCursor
import com.tangem.domain.txhistory.models.EtherscanTransaction
import com.tangem.domain.txhistory.models.EtherscanTransactionsPage
import com.tangem.domain.txhistory.models.type.TxFeeType
import com.tangem.utils.coroutines.TestingCoroutineDispatcherProvider
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.math.BigDecimal

internal class BlockpitCsvWriterTest {

    private val writer = BlockpitCsvWriter(TestingCoroutineDispatcherProvider())
    private val coin = DumpFixtures.coin(Blockchain.Ethereum)
    private val detectType: suspend (EtherscanTransaction) -> TxTypeResult = { tx ->
        val fee = tx.call?.fee
        val feeType = if (fee != null) {
            TxFeeType.Network(coinAmount(coin, fee))
        } else {
            TxFeeType.None
        }

        val type = transferType(coinAmount(coin, tx.call?.value), isOutgoing = true, counterparty = tx.call?.to)

        result(type, feeType)
    }

    @TempDir
    lateinit var directory: File

    @Test
    fun `GIVEN an empty file WHEN append THEN the header goes first and the rows follow from the oldest`() = runTest {
        // Arrange
        val file = File(directory, "report.csv").apply { createNewFile() }
        val pages = mapOf(
            null to EtherscanTransactionsPage(listOf(tx("hash-a", 3_000L), tx("hash-b", 2_000L)), CURSOR),
            CURSOR to EtherscanTransactionsPage(listOf(tx("hash-c", 1_000L)), nextCursor = null),
        )

        // Act
        writer.append(file, coin, fromSeconds = null, INTEGRATION_NAME, ADDRESS, detectType) { cursor -> pages.getValue(cursor) }

        // Assert
        val text = file.readText()
        assertThat(text).startsWith(BlockpitCsv.HEADER + "\n")
        assertThat(hashesOf(text)).containsExactly("hash-c", "hash-b", "hash-a").inOrder()
    }

    @Test
    fun `GIVEN a file with a header WHEN append THEN the header is not written again and the rows are added`() =
        runTest {
            // Arrange
            val file = File(directory, "report.csv").apply { writeText(BlockpitCsv.HEADER + "\nold-row\n") }

            // Act
            writer.append(file, coin, fromSeconds = null, INTEGRATION_NAME, ADDRESS, detectType) {
                EtherscanTransactionsPage(listOf(tx("hash-a", 3_000L)), nextCursor = null)
            }

            // Assert
            val text = file.readText()
            assertThat(text).startsWith(BlockpitCsv.HEADER + "\nold-row\n")
            assertThat(text.split(BlockpitCsv.HEADER)).hasSize(2)
            assertThat(hashesOf(text)).containsExactly("hash-a")
        }

    @Test
    fun `GIVEN an address without transactions WHEN append THEN the file holds the header only`() = runTest {
        // Arrange
        val file = File(directory, "report.csv")

        // Act
        writer.append(file, coin, fromSeconds = null, INTEGRATION_NAME, ADDRESS, detectType) {
            EtherscanTransactionsPage(emptyList(), nextCursor = null)
        }

        // Assert
        assertThat(file.readText()).isEqualTo(BlockpitCsv.HEADER + "\n")
    }

    @Test
    fun `GIVEN a page with a transaction older than the period WHEN append THEN it is left out and no page follows`() =
        runTest {
            // Arrange
            val file = File(directory, "report.csv")
            val asked = mutableListOf<EtherscanHistoryCursor?>()

            // Act
            writer.append(file, coin, fromSeconds = 2_000L, INTEGRATION_NAME, ADDRESS, detectType) { cursor ->
                asked += cursor
                EtherscanTransactionsPage(
                    transactions = listOf(tx("hash-new", 3_000L), tx("hash-edge", 2_000L), tx("hash-old", 1_999L)),
                    nextCursor = CURSOR,
                )
            }

            // Assert
            assertThat(hashesOf(file.readText())).containsExactly("hash-edge", "hash-new").inOrder()
            assertThat(asked).containsExactly(null)
        }

    @Test
    fun `GIVEN a page within the period WHEN append THEN the next page is asked`() = runTest {
        // Arrange
        val file = File(directory, "report.csv")
        val asked = mutableListOf<EtherscanHistoryCursor?>()

        // Act
        writer.append(file, coin, fromSeconds = 2_000L, INTEGRATION_NAME, ADDRESS, detectType) { cursor ->
            asked += cursor
            if (cursor == null) {
                EtherscanTransactionsPage(listOf(tx("hash-new", 3_000L)), nextCursor = CURSOR)
            } else {
                EtherscanTransactionsPage(emptyList(), nextCursor = null)
            }
        }

        // Assert
        assertThat(asked).containsExactly(null, CURSOR).inOrder()
    }

    @Test
    fun `GIVEN a transaction with nothing to report WHEN append THEN it gets no row`() = runTest {
        // Arrange
        val file = File(directory, "report.csv")
        val received = tx("hash-zero", 3_000L).let { sent ->
            sent.copy(call = sent.call!!.copy(value = BigDecimal.ZERO, isOutgoing = false, fee = null))
        }

        // Act
        writer.append(file, coin, fromSeconds = null, INTEGRATION_NAME, ADDRESS, detectType) {
            EtherscanTransactionsPage(listOf(received, tx("hash-sent", 2_000L)), nextCursor = null)
        }

        // Assert
        assertThat(hashesOf(file.readText())).containsExactly("hash-sent")
    }

    @Test
    fun `GIVEN rows of any provider WHEN appendRows THEN the pages are read to the end and written oldest first`() =
        runTest {
            // Arrange
            val file = File(directory, "report.csv")
            val pages = mapOf<Int?, BlockpitPage<Pair<String, Long>, Int>>(
                null to BlockpitPage(listOf("hash-a" to 3_000L, "hash-skipped" to 2_500L), nextCursor = 1),
                1 to BlockpitPage(listOf("hash-b" to 2_000L), nextCursor = null),
            )

            // Act
            writer.appendRows<Pair<String, Long>, Int>(
                file = file,
                fromSeconds = null,
                timestampMillisOf = { it.second * 1_000L },
                toRows = { (hash, _) -> if (hash == "hash-skipped") emptyList() else listOf(row(hash)) },
            ) { cursor -> pages.getValue(cursor) }

            // Assert
            val text = file.readText()
            assertThat(text).startsWith(BlockpitCsv.HEADER + "\n")
            assertThat(hashesOf(text)).containsExactly("hash-b", "hash-a").inOrder()
        }

    @Test
    fun `GIVEN a transaction with two rows WHEN appendRows THEN both are written one after the other`() = runTest {
        // Arrange
        val file = File(directory, "report.csv")
        val pages = mapOf<Int?, BlockpitPage<Pair<String, Long>, Int>>(
            null to BlockpitPage(listOf("hash-a" to 3_000L, "hash-b" to 2_000L), nextCursor = null),
        )

        // Act
        writer.appendRows<Pair<String, Long>, Int>(
            file = file,
            fromSeconds = null,
            timestampMillisOf = { it.second * 1_000L },
            toRows = { (hash, _) -> if (hash == "hash-a") listOf(row(hash), row(hash)) else listOf(row(hash)) },
        ) { cursor -> pages.getValue(cursor) }

        // Assert
        assertThat(hashesOf(file.readText())).containsExactly("hash-b", "hash-a", "hash-a").inOrder()
    }

    @Test
    fun `GIVEN two rows of one transaction WHEN appendRows THEN they keep their order while the transactions turn`() =
        runTest {
            // Arrange
            val file = File(directory, "report.csv")
            val pages = mapOf<Int?, BlockpitPage<Pair<String, Long>, Int>>(
                null to BlockpitPage(listOf("hash-a" to 3_000L, "hash-b" to 2_000L), nextCursor = null),
            )

            // Act
            writer.appendRows<Pair<String, Long>, Int>(
                file = file,
                fromSeconds = null,
                timestampMillisOf = { it.second * 1_000L },
                toRows = { (hash, _) -> listOf(row(hash, comment = "main"), row(hash, comment = "second")) },
            ) { cursor -> pages.getValue(cursor) }

            // Assert
            val order = Regex("(main|second),(hash-\\w+)").findAll(file.readText()).map { it.value }.toList()
            assertThat(order).containsExactly("main,hash-b", "second,hash-b", "main,hash-a", "second,hash-a").inOrder()
        }

    @Test
    fun `GIVEN two addresses WHEN append for each THEN one header and each address from its oldest row`() = runTest {
        // Arrange
        val file = File(directory, "report.csv")

        // Act
        writer.append(file, coin, fromSeconds = null, INTEGRATION_NAME, ADDRESS, detectType) {
            EtherscanTransactionsPage(listOf(tx("hash-a", 3_000L), tx("hash-b", 2_000L)), nextCursor = null)
        }
        writer.append(file, coin, fromSeconds = null, INTEGRATION_NAME, ADDRESS, detectType) {
            EtherscanTransactionsPage(listOf(tx("hash-c", 3_500L), tx("hash-d", 1_000L)), nextCursor = null)
        }

        // Assert
        val text = file.readText()
        assertThat(text.split(BlockpitCsv.HEADER)).hasSize(2)
        assertThat(hashesOf(text)).containsExactly("hash-b", "hash-a", "hash-d", "hash-c").inOrder()
        assertThat(directory.list()!!.toList()).containsExactly("report.csv")
    }

    @Test
    fun `GIVEN a page that cannot be read WHEN append THEN the file is not touched and no staging file is left`() =
        runTest {
            // Arrange
            val file = File(directory, "report.csv").apply { writeText(BlockpitCsv.HEADER + "\nold-row\n") }

            // Act
            val failure = runCatching {
                writer.append(file, coin, fromSeconds = null, INTEGRATION_NAME, ADDRESS, detectType) { cursor ->
                    if (cursor == null) {
                        EtherscanTransactionsPage(listOf(tx("hash-a", 3_000L)), nextCursor = CURSOR)
                    } else {
                        error("no more pages")
                    }
                }
            }.exceptionOrNull()

            // Assert
            assertThat(failure).hasMessageThat().isEqualTo("no more pages")
            assertThat(file.readText()).isEqualTo(BlockpitCsv.HEADER + "\nold-row\n")
            assertThat(directory.list()!!.toList()).containsExactly("report.csv")
        }

    @Test
    fun `GIVEN a period WHEN appendRows THEN the page that holds an older transaction is the last and keeps only newer ones`() =
        runTest {
            // Arrange
            val file = File(directory, "report.csv")
            val pages = mapOf<Int?, BlockpitPage<Pair<String, Long>, Int>>(
                null to BlockpitPage(listOf("hash-a" to 3_000L, "hash-old" to 1_000L), nextCursor = 1),
                1 to BlockpitPage(listOf("hash-never" to 500L), nextCursor = null),
            )

            // Act
            writer.appendRows<Pair<String, Long>, Int>(
                file = file,
                fromSeconds = 2_000L,
                timestampMillisOf = { it.second * 1_000L },
                toRows = { (hash, _) -> listOf(row(hash)) },
            ) { cursor -> pages.getValue(cursor) }

            // Assert
            assertThat(hashesOf(file.readText())).containsExactly("hash-a")
        }

    @Test
    fun `GIVEN a transaction of unknown time WHEN appendRows THEN it gets no row and the older pages are still read`() =
        runTest {
            // Arrange
            val file = File(directory, "report.csv")
            val pages = mapOf<Int?, BlockpitPage<Pair<String, Long?>, Int>>(
                null to BlockpitPage(listOf("hash-a" to 3_000L, "hash-unknown" to null), nextCursor = 1),
                1 to BlockpitPage(listOf("hash-b" to 2_500L, "hash-old" to 1_000L), nextCursor = 2),
                2 to BlockpitPage(listOf("hash-never" to 500L), nextCursor = null),
            )

            // Act
            writer.appendRows<Pair<String, Long?>, Int>(
                file = file,
                fromSeconds = 2_000L,
                timestampMillisOf = { it.second?.times(1_000L) },
                toRows = { (hash, _) -> listOf(row(hash)) },
            ) { cursor -> pages.getValue(cursor) }

            // Assert
            assertThat(hashesOf(file.readText())).containsExactly("hash-b", "hash-a").inOrder()
        }

    private fun row(hash: String, comment: String = "") = BlockpitRow(
        date = "01.01.2026 00:00:00",
        integrationName = INTEGRATION_NAME,
        label = "",
        outgoingAsset = "",
        outgoingAmount = "",
        incomingAsset = "",
        incomingAmount = "",
        feeAsset = "",
        feeAmount = "",
        comment = comment,
        trxId = hash,
        address = ADDRESS,
    )

    private fun hashesOf(text: String): List<String> = Regex("hash-\\w+").findAll(text).map { it.value }.toList()

    private fun tx(hash: String, timestampSeconds: Long) = EtherscanTransaction(
        hash = hash,
        blockNumber = timestampSeconds,
        timestampMillis = timestampSeconds * 1_000L,
        call = EtherscanTransaction.Call(
            from = "0x4cd2b9a4197dd56e8bde666691a18b2bfa9d3c74",
            to = "0x1111111111111111111111111111111111111111",
            value = BigDecimal.ONE,
            isOutgoing = true,
            status = com.tangem.domain.models.network.TxInfo.TransactionStatus.Confirmed,
            fee = BigDecimal("0.001"),
            methodId = null,
            functionName = null,
            callData = null,
        ),
        internalTransfers = emptyList(),
        tokenTransfers = emptyList(),
    )

    private companion object {
        const val INTEGRATION_NAME = "My wallet / Main account / Ethereum"
        const val ADDRESS = "0x4cd2b9a4197dd56e8bde666691a18b2bfa9d3c74"
        val CURSOR = EtherscanHistoryCursor(toBlock = 500L)
    }
}