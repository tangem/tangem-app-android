package com.tangem.domain.transaction.usecase.joint

import com.google.common.truth.Truth.assertThat
import com.tangem.blockchain.common.Amount
import com.tangem.blockchain.common.Blockchain
import com.tangem.blockchain.common.transaction.Fee
import com.tangem.blockchain.common.transaction.TransactionFee
import com.tangem.common.test.domain.token.MockCryptoCurrencyFactory
import com.tangem.domain.jointaccount.model.SafeTx
import org.junit.jupiter.api.Test
import java.math.BigDecimal
import java.math.BigInteger

internal class JointOperationFeeConverterTest {

    private val converter = JointOperationFeeConverter(network = MockCryptoCurrencyFactory().ethereum.network)

    @Test
    fun `GIVEN a safe tx WHEN converted THEN the fee is the gas price over the whole gas in the network coin`() {
        // Arrange
        val safeTx = SafeTx(
            to = "0x1111111111111111111111111111111111111111",
            value = BigInteger.ONE,
            data = "0x",
            operation = SafeTx.OPERATION_CALL,
            safeTxGas = BigInteger.valueOf(150_000),
            baseGas = BigInteger.valueOf(110_000),
            gasPrice = BigInteger.valueOf(20_000_000_000),
            gasToken = "0x0000000000000000000000000000000000000000",
            refundReceiver = "0x2222222222222222222222222222222222222222",
            nonce = BigInteger.ZERO,
        )

        // Act
        val actual = converter.convert(safeTx)

        // Assert
        assertThat(actual).isEqualTo(
            TransactionFee.Single(
                normal = Fee.Ethereum.Legacy(
                    amount = Amount(value = BigDecimal("0.005200000000000000"), blockchain = Blockchain.Ethereum),
                    gasLimit = BigInteger.valueOf(260_000),
                    gasPrice = BigInteger.valueOf(20_000_000_000),
                ),
            ),
        )
    }
}