package com.tangem.data.swap.converter

import com.google.common.truth.Truth.assertThat
import com.tangem.grow.datasource.express.models.response.ExchangeDataResponse
import com.tangem.grow.datasource.express.models.response.ExchangeDataResponseWithTxDetails
import com.tangem.grow.datasource.express.models.response.TxDetails
import com.tangem.grow.datasource.express.models.response.TxType
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class SwapDataConverterTest {

    private val sut = SwapDataConverter()

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN response txExtraId WHEN convert THEN a blank one becomes null`(model: TxExtraIdModel) {
        // Arrange
        val txDetails = buildTxDetails(txType = model.txType, txExtraId = model.responseTxExtraId)

        // Act
        val result = sut.convert(ExchangeDataResponseWithTxDetails(buildDataResponse(), txDetails))

        // Assert
        assertThat(result.transaction.txExtraId).isEqualTo(model.expected)
    }

    private fun provideTestModels() = listOf(TxType.SEND, TxType.SWAP).flatMap { txType ->
        listOf(
            TxExtraIdModel(txType = txType, responseTxExtraId = "12345", expected = "12345"),
            TxExtraIdModel(txType = txType, responseTxExtraId = null, expected = null),
            TxExtraIdModel(txType = txType, responseTxExtraId = "", expected = null),
            TxExtraIdModel(txType = txType, responseTxExtraId = "  ", expected = null),
        )
    }

    data class TxExtraIdModel(val txType: TxType, val responseTxExtraId: String?, val expected: String?)

    private fun buildDataResponse() = ExchangeDataResponse(
        fromAmount = "1000000",
        fromDecimals = 6,
        toAmount = "500000",
        toDecimals = 6,
        txId = "tx-id",
        txDetailsJson = "{}",
        signature = "sig",
        slippage = null,
    )

    private fun buildTxDetails(txType: TxType, txExtraId: String?) = TxDetails(
        payoutAddress = "0xPayout",
        requestId = "req-1",
        txType = txType,
        txFrom = "0xFrom",
        txTo = "0xTo",
        txData = "0xdata",
        txValue = "0",
        otherNativeFee = null,
        externalTxId = "ext-tx-id",
        externalTxUrl = "https://explorer.example/tx",
        txExtraIdName = null,
        txExtraId = txExtraId,
        gas = "21000",
        allowanceContract = null,
    )
}