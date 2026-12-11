package com.tangem.data.txhistory.xrp.converter

import com.google.common.truth.Truth.assertThat
import com.tangem.data.txhistory.xrp.XrpModelFixtures
import com.tangem.data.txhistory.xrp.XrpModelFixtures.ISSUER
import com.tangem.data.txhistory.xrp.XrpModelFixtures.OTHER
import com.tangem.data.txhistory.xrp.XrpModelFixtures.OTHER_ISSUER
import com.tangem.data.txhistory.xrp.XrpModelFixtures.WALLET
import com.tangem.data.txhistory.xrp.XrpModelFixtures.accountModified
import com.tangem.data.txhistory.xrp.XrpModelFixtures.line
import com.tangem.data.txhistory.xrp.XrpModelFixtures.transaction
import com.tangem.data.txhistory.xrp.XrpModelFixtures.xrp
import com.tangem.data.txhistory.xrp.XrpModelFixtures.xrpAmount
import com.tangem.domain.txhistory.models.XrpLedgerNode.Kind
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance

internal class XrpWalletFlowTest {

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class Xrp {

        @Test
        fun `GIVEN a payment the wallet received WHEN of THEN the XRP change is the amount and the sender is the counterparty`() {
            // Act
            val actual = XrpWalletFlow.of(XrpModelFixtures.xrpReceived(amount = "30.687088"), WALLET)

            // Assert
            assertThat(actual.xrpChange).isEqualTo(xrp("30.687088"))
            assertThat(actual.xrpCounterparty).isEqualTo(OTHER)
            assertThat(actual.isSigner).isFalse()
            assertThat(actual.isParty).isTrue()
            assertThat(actual.hasMovement).isTrue()
        }

        @Test
        fun `GIVEN a payment the wallet sent WHEN of THEN the XRP change is without the fee the wallet paid`() {
            // Act
            val actual = XrpWalletFlow.of(XrpModelFixtures.xrpSent(amount = "1.044314", fee = "0.005061"), WALLET)

            // Assert
            assertThat(actual.xrpChange).isEqualTo(xrp("-1.044314"))
            assertThat(actual.fee).isEqualTo(xrp("0.005061"))
            assertThat(actual.xrpCounterparty).isEqualTo(OTHER)
            assertThat(actual.isSigner).isTrue()
        }

        @Test
        fun `GIVEN a transaction that only cost the fee WHEN of THEN nothing moved`() {
            // Arrange
            val tx = transaction(
                type = "TrustSet",
                account = WALLET,
                destination = null,
                nodes = listOf(accountModified(WALLET, "100", "99.99999")),
            )

            // Act
            val actual = XrpWalletFlow.of(tx, WALLET)

            // Assert
            assertThat(actual.hasMovement).isFalse()
            assertThat(actual.xrpChange.signum()).isEqualTo(0)
            assertThat(actual.xrpCounterparty).isNull()
            assertThat(actual.isParty).isTrue()
        }

        @Test
        fun `GIVEN a transaction that failed WHEN of THEN nothing moved however the nodes changed`() {
            // Arrange
            val tx = transaction(
                account = WALLET,
                destination = OTHER,
                result = "tecUNFUNDED_PAYMENT",
                nodes = listOf(accountModified(WALLET, "100", "99.99999")),
            )

            // Act
            val actual = XrpWalletFlow.of(tx, WALLET)

            // Assert
            assertThat(actual.isFailed).isTrue()
            assertThat(actual.hasMovement).isFalse()
            assertThat(actual.fee).isEqualTo(xrp("0.00001"))
        }

        @Test
        fun `GIVEN the first payment the wallet received WHEN of THEN the account is created`() {
            // Arrange
            val tx = transaction(
                amount = xrpAmount("30.687088"),
                nodes = listOf(XrpModelFixtures.account(Kind.Created, WALLET, "0", "30.687088")),
            )

            // Act
            val actual = XrpWalletFlow.of(tx, WALLET)

            // Assert
            assertThat(actual.isAccountCreated).isTrue()
            assertThat(actual.xrpChange).isEqualTo(xrp("30.687088"))
        }

        @Test
        fun `GIVEN the deletion of the account WHEN of THEN the XRP that went to the recipient is the change`() {
            // Arrange
            val tx = transaction(
                type = "AccountDelete",
                account = WALLET,
                destination = OTHER,
                fee = "0.2",
                nodes = listOf(XrpModelFixtures.account(Kind.Deleted, WALLET, "1.15001", "0")),
            )

            // Act
            val actual = XrpWalletFlow.of(tx, WALLET)

            // Assert
            assertThat(actual.xrpChange).isEqualTo(xrp("-0.95001"))
            assertThat(actual.xrpCounterparty).isEqualTo(OTHER)
        }

        @Test
        fun `GIVEN a transaction the wallet did not sign and is not paid by WHEN of THEN the wallet is no party to it`() {
            // Arrange
            val tx = transaction(destination = OTHER, account = OTHER)

            // Act
            val actual = XrpWalletFlow.of(tx, WALLET)

            // Assert
            assertThat(actual.isParty).isFalse()
        }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class IssuedCurrency {

        @Test
        fun `GIVEN the wallet is the low side of a trust line WHEN its balance grows THEN the wallet received that much`() {
            // Arrange
            val tx = transaction(nodes = listOf(line("USD", before = "1", after = "4.5")))

            // Act
            val actual = XrpWalletFlow.of(tx, WALLET)

            // Assert
            assertThat(actual.issuedChanges).containsExactly(
                XrpWalletFlow.IssuedChange("USD", ISSUER, xrp("3.5"), counterparty = OTHER),
            )
        }

        @Test
        fun `GIVEN the wallet is the high side of a trust line WHEN its balance grows THEN the wallet gave that much`() {
            // Arrange
            val tx = transaction(
                account = WALLET,
                destination = OTHER,
                nodes = listOf(line("USD", before = "-10", after = "-6", walletIsLow = false)),
            )

            // Act
            val actual = XrpWalletFlow.of(tx, WALLET)

            // Assert
            assertThat(actual.issuedChanges).containsExactly(
                XrpWalletFlow.IssuedChange("USD", ISSUER, xrp("-4"), counterparty = OTHER),
            )
        }

        @Test
        fun `GIVEN a created and a deleted trust line WHEN of THEN they count from nothing and to nothing`() {
            // Arrange
            val tx = transaction(
                nodes = listOf(
                    line("USD", before = "0", after = "5", kind = Kind.Created),
                    line("EUR", before = "7", after = "0", kind = Kind.Deleted),
                ),
            )

            // Act
            val actual = XrpWalletFlow.of(tx, WALLET)

            // Assert
            assertThat(actual.issuedChanges.associate { it.currency to it.amount }).containsExactly(
                "USD", xrp("5"),
                "EUR", xrp("-7"),
            )
        }

        @Test
        fun `GIVEN a line whose balance did not change WHEN of THEN it is no movement`() {
            // Arrange
            val tx = transaction(nodes = listOf(line("USD", before = "5", after = "5")))

            // Act
            val actual = XrpWalletFlow.of(tx, WALLET)

            // Assert
            assertThat(actual.issuedChanges).isEmpty()
            assertThat(actual.hasMovement).isFalse()
        }

        @Test
        fun `GIVEN the same currency of two issuers WHEN of THEN each issuer is its own asset`() {
            // Arrange
            val tx = transaction(
                nodes = listOf(
                    line("USD", before = "0", after = "1", issuer = ISSUER),
                    line("USD", before = "0", after = "2", issuer = OTHER_ISSUER),
                ),
            )

            // Act
            val actual = XrpWalletFlow.of(tx, WALLET)

            // Assert
            assertThat(actual.issuedChanges.associate { it.issuer to it.amount }).containsExactly(
                ISSUER, xrp("1"),
                OTHER_ISSUER, xrp("2"),
            )
        }

        @Test
        fun `GIVEN a symbol that is a long code WHEN of THEN the change names it by its letters and the contract by its code`() {
            // Arrange
            val code = "524C555344000000000000000000000000000000"
            val tx = transaction(nodes = listOf(line(code, before = "0", after = "126.991454")))

            // Act
            val actual = XrpWalletFlow.of(tx, WALLET).issuedChanges.single()

            // Assert
            assertThat(actual.symbol).isEqualTo("RLUSD")
            assertThat(actual.contract).isEqualTo("$code.$ISSUER")
        }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class Shape {

        @Test
        fun `GIVEN one asset out and another in WHEN of THEN it has the shape of a swap`() {
            // Arrange
            val tx = transaction(
                type = "OfferCreate",
                account = WALLET,
                destination = null,
                nodes = listOf(accountModified(WALLET, "100", "98.99999"), line("USD", before = "0", after = "1.2")),
            )

            // Act
            val actual = XrpWalletFlow.of(tx, WALLET)

            // Assert
            assertThat(actual.outgoingCount).isEqualTo(1)
            assertThat(actual.incomingCount).isEqualTo(1)
            assertThat(actual.isSwapShape).isTrue()
        }

        @Test
        fun `GIVEN two assets out WHEN of THEN it has no shape of a swap`() {
            // Arrange
            val tx = transaction(
                account = WALLET,
                nodes = listOf(
                    accountModified(WALLET, "100", "98"),
                    line("USD", before = "5", after = "4"),
                    line("EUR", before = "0", after = "3"),
                ),
            )

            // Act
            val actual = XrpWalletFlow.of(tx, WALLET)

            // Assert
            assertThat(actual.outgoingCount).isEqualTo(2)
            assertThat(actual.isSwapShape).isFalse()
        }

        @Test
        fun `GIVEN an offer of the wallet WHEN of THEN the offer took part`() {
            // Arrange
            val tx = transaction(nodes = listOf(XrpModelFixtures.offer(Kind.Deleted)))

            // Act
            val actual = XrpWalletFlow.of(tx, WALLET)

            // Assert
            assertThat(actual.hasOwnOffer).isTrue()
        }
    }

    @Test
    fun `GIVEN a payment addressed to the wallet that changed nothing WHEN of THEN the wallet is a party to it`() {
        // Act
        val actual = XrpWalletFlow.of(transaction(nodes = emptyList()), WALLET)

        // Assert
        assertThat(actual.isParty).isTrue()
    }
}