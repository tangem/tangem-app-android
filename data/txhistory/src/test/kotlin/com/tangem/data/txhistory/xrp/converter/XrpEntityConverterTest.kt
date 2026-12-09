package com.tangem.data.txhistory.xrp.converter

import com.google.common.truth.Truth.assertThat
import com.tangem.blockchain.transactionhistory.blockchains.xrp.XrpAffectedNode.Kind
import com.tangem.data.txhistory.xrp.XrpFixtures
import com.tangem.data.txhistory.xrp.XrpFixtures.ISSUER
import com.tangem.data.txhistory.xrp.XrpFixtures.OTHER
import com.tangem.data.txhistory.xrp.XrpFixtures.WALLET
import com.tangem.store.datasource.txhistory.xrp.db.entity.XrpTxEntity
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance

internal class XrpEntityConverterTest {

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class TransactionRow {

        @Test
        fun `GIVEN a payment WHEN toRows THEN the row holds the fields as the node sent them under the wallet`() {
            // Arrange
            val transaction = XrpFixtures.transaction(
                destinationTag = 736_892L,
                amount = XrpFixtures.drops("44314"),
                serverDeliveredAmount = XrpFixtures.drops("44314"),
            )

            // Act
            val actual = transaction.toRows(blockchain = BLOCKCHAIN, address = WALLET)!!.tx

            // Assert
            assertThat(actual).isEqualTo(
                XrpTxEntity(
                    blockchain = BLOCKCHAIN,
                    address = WALLET,
                    hash = "HASH1",
                    ledgerIndex = 100L,
                    transactionIndex = 1,
                    dateRippleSeconds = XrpFixtures.RIPPLE_SECONDS,
                    transactionType = "Payment",
                    account = OTHER,
                    destination = WALLET,
                    destinationTag = 736_892L,
                    sourceTag = null,
                    feeDrops = 10L,
                    flags = 2_147_483_648L,
                    sequence = 7L,
                    result = "tesSUCCESS",
                    isValidated = true,
                    amount = "\"44314\"",
                    sendMax = null,
                    deliverMin = null,
                    deliveredAmount = "\"44314\"",
                    takerGets = null,
                    takerPays = null,
                    limitAmount = null,
                    parentBatchId = null,
                ),
            )
        }

        @Test
        fun `GIVEN both delivered amounts WHEN toRows THEN the one of the ledger wins over the one of the server`() {
            // Arrange
            val transaction = XrpFixtures.transaction(
                deliveredAmount = XrpFixtures.drops("1"),
                serverDeliveredAmount = XrpFixtures.drops("2"),
            )

            // Act
            val actual = transaction.toRows(BLOCKCHAIN, WALLET)!!.tx.deliveredAmount

            // Assert
            assertThat(actual).isEqualTo("\"1\"")
        }

        @Test
        fun `GIVEN a transaction that is not validated WHEN toRows THEN it is stored as not validated`() {
            // Arrange
            val transaction = XrpFixtures.transaction(isValidated = null)

            // Act
            val actual = transaction.toRows(BLOCKCHAIN, WALLET)!!.tx.isValidated

            // Assert
            assertThat(actual).isFalse()
        }

        @Test
        fun `GIVEN a page with transactions without a hash or a ledger WHEN toRows THEN only the whole ones are stored`() {
            // Arrange
            val page = listOf(
                XrpFixtures.transaction(hash = "A"),
                XrpFixtures.transaction(hash = null),
                XrpFixtures.transaction(hash = "C", ledgerIndex = null),
            )

            // Act
            val actual = page.toRows(BLOCKCHAIN, WALLET)

            // Assert
            assertThat(actual.map { it.tx.hash }).containsExactly("A")
        }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class Nodes {

        @Test
        fun `GIVEN the objects of the wallet and of others WHEN toRows THEN only those of the wallet are stored`() {
            // Arrange
            val transaction = XrpFixtures.transaction(
                nodes = listOf(
                    XrpFixtures.accountModified(OTHER, before = "500", after = "400"),
                    XrpFixtures.accountModified(WALLET, before = "100", after = "200"),
                    XrpFixtures.directory(),
                    XrpFixtures.lineModified(low = WALLET, high = ISSUER, currency = "USD", before = "1", after = "2"),
                    XrpFixtures.lineModified(low = OTHER, high = ISSUER, currency = "USD", before = "1", after = "2"),
                    XrpFixtures.offer(Kind.Deleted, WALLET),
                    XrpFixtures.offer(Kind.Modified, OTHER),
                ),
            )

            // Act
            val actual = transaction.toRows(BLOCKCHAIN, WALLET)!!.nodes

            // Assert
            assertThat(actual.map { it.position to it.entryType }).containsExactly(
                1 to "AccountRoot",
                3 to "RippleState",
                5 to "Offer",
            ).inOrder()
        }

        @Test
        fun `GIVEN the wallet is the high side of a trust line WHEN toRows THEN the line is stored`() {
            // Arrange
            val transaction = XrpFixtures.transaction(
                nodes = listOf(XrpFixtures.lineModified(low = ISSUER, high = WALLET, currency = "USD", before = "1", after = "2")),
            )

            // Act
            val actual = transaction.toRows(BLOCKCHAIN, WALLET)!!.nodes

            // Assert
            assertThat(actual.map { it.entryType }).containsExactly("RippleState")
        }

        @Test
        fun `GIVEN a created account of the wallet WHEN toRows THEN the node holds its new fields and no others`() {
            // Arrange
            val transaction = XrpFixtures.transaction(nodes = listOf(XrpFixtures.accountCreated(WALLET, "30687088")))

            // Act
            val actual = transaction.toRows(BLOCKCHAIN, WALLET)!!.nodes.single()

            // Assert
            assertThat(actual.kind).isEqualTo("Created")
            assertThat(actual.newFields).contains("\"Balance\":\"30687088\"")
            assertThat(actual.previousFields).isNull()
            assertThat(actual.finalFields).isNull()
        }

        @Test
        fun `GIVEN a deleted account of the wallet WHEN toRows THEN the node holds its previous and final fields`() {
            // Arrange
            val transaction = XrpFixtures.transaction(nodes = listOf(XrpFixtures.accountDeleted(WALLET, "1150010", "950010")))

            // Act
            val actual = transaction.toRows(BLOCKCHAIN, WALLET)!!.nodes.single()

            // Assert
            assertThat(actual.kind).isEqualTo("Deleted")
            assertThat(actual.previousFields).contains("1150010")
            assertThat(actual.finalFields).contains("950010")
        }

        @Test
        fun `GIVEN a transaction without a meta WHEN toRows THEN it is stored with no nodes`() {
            // Arrange
            val transaction = XrpFixtures.transaction().copy(meta = null)

            // Act
            val actual = transaction.toRows(BLOCKCHAIN, WALLET)!!

            // Assert
            assertThat(actual.nodes).isEmpty()
            assertThat(actual.tx.result).isNull()
            assertThat(actual.tx.transactionIndex).isEqualTo(0)
        }
    }

    private companion object {
        const val BLOCKCHAIN = "ripple"
    }
}