package com.tangem.data.txhistory.csv.blockpit

import java.math.BigDecimal
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * One line of the Blockpit manual import file. A column with nothing to say is an empty string.
 *
 * @property address the address of the account the transaction is written for
 */
internal data class BlockpitRow(
    val date: String,
    val integrationName: String,
    val label: String,
    val outgoingAsset: String,
    val outgoingAmount: String,
    val incomingAsset: String,
    val incomingAmount: String,
    val feeAsset: String,
    val feeAmount: String,
    val comment: String,
    val trxId: String,
    val address: String,
)

internal object BlockpitCsv {

    val HEADER: String = listOf(
        "Date (UTC)",
        "Integration Name",
        "Label",
        "Outgoing Asset",
        "Outgoing Amount",
        "Incoming Asset",
        "Incoming Amount",
        "Fee Asset (optional)",
        "Fee Amount (optional)",
        "Comment (optional)",
        "Trx. ID (optional)",
        "Address (optional)",
    ).joinToString(separator = ",")

    const val LINE_SEPARATOR = "\n"

    private val DATE_FORMAT = DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm:ss", Locale.ROOT).withZone(ZoneOffset.UTC)
    private val FORMULA_PREFIXES = setOf('=', '+', '-', '@', '\t', '\r')
    private const val SHORT_ADDRESS_LIMIT = 12
    private const val ADDRESS_HEAD = 6
    private const val ADDRESS_TAIL = 4

    fun formatDate(timestampMillis: Long): String = DATE_FORMAT.format(Instant.ofEpochMilli(timestampMillis))

    fun formatAmount(amount: BigDecimal): String = amount.stripTrailingZeros().toPlainString()

    /** The first and the last characters of an address: enough to tell addresses apart in a comment */
    fun shortenAddress(address: String): String {
        if (address.length <= SHORT_ADDRESS_LIMIT) return address

        return "${address.take(ADDRESS_HEAD)}…${address.takeLast(ADDRESS_TAIL)}"
    }

    /**
     * An asset symbol is written by whoever made the token, so a spam token can name itself `=HYPERLINK(...)`: such a
     * cell is a formula for a spreadsheet, and the quote keeps it a text.
     */
    fun BlockpitRow.toCsvLine(): String = listOf(
        date,
        integrationName.asText(),
        label,
        outgoingAsset.asText(),
        outgoingAmount,
        incomingAsset.asText(),
        incomingAmount,
        feeAsset.asText(),
        feeAmount,
        comment,
        trxId,
        address,
    ).joinToString(separator = ",") { it.toCsvCell() }

    private fun String.asText(): String = if (isNotEmpty() && first() in FORMULA_PREFIXES) "'$this" else this

    private fun String.toCsvCell(): String {
        val shouldQuote = any { it == ',' || it == '"' || it == '\n' || it == '\r' }

        return if (shouldQuote)"\"${replace("\"", "\"\"")}\"" else this
    }
}