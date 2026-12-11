package com.tangem.data.txhistory.csv.blockpit

import com.google.common.truth.Truth.assertThat
import com.tangem.blockchain.common.Blockchain
import com.tangem.common.test.domain.token.MockCryptoCurrencyFactory
import com.tangem.data.txhistory.xrp.XrpModelFixtures
import com.tangem.data.txhistory.xrp.XrpModelFixtures.ISSUER
import com.tangem.data.txhistory.xrp.XrpModelFixtures.OTHER
import com.tangem.data.txhistory.xrp.XrpModelFixtures.WALLET
import com.tangem.data.txhistory.xrp.XrpModelFixtures.accountModified
import com.tangem.data.txhistory.xrp.XrpModelFixtures.line
import com.tangem.data.txhistory.xrp.XrpModelFixtures.transaction
import com.tangem.data.txhistory.xrp.XrpModelFixtures.xrp
import com.tangem.domain.txhistory.models.XrpTransaction
import org.junit.jupiter.api.Test

internal class BlockpitInfoXrpTest {

    private val coin = MockCryptoCurrencyFactory().createCoin(Blockchain.XRP)

    @Test
    fun `GIVEN XRP sent and the fee paid WHEN of THEN one outgoing movement without the fee`() {
        // Act
        val actual = info(XrpModelFixtures.xrpSent(amount = "1.044314", fee = "0.005061"))

        // Assert
        assertThat(actual.movements).containsExactly(
            BlockpitMovement(
                asset = coin.symbol,
                assetKey = "",
                amount = xrp("1.044314"),
                isOutgoing = true,
                isCoin = true,
                counterparty = OTHER,
                source = BlockpitLegSource.Balance,
            ),
        )
        assertThat(actual.hasCall).isTrue()
        assertThat(actual.isSignedByUs).isTrue()
        assertThat(actual.isFailed).isFalse()
        assertThat(actual.hash).isEqualTo("HASH1")
        assertThat(actual.timestampMillis).isEqualTo(XrpModelFixtures.TIME_MILLIS)
        assertThat(actual.methodId).isNull()
        assertThat(actual.methodName).isNull()
    }

    @Test
    fun `GIVEN XRP received WHEN of THEN one incoming movement from the sender and no signature of ours`() {
        // Act
        val actual = info(XrpModelFixtures.xrpReceived(amount = "30.687088"))

        // Assert
        assertThat(actual.movements.map { it.isOutgoing to it.amount }).containsExactly(false to xrp("30.687088"))
        assertThat(actual.sender).isEqualTo(OTHER)
        assertThat(actual.isSignedByUs).isFalse()
        assertThat(actual.hasCall).isTrue()
    }

    @Test
    fun `GIVEN a token received WHEN of THEN an incoming movement named by the code with the contract as its key`() {
        // Arrange
        val code = "524C555344000000000000000000000000000000"
        val tx = transaction(nodes = listOf(line(code, before = "0", after = "126.991454")))

        // Act
        val actual = info(tx)

        // Assert
        assertThat(actual.movements).containsExactly(
            BlockpitMovement(
                asset = "RLUSD",
                assetKey = "$code.$ISSUER",
                amount = xrp("126.991454"),
                isOutgoing = false,
                isCoin = false,
                counterparty = OTHER,
                source = BlockpitLegSource.Balance,
            ),
        )
    }

    @Test
    fun `GIVEN a swap WHEN of THEN the two assets are the movements`() {
        // Arrange
        val tx = transaction(
            type = "OfferCreate",
            account = WALLET,
            destination = null,
            nodes = listOf(accountModified(WALLET, "100", "98.99999"), line("USD", before = "0", after = "1.2")),
        )

        // Act
        val actual = info(tx)

        // Assert
        assertThat(actual.movements.map { Triple(it.asset, it.amount, it.isOutgoing) }).containsExactly(
            Triple(coin.symbol, xrp("1"), true),
            Triple("USD", xrp("1.2"), false),
        ).inOrder()
    }

    @Test
    fun `GIVEN a transaction that failed WHEN of THEN nothing moved`() {
        // Arrange
        val tx = transaction(
            account = WALLET,
            destination = OTHER,
            result = "tecUNFUNDED_PAYMENT",
            nodes = listOf(accountModified(WALLET, "100", "99.99999")),
        )

        // Act
        val actual = info(tx)

        // Assert
        assertThat(actual.isFailed).isTrue()
        assertThat(actual.movements).isEmpty()
        assertThat(actual.isSelfTransfer).isFalse()
    }

    @Test
    fun `GIVEN a payment to itself that moved nothing WHEN of THEN it is a transfer to itself`() {
        // Arrange
        val tx = transaction(
            account = WALLET,
            destination = WALLET,
            nodes = listOf(accountModified(WALLET, "100", "99.99999")),
        )

        // Act
        val actual = info(tx)

        // Assert
        assertThat(actual.isSelfTransfer).isTrue()
        assertThat(actual.movements).isEmpty()
    }

    @Test
    fun `GIVEN a transaction of someone else that did not touch the wallet WHEN of THEN the wallet has no part in it`() {
        // Arrange
        val tx = transaction(account = OTHER, destination = OTHER)

        // Act
        val actual = info(tx)

        // Assert
        assertThat(actual.hasCall).isFalse()
        assertThat(actual.movements).isEmpty()
    }

    private fun info(tx: XrpTransaction): BlockpitInfo = BlockpitInfo.of(tx, WALLET, coin)
}