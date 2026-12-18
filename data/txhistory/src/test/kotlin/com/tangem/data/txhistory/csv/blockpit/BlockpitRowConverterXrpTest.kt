package com.tangem.data.txhistory.csv.blockpit

import com.google.common.truth.Truth.assertThat
import com.tangem.blockchain.common.Blockchain
import com.tangem.common.test.domain.token.MockCryptoCurrencyFactory
import com.tangem.data.txhistory.type.TxTypeContext
import com.tangem.data.txhistory.type.XrpRules
import com.tangem.data.txhistory.type.currencyResolver
import com.tangem.data.txhistory.xrp.XrpModelFixtures
import com.tangem.data.txhistory.xrp.XrpModelFixtures.OTHER
import com.tangem.data.txhistory.xrp.XrpModelFixtures.WALLET
import com.tangem.data.txhistory.xrp.XrpModelFixtures.accountModified
import com.tangem.data.txhistory.xrp.XrpModelFixtures.line
import com.tangem.data.txhistory.xrp.XrpModelFixtures.offer
import com.tangem.data.txhistory.xrp.XrpModelFixtures.transaction
import com.tangem.data.txhistory.xrp.XrpModelFixtures.xrpAmount
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.txhistory.models.XrpLedgerNode.Kind
import com.tangem.domain.txhistory.models.XrpTransaction
import com.tangem.domain.txhistory.models.type.TxAmount
import com.tangem.domain.txhistory.models.type.TxFeeType
import com.tangem.domain.txhistory.models.type.TxType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.jupiter.api.Test
import java.math.BigDecimal

/** The rows the QA list of the XRP test wallet gives: transaction, rules, Blockpit info and source together */
internal class BlockpitRowConverterXrpTest {

    private val coin = MockCryptoCurrencyFactory().createCoin(Blockchain.XRP)
    private val rules = XrpRules(
        context = TxTypeContext(WALLET, coin, UserWalletId("0123456789abcdef"), CoroutineScope(Dispatchers.Unconfined)),
        currencies = currencyResolver(coin, isCaseSensitive = true),
        reserve = null,
    )
    private val converter = BlockpitRowConverter(coin = coin, integrationName = "Test", address = WALLET)

    @Test
    fun `GIVEN XRP received from a swap service WHEN convert THEN the incoming column is the amount of the ledger`() {
        // Act
        val row = row(XrpModelFixtures.xrpReceived(amount = "30.687088"))

        // Assert
        assertThat(row.outgoingAmount).isEmpty()
        assertThat(row.incomingAsset).isEqualTo("XRP")
        assertThat(row.incomingAmount).isEqualTo("30.687088")
        assertThat(row.feeAmount).isEmpty()
    }

    @Test
    fun `GIVEN XRP sent to another account of the wallet WHEN convert THEN the outgoing column is without the fee which is its own`() {
        // Act
        val row = row(XrpModelFixtures.xrpSent(amount = "1.044314", fee = "0.005061"))

        // Assert
        assertThat(row.outgoingAsset).isEqualTo("XRP")
        assertThat(row.outgoingAmount).isEqualTo("1.044314")
        assertThat(row.feeAsset).isEqualTo("XRP")
        assertThat(row.feeAmount).isEqualTo("0.005061")
    }

    @Test
    fun `GIVEN the first payment that created the account WHEN convert THEN the whole sum is incoming and the type says activation`() {
        // Arrange
        val tx = transaction(
            amount = xrpAmount("30.687088"),
            nodes = listOf(XrpModelFixtures.account(Kind.Created, WALLET, "0", "30.687088")),
        )

        // Act
        val row = row(tx)

        // Assert
        assertThat(row.outgoingAmount).isEmpty()
        assertThat(row.incomingAsset).isEqualTo("XRP")
        assertThat(row.incomingAmount).isEqualTo("30.687088")
        assertThat(row.feeAmount).isEmpty()
        assertThat(row.comment.lines().take(2)).containsExactly(
            "1. Type: AccountActivation (the first payment created the account)",
            "2. Fee: none",
        ).inOrder()
        assertThat(row.comment.lines()).contains("5. Understood: XRP is received from rKZwz6…4hmq")
    }

    @Test
    fun `GIVEN a payment with a destination tag WHEN convert THEN the comment names the tag`() {
        // Arrange
        val tx = XrpModelFixtures.xrpSent(amount = "28").copy(destinationTag = 1_537_833_070L)

        // Act
        val row = row(tx)

        // Assert
        assertThat(row.outgoingAmount).isEqualTo("28")
        assertThat(row.comment.lines()).contains("6. destination tag 1537833070")
    }

