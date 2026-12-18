package com.tangem.data.txhistory.csv.blockpit

import com.google.common.truth.Truth.assertThat
import com.tangem.data.txhistory.csv.blockpit.BlockpitCertainty.Assumed
import com.tangem.data.txhistory.csv.blockpit.BlockpitCertainty.Understood
import com.tangem.data.txhistory.xrp.XrpModelFixtures
import com.tangem.data.txhistory.xrp.XrpModelFixtures.OTHER
import com.tangem.data.txhistory.xrp.XrpModelFixtures.WALLET
import com.tangem.data.txhistory.xrp.XrpModelFixtures.accountModified
import com.tangem.data.txhistory.xrp.XrpModelFixtures.issuedAmount
import com.tangem.data.txhistory.xrp.XrpModelFixtures.line
import com.tangem.data.txhistory.xrp.XrpModelFixtures.offer
import com.tangem.data.txhistory.xrp.XrpModelFixtures.transaction
import com.tangem.data.txhistory.xrp.XrpModelFixtures.xrpAmount
import com.tangem.domain.txhistory.models.XrpLedgerNode.Kind
import org.junit.jupiter.api.Test

internal class BlockpitSourceXrpTest {

    private val flowRemark = BlockpitRemark(
        Assumed,
        "the amounts in the columns = the balance change of the address without the fee: XRP by the account, " +
            "currencies by the trust line; the sender and the recipient are read from the payment, and the ledger " +
            "names none for an exchange",
    )

    @Test
    fun `GIVEN a payment WHEN xrp THEN the provider is rippled, the structure is counted and there are no methods`() {
        // Act
        val actual = BlockpitSource.xrp(XrpModelFixtures.xrpReceived(), WALLET)

        // Assert
        assertThat(actual.provider).isEqualTo("XRP Ledger (rippled)")
        assertThat(actual.structureLine)
            .isEqualTo("type Payment, result tesSUCCESS, objects of the address: account 1, trust line 0, offer 0")
        assertThat(actual.hasMethods).isFalse()
        assertThat(actual.extraLines).isEmpty()
        assertThat(actual.remarks).containsExactly(flowRemark)
    }

    @Test
    fun `GIVEN a payment with tags and a batch WHEN xrp THEN lines name the tags and the batch`() {
        // Arrange
        val tx = XrpModelFixtures.xrpSent()
            .copy(destinationTag = 268_636_234L, sourceTag = 7L, parentBatchId = "74F13C0000000000000000000000000AC5")

        // Act
        val actual = BlockpitSource.xrp(tx, WALLET)

        // Assert
        assertThat(actual.extraLines).containsExactly(
            "destination tag 268636234",
            "source tag 7",
            "part of Batch 74F13C…0AC5",
        ).inOrder()
    }

    @Test
    fun `GIVEN a payment that created the account WHEN xrp THEN a remark says the reserve is in the sum`() {
        // Arrange
        val tx = transaction(
            amount = xrpAmount("30.687088"),
            nodes = listOf(XrpModelFixtures.account(Kind.Created, WALLET, "0", "30.687088")),
        )

        // Act
        val actual = BlockpitSource.xrp(tx, WALLET)

        // Assert
        assertThat(actual.remarks).containsExactly(
            flowRemark,
            BlockpitRemark(
                Understood,
                "the network locked a part of the amount as the account reserve: the columns hold the whole payment, " +
                    "the reserve stays on the balance",
            ),
        ).inOrder()
    }

    @Test
    fun `GIVEN a payment of the wallet that converts WHEN xrp THEN a remark says the recipient got another currency`() {
        // Arrange
        val tx = transaction(
            account = WALLET,
            destination = OTHER,
            amount = issuedAmount("USD", "5"),
            sendMax = xrpAmount("12"),
            nodes = listOf(accountModified(WALLET, "100", "87.99999")),
        )

        // Act
        val actual = BlockpitSource.xrp(tx, WALLET)

        // Assert
        assertThat(actual.remarks.map { it.text }).contains(
            "a payment with a conversion: sent in one currency, received in another, the columns hold only what left " +
                "the address",
        )
    }

    @Test
    fun `GIVEN a payment that failed WHEN xrp THEN a remark gives the result and there is no conversion remark`() {
        // Arrange
        val tx = transaction(
            account = WALLET,
            destination = OTHER,
            result = "tecPATH_DRY",
            amount = issuedAmount("USD", "5"),
            sendMax = xrpAmount("12"),
            nodes = listOf(accountModified(WALLET, "100", "99.99999")),
        )

        // Act
        val actual = BlockpitSource.xrp(tx, WALLET)

        // Assert
        assertThat(actual.remarks).containsExactly(
            BlockpitRemark(Understood, "result tecPATH_DRY: the transaction is in the ledger, only the fee was spent"),
        )
    }

    @Test
    fun `GIVEN an offer of the wallet filled by someone else WHEN xrp THEN the offer is counted`() {
        // Arrange
        val tx = transaction(
            type = "OfferCreate",
            account = OTHER,
            destination = null,
            nodes = listOf(
                accountModified(WALLET, "100", "98.5"),
                line("USD", before = "0", after = "1.2"),
                offer(Kind.Deleted),
            ),
        )

        // Act
        val actual = BlockpitSource.xrp(tx, WALLET)

        // Assert
        assertThat(actual.structureLine)
            .isEqualTo("type OfferCreate, result tesSUCCESS, objects of the address: account 1, trust line 1, offer 1")
    }
}