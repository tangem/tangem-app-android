package com.tangem.data.txhistory.csv.blockpit

import com.google.common.truth.Truth.assertThat
import com.tangem.data.txhistory.blockbook.BlockBookModelFixtures
import com.tangem.data.txhistory.blockbook.BlockBookModelFixtures.BTC_ADDRESS
import com.tangem.data.txhistory.blockbook.BlockBookModelFixtures.BTC_RECIPIENT
import com.tangem.data.txhistory.blockbook.BlockBookModelFixtures.BTC_SENDER
import com.tangem.data.txhistory.blockbook.BlockBookModelFixtures.TRON_ADDRESS
import com.tangem.data.txhistory.blockbook.BlockBookModelFixtures.TRON_OTHER
import com.tangem.domain.models.network.TxInfo
import com.tangem.domain.txhistory.models.BlockBookTransaction
import com.tangem.domain.txhistory.models.EtherscanTransaction
import org.junit.jupiter.api.Test
import java.math.BigDecimal

internal class BlockpitSourceTest {

    @Test
    fun `GIVEN a call of Ethereum WHEN blockBook THEN the structure is the call and the legs, the provider BlockBook`() {
        // Arrange
        val transaction = BlockBookModelFixtures.transaction(
            inputs = listOf(BlockBookModelFixtures.input(ETH_ADDRESS)),
            outputs = listOf(BlockBookModelFixtures.output(ETH_OTHER, value = "1")),
            tokenTransfers = listOf(
                BlockBookModelFixtures.tokenTransfer(ETH_ADDRESS, ETH_OTHER, amount = "5", address = ETH_ADDRESS),
            ),
            call = BlockBookModelFixtures.call(),
        )

        // Act
        val actual = source(transaction, ETH_ADDRESS)

        // Assert
        assertThat(actual).isEqualTo(
            BlockpitSource(provider = "BlockBook", structureLine = "call: present, internal: 0, token: 1"),
        )
    }

    @Test
    fun `GIVEN a bitcoin transaction sent with change WHEN blockBook THEN the structure and the flow of the address are told`() {
        // Arrange
        val transaction = BlockBookModelFixtures.transaction(
            fee = "0.0001",
            inputs = listOf(BlockBookModelFixtures.input(BTC_ADDRESS, value = "1", isOwn = true)),
            outputs = listOf(
                BlockBookModelFixtures.output(BTC_RECIPIENT, value = "0.3", n = 0),
                BlockBookModelFixtures.output(BTC_ADDRESS, value = "0.6999", isOwn = true, n = 1),
            ),
        )

        // Act
        val actual = source(transaction, BTC_ADDRESS)

        // Assert
        assertThat(actual.provider).isEqualTo("BlockBook")
        assertThat(actual.structureLine).isEqualTo("inputs 1 (own 1), outputs 2 (own 1)")
        assertThat(actual.hasMethods).isFalse()
        assertThat(actual.extraLines)
            .containsExactly("flow of the address: inputs 1, outputs 0.6999, network fee 0.0001")
        assertThat(actual.remarks).containsExactly(
            BlockpitRemark(BlockpitCertainty.Assumed, BlockpitRemarkTexts.UTXO_FLOW_REMARK),
        )
    }

    @Test
    fun `GIVEN inputs of other addresses too WHEN blockBook THEN the remark says the amounts are not exact`() {
        // Arrange
        val transaction = BlockBookModelFixtures.transaction(
            fee = "0.0002",
            inputs = listOf(
                BlockBookModelFixtures.input(BTC_ADDRESS, value = "1", isOwn = true, n = 0),
                BlockBookModelFixtures.input(BTC_SENDER, value = "2", n = 1),
            ),
            outputs = listOf(BlockBookModelFixtures.output(BTC_RECIPIENT, value = "2.9998")),
        )

        // Act
        val actual = source(transaction, BTC_ADDRESS)

        // Assert
        assertThat(actual.remarks.map { it.text }).containsExactly(
            BlockpitRemarkTexts.UTXO_FLOW_REMARK,
            BlockpitRemarkTexts.UTXO_SHARED_INPUTS,
        ).inOrder()
    }

    @Test
    fun `GIVEN bitcoin received WHEN blockBook THEN there is no remark about what was sent`() {
        // Arrange
        val transaction = BlockBookModelFixtures.transaction(
            inputs = listOf(BlockBookModelFixtures.input(BTC_SENDER, value = "1")),
            outputs = listOf(BlockBookModelFixtures.output(BTC_ADDRESS, value = "0.9999", isOwn = true)),
        )

        // Act
        val actual = source(transaction, BTC_ADDRESS)

        // Assert
        assertThat(actual.remarks).isEmpty()
    }

    @Test
    fun `GIVEN a Tron transaction WHEN blockBook THEN the contract, the resources and the votes are told`() {
        // Arrange
        val transaction = BlockBookModelFixtures.transaction(
            inputs = listOf(BlockBookModelFixtures.input(TRON_ADDRESS)),
            outputs = listOf(BlockBookModelFixtures.output(TRON_OTHER, value = "0")),
            call = BlockBookModelFixtures.call(),
            tron = BlockBookModelFixtures.tron(
                contractType = "VoteWitnessContract",
                operation = "vote",
                totalFee = "0.271",
                votes = listOf(BlockBookTransaction.Tron.Vote("TTmJPSQpCaRCKGAbqadKbY7wAdJtdiS1t8", 160)),
            ),
        )

        // Act
        val actual = source(transaction, TRON_ADDRESS)

        // Assert
        assertThat(actual.structureLine).isEqualTo("call: present, internal: 0, token: 0")
        assertThat(actual.hasMethods).isTrue()
        assertThat(actual.extraLines).containsExactly(
            "Tron contract VoteWitnessContract, operation vote",
            "Tron resources: bandwidth 283, energy none, network fee 0.271",
            "votes: TTmJPS…S1t8 → 160",
        ).inOrder()
    }

    @Test
    fun `GIVEN a staking contract WHEN blockBook THEN the amounts it names are told`() {
        // Arrange
        val transaction = BlockBookModelFixtures.transaction(
            inputs = listOf(BlockBookModelFixtures.input(TRON_ADDRESS)),
            outputs = listOf(BlockBookModelFixtures.output(TRON_ADDRESS, value = "2")),
            call = BlockBookModelFixtures.call(),
            tron = BlockBookModelFixtures.tron(contractType = "UnfreezeBalanceV2Contract", operation = "unfreeze")
                .copy(unstakeAmount = BigDecimal("2"), claimedVoteReward = BigDecimal("0.173534")),
        )

        // Act
        val actual = source(transaction, TRON_ADDRESS)

        // Assert
        assertThat(actual.extraLines).contains("Tron amounts: unfrozen 2, reward for votes 0.173534")
    }

    @Test
    fun `GIVEN a transaction of Etherscan WHEN etherscan THEN the provider is Etherscan`() {
        // Act
        val actual = BlockpitSource.etherscan(etherscanTransfer())

        // Assert
        assertThat(actual.provider).isEqualTo("Etherscan")
        assertThat(actual.structureLine).isEqualTo("call: present, internal: 0, token: 0")
    }

    private fun source(transaction: BlockBookTransaction, address: String): BlockpitSource =
        BlockpitSource.blockBook(transaction, address)

    private fun etherscanTransfer() = EtherscanTransaction(
        hash = "0xhash",
        blockNumber = 1,
        timestampMillis = 1_000,
        call = EtherscanTransaction.Call(
            from = ETH_ADDRESS,
            to = ETH_OTHER,
            value = BigDecimal.ONE,
            isOutgoing = true,
            status = TxInfo.TransactionStatus.Confirmed,
            fee = BigDecimal("0.001"),
            methodId = null,
            functionName = null,
            callData = null,
        ),
        internalTransfers = emptyList(),
        tokenTransfers = emptyList(),
    )

    private companion object {
        const val ETH_ADDRESS = "0x35D71a34c30f618B333786Af4316c19161b261d2"
        const val ETH_OTHER = "0x91Df2cFD281f523CB2e95D3617C2705E5EA0aFD7"
    }
}