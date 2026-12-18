package com.tangem.data.txhistory.etherscan.converter

import com.google.common.truth.Truth.assertThat
import com.tangem.domain.models.network.SdkToken
import com.tangem.domain.models.network.TxInfo
import com.tangem.domain.txhistory.models.EtherscanTransaction
import com.tangem.store.datasource.txhistory.etherscan.db.entity.EtherscanInternalTxEntity
import com.tangem.store.datasource.txhistory.etherscan.db.entity.EtherscanNormalTxEntity
import com.tangem.store.datasource.txhistory.etherscan.db.entity.EtherscanTokenTxEntity
import org.junit.jupiter.api.Test
import java.math.BigDecimal

internal class EtherscanTransactionConverterTest {

    private val converter = EtherscanTransactionConverter(address = ADDRESS, coinDecimals = COIN_DECIMALS)

    @Test
    fun `GIVEN a hash in all three lists WHEN convert THEN one transaction with every part and derived field`() {
        // Arrange
        val rows = EtherscanTransactionConverter.Rows(
            normal = listOf(
                normalRow(
                    toAddress = ROUTER,
                    value = "0",
                    gasUsed = "100000",
                    gasPrice = "2000000000",
                    methodId = "0x07ed2379",
                    functionName = "swap(address executor,tuple desc,bytes data)",
                    input = "0x07ed2379000000",
                ),
            ),
            token = listOf(
                tokenRow(
                    fromAddress = ADDRESS,
                    toAddress = ROUTER,
                    value = "21000000",
                    methodId = "0x07ed2379",
                    functionName = "swap(address executor,tuple desc,bytes data)",
                ),
            ),
            internal = listOf(
                internalRow(fromAddress = ROUTER, toAddress = ADDRESS, value = "217876000000000000000", traceId = "0_1"),
            ),
        )

        // Act
        val actual = converter.convert(rows)

        // Assert
        assertThat(actual).containsExactly(
            EtherscanTransaction(
                hash = HASH_1,
                blockNumber = 100,
                timestampMillis = 1_790_025_057_000,
                call = EtherscanTransaction.Call(
                    from = ADDRESS,
                    to = ROUTER,
                    value = coin("0"),
                    isOutgoing = true,
                    status = TxInfo.TransactionStatus.Confirmed,
                    fee = coin("200000000000000"),
                    methodId = "0x07ed2379",
                    functionName = "swap(address executor,tuple desc,bytes data)",
                    callData = "0x07ed2379000000",
                ),
                internalTransfers = listOf(
                    EtherscanTransaction.InternalTransfer(
                        from = ROUTER,
                        to = ADDRESS,
                        amount = coin("217876000000000000000"),
                        isOutgoing = false,
                        type = "call",
                        traceId = "0_1",
                        status = TxInfo.TransactionStatus.Confirmed,
                    ),
                ),
                tokenTransfers = listOf(
                    EtherscanTransaction.TokenTransfer(
                        from = ADDRESS,
                        to = ROUTER,
                        token = SdkToken(
                            name = "USD Coin",
                            symbol = "USDC",
                            contractAddress = USDC,
                            decimals = 6,
                        ),
                        amount = BigDecimal("21000000").movePointLeft(6),
                        isOutgoing = true,
                        reputation = EtherscanTransaction.Reputation.Neutral,
                        methodId = "0x07ed2379",
                        functionName = "swap(address executor,tuple desc,bytes data)",
                        callData = null,
                    ),
                ),
            ),
        )
    }

    @Test
    fun `GIVEN a hash only in the token list WHEN convert THEN no call and the method of the token record`() {
        // Arrange
        val rows = EtherscanTransactionConverter.Rows(
            normal = emptyList(),
            token = listOf(tokenRow(methodId = "0xf9b181bf", functionName = "executeBatchTransaction(tuple tx)")),
            internal = emptyList(),
        )

        // Act
        val actual = converter.convert(rows).single()

        // Assert
        assertThat(actual.call).isNull()
        assertThat(actual.methodId).isEqualTo("0xf9b181bf")
        assertThat(actual.functionName).isEqualTo("executeBatchTransaction(tuple tx)")
        assertThat(actual.callData).isNull()
    }

