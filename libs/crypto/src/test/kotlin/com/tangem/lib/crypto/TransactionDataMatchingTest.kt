package com.tangem.lib.crypto

import com.google.common.truth.Truth.assertThat
import com.tangem.blockchain.blockchains.ethereum.EthereumTransactionExtras
import com.tangem.blockchain.common.Amount
import com.tangem.blockchain.common.Blockchain
import com.tangem.blockchain.common.TransactionData
import com.tangem.blockchain.common.smartcontract.CompiledSmartContractCallData
import com.tangem.blockchain.common.transaction.Fee
import com.tangem.blockchainsdk.utils.toNetworkId
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import java.math.BigDecimal
import java.math.BigInteger

internal class TransactionDataMatchingTest {

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class IsSameTransactionAs {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN two transactions WHEN isSameTransactionAs THEN compares target value and call`(
            model: SameTransactionModel,
        ) {
            // Act
            val actual = model.transaction.isSameTransactionAs(model.other, model.blockchain.toNetworkId())

            // Assert
            assertThat(actual).isEqualTo(model.expected)
        }

        private fun provideTestModels() = listOf(
            SameTransactionModel(
                transaction = createTransaction(value = null),
                other = createTransaction(value = null),
                expected = true,
            ),
            SameTransactionModel(
                transaction = createTransaction(value = BigDecimal.ONE),
                other = createTransaction(value = null),
                expected = false,
            ),
            SameTransactionModel(
                transaction = createTransaction(value = null),
                other = createTransaction(value = BigDecimal.ONE),
                expected = false,
            ),
            SameTransactionModel(
                transaction = createTransaction(value = BigDecimal("1.0")),
                other = createTransaction(value = BigDecimal.ONE),
                expected = true,
            ),
            SameTransactionModel(
                transaction = createTransaction(value = BigDecimal.ONE),
                other = createTransaction(value = BigDecimal.TEN),
                expected = false,
            ),
            SameTransactionModel(
                transaction = createTransaction(gasLimit = 21_000),
                other = createTransaction(gasLimit = 90_000),
                expected = true,
            ),
            SameTransactionModel(
                transaction = createTransaction(destination = CONTRACT.uppercase()),
                other = createTransaction(destination = CONTRACT),
                expected = true,
            ),
            SameTransactionModel(
                transaction = createTransaction(destination = CONTRACT.uppercase()),
                other = createTransaction(destination = CONTRACT),
                blockchain = Blockchain.Solana,
                expected = false,
            ),
            SameTransactionModel(
                transaction = createTransaction(destination = CONTRACT),
                other = createTransaction(destination = OTHER_CONTRACT),
                expected = false,
            ),
            SameTransactionModel(
                transaction = createTransaction(callData = byteArrayOf(1)),
                other = createTransaction(callData = byteArrayOf(2)),
                expected = false,
            ),
        )
    }

    @Nested
    inner class GasLimit {

        @Test
        fun `GIVEN Ethereum fee WHEN ethGasLimit THEN fee gas limit`() {
            // Act
            val actual = createTransaction(gasLimit = 21_000).ethGasLimit

            // Assert
            assertThat(actual).isEqualTo(BigInteger.valueOf(21_000))
        }

        @Test
        fun `GIVEN no Ethereum fee WHEN ethGasLimit THEN null`() {
            // Act
            val actual = createTransaction(gasLimit = null).ethGasLimit

            // Assert
            assertThat(actual).isNull()
        }
    }

    data class SameTransactionModel(
        val transaction: TransactionData.Uncompiled,
        val other: TransactionData.Uncompiled,
        val blockchain: Blockchain = Blockchain.Ethereum,
        val expected: Boolean,
    )

    private fun createTransaction(
        value: BigDecimal? = BigDecimal.ZERO,
        destination: String = CONTRACT,
        callData: ByteArray = byteArrayOf(1, 2, 3),
        gasLimit: Long? = 180_000,
    ) = TransactionData.Uncompiled(
        amount = Amount(currencySymbol = "ETH", value = value, decimals = 18),
        fee = gasLimit?.let {
            Fee.Ethereum.Legacy(
                amount = Amount(currencySymbol = "ETH", value = BigDecimal.ZERO, decimals = 18),
                gasLimit = BigInteger.valueOf(it),
                gasPrice = BigInteger.ONE,
            )
        },
        sourceAddress = "0xowner",
        destinationAddress = destination,
        extras = EthereumTransactionExtras(
            callData = CompiledSmartContractCallData(callData),
            gasLimit = null,
            nonce = null,
        ),
    )

    private companion object {
        const val CONTRACT = "0xabcdef1111111111111111111111111111111111"
        const val OTHER_CONTRACT = "0x2222222222222222222222222222222222222222"
    }
}