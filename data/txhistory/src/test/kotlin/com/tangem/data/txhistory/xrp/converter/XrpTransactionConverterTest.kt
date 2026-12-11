package com.tangem.data.txhistory.xrp.converter

import com.google.common.truth.Truth.assertThat
import com.tangem.blockchain.transactionhistory.blockchains.xrp.XrpAffectedNode
import com.tangem.data.txhistory.xrp.XrpFixtures
import com.tangem.data.txhistory.xrp.XrpFixtures.ISSUER
import com.tangem.data.txhistory.xrp.XrpFixtures.OTHER
import com.tangem.data.txhistory.xrp.XrpFixtures.WALLET
import com.tangem.domain.txhistory.models.XrpAmount
import com.tangem.domain.txhistory.models.XrpLedgerNode
import com.tangem.domain.txhistory.models.XrpLedgerNode.Kind
import com.tangem.domain.txhistory.models.XrpTransaction
import com.tangem.blockchain.transactionhistory.blockchains.xrp.XrpAddressTransaction
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import java.math.BigDecimal

internal class XrpTransactionConverterTest {

    private val converter = XrpTransactionConverter(coinDecimals = 6)

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class Fields {

        @Test
        fun `GIVEN a stored payment WHEN convert THEN the transaction is read in whole XRP with its time and place`() {
            // Arrange
            val stored = XrpFixtures.transaction(
                destinationTag = 5L,
                amount = XrpFixtures.drops("44314"),
                deliveredAmount = XrpFixtures.drops("44314"),
                fee = "12",
            )

            // Act
            val actual = convert(stored).single()

            // Assert
            assertThat(actual).isEqualTo(
                XrpTransaction(
                    hash = "HASH1",
                    ledgerIndex = 100L,
                    transactionIndex = 1,
                    timestampMillis = XrpFixtures.UNIX_MILLIS,
                    transactionType = "Payment",
                    account = OTHER,
                    destination = WALLET,
                    destinationTag = 5L,
                    sourceTag = null,
                    fee = BigDecimal("0.000012"),
                    flags = 2_147_483_648L,
                    sequence = 7L,
                    result = "tesSUCCESS",
                    isValidated = true,
                    amount = XrpAmount.Xrp(BigDecimal("0.044314")),
                    sendMax = null,
                    deliverMin = null,
                    deliveredAmount = XrpAmount.Xrp(BigDecimal("0.044314")),
                    takerGets = null,
                    takerPays = null,
                    limitAmount = null,
                    parentBatchId = null,
                    nodes = emptyList(),
                ),
            )
        }

        @Test
        fun `GIVEN an issued amount and an unavailable delivered amount WHEN convert THEN the first is read and the second is not`() {
            // Arrange
            val stored = XrpFixtures.transaction(
                amount = XrpFixtures.issued("USD", ISSUER, "12.5"),
                sendMax = XrpFixtures.drops("20000000"),
                deliveredAmount = "\"unavailable\"",
            )

            // Act
            val actual = convert(stored).single()

            // Assert
            assertThat(actual.amount).isEqualTo(XrpAmount.Issued("USD", ISSUER, BigDecimal("12.5")))
            assertThat(actual.sendMax).isEqualTo(XrpAmount.Xrp(BigDecimal("20.000000")))
            assertThat(actual.deliveredAmount).isNull()
        }

        @Test
        fun `GIVEN a transaction that was never dated WHEN convert THEN it has no time`() {
            // Act
            val actual = convert(XrpFixtures.transaction(date = null, fee = null)).single()

            // Assert
            assertThat(actual.timestampMillis).isNull()
            assertThat(actual.fee).isEqualTo(BigDecimal.ZERO.movePointLeft(6))
        }

        @Test
        fun `GIVEN transactions of several ledgers WHEN convert THEN they come newest first by ledger and place`() {
            // Arrange
            val stored = listOf(
                XrpFixtures.transaction(hash = "A", ledgerIndex = 100L, transactionIndex = 1),
                XrpFixtures.transaction(hash = "B", ledgerIndex = 300L, transactionIndex = 2),
                XrpFixtures.transaction(hash = "C", ledgerIndex = 300L, transactionIndex = 9),
                XrpFixtures.transaction(hash = "D", ledgerIndex = 200L, transactionIndex = 4),
            )

            // Act
            val actual = convert(*stored.toTypedArray())

            // Assert
            assertThat(actual.map { it.hash }).containsExactly("C", "B", "D", "A").inOrder()
        }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class AccountRoot {

        @Test
        fun `GIVEN a modified account WHEN convert THEN the balance is read before and after`() {
            // Arrange
            val stored = nodes(XrpFixtures.accountModified(WALLET, before = "29637733", after = "29682047"))

            // Act
            val actual = convert(stored).single().nodes

            // Assert
            assertThat(actual).containsExactly(
                XrpLedgerNode.AccountRoot(Kind.Modified, WALLET, BigDecimal("29.637733"), BigDecimal("29.682047")),
            )
        }

        @Test
        fun `GIVEN a modified account whose balance did not change WHEN convert THEN before is after`() {
            // Arrange
            val stored = nodes(XrpFixtures.accountModified(WALLET, before = null, after = "5000000"))

            // Act
            val actual = convert(stored).single().nodes

            // Assert
            assertThat(actual).containsExactly(
                XrpLedgerNode.AccountRoot(Kind.Modified, WALLET, BigDecimal("5.000000"), BigDecimal("5.000000")),
            )
        }

        @Test
        fun `GIVEN a created account WHEN convert THEN it had nothing before`() {
            // Arrange
            val stored = nodes(XrpFixtures.accountCreated(WALLET, "30687088"))

            // Act
            val actual = convert(stored).single().nodes

            // Assert
            assertThat(actual).containsExactly(
                XrpLedgerNode.AccountRoot(Kind.Created, WALLET, BigDecimal.ZERO, BigDecimal("30.687088")),
            )
        }

        @Test
        fun `GIVEN a deleted account WHEN convert THEN it had its previous balance and has nothing after`() {
            // Arrange
            val stored = nodes(XrpFixtures.accountDeleted(WALLET, before = "1150010", last = "950010"))

            // Act
            val actual = convert(stored).single().nodes

            // Assert
            assertThat(actual).containsExactly(
                XrpLedgerNode.AccountRoot(Kind.Deleted, WALLET, BigDecimal("1.150010"), BigDecimal.ZERO),
            )
        }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class RippleState {

        @Test
        fun `GIVEN a modified trust line WHEN convert THEN the balance is read before and after with both sides`() {
            // Arrange
            val stored = nodes(XrpFixtures.lineModified(WALLET, ISSUER, "USD", before = "1.5", after = "4"))

            // Act
            val actual = convert(stored).single().nodes

            // Assert
            assertThat(actual).containsExactly(
                XrpLedgerNode.RippleState(Kind.Modified, WALLET, ISSUER, "USD", BigDecimal("1.5"), BigDecimal("4")),
            )
        }

        @Test
        fun `GIVEN a created trust line WHEN convert THEN it had nothing before`() {
            // Arrange
            val stored = nodes(XrpFixtures.lineCreated(WALLET, ISSUER, "USD", balance = "0"))

            // Act
            val actual = convert(stored).single().nodes

            // Assert
            assertThat(actual).containsExactly(
                XrpLedgerNode.RippleState(Kind.Created, WALLET, ISSUER, "USD", BigDecimal.ZERO, BigDecimal.ZERO),
            )
        }

        @Test
        fun `GIVEN a deleted trust line WHEN convert THEN it had its previous balance and has nothing after`() {
            // Arrange
            val stored = nodes(XrpFixtures.lineDeleted(WALLET, ISSUER, "USD", before = "7", last = "0"))

            // Act
            val actual = convert(stored).single().nodes

            // Assert
            assertThat(actual).containsExactly(
                XrpLedgerNode.RippleState(Kind.Deleted, WALLET, ISSUER, "USD", BigDecimal("7"), BigDecimal.ZERO),
            )
        }

        @Test
        fun `GIVEN a modified trust line that kept its balance WHEN convert THEN before is after`() {
            // Arrange
            val stored = nodes(XrpFixtures.lineModified(ISSUER, WALLET, "USD", before = null, after = "-3"))

            // Act
            val actual = convert(stored).single().nodes

            // Assert
            assertThat(actual).containsExactly(
                XrpLedgerNode.RippleState(Kind.Modified, ISSUER, WALLET, "USD", BigDecimal("-3"), BigDecimal("-3")),
            )
        }
    }

    @Test
    fun `GIVEN an offer of the wallet WHEN convert THEN the offer is read with its owner`() {
        // Arrange
        val stored = nodes(XrpFixtures.offer(XrpAffectedNode.Kind.Created, WALLET))

        // Act
        val actual = convert(stored).single().nodes

        // Assert
        assertThat(actual).containsExactly(XrpLedgerNode.Offer(Kind.Created, WALLET))
    }

    @Test
    fun `GIVEN nodes of several transactions WHEN convert THEN each transaction keeps its own in the order of the node`() {
        // Arrange
        val first = XrpFixtures.transaction(
            hash = "A",
            nodes = listOf(
                XrpFixtures.accountModified(WALLET, "1000000", "2000000"),
                XrpFixtures.lineModified(WALLET, ISSUER, "USD", "1", "2"),
            ),
        )
        val second = XrpFixtures.transaction(
            hash = "B",
            ledgerIndex = 200L,
            nodes = listOf(XrpFixtures.offer(XrpAffectedNode.Kind.Deleted, WALLET)),
        )

        // Act
        val actual = convert(first, second).associate { it.hash to it.nodes.map { node -> node::class.simpleName } }

        // Assert
        assertThat(actual).containsExactly(
            "B", listOf("Offer"),
            "A", listOf("AccountRoot", "RippleState"),
        )
    }

    private fun nodes(vararg nodes: XrpAffectedNode) = XrpFixtures.transaction(nodes = nodes.toList())

    private fun convert(vararg transactions: XrpAddressTransaction): List<XrpTransaction> {
        val rows = transactions.toList().toRows(blockchain = "ripple", address = WALLET)

        return converter.convert(
            XrpTransactionConverter.Rows(transactions = rows.map { it.tx }, nodes = rows.flatMap { it.nodes }),
        )
    }
}