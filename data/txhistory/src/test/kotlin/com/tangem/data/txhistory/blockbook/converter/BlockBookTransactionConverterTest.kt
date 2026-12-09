package com.tangem.data.txhistory.blockbook.converter

import com.google.common.truth.Truth.assertThat
import com.tangem.data.txhistory.blockbook.BlockBookFixtures.ADDRESS
import com.tangem.data.txhistory.blockbook.BlockBookFixtures.CONTRACT
import com.tangem.data.txhistory.blockbook.BlockBookFixtures.OTHER
import com.tangem.domain.models.network.SdkToken
import com.tangem.domain.models.network.TxInfo
import com.tangem.domain.txhistory.models.BlockBookTransaction
import com.tangem.store.datasource.txhistory.blockbook.db.entity.BlockBookInputEntity
import com.tangem.store.datasource.txhistory.blockbook.db.entity.BlockBookInternalTransferEntity
import com.tangem.store.datasource.txhistory.blockbook.db.entity.BlockBookOutputEntity
import com.tangem.store.datasource.txhistory.blockbook.db.entity.BlockBookTokenTransferEntity
import com.tangem.store.datasource.txhistory.blockbook.db.entity.BlockBookTronVoteEntity
import com.tangem.store.datasource.txhistory.blockbook.db.entity.BlockBookTxEntity
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import java.math.BigDecimal
import java.math.BigInteger

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class BlockBookTransactionConverterTest {

    private val converter = BlockBookTransactionConverter(address = ADDRESS, coinDecimals = 18)

    @Test
    fun `GIVEN the rows of a transaction WHEN convert THEN the parts are put together in whole units`() {
        // Arrange
        val rows = rows(
            transactions = listOf(tx(txid = "0xtx1", blockHeight = 100, value = "1500000000000000000", fees = "21000")),
            inputs = listOf(input("0xtx1", n = 1, address = OTHER), input("0xtx1", n = 0, address = ADDRESS)),
            outputs = listOf(output("0xtx1", n = 0, address = OTHER, value = "1500000000000000000")),
            tokenTransfers = listOf(tokenTransfer("0xtx1", from = ADDRESS, to = OTHER, value = "2500000")),
            internalTransfers = listOf(internalTransfer("0xtx1", from = OTHER, to = ADDRESS, value = "10")),
        )

        // Act
        val actual = converter.convert(rows).single()

        // Assert
        assertThat(actual.txid).isEqualTo("0xtx1")
        assertThat(actual.blockHeight).isEqualTo(100L)
        assertThat(actual.timestampMillis).isEqualTo(1_700_000_000_000L)
        assertThat(actual.value).isEqualTo(units("1500000000000000000", 18))
        assertThat(actual.fee).isEqualTo(units("21000", 18))
        assertThat(actual.inputs.map { it.n to it.addresses }).containsExactly(
            0 to listOf(ADDRESS),
            1 to listOf(OTHER),
        ).inOrder()
        assertThat(actual.outputs.single().value).isEqualTo(units("1500000000000000000", 18))
        assertThat(actual.tokenTransfers).containsExactly(
            BlockBookTransaction.TokenTransfer(
                from = ADDRESS,
                to = OTHER,
                token = SdkToken(name = "USD Coin", symbol = "USDC", contractAddress = CONTRACT, decimals = 6),
                standard = "ERC20",
                amount = units("2500000", 6),
                multiTokenValues = emptyList(),
                isOutgoing = true,
            ),
        )
        assertThat(actual.internalTransfers).containsExactly(
            BlockBookTransaction.InternalTransfer(
                from = OTHER,
                to = ADDRESS,
                amount = units("10", 18),
                type = 0,
                isOutgoing = false,
            ),
        )
    }

    @Test
    fun `GIVEN transactions of several blocks WHEN convert THEN the newest block is first and a block keeps its order`() {
        // Arrange
        val rows = rows(
            transactions = listOf(
                tx(txid = "0xb", blockHeight = 100, listPosition = 5),
                tx(txid = "0xc", blockHeight = 300, listPosition = 9),
                tx(txid = "0xa", blockHeight = 100, listPosition = 7),
            ),
        )

        // Act
        val actual = converter.convert(rows)

        // Assert
        assertThat(actual.map { it.txid }).containsExactly("0xc", "0xb", "0xa").inOrder()
    }

    @Test
    fun `GIVEN a transfer of an unreadable token WHEN convert THEN the transfer is left out and the transaction stays`() {
        // Arrange
        val rows = rows(
            transactions = listOf(tx(txid = "0xtx1")),
            tokenTransfers = listOf(
                tokenTransfer("0xtx1", from = ADDRESS, to = OTHER, position = 0, decimals = null),
                tokenTransfer("0xtx1", from = ADDRESS, to = OTHER, position = 1, contract = null),
                tokenTransfer("0xtx1", from = ADDRESS, to = OTHER, position = 2),
            ),
        )

        // Act
        val actual = converter.convert(rows).single()

        // Assert
        assertThat(actual.tokenTransfers).hasSize(1)
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class TokenAmount {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN a token standard WHEN convert THEN only a fungible token has an amount`(model: StandardModel) {
            // Arrange
            val rows = rows(
                transactions = listOf(tx(txid = "0xtx1")),
                tokenTransfers = listOf(
                    tokenTransfer("0xtx1", from = OTHER, to = ADDRESS, value = "3000000", standard = model.standard),
                ),
            )

            // Act
            val actual = converter.convert(rows).single().tokenTransfers.single()

            // Assert
            assertThat(actual.amount).isEqualTo(model.expected)
        }

        private fun provideTestModels() = listOf(
            StandardModel(standard = "ERC20", expected = units("3000000", 6)),
            StandardModel(standard = "TRC20", expected = units("3000000", 6)),
            StandardModel(standard = null, expected = units("3000000", 6)),
            StandardModel(standard = "ERC721", expected = null),
            StandardModel(standard = "ERC1155", expected = null),
        )
    }

    @Test
    fun `GIVEN the token ids of an ERC-1155 transfer WHEN convert THEN they are read as id and value pairs`() {
        // Arrange
        val rows = rows(
            transactions = listOf(tx(txid = "0xtx1")),
            tokenTransfers = listOf(
                tokenTransfer(
                    "0xtx1",
                    from = OTHER,
                    to = ADDRESS,
                    value = null,
                    standard = "ERC1155",
                    multiTokenValues = "952518707:1,565187195:3",
                ),
            ),
        )

        // Act
        val actual = converter.convert(rows).single().tokenTransfers.single()

        // Assert
        assertThat(actual.multiTokenValues).containsExactly(
            BlockBookTransaction.MultiTokenValue(id = "952518707", value = BigInteger.ONE),
            BlockBookTransaction.MultiTokenValue(id = "565187195", value = BigInteger.valueOf(3)),
        ).inOrder()
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class CallStatus {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN the status of a call WHEN convert THEN it is read as the status of the transaction`(
            model: StatusModel,
        ) {
            // Arrange
            val rows = rows(transactions = listOf(tx(txid = "0xtx1", evmStatus = model.evmStatus)))

            // Act
            val actual = converter.convert(rows).single().call?.status

            // Assert
            assertThat(actual).isEqualTo(model.expected)
        }

        private fun provideTestModels() = listOf(
            StatusModel(evmStatus = 1, expected = TxInfo.TransactionStatus.Confirmed),
            StatusModel(evmStatus = 0, expected = TxInfo.TransactionStatus.Failed),
            StatusModel(evmStatus = -1, expected = TxInfo.TransactionStatus.Unconfirmed),
            StatusModel(evmStatus = null, expected = null),
            StatusModel(evmStatus = 7, expected = null),
        )
    }

    @Test
    fun `GIVEN the call data WHEN convert THEN a plain transfer has none and a call keeps its input`() {
        // Arrange
        val rows = rows(
            transactions = listOf(
                tx(txid = "0xplain", evmStatus = 1, input = "0x"),
                tx(txid = "0xcall", evmStatus = 1, input = "0xa9059cbb0000", methodId = "0xa9059cbb"),
            ),
        )

        // Act
        val actual = converter.convert(rows).associateBy { it.txid }

        // Assert
        assertThat(actual.getValue("0xplain").call?.callData).isNull()
        assertThat(actual.getValue("0xcall").call?.callData).isEqualTo("0xa9059cbb0000")
        assertThat(actual.getValue("0xcall").call?.methodId).isEqualTo("0xa9059cbb")
    }

    @Test
    fun `GIVEN the prices of a call WHEN convert THEN they stay in the smallest unit`() {
        // Arrange
        val rows = rows(
            transactions = listOf(
                tx(txid = "0xtx1", evmStatus = 1).copy(
                    nonce = 9,
                    gasLimit = 50_000,
                    gasUsed = 40_000,
                    gasPrice = "2000000000",
                    maxFeePerGas = "3000000000",
                    createdContract = "",
                    error = "",
                ),
            ),
        )

        // Act
        val actual = converter.convert(rows).single().call!!

        // Assert
        assertThat(actual.gasPrice).isEqualTo(BigInteger.valueOf(2_000_000_000))
        assertThat(actual.maxFeePerGas).isEqualTo(BigInteger.valueOf(3_000_000_000))
        assertThat(actual.gasLimit).isEqualTo(50_000L)
        assertThat(actual.createdContract).isNull()
        assertThat(actual.error).isNull()
    }

    @Test
    fun `GIVEN a UTXO transaction WHEN convert THEN it has no call and no Tron data`() {
        // Arrange
        val rows = rows(transactions = listOf(tx(txid = "0xtx1", evmStatus = null)))

        // Act
        val actual = converter.convert(rows).single()

        // Assert
        assertThat(actual.call).isNull()
        assertThat(actual.tron).isNull()
    }

    @Test
    fun `GIVEN the Tron columns WHEN convert THEN the coin is read in TRX and the votes are put in`() {
        // Arrange
        val tronConverter = BlockBookTransactionConverter(address = ADDRESS, coinDecimals = 6)
        val rows = rows(
            transactions = listOf(
                tx(txid = "0xtx1", evmStatus = 1).copy(
                    tronContractType = "VoteWitnessContract",
                    tronOperation = "vote",
                    tronResource = "energy",
                    tronStakeAmount = "2000000",
                    tronClaimedVoteReward = "173534",
                    tronBandwidthUsage = "283",
                    tronEnergyUsage = "64285",
                    tronTotalFee = "271000",
                ),
            ),
            votes = listOf(
                BlockBookTronVoteEntity("TRX", ADDRESS, "0xtx1", 1, "TValidator2", "5"),
                BlockBookTronVoteEntity("TRX", ADDRESS, "0xtx1", 0, "TValidator1", "160"),
            ),
        )

        // Act
        val actual = tronConverter.convert(rows).single().tron!!

        // Assert
        assertThat(actual.contractType).isEqualTo("VoteWitnessContract")
        assertThat(actual.stakeAmount).isEqualTo(units("2000000", 6))
        assertThat(actual.claimedVoteReward).isEqualTo(units("173534", 6))
        assertThat(actual.totalFee).isEqualTo(units("271000", 6))
        assertThat(actual.bandwidthUsage).isEqualTo(283L)
        assertThat(actual.energyUsage).isEqualTo(64_285L)
        assertThat(actual.votes).containsExactly(
            BlockBookTransaction.Tron.Vote("TValidator1", 160L),
            BlockBookTransaction.Tron.Vote("TValidator2", 5L),
        ).inOrder()
    }

    @Test
    fun `GIVEN an amount that is not a number WHEN convert THEN it is none`() {
        // Arrange
        val rows = rows(
            transactions = listOf(tx(txid = "0xtx1", value = "not a number", fees = "")),
            outputs = listOf(output("0xtx1", n = 0, address = OTHER, value = "x")),
        )

        // Act
        val actual = converter.convert(rows).single()

        // Assert
        assertThat(actual.value).isNull()
        assertThat(actual.fee).isNull()
        assertThat(actual.outputs.single().value).isNull()
    }

    data class StandardModel(val standard: String?, val expected: BigDecimal?)

    data class StatusModel(val evmStatus: Int?, val expected: TxInfo.TransactionStatus?)

    private fun units(raw: String, decimals: Int) = BigDecimal(raw).movePointLeft(decimals)

    private fun rows(
        transactions: List<BlockBookTxEntity>,
        inputs: List<BlockBookInputEntity> = emptyList(),
        outputs: List<BlockBookOutputEntity> = emptyList(),
        tokenTransfers: List<BlockBookTokenTransferEntity> = emptyList(),
        internalTransfers: List<BlockBookInternalTransferEntity> = emptyList(),
        votes: List<BlockBookTronVoteEntity> = emptyList(),
    ) = BlockBookTransactionConverter.Rows(transactions, inputs, outputs, tokenTransfers, internalTransfers, votes)

    @Suppress("LongParameterList")
    private fun tx(
        txid: String,
        blockHeight: Long = 100,
        value: String = "0",
        fees: String = "0",
        evmStatus: Int? = null,
        input: String? = null,
        methodId: String? = null,
        listPosition: Int = 0,
    ) = BlockBookTxEntity(
        blockchain = "ETH",
        address = ADDRESS,
        txid = txid,
        blockHeight = blockHeight,
        listPosition = listPosition,
        blockHash = null,
        blockTimeSeconds = 1_700_000_000,
        confirmations = 7,
        value = value,
        valueIn = null,
        fees = fees,
        evmStatus = evmStatus,
        nonce = null,
        gasLimit = null,
        gasUsed = null,
        gasPrice = null,
        effectiveGasPrice = null,
        maxFeePerGas = null,
        maxPriorityFeePerGas = null,
        baseFeePerGas = null,
        evmType = null,
        createdContract = null,
        error = null,
        input = input,
        methodId = methodId,
        methodName = null,
        tronContractType = null,
        tronOperation = null,
        tronResource = null,
        tronResult = null,
        tronStakeAmount = null,
        tronUnstakeAmount = null,
        tronDelegateAmount = null,
        tronDelegateTo = null,
        tronClaimedVoteReward = null,
        tronWithdrawnUnfreeze = null,
        tronBandwidthUsage = null,
        tronBandwidthFee = null,
        tronEnergyUsage = null,
        tronEnergyUsageTotal = null,
        tronEnergyFee = null,
        tronFeeLimit = null,
        tronTotalFee = null,
    )

    private fun input(txid: String, n: Int, address: String) = BlockBookInputEntity(
        blockchain = "ETH",
        address = ADDRESS,
        txid = txid,
        n = n,
        addresses = address,
        isAddress = true,
        isOwn = null,
        value = null,
        previousTxid = null,
        previousVout = null,
        sequence = null,
    )

    private fun output(txid: String, n: Int, address: String, value: String) = BlockBookOutputEntity(
        blockchain = "ETH",
        address = ADDRESS,
        txid = txid,
        n = n,
        addresses = address,
        isAddress = true,
        isOwn = null,
        value = value,
        isSpent = null,
    )

    @Suppress("LongParameterList")
    private fun tokenTransfer(
        txid: String,
        from: String,
        to: String,
        position: Int = 0,
        value: String? = "1000000",
        decimals: Int? = 6,
        contract: String? = CONTRACT,
        standard: String? = "ERC20",
        multiTokenValues: String? = null,
    ) = BlockBookTokenTransferEntity(
        blockchain = "ETH",
        address = ADDRESS,
        txid = txid,
        position = position,
        standard = standard,
        fromAddress = from,
        toAddress = to,
        contractAddress = contract,
        tokenName = "USD Coin",
        tokenSymbol = "USDC",
        tokenDecimals = decimals,
        value = value,
        multiTokenValues = multiTokenValues,
    )

    private fun internalTransfer(txid: String, from: String, to: String, value: String) =
        BlockBookInternalTransferEntity(
            blockchain = "ETH",
            address = ADDRESS,
            txid = txid,
            position = 0,
            type = 0,
            fromAddress = from,
            toAddress = to,
            value = value,
        )
}