    @Test
    fun `GIVEN a trust line set WHEN convert THEN no asset columns and only the fee`() {
        // Arrange
        val tx = transaction(
            type = "TrustSet",
            account = WALLET,
            destination = null,
            nodes = listOf(accountModified(WALLET, "100", "99.99999"), line("BEAR", "0", "0", kind = Kind.Created)),
        )

        // Act
        val row = row(tx)

        // Assert
        assertThat(row.label).isEqualTo("Fee")
        assertThat(row.outgoingAsset).isEqualTo("XRP")
        assertThat(row.outgoingAmount).isEqualTo("0.00001")
        assertThat(row.incomingAsset).isEmpty()
        assertThat(row.feeAmount).isEmpty()
        assertThat(row.comment.lines().first()).isEqualTo(
            "1. Type: ContractCall (a contract call with no known meaning, method none, name TrustSet)",
        )
    }

    @Test
    fun `GIVEN an offer of the wallet filled by someone else WHEN convert THEN both columns are filled from the balances and no spoof is claimed`() {
        // Arrange
        val tx = transaction(
            type = "OfferCreate",
            account = OTHER,
            destination = null,
            nodes = listOf(
                accountModified(WALLET, "100", "98.08"),
                line("USDC", before = "0", after = "1.619002"),
                offer(Kind.Deleted),
            ),
        )

        // Act
        val row = row(tx)

        // Assert
        assertThat(row.outgoingAsset).isEqualTo("XRP")
        assertThat(row.outgoingAmount).isEqualTo("1.92")
        assertThat(row.incomingAsset).isEqualTo("USDC")
        assertThat(row.incomingAmount).isEqualTo("1.619002")
        assertThat(row.feeAmount).isEmpty()
        assertThat(row.comment).doesNotContain("spoofed")
    }

    @Test
    fun `GIVEN a check cashed by someone else that took a token from the wallet WHEN convert THEN the outgoing column is the token`() {
        // Arrange
        val tx = transaction(
            type = "CheckCash",
            account = OTHER,
            destination = null,
            nodes = listOf(line("RLUSD", before = "5", after = "4.494626")),
        )

        // Act
        val row = row(tx)

        // Assert
        assertThat(row.outgoingAsset).isEqualTo("RLUSD")
        assertThat(row.outgoingAmount).isEqualTo("0.505374")
        assertThat(row.comment).doesNotContain("spoofed")
    }

    @Test
    fun `GIVEN a swap of the wallet WHEN convert THEN the columns are the two sides and the fee is the network's`() {
        // Arrange
        val tx = transaction(
            type = "OfferCreate",
            account = WALLET,
            destination = null,
            nodes = listOf(accountModified(WALLET, "100", "98.99999"), line("USD", before = "0", after = "1.2")),
        )

        // Act
        val row = row(tx)

        // Assert
        assertThat(row.outgoingAmount).isEqualTo("1")
        assertThat(row.incomingAsset).isEqualTo("USD")
        assertThat(row.incomingAmount).isEqualTo("1.2")
        assertThat(row.feeAmount).isEqualTo("0.00001")
        assertThat(row.comment.lines().first()).isEqualTo("1. Type: Swap (out 1 XRP, in 1.2 USD)")
    }

    @Test
    fun `GIVEN two currencies of one issuer whose codes differ by case WHEN convert THEN they are two assets`() {
        // Arrange
        val tx = transaction(
            type = "OfferCreate",
            account = WALLET,
            destination = null,
            nodes = listOf(
                accountModified(WALLET, "100", "99.99999"),
                line("USD", before = "10", after = "0"),
                line("usd", before = "0", after = "10"),
            ),
        )
        val info = BlockpitInfo.of(tx, WALLET, coin)
        val type = TxType.ContractCall(methodId = null, methodName = null)
        val feeType = TxFeeType.Network(TxAmount(currency = coin, value = BigDecimal("0.00001")))

        // Act
        val row = converter.convert(info, type, feeType, BlockpitSource.xrp(tx, WALLET)).single()

        // Assert
        assertThat(listOf(row.label, row.outgoingAmount, row.outgoingAsset, row.incomingAmount, row.incomingAsset))
            .containsExactly("Trade", "10", "USD", "10", "usd")
            .inOrder()
    }

    private fun row(tx: XrpTransaction): BlockpitRow {
        val (type, feeType) = rules.detect(tx)
        val info = BlockpitInfo.of(tx, WALLET, coin)

        return converter.convert(info, type, feeType, BlockpitSource.xrp(tx, WALLET)).single()
    }
}