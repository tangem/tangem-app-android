package com.tangem.data.txhistory.etherscan.converter

import com.google.common.truth.Truth.assertThat
import com.tangem.blockchain.transactionhistory.blockchains.polygon.network.EtherscanInternalTransaction
import com.tangem.blockchain.transactionhistory.blockchains.polygon.network.PolygonTransaction
import com.tangem.store.datasource.txhistory.etherscan.db.entity.EtherscanInternalTxEntity
import com.tangem.store.datasource.txhistory.etherscan.db.entity.EtherscanNormalTxEntity
import com.tangem.store.datasource.txhistory.etherscan.db.entity.EtherscanTokenTxEntity
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

internal class EtherscanEntityConverterTest {

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class ToNormalTxEntity {

        @Test
        fun `GIVEN a txlist record WHEN convert THEN every stable field is stored`() {
            // Arrange
            val record = createPolygonTransaction(l1FeesPaid = "7", fee = "9")

            // Act
            val actual = record.toNormalTxEntity(chainId = CHAIN_ID, address = ADDRESS)

            // Assert
            assertThat(actual).isEqualTo(
                EtherscanNormalTxEntity(
                    chainId = CHAIN_ID,
                    address = ADDRESS,
                    blockNumber = 100,
                    transactionIndex = 7,
                    timestampSeconds = 1_790_025_057,
                    hash = HASH,
                    fromAddress = ADDRESS,
                    toAddress = OTHER,
                    value = "5",
                    contractAddress = "",
                    isError = "0",
                    txReceiptStatus = "1",
                    confirmations = "12",
                    gasUsed = "21000",
                    gasPrice = "1000000000",
                    l1FeesPaid = "7",
                    fee = "9",
                    input = "0x095ea7b3",
                    methodId = "0x095ea7b3",
                    functionName = "approve(address spender,uint256 rawAmount)",
                ),
            )
        }

        @Test
        fun `GIVEN a transaction index that is not a number WHEN convert THEN the index is null`() {
            // Arrange
            val record = createPolygonTransaction(transactionIndex = "n/a")

            // Act
            val actual = record.toNormalTxEntity(chainId = CHAIN_ID, address = ADDRESS)

            // Assert
            assertThat(actual?.transactionIndex).isNull()
        }

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN a record that cannot be placed in a block WHEN convert THEN null`(model: UnplacedPolygonModel) {
            // Act
            val actual = model.record.toNormalTxEntity(chainId = CHAIN_ID, address = ADDRESS)

            // Assert
            assertThat(actual).isNull()
        }

        private fun provideTestModels() = unplacedPolygonModels()
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class ToTokenTxEntity {

        @Test
        fun `GIVEN a tokentx record WHEN convert THEN the token and the transfer are stored without the gas`() {
            // Arrange
            val record = createPolygonTransaction(
                from = OTHER,
                to = ADDRESS,
                contractAddress = USDC,
                value = "5000000",
                input = "deprecated",
                isError = null,
                txReceiptStatus = null,
                tokenName = "USD Coin",
                tokenSymbol = "USDC",
                tokenDecimal = "6",
                statusRep = "1",
            )

            // Act
            val actual = record.toTokenTxEntity(chainId = CHAIN_ID, address = ADDRESS, position = 0)

            // Assert
            assertThat(actual).isEqualTo(
                EtherscanTokenTxEntity(
                    chainId = CHAIN_ID,
                    address = ADDRESS,
                    blockNumber = 100,
                    transactionIndex = 7,
                    timestampSeconds = 1_790_025_057,
                    hash = HASH,
                    fromAddress = OTHER,
                    toAddress = ADDRESS,
                    contractAddress = USDC,
                    value = "5000000",
                    tokenName = "USD Coin",
                    tokenSymbol = "USDC",
                    tokenDecimal = "6",
                    statusRep = "1",
                    input = "deprecated",
                    methodId = "0x095ea7b3",
                    functionName = "approve(address spender,uint256 rawAmount)",
                    position = 0,
                ),
            )
        }

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN a record that cannot be placed in a block WHEN convert THEN null`(model: UnplacedPolygonModel) {
            // Act
            val actual = model.record.toTokenTxEntity(chainId = CHAIN_ID, address = ADDRESS, position = 0)

            // Assert
            assertThat(actual).isNull()
        }

        private fun provideTestModels() = unplacedPolygonModels()
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class ToInternalTxEntity {

        @Test
        fun `GIVEN an Etherscan internal record WHEN convert THEN its trace id is stored`() {
            // Arrange
            val record = createInternalTransaction(hash = HASH, traceId = "0_1_1")

            // Act
            val actual = record.toInternalTxEntity(chainId = CHAIN_ID, address = ADDRESS, position = 0)

            // Assert
            assertThat(actual).isEqualTo(
                EtherscanInternalTxEntity(
                    chainId = CHAIN_ID,
                    address = ADDRESS,
                    blockNumber = 100,
                    transactionIndex = 7,
                    timestampSeconds = 1_790_025_057,
                    hash = HASH,
                    fromAddress = OTHER,
                    toAddress = ADDRESS,
                    value = "1000",
                    type = "call",
                    callType = null,
                    isError = "0",
                    traceId = "0_1_1",
                    callIndex = null,
                    position = 0,
                ),
            )
        }

        @Test
        fun `GIVEN a Blockscout internal record WHEN convert THEN the hash comes from transactionHash`() {
            // Arrange
            val record = createInternalTransaction(hash = null, transactionHash = HASH, index = "3", callType = "call")

            // Act
            val actual = record.toInternalTxEntity(chainId = CHAIN_ID, address = ADDRESS, position = 0)

            // Assert
            assertThat(actual?.hash).isEqualTo(HASH)
            assertThat(actual?.callIndex).isEqualTo("3")
            assertThat(actual?.callType).isEqualTo("call")
        }

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN a record that cannot be placed WHEN convert THEN null`(model: UnplacedInternalModel) {
            // Act
            val actual = model.record.toInternalTxEntity(chainId = CHAIN_ID, address = ADDRESS, position = 0)

            // Assert
            assertThat(actual).isNull()
        }

        private fun provideTestModels() = listOf(
            UnplacedInternalModel(record = createInternalTransaction(blockNumber = "n/a")),
            UnplacedInternalModel(record = createInternalTransaction(timeStamp = "n/a")),
            UnplacedInternalModel(record = createInternalTransaction(hash = null, transactionHash = null)),
        )
    }

    @Nested
    inner class ToEntities {

        @Test
        fun `GIVEN records one of which has no block WHEN convert THEN the others stay in order`() {
            // Arrange
            val records = listOf(
                createPolygonTransaction(blockNumber = "300"),
                createPolygonTransaction(blockNumber = null),
                createPolygonTransaction(blockNumber = "100"),
            )

            // Act
            val actual = records.toNormalTxEntities(chainId = CHAIN_ID, address = ADDRESS)

            // Assert
            assertThat(actual.map(EtherscanNormalTxEntity::blockNumber)).containsExactly(300L, 100L).inOrder()
        }

        @Test
        fun `GIVEN token transfers of two transactions WHEN convert THEN positions count per hash from zero`() {
            // Arrange
            val records = listOf(
                createPolygonTransaction(hash = HASH),
                createPolygonTransaction(hash = OTHER_HASH),
                createPolygonTransaction(hash = HASH),
                createPolygonTransaction(hash = HASH),
            )

            // Act
            val actual = records.toTokenTxEntities(chainId = CHAIN_ID, address = ADDRESS)

            // Assert
            assertThat(actual.map { it.hash to it.position }).containsExactly(
                HASH to 0,
                OTHER_HASH to 0,
                HASH to 1,
                HASH to 2,
            ).inOrder()
        }

        @Test
        fun `GIVEN a skipped token transfer in a transaction WHEN convert THEN the others keep their place`() {
            // Arrange
            val records = listOf(
                createPolygonTransaction(hash = HASH, blockNumber = null),
                createPolygonTransaction(hash = HASH),
            )

            // Act
            val actual = records.toTokenTxEntities(chainId = CHAIN_ID, address = ADDRESS)

            // Assert
            assertThat(actual.map { it.hash to it.position }).containsExactly(HASH to 1)
        }

        @Test
        fun `GIVEN internal transfers of two transactions WHEN convert THEN positions count per hash from zero`() {
            // Arrange
            val records = listOf(
                createInternalTransaction(hash = HASH),
                createInternalTransaction(hash = null, transactionHash = OTHER_HASH),
                createInternalTransaction(hash = HASH),
            )

            // Act
            val actual = records.toInternalTxEntities(chainId = CHAIN_ID, address = ADDRESS)

            // Assert
            assertThat(actual.map { it.hash to it.position }).containsExactly(
                HASH to 0,
                OTHER_HASH to 0,
                HASH to 1,
            ).inOrder()
        }
    }

    data class UnplacedPolygonModel(val record: PolygonTransaction)

    data class UnplacedInternalModel(val record: EtherscanInternalTransaction)

    private fun unplacedPolygonModels() = listOf(
        UnplacedPolygonModel(record = createPolygonTransaction(blockNumber = null)),
        UnplacedPolygonModel(record = createPolygonTransaction(blockNumber = "n/a")),
        UnplacedPolygonModel(record = createPolygonTransaction(timeStamp = "n/a")),
    )

    @Suppress("LongParameterList")
    private fun createPolygonTransaction(
        blockNumber: String? = "100",
        timeStamp: String = "1790025057",
        transactionIndex: String? = "7",
        hash: String = HASH,
        from: String = ADDRESS,
        to: String? = OTHER,
        contractAddress: String? = "",
        value: String = "5",
        input: String = "0x095ea7b3",
        isError: String? = "0",
        txReceiptStatus: String? = "1",
        l1FeesPaid: String? = null,
        fee: String? = null,
        tokenName: String? = null,
        tokenSymbol: String? = null,
        tokenDecimal: String? = null,
        statusRep: String? = null,
    ) = PolygonTransaction(
        confirmations = "12",
        contractAddress = contractAddress,
        from = from,
        functionName = "approve(address spender,uint256 rawAmount)",
        methodId = "0x095ea7b3",
        gasPrice = "1000000000",
        gasUsed = "21000",
        hash = hash,
        isError = isError,
        timeStamp = timeStamp,
        to = to,
        txReceiptStatus = txReceiptStatus,
        value = value,
        input = input,
        blockNumber = blockNumber,
        transactionIndex = transactionIndex,
        tokenName = tokenName,
        tokenSymbol = tokenSymbol,
        tokenDecimal = tokenDecimal,
        statusRep = statusRep,
        l1FeesPaid = l1FeesPaid,
        fee = fee,
    )

    @Suppress("LongParameterList")
    private fun createInternalTransaction(
        blockNumber: String = "100",
        timeStamp: String = "1790025057",
        hash: String? = HASH,
        transactionHash: String? = null,
        traceId: String? = null,
        index: String? = null,
        callType: String? = null,
    ) = EtherscanInternalTransaction(
        blockNumber = blockNumber,
        timeStamp = timeStamp,
        hash = hash,
        from = OTHER,
        to = ADDRESS,
        value = "1000",
        type = "call",
        isError = "0",
        transactionHash = transactionHash,
        traceId = traceId,
        index = index,
        callType = callType,
        transactionIndex = "7",
    )

    private companion object {
        const val CHAIN_ID = 137L
        const val ADDRESS = "0x4cd2b9a4197dd56e8bde666691a18b2bfa9d3c74"
        const val OTHER = "0x2c6e7c809ac1adf71c6dd0d67d488d2938eff69a"
        const val USDC = "0x3c499c542cef5e3811e1192ce70d8cc03d5c3359"
        const val HASH = "0x0000000000000000000000000000000000000000000000000000000000000001"
        const val OTHER_HASH = "0x0000000000000000000000000000000000000000000000000000000000000002"
    }
}