    @Test
    fun `GIVEN an incoming transaction WHEN convert THEN it is not outgoing and has no fee`() {
        // Arrange
        val rows = EtherscanTransactionConverter.Rows(
            normal = listOf(normalRow(fromAddress = OTHER, toAddress = ADDRESS, value = "1000")),
            token = emptyList(),
            internal = emptyList(),
        )

        // Act
        val actual = converter.convert(rows).single().call

        // Assert
        assertThat(actual?.isOutgoing).isFalse()
        assertThat(actual?.fee).isNull()
    }

    @Test
    fun `GIVEN a failed outgoing transaction WHEN convert THEN it is failed and its fee still counts`() {
        // Arrange
        val rows = EtherscanTransactionConverter.Rows(
            normal = listOf(normalRow(isError = "1", txReceiptStatus = "0")),
            token = emptyList(),
            internal = emptyList(),
        )

        // Act
        val actual = converter.convert(rows).single().call

        // Assert
        assertThat(actual?.status).isEqualTo(TxInfo.TransactionStatus.Failed)
        assertThat(actual?.fee).isEqualTo(coin("21000000000000"))
    }

    @Test
    fun `GIVEN a transaction with no receipt status and no confirmations WHEN convert THEN it is unconfirmed`() {
        // Arrange
        val rows = EtherscanTransactionConverter.Rows(
            normal = listOf(normalRow(txReceiptStatus = "", confirmations = "0")),
            token = emptyList(),
            internal = emptyList(),
        )

        // Act
        val actual = converter.convert(rows).single().call

        // Assert
        assertThat(actual?.status).isEqualTo(TxInfo.TransactionStatus.Unconfirmed)
    }

    @Test
    fun `GIVEN a token transfer with unreadable decimals WHEN convert THEN only the readable ones stay`() {
        // Arrange
        val rows = EtherscanTransactionConverter.Rows(
            normal = emptyList(),
            token = listOf(tokenRow(tokenDecimal = null), tokenRow(tokenDecimal = "6", value = "5")),
            internal = emptyList(),
        )

        // Act
        val actual = converter.convert(rows).single()

        // Assert
        assertThat(actual.tokenTransfers.map { it.amount }).containsExactly(BigDecimal("5").movePointLeft(6))
    }

    @Test
    fun `GIVEN a transaction with nothing readable WHEN convert THEN it is left out`() {
        // Arrange
        val rows = EtherscanTransactionConverter.Rows(
            normal = emptyList(),
            token = listOf(tokenRow(tokenDecimal = "n/a")),
            internal = emptyList(),
        )

        // Act
        val actual = converter.convert(rows)

        // Assert
        assertThat(actual).isEmpty()
    }

    @Test
    fun `GIVEN the same hash in different letter case WHEN convert THEN one transaction`() {
        // Arrange
        val rows = EtherscanTransactionConverter.Rows(
            normal = listOf(normalRow(hash = HASH_1)),
            token = listOf(tokenRow(hash = HASH_1.uppercase())),
            internal = emptyList(),
        )

        // Act
        val actual = converter.convert(rows)

        // Assert
        assertThat(actual).hasSize(1)
        assertThat(actual.single().hash).isEqualTo(HASH_1)
    }

    @Test
    fun `GIVEN transactions of several blocks WHEN convert THEN newest first, ties by transaction index`() {
        // Arrange
        val rows = EtherscanTransactionConverter.Rows(
            normal = listOf(
                normalRow(hash = HASH_1, blockNumber = 100, transactionIndex = 3),
                normalRow(hash = HASH_2, blockNumber = 100, transactionIndex = 9),
                normalRow(hash = HASH_3, blockNumber = 200, transactionIndex = 1),
            ),
            token = emptyList(),
            internal = emptyList(),
        )

        // Act
        val actual = converter.convert(rows)

        // Assert
        assertThat(actual.map { it.hash }).containsExactly(HASH_3, HASH_2, HASH_1).inOrder()
    }

    @Test
    fun `GIVEN no records WHEN convert THEN no transactions`() {
        // Act
        val actual = converter.convert(
            EtherscanTransactionConverter.Rows(normal = emptyList(), token = emptyList(), internal = emptyList()),
        )

        // Assert
        assertThat(actual).isEmpty()
    }

    private fun coin(wei: String) = BigDecimal(wei).movePointLeft(COIN_DECIMALS)

    @Suppress("LongParameterList")
    private fun normalRow(
        hash: String = HASH_1,
        blockNumber: Long = 100,
        transactionIndex: Int? = 7,
        fromAddress: String = ADDRESS,
        toAddress: String? = OTHER,
        value: String = "5",
        isError: String? = "0",
        txReceiptStatus: String? = "1",
        confirmations: String = "12",
        gasUsed: String = "21000",
        gasPrice: String = "1000000000",
        methodId: String? = "0x095ea7b3",
        functionName: String? = "approve(address spender,uint256 rawAmount)",
        input: String = "0x095ea7b3",
    ) = EtherscanNormalTxEntity(
        chainId = CHAIN_ID,
        address = ADDRESS,
        blockNumber = blockNumber,
        transactionIndex = transactionIndex,
        timestampSeconds = TIMESTAMP_SECONDS,
        hash = hash,
        fromAddress = fromAddress,
        toAddress = toAddress,
        value = value,
        contractAddress = "",
        isError = isError,
        txReceiptStatus = txReceiptStatus,
        confirmations = confirmations,
        gasUsed = gasUsed,
        gasPrice = gasPrice,
        l1FeesPaid = null,
        fee = null,
        input = input,
        methodId = methodId,
        functionName = functionName,
    )

    @Suppress("LongParameterList")
    private fun tokenRow(
        hash: String = HASH_1,
        blockNumber: Long = 100,
        fromAddress: String = OTHER,
        toAddress: String? = ADDRESS,
        value: String = "5000000",
        tokenDecimal: String? = "6",
        methodId: String? = "0xa9059cbb",
        functionName: String? = "transfer(address dst,uint256 rawAmount)",
    ) = EtherscanTokenTxEntity(
        chainId = CHAIN_ID,
        address = ADDRESS,
        blockNumber = blockNumber,
        transactionIndex = 7,
        timestampSeconds = TIMESTAMP_SECONDS,
        hash = hash,
        fromAddress = fromAddress,
        toAddress = toAddress,
        contractAddress = USDC,
        value = value,
        tokenName = "USD Coin",
        tokenSymbol = "USDC",
        tokenDecimal = tokenDecimal,
        statusRep = "1",
        input = "deprecated",
        methodId = methodId,
        functionName = functionName,
        position = 0,
    )

    private fun internalRow(
        fromAddress: String,
        toAddress: String,
        value: String,
        traceId: String?,
    ) = EtherscanInternalTxEntity(
        chainId = CHAIN_ID,
        address = ADDRESS,
        blockNumber = 100,
        transactionIndex = 7,
        timestampSeconds = TIMESTAMP_SECONDS,
        hash = HASH_1,
        fromAddress = fromAddress,
        toAddress = toAddress,
        value = value,
        type = "call",
        callType = null,
        isError = "0",
        traceId = traceId,
        callIndex = null,
        position = 0,
    )

    private companion object {
        const val CHAIN_ID = 137L
        const val COIN_DECIMALS = 18
        const val TIMESTAMP_SECONDS = 1_790_025_057L
        const val ADDRESS = "0x4cd2b9a4197dd56e8bde666691a18b2bfa9d3c74"
        const val OTHER = "0x2c6e7c809ac1adf71c6dd0d67d488d2938eff69a"
        const val ROUTER = "0x38630c8ec92494cf96ded12060d8136b75e7a8b5"
        const val USDC = "0x3c499c542cef5e3811e1192ce70d8cc03d5c3359"
        const val HASH_1 = "0x0000000000000000000000000000000000000000000000000000000000000001"
        const val HASH_2 = "0x0000000000000000000000000000000000000000000000000000000000000002"
        const val HASH_3 = "0x0000000000000000000000000000000000000000000000000000000000000003"
    }
}