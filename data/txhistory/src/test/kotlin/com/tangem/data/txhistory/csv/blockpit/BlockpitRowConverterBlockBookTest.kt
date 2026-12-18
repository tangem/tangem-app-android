package com.tangem.data.txhistory.csv.blockpit

import com.google.common.truth.Truth.assertThat
import com.tangem.blockchain.common.Blockchain
import com.tangem.data.txhistory.blockbook.BlockBookModelFixtures
import com.tangem.data.txhistory.blockbook.BlockBookModelFixtures.BTC_ADDRESS
import com.tangem.data.txhistory.blockbook.BlockBookModelFixtures.BTC_SENDER
import com.tangem.data.txhistory.dump.DumpFixtures
import com.tangem.data.txhistory.type.coinAmount
import com.tangem.data.txhistory.type.tokenAmount
import com.tangem.data.txhistory.type.transferType
import com.tangem.data.txhistory.type.yieldTopUpType
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.txhistory.models.BlockBookTransaction
import com.tangem.domain.txhistory.models.type.TxFeeType
import com.tangem.domain.txhistory.models.type.TxType
import org.junit.jupiter.api.Test
import java.math.BigDecimal

internal class BlockpitRowConverterBlockBookTest {

    private val bitcoin = DumpFixtures.coin(Blockchain.Bitcoin)
    private val ethereum = DumpFixtures.coin(Blockchain.Ethereum)

    @Test
    fun `GIVEN bitcoin funded with somebody else that all came to the address WHEN convert THEN a Deposit of the gain`() {
        // Arrange
        val transaction = BlockBookModelFixtures.transaction(
            fee = "0.00000496",
            inputs = listOf(
                BlockBookModelFixtures.input(BTC_SENDER, value = "0.00004201", n = 0),
                BlockBookModelFixtures.input(BTC_ADDRESS, value = "0.00001401", isOwn = true, n = 1),
                BlockBookModelFixtures.input(BTC_ADDRESS, value = "0.00002344", isOwn = true, n = 2),
            ),
            outputs = listOf(BlockBookModelFixtures.output(BTC_ADDRESS, value = "0.00007450", isOwn = true)),
        )
        val type = transferType(
            amount = coinAmount(bitcoin, BigDecimal("0.00003705")),
            isOutgoing = false,
            counterparty = BTC_SENDER,
        )

        // Act
        val actual = columnsOf(transaction, BTC_ADDRESS, bitcoin, type)

        // Assert
        assertThat(actual).containsExactly(Columns(label = "Deposit", outgoing = "", incoming = "0.00003705 BTC"))
    }

    @Test
    fun `GIVEN a top-up of the own module called on another contract WHEN convert THEN a Withdrawal of the supply`() {
        // Arrange
        val type = yieldTopUpType(amount = usdt(), moduleAddress = YIELD_MODULE)

        // Act
        val actual = columnsOf(relayedTopUp(), ETH_ADDRESS, ethereum, type)

        // Assert
        assertThat(actual).containsExactly(Columns(label = "Withdrawal", outgoing = "22.301106 USDT", incoming = ""))
    }

    @Test
    fun `GIVEN a top-up that went to a module the account does not have WHEN convert THEN there is no row`() {
        // Arrange
        val type = yieldTopUpType(amount = usdt(), moduleAddress = null)

        // Act
        val actual = columnsOf(relayedTopUp(), ETH_ADDRESS, ethereum, type)

        // Assert
        assertThat(actual).isEmpty()
    }

    private fun relayedTopUp() = BlockBookModelFixtures.transaction(
        inputs = listOf(BlockBookModelFixtures.input(RELAYER)),
        outputs = listOf(BlockBookModelFixtures.output(TOP_UP_CONTRACT, value = "0")),
        tokenTransfers = listOf(
            BlockBookModelFixtures.tokenTransfer(
                from = ETH_ADDRESS,
                to = YIELD_MODULE,
                amount = "22.301106",
                address = ETH_ADDRESS,
                symbol = "USDT",
                contract = USDT,
                decimals = 6,
            ),
        ),
        call = BlockBookModelFixtures.call(methodId = TOP_UP_ID),
    )

    private fun usdt() = tokenAmount(ethereum.network, USDT, "USDT", 6, "Tether", BigDecimal("22.301106"))

    private fun columnsOf(
        transaction: BlockBookTransaction,
        address: String,
        coin: CryptoCurrency.Coin,
        type: TxType,
    ): List<Columns> = BlockpitRowConverter(coin, "Test", address)
        .convert(
            info = BlockpitInfo.of(transaction, address, coin),
            type = type,
            feeType = TxFeeType.None,
            source = BlockpitSource.blockBook(transaction, address),
        )
        .map { row ->
            Columns(
                label = row.label,
                outgoing = "${row.outgoingAmount} ${row.outgoingAsset}".trim(),
                incoming = "${row.incomingAmount} ${row.incomingAsset}".trim(),
            )
        }

    private data class Columns(val label: String, val outgoing: String, val incoming: String)

    private companion object {
        const val ETH_ADDRESS = "0xCEa45eb16B3aa9DaA98237EFdcbC1C0263fAE07f"
        const val RELAYER = "0x7F8f1810EF2D1965d7Cf96A1C1199e0637727Cc9"
        const val TOP_UP_CONTRACT = "0x4fF6178B58a51Cb74E50254ED1e9ebd4F28Eb2C0"
        const val YIELD_MODULE = "0x2fe5728B90bbB9f2BCacd6e9684deFbaA4F36E90"
        const val USDT = "0xdAC17F958D2ee523a2206206994597C13D831ec7"
        const val TOP_UP_ID = "0xb9de6a93"
    }
}