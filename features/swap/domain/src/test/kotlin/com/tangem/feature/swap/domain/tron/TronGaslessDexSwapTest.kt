package com.tangem.feature.swap.domain.tron

import com.google.common.truth.Truth.assertThat
import com.tangem.blockchain.common.Blockchain
import com.tangem.blockchainsdk.utils.toNetworkId
import com.tangem.domain.swap.models.SwapCurrencyStatus
import com.tangem.feature.swap.domain.buildSwapCurrencyStatus
import com.tangem.feature.swap.domain.models.SwapAmount
import com.tangem.feature.swap.domain.models.domain.ExpressTransactionModel
import com.tangem.feature.swap.domain.models.domain.SwapDataModel
import com.tangem.feature.swap.domain.tron.TronTransferFixtures.DEPOSIT
import com.tangem.feature.swap.domain.tron.TronTransferFixtures.ROUTER
import com.tangem.feature.swap.domain.tron.TronTransferFixtures.ROUTER_CALL_DATA
import com.tangem.feature.swap.domain.tron.TronTransferFixtures.SENDER
import com.tangem.feature.swap.domain.tron.TronTransferFixtures.SWAPKIT_AMOUNT_BASE_UNITS
import com.tangem.feature.swap.domain.tron.TronTransferFixtures.SWAPKIT_CALL_DATA
import com.tangem.feature.swap.domain.tron.TronTransferFixtures.SWAPKIT_DESTINATION
import com.tangem.feature.swap.domain.tron.TronTransferFixtures.TRON_USDT
import com.tangem.feature.swap.domain.tron.TronTransferFixtures.serializedContractCall
import com.tangem.feature.swap.domain.tron.TronTransferFixtures.transferCallData
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource
import java.math.BigDecimal

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class TronGaslessDexSwapTest {

    @ParameterizedTest
    @MethodSource("provideTransfers")
    fun `GIVEN token transfer to deposit WHEN transferInsteadOfTronSwap THEN decoded with Tron destination`(
        model: TransferModel,
    ) {
        // Arrange
        val swapData = createSwapData(txData = serializedContractCall(callData = model.callData))

        // Act
        val actual = tronUsdtStatus().transferInsteadOfTronSwap(swapData)

        // Assert
        assertThat(actual?.destination to actual?.amount?.value)
            .isEqualTo(model.destination to BigDecimal(model.amountBaseUnits))
    }

    private fun provideTransfers() = listOf(
        TransferModel(
            name = "EVM-padded address word",
            callData = depositTransfer(),
            destination = DEPOSIT,
            amountBaseUnits = AMOUNT_BASE_UNITS,
        ),
        TransferModel(
            name = "0x41-prefixed address word",
            callData = transferCallData(DEPOSIT, AMOUNT_BASE_UNITS, isTronPrefixed = true),
            destination = DEPOSIT,
            amountBaseUnits = AMOUNT_BASE_UNITS,
        ),
        TransferModel(
            name = "SwapKit live call data",
            callData = SWAPKIT_CALL_DATA,
            destination = SWAPKIT_DESTINATION,
            amountBaseUnits = SWAPKIT_AMOUNT_BASE_UNITS,
        ),
    )

    data class TransferModel(
        val name: String,
        val callData: String,
        val destination: String,
        val amountBaseUnits: Long,
    ) {
        override fun toString() = name
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN payload that is not a plain deposit transfer WHEN transferInsteadOfTronSwap THEN null`(
        model: NotTransferModel,
    ) {
        // Act
        val actual = model.status.transferInsteadOfTronSwap(model.swapData)

        // Assert
        assertThat(actual).isNull()
    }

    private fun provideTestModels() = listOf(
        NotTransferModel(
            name = "not Tron",
            status = buildSwapCurrencyStatus(contractAddress = TRON_USDT, isCoin = false, decimals = 6),
            swapData = createSwapData(txData = serializedContractCall(callData = depositTransfer())),
        ),
        NotTransferModel(
            name = "coin",
            status = buildSwapCurrencyStatus(networkRawId = Blockchain.Tron.toNetworkId(), isCoin = true),
            swapData = createSwapData(txData = serializedContractCall(callData = depositTransfer())),
        ),
        NotTransferModel(
            name = "router call (li-fi)",
            status = tronUsdtStatus(),
            swapData = createSwapData(
                txData = serializedContractCall(callData = depositTransfer(), contract = ROUTER),
                txTo = ROUTER,
            ),
        ),
        NotTransferModel(
            name = "unknown method on the token",
            status = tronUsdtStatus(),
            swapData = createSwapData(txData = serializedContractCall(callData = ROUTER_CALL_DATA)),
        ),
        NotTransferModel(
            name = "memo",
            status = tronUsdtStatus(),
            swapData = createSwapData(txData = serializedContractCall(callData = depositTransfer(), memo = "=:ETH")),
        ),
        NotTransferModel(
            name = "memo in txExtraId",
            status = tronUsdtStatus(),
            swapData = createSwapData(
                txData = serializedContractCall(callData = depositTransfer()),
                txExtraId = "=:ETH.USDT:0x24bD9113522F4417d7407429D1490D05f2b5497",
            ),
        ),
        NotTransferModel(
            name = "non-zero txValue",
            status = tronUsdtStatus(),
            swapData = createSwapData(txData = serializedContractCall(callData = depositTransfer()), txValue = "5"),
        ),
        NotTransferModel(
            name = "no swap data",
            status = tronUsdtStatus(),
            swapData = null,
        ),
    )

    data class NotTransferModel(val name: String, val status: SwapCurrencyStatus, val swapData: SwapDataModel?) {
        override fun toString() = name
    }

    private fun tronUsdtStatus() = buildSwapCurrencyStatus(
        networkRawId = Blockchain.Tron.toNetworkId(),
        contractAddress = TRON_USDT,
        isCoin = false,
        decimals = 6,
    )

    private fun depositTransfer() = transferCallData(destination = DEPOSIT, amountBaseUnits = AMOUNT_BASE_UNITS)

    private fun createSwapData(
        txData: String,
        txTo: String = TRON_USDT,
        txValue: String = "0",
        txExtraId: String? = null,
    ) = SwapDataModel(
        toTokenAmount = SwapAmount(BigDecimal.ONE, decimals = 18),
        transaction = ExpressTransactionModel.DEX(
            fromAmount = SwapAmount(BigDecimal.ONE, decimals = 6),
            toAmount = SwapAmount(BigDecimal.ONE, decimals = 18),
            txValue = txValue,
            txId = "tx-id-123",
            txTo = txTo,
            txExtraId = txExtraId,
            txFrom = SENDER,
            txData = txData,
            otherNativeFeeWei = null,
            gas = null,
        ),
    )

    private companion object {
        const val AMOUNT_BASE_UNITS = 1_000_000L
    }
}