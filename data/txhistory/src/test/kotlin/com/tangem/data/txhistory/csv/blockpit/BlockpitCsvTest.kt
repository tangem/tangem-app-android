package com.tangem.data.txhistory.csv.blockpit

import com.google.common.truth.Truth.assertThat
import com.tangem.data.txhistory.csv.blockpit.BlockpitCsv.toCsvLine
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import java.math.BigDecimal

internal class BlockpitCsvTest {

    @Test
    fun `GIVEN the template WHEN header requested THEN columns are named as in the Blockpit template`() {
        // Assert
        assertThat(BlockpitCsv.HEADER).isEqualTo(
            "Date (UTC),Integration Name,Label,Outgoing Asset,Outgoing Amount,Incoming Asset,Incoming Amount," +
                "Fee Asset (optional),Fee Amount (optional),Comment (optional),Trx. ID (optional),Address (optional)",
        )
    }

    @Test
    fun `GIVEN a timestamp WHEN formatDate THEN it is the UTC date of the template`() {
        // Act
        val actual = BlockpitCsv.formatDate(timestampMillis = 1_622_622_632_000L)

        // Assert
        assertThat(actual).isEqualTo("02.06.2021 08:30:32")
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class FormatAmount {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN an amount WHEN formatAmount THEN it is plain without trailing zeros`(model: AmountModel) {
            // Act
            val actual = BlockpitCsv.formatAmount(BigDecimal(model.amount))

            // Assert
            assertThat(actual).isEqualTo(model.expected)
        }

        private fun provideTestModels() = listOf(
            AmountModel(amount = "1E-8", expected = "0.00000001"),
            AmountModel(amount = "1E+2", expected = "100"),
            AmountModel(amount = "100.000", expected = "100"),
            AmountModel(amount = "0.500000000000000000", expected = "0.5"),
            AmountModel(amount = "0", expected = "0"),
        )
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class ToCsvLine {

        @Test
        fun `GIVEN a row of plain cells WHEN toCsvLine THEN cells are joined with commas`() {
            // Arrange
            val row = row(outgoingAsset = "ETH", outgoingAmount = "0.5", comment = "1. call: present")

            // Act
            val actual = row.toCsvLine()

            // Assert
            assertThat(actual).isEqualTo("02.06.2021 08:30:32,Tangem,,ETH,0.5,,,,,1. call: present,0xhash,0xaddress")
        }

        @Test
        fun `GIVEN a comment with line breaks and quotes WHEN toCsvLine THEN it is one quoted cell`() {
            // Arrange
            val row = row(comment = "1. one, two\n2. \"three\"")

            // Act
            val actual = row.toCsvLine()

            // Assert
            assertThat(actual).isEqualTo("02.06.2021 08:30:32,Tangem,,,,,,,,\"1. one, two\n2. \"\"three\"\"\",0xhash,0xaddress")
        }

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN a token symbol WHEN toCsvLine THEN a formula is kept a text`(model: SymbolModel) {
            // Arrange
            val row = row(incomingAsset = model.symbol)

            // Act
            val actual = row.toCsvLine()

            // Assert
            assertThat(actual).isEqualTo("02.06.2021 08:30:32,Tangem,,,,${model.expected},,,,,0xhash,0xaddress")
        }

        private fun provideTestModels() = listOf(
            SymbolModel(symbol = "USDC", expected = "USDC"),
            SymbolModel(symbol = "=HYPERLINK", expected = "'=HYPERLINK"),
            SymbolModel(symbol = "+1", expected = "'+1"),
            SymbolModel(symbol = "-x", expected = "'-x"),
            SymbolModel(symbol = "@a", expected = "'@a"),
        )
    }

    private fun row(
        outgoingAsset: String = "",
        outgoingAmount: String = "",
        incomingAsset: String = "",
        comment: String = "",
    ) = BlockpitRow(
        date = "02.06.2021 08:30:32",
        integrationName = "Tangem",
        label = "",
        outgoingAsset = outgoingAsset,
        outgoingAmount = outgoingAmount,
        incomingAsset = incomingAsset,
        incomingAmount = "",
        feeAsset = "",
        feeAmount = "",
        comment = comment,
        trxId = "0xhash",
        address = "0xaddress",
    )

    data class AmountModel(val amount: String, val expected: String)

    data class SymbolModel(val symbol: String, val expected: String)
}