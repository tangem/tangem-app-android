package com.tangem.data.txhistory.blockbook.converter

import com.google.common.truth.Truth.assertThat
import com.tangem.blockchain.network.blockbook.network.responses.GetAddressResponse.Transaction
import com.tangem.data.txhistory.blockbook.BlockBookFixtures
import com.tangem.data.txhistory.blockbook.BlockBookFixtures.ADDRESS
import com.tangem.data.txhistory.blockbook.BlockBookFixtures.CONTRACT
import com.tangem.data.txhistory.blockbook.BlockBookFixtures.EXTRA
import com.tangem.data.txhistory.blockbook.BlockBookFixtures.OTHER
import com.tangem.data.txhistory.blockbook.BlockBookFixtures.TIME_SECONDS
import com.tangem.store.datasource.txhistory.blockbook.db.entity.BlockBookInputEntity
import com.tangem.store.datasource.txhistory.blockbook.db.entity.BlockBookOutputEntity
import com.tangem.store.datasource.txhistory.blockbook.db.entity.BlockBookTokenTransferEntity
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class BlockBookEntityConverterTest {

    @Test
    fun `GIVEN a UTXO transaction WHEN toRows THEN the transaction and its inputs and outputs are stored as sent`() {
        // Arrange
        val tx = BlockBookFixtures.transaction(
            txid = "abc",
            blockHeight = 977_671,
            value = "489028",
            fees = "950",
            vin = listOf(
                BlockBookFixtures.vin("bc1qsender", value = "489978", n = 0).copy(
                    txid = "prev",
                    vout = 1,
                    sequence = 4_294_967_293,
                ),
            ),
            vout = listOf(
                BlockBookFixtures.vout("bc1qown", value = "2261", n = 0, isOwn = true),
                BlockBookFixtures.vout("bc1qsender", value = "486767", n = 1).copy(isSpent = true),
            ),
        ).copy(valueIn = "489978")

        // Act
        val actual = tx.toRows(blockchain = "BTC", address = "bc1qown")!!

        // Assert
        assertThat(actual.tx.txid).isEqualTo("abc")
        assertThat(actual.tx.blockHeight).isEqualTo(977_671L)
        assertThat(actual.tx.blockTimeSeconds).isEqualTo(TIME_SECONDS.toLong())
        assertThat(actual.tx.valueIn).isEqualTo("489978")
        assertThat(actual.tx.fees).isEqualTo("950")
        assertThat(actual.inputs).containsExactly(
            BlockBookInputEntity(
                blockchain = "BTC",
                address = "bc1qown",
                txid = "abc",
                n = 0,
                addresses = "bc1qsender",
                isAddress = true,
                isOwn = null,
                value = "489978",
                previousTxid = "prev",
                previousVout = 1,
                sequence = 4_294_967_293,
            ),
        )
        assertThat(actual.outputs).containsExactly(
            BlockBookOutputEntity("BTC", "bc1qown", "abc", 0, "bc1qown", true, true, "2261", null),
            BlockBookOutputEntity("BTC", "bc1qown", "abc", 1, "bc1qsender", true, null, "486767", true),
        )
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN a transaction WHEN toRows THEN it is stored only when it has a block`(model: BlockHeightModel) {
        // Arrange
        val tx = BlockBookFixtures.transaction(blockHeight = model.blockHeight)

        // Act
        val actual = tx.toRows(blockchain = "ETH", address = ADDRESS)

        // Assert
        assertThat(actual == null).isEqualTo(model.isSkipped)
    }

    @Test
    fun `GIVEN transfers of other addresses WHEN toRows THEN only the transfers of the address are stored in place`() {
        // Arrange
        val tx = BlockBookFixtures.transaction(
            tokenTransfers = listOf(
                BlockBookFixtures.tokenTransfer(from = OTHER, to = "0xstranger"),
                BlockBookFixtures.tokenTransfer(from = ADDRESS.lowercase(), to = OTHER, value = "7"),
                BlockBookFixtures.tokenTransfer(from = "0xstranger", to = "0xanother"),
                BlockBookFixtures.tokenTransfer(from = OTHER, to = ADDRESS, value = "9"),
            ),
            ethereumSpecific = BlockBookFixtures.ethereumSpecific(
                internalTransfers = listOf(
                    BlockBookFixtures.internalTransfer(from = OTHER, to = "0xstranger"),
                    BlockBookFixtures.internalTransfer(from = OTHER, to = ADDRESS, value = "11"),
                ),
            ),
        )

        // Act
        val actual = tx.toRows(blockchain = "ETH", address = ADDRESS)!!

        // Assert
        assertThat(actual.tokenTransfers.map { it.position to it.value }).containsExactly(1 to "7", 3 to "9").inOrder()
        assertThat(actual.internalTransfers.map { it.position to it.value }).containsExactly(1 to "11")
    }

    @Test
    fun `GIVEN additional addresses WHEN toRows THEN their transfers stay too in any letter case`() {
        // Arrange
        val tx = BlockBookFixtures.transaction(
            tokenTransfers = listOf(
                BlockBookFixtures.tokenTransfer(from = OTHER, to = "0xstranger"),
                BlockBookFixtures.tokenTransfer(from = OTHER, to = EXTRA, value = "7"),
                BlockBookFixtures.tokenTransfer(from = ADDRESS, to = OTHER, value = "9"),
            ),
            ethereumSpecific = BlockBookFixtures.ethereumSpecific(
                internalTransfers = listOf(
                    BlockBookFixtures.internalTransfer(from = EXTRA, to = OTHER, value = "11"),
                    BlockBookFixtures.internalTransfer(from = OTHER, to = "0xstranger"),
                ),
            ),
        )

        // Act
        val actual = tx.toRows(blockchain = "ETH", address = ADDRESS, additionalAddresses = listOf(EXTRA.lowercase()))!!

        // Assert
        assertThat(actual.tokenTransfers.map { it.position to it.value }).containsExactly(1 to "7", 2 to "9").inOrder()
        assertThat(actual.internalTransfers.map { it.position to it.value }).containsExactly(0 to "11")
        assertThat(actual.tx.address).isEqualTo(ADDRESS)
    }

    @Test
    fun `GIVEN a place in the list WHEN toRows THEN the transaction stores it`() {
        // Arrange
        val tx = BlockBookFixtures.transaction()

        // Act
        val actual = tx.toRows(blockchain = "ETH", address = ADDRESS, listPosition = 1_042)!!

        // Assert
        assertThat(actual.tx.listPosition).isEqualTo(1_042)
    }

    @Test
    fun `GIVEN a page WHEN toRows THEN each transaction keeps its place and an unconfirmed one leaves it empty`() {
        // Arrange
        val page = listOf(
            BlockBookFixtures.transaction(txid = "first", blockHeight = 100),
            BlockBookFixtures.transaction(txid = "pending", blockHeight = -1),
            BlockBookFixtures.transaction(txid = "third", blockHeight = 100),
        )

        // Act
        val actual = page.toRows(blockchain = "ETH", address = ADDRESS, firstListPosition = 2_000)

        // Assert
        assertThat(actual.map { it.tx.txid to it.tx.listPosition }).containsExactly(
            "first" to 2_000,
            "third" to 2_002,
        ).inOrder()
    }

    @Test
    fun `GIVEN a token transfer WHEN toRows THEN the token and the amount are stored as sent`() {
        // Arrange
        val tx = BlockBookFixtures.transaction(
            tokenTransfers = listOf(BlockBookFixtures.tokenTransfer(from = ADDRESS, to = OTHER, value = "1000000")),
        )

        // Act
        val actual = tx.toRows(blockchain = "ETH", address = ADDRESS)!!

        // Assert
        assertThat(actual.tokenTransfers).containsExactly(
            BlockBookTokenTransferEntity(
                blockchain = "ETH",
                address = ADDRESS,
                txid = "0xtx1",
                position = 0,
                standard = "ERC20",
                fromAddress = ADDRESS,
                toAddress = OTHER,
                contractAddress = CONTRACT,
                tokenName = "USD Coin",
                tokenSymbol = "USDC",
                tokenDecimals = 6,
                value = "1000000",
                multiTokenValues = null,
            ),
        )
    }

    @Test
    fun `GIVEN an ERC-1155 transfer WHEN toRows THEN the token ids are stored as id and value pairs`() {
        // Arrange
        val tx = BlockBookFixtures.transaction(
            tokenTransfers = listOf(
                BlockBookFixtures.tokenTransfer(
                    from = OTHER,
                    to = ADDRESS,
                    value = null,
                    standard = "ERC1155",
                    multiTokenValues = listOf(
                        Transaction.TokenTransfer.MultiTokenValue(id = "952518707", value = "1"),
                        Transaction.TokenTransfer.MultiTokenValue(id = "565187195", value = "3"),
                    ),
                ),
            ),
        )

        // Act
        val actual = tx.toRows(blockchain = "ETH", address = ADDRESS)!!

        // Assert
        assertThat(actual.tokenTransfers.single().multiTokenValues).isEqualTo("952518707:1,565187195:3")
    }

    @Test
    fun `GIVEN the Ethereum specific data WHEN toRows THEN the call is stored as sent`() {
        // Arrange
        val tx = BlockBookFixtures.transaction(
            ethereumSpecific = BlockBookFixtures.ethereumSpecific(status = Transaction.StatusType.FAILURE),
        )

        // Act
        val actual = tx.toRows(blockchain = "ETH", address = ADDRESS)!!.tx

        // Assert
        assertThat(actual.evmStatus).isEqualTo(0)
        assertThat(actual.nonce).isEqualTo(9)
        assertThat(actual.gasLimit).isEqualTo(50_000L)
        assertThat(actual.gasUsed).isEqualTo(40_000L)
        assertThat(actual.gasPrice).isEqualTo("2000000000")
        assertThat(actual.effectiveGasPrice).isEqualTo("1900000000")
        assertThat(actual.maxFeePerGas).isEqualTo("3000000000")
        assertThat(actual.maxPriorityFeePerGas).isEqualTo("100000000")
        assertThat(actual.baseFeePerGas).isEqualTo("1800000000")
        assertThat(actual.evmType).isEqualTo(2)
        assertThat(actual.input).isEqualTo("0xa9059cbb0000")
        assertThat(actual.methodId).isEqualTo("0xa9059cbb")
        assertThat(actual.methodName).isEqualTo("Transfer")
    }

    @Test
    fun `GIVEN a plain transfer WHEN toRows THEN an empty method id is stored as none`() {
        // Arrange
        val tx = BlockBookFixtures.transaction(
            ethereumSpecific = BlockBookFixtures.ethereumSpecific(
                data = "0x",
                parsedData = Transaction.EthereumSpecific.ParsedData(methodId = "", name = "Transfer"),
            ),
        )

        // Act
        val actual = tx.toRows(blockchain = "ETH", address = ADDRESS)!!.tx

        // Assert
        assertThat(actual.methodId).isNull()
        assertThat(actual.methodName).isEqualTo("Transfer")
    }

    @Test
    fun `GIVEN a Tron payload WHEN toRows THEN its fields and its votes are stored`() {
        // Arrange
        val payload = Transaction.ChainExtraData.Payload(
            contractType = "VoteWitnessContract",
            operation = "vote",
            bandwidthUsage = "283",
            votes = listOf(
                Transaction.ChainExtraData.Payload.Vote(address = "TValidator1", count = "160"),
                Transaction.ChainExtraData.Payload.Vote(address = "TValidator2", count = "5"),
            ),
            claimedVoteReward = "173534",
            totalFee = "271000",
            bandwidthFee = "268000",
            energyUsage = "64285",
            stakeAmount = "2000000",
            resource = "energy",
        )
        val tx = BlockBookFixtures.transaction(
            chainExtraData = Transaction.ChainExtraData(payloadType = "tron", payload = payload),
        )

        // Act
        val actual = tx.toRows(blockchain = "TRX", address = ADDRESS)!!

        // Assert
        assertThat(actual.tx.tronContractType).isEqualTo("VoteWitnessContract")
        assertThat(actual.tx.tronOperation).isEqualTo("vote")
        assertThat(actual.tx.tronBandwidthUsage).isEqualTo("283")
        assertThat(actual.tx.tronClaimedVoteReward).isEqualTo("173534")
        assertThat(actual.tx.tronTotalFee).isEqualTo("271000")
        assertThat(actual.tx.tronBandwidthFee).isEqualTo("268000")
        assertThat(actual.tx.tronEnergyUsage).isEqualTo("64285")
        assertThat(actual.tx.tronStakeAmount).isEqualTo("2000000")
        assertThat(actual.tx.tronResource).isEqualTo("energy")
        assertThat(actual.votes.map { it.position to it.validatorAddress to it.voteCount }).containsExactly(
            0 to "TValidator1" to "160",
            1 to "TValidator2" to "5",
        ).inOrder()
    }

    @Test
    fun `GIVEN inputs and outputs without a place WHEN toRows THEN their list order is the place`() {
        // Arrange
        val tx = BlockBookFixtures.transaction(
            vin = listOf(BlockBookFixtures.vin("a", n = null), BlockBookFixtures.vin("b", n = null)),
            vout = listOf(BlockBookFixtures.vout("c", value = "1", n = null)),
        )

        // Act
        val actual = tx.toRows(blockchain = "BTC", address = "a")!!

        // Assert
        assertThat(actual.inputs.map { it.n }).containsExactly(0, 1).inOrder()
        assertThat(actual.outputs.map { it.n }).containsExactly(0)
    }

    @Test
    fun `GIVEN a page with an unconfirmed transaction WHEN toRows THEN it is left out`() {
        // Arrange
        val page = listOf(
            BlockBookFixtures.transaction(txid = "pending", blockHeight = -1),
            BlockBookFixtures.transaction(txid = "mined", blockHeight = 100),
        )

        // Act
        val actual = page.toRows(blockchain = "ETH", address = ADDRESS)

        // Assert
        assertThat(actual.map { it.tx.txid }).containsExactly("mined")
    }

    data class BlockHeightModel(val blockHeight: Long?, val isSkipped: Boolean)

    private fun provideTestModels() = listOf(
        BlockHeightModel(blockHeight = 100, isSkipped = false),
        BlockHeightModel(blockHeight = null, isSkipped = true),
        BlockHeightModel(blockHeight = 0, isSkipped = true),
        BlockHeightModel(blockHeight = -1, isSkipped = true),
    )
}