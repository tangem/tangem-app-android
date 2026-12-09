package com.tangem.feature.swap.domain

import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.blockchain.common.Amount
import com.tangem.blockchain.common.Blockchain
import com.tangem.blockchain.common.TransactionData
import com.tangem.blockchain.common.transaction.Fee
import com.tangem.blockchain.common.transaction.TransactionFee
import com.tangem.blockchainsdk.utils.toNetworkId
import com.tangem.domain.express.models.ExpressOperationType
import com.tangem.domain.models.currency.CryptoCurrencyStatus
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.swap.models.SwapCurrencyStatus
import com.tangem.domain.transaction.error.GetFeeError
import com.tangem.domain.transaction.models.GaslessProtocolData
import com.tangem.domain.transaction.models.TransactionFeeExtended
import com.tangem.feature.swap.domain.fee.DexFeeResult
import com.tangem.feature.swap.domain.fee.TransactionFeeResult
import com.tangem.feature.swap.domain.models.SwapAmount
import com.tangem.feature.swap.domain.models.domain.ExchangeProviderType
import com.tangem.feature.swap.domain.models.domain.ExpressTransactionModel
import com.tangem.feature.swap.domain.models.domain.ExpressTxType
import com.tangem.feature.swap.domain.models.domain.SwapBalanceStatus
import com.tangem.feature.swap.domain.models.domain.SwapDataModel
import com.tangem.feature.swap.domain.models.ui.FeeBucket
import com.tangem.feature.swap.domain.models.ui.PriceImpact
import com.tangem.feature.swap.domain.models.ui.SwapFee
import com.tangem.feature.swap.domain.models.ui.SwapState
import com.tangem.feature.swap.domain.models.ui.SwapTransactionState
import com.tangem.feature.swap.domain.models.ui.TokenSwapInfo
import com.tangem.feature.swap.domain.tron.TronTransferFixtures.DEPOSIT
import com.tangem.feature.swap.domain.tron.TronTransferFixtures.ROUTER
import com.tangem.feature.swap.domain.tron.TronTransferFixtures.ROUTER_CALL_DATA
import com.tangem.feature.swap.domain.tron.TronTransferFixtures.SENDER
import com.tangem.feature.swap.domain.tron.TronTransferFixtures.TRON_USDT
import com.tangem.feature.swap.domain.tron.TronTransferFixtures.serializedContractCall
import com.tangem.feature.swap.domain.tron.TronTransferFixtures.transferCallData
import com.tangem.test.core.ProvideTestModels
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import java.math.BigDecimal
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

/**
 * SwapKit sells a TRC-20 token through a plain `transfer` to its deposit address, which Express labels `txType: swap`.
 * The gasless service refuses it as a swap, so the fee is quoted and the transaction relayed in transfer mode.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class SwapInteractorImplTronGaslessTransferTest : SwapInteractorImplTestBase() {

    private val tronNetwork = Blockchain.Tron.toNetworkId()

    @BeforeEach
    fun setup() {
        every { swapFeatureToggles.isTronGaslessTransferEnabled } returns true
        coEvery { getFeePaidCryptoCurrencyStatusSyncUseCase(any(), any()) } returns
            mockk<CryptoCurrencyStatus>(relaxed = true).right()
        coEvery { dexSwapFeeCalculator.calculate(any(), any(), any(), any(), any()) } returns DexFeeResult(
            transactionFee = TransactionFeeResult.LoadedExtended(tronGaslessFee()),
            otherNativeFee = BigDecimal.ZERO,
            gas = null,
        ).right()
    }

    @Test
    fun `GIVEN SwapKit deposit transfer on Tron WHEN loadSwapFee gasless THEN priced by the DEX calculator`() =
        runTest {
            // Act
            val result = loadSwapFee(fromStatus = tronUsdtStatus(), swapData = depositTransferSwapData())

            // Assert
            assertThat(result.isRight()).isTrue()
            coVerify(exactly = 1) { dexSwapFeeCalculator.calculate(any(), any(), any(), any(), isGasless = true) }
        }

    @Test
    fun `GIVEN toggle off and SwapKit deposit transfer WHEN loadSwapFee gasless THEN not supported`() = runTest {
        // Arrange
        every { swapFeatureToggles.isTronGaslessTransferEnabled } returns false

        // Act
        val result = loadSwapFee(fromStatus = tronUsdtStatus(), swapData = depositTransferSwapData())

        // Assert
        assertThat(result.leftOrNull()).isEqualTo(GetFeeError.GaslessError.NetworkIsNotSupported)
        coVerify(exactly = 0) { dexSwapFeeCalculator.calculate(any(), any(), any(), any(), any()) }
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN SwapKit payload that is not a Tron deposit transfer WHEN loadSwapFee gasless THEN not supported`(
        model: BlockedModel,
    ) = runTest {
        // Act
        val result = loadSwapFee(fromStatus = model.fromStatus, swapData = model.swapData)

        // Assert
        assertThat(result.leftOrNull()).isEqualTo(GetFeeError.GaslessError.NetworkIsNotSupported)
        coVerify(exactly = 0) { dexSwapFeeCalculator.calculate(any(), any(), any(), any(), any()) }
    }

    private fun provideTestModels() = listOf(
        BlockedModel(
            name = "EVM",
            fromStatus = hotStatus(buildSwapCurrencyStatus(contractAddress = EVM_TOKEN, isCoin = false)),
            swapData = swapDataOf(txTo = EVM_TOKEN, txData = "0x4c279d6b"),
        ),
        BlockedModel(
            name = "Tron router call",
            fromStatus = tronUsdtStatus(),
            swapData = swapDataOf(txTo = ROUTER, txData = serializedContractCall(ROUTER_CALL_DATA, contract = ROUTER)),
        ),
    )

    data class BlockedModel(val name: String, val fromStatus: SwapCurrencyStatus, val swapData: SwapDataModel) {
        override fun toString() = name
    }

    @Test
    fun `GIVEN deposit transfer and Tron gasless fee WHEN onSwap THEN relayed as a transfer to the deposit`() =
        runTest {
            // Arrange
            val fromStatus = tronUsdtStatus()
            val destinationSlot = slot<String>()
            val amountSlot = slot<Amount>()
            val transferTx = transferTxData()
            coEvery {
                createTransferTransactionUseCase(
                    amount = capture(amountSlot), fee = any(), memo = null,
                    destination = capture(destinationSlot), userWalletId = any(), network = any(),
                )
            } returns transferTx.right()
            coEvery { createAndSendTronGaslessTransactionUseCase(any(), any(), any()) } returns TX_HASH.right()

            // Act
            val result = onSwap(fromStatus = fromStatus, amountToSwap = "1.0")

            // Assert
            assertThat((result as? SwapTransactionState.TxSent)?.txHash).isEqualTo(TX_HASH)
            assertThat(destinationSlot.captured).isEqualTo(DEPOSIT)
            assertThat(amountSlot.captured.value).isEqualTo(BigDecimal.ONE.setScale(DECIMALS))
            val userWallet = fromStatus.userWallet
            coVerify(exactly = 1) {
                createAndSendTronGaslessTransactionUseCase(
                    userWallet = userWallet,
                    transactionData = transferTx,
                    fee = any(),
                )
            }
            coVerify(exactly = 0) { createAndSendTronGaslessTransactionUseCase.sendSwap(any(), any(), any(), any()) }
            coVerify(exactly = 1) {
                repository.exchangeSent(
                    userWallet = any(),
                    txId = any(),
                    fromNetwork = any(),
                    fromAddress = any(),
                    payInAddress = DEPOSIT,
                    txHash = TX_HASH,
                    payInExtraId = any(),
                )
            }
        }

    @Test
    fun `GIVEN call data amount differs from the swapped amount WHEN onSwap THEN unknown error and nothing sent`() =
        runTest {
            // Act
            val result = onSwap(fromStatus = tronUsdtStatus(), amountToSwap = "2.0")

            // Assert
            assertThat(result).isEqualTo(SwapTransactionState.Error.UnknownError)
            coVerify(exactly = 0) { createAndSendTronGaslessTransactionUseCase(any(), any(), any()) }
            coVerify(exactly = 0) { createAndSendTronGaslessTransactionUseCase.sendSwap(any(), any(), any(), any()) }
        }

    @Test
    fun `GIVEN toggle off and deposit transfer WHEN onSwap THEN relayed as a swap`() = runTest {
        // Arrange
        every { swapFeatureToggles.isTronGaslessTransferEnabled } returns false
        coEvery { createTransactionUseCase(any(), any(), any(), any(), any(), any(), any()) } returns
            transferTxData().right()
        coEvery { createAndSendTronGaslessTransactionUseCase.sendSwap(any(), any(), any(), any()) } returns
            TX_HASH.right()

        // Act
        val result = onSwap(fromStatus = tronUsdtStatus(), amountToSwap = "1.0")

        // Assert
        assertThat((result as? SwapTransactionState.TxSent)?.txHash).isEqualTo(TX_HASH)
        coVerify(exactly = 1) { createAndSendTronGaslessTransactionUseCase.sendSwap(any(), any(), any(), any()) }
        coVerify(exactly = 0) {
            createTransferTransactionUseCase(
                amount = any(), fee = any(), memo = any(),
                destination = any(), userWalletId = any(), network = any(),
            )
        }
        coVerify(exactly = 0) { createAndSendTronGaslessTransactionUseCase(any(), any(), any()) }
    }

    private suspend fun loadSwapFee(fromStatus: SwapCurrencyStatus, swapData: SwapDataModel) = sut.loadSwapFee(
        quotesLoadedState = quotesLoadedState(fromStatus),
        fromStatus = fromStatus,
        toStatus = buildSwapCurrencyStatus(),
        amount = SwapAmount(BigDecimal.ONE, DECIMALS),
        swapData = swapData,
        selectedFeeToken = null,
        isGasless = true,
        txType = ExpressTxType.SWAP,
    )

    private fun quotesLoadedState(fromStatus: SwapCurrencyStatus) = SwapState.QuotesLoadedState(
        fromTokenInfo = TokenSwapInfo(
            tokenAmount = SwapAmount(BigDecimal.ONE, DECIMALS),
            swapCurrencyStatus = fromStatus,
            amountFiat = BigDecimal.ZERO,
        ),
        toTokenInfo = TokenSwapInfo(
            tokenAmount = SwapAmount(BigDecimal("0.5"), 18),
            swapCurrencyStatus = buildSwapCurrencyStatus(),
            amountFiat = BigDecimal.ZERO,
        ),
        priceImpact = PriceImpact.Empty,
        swapProvider = swapKitProvider(),
        minAdaValue = null,
        txType = ExpressTxType.SWAP,
    )

    private suspend fun onSwap(fromStatus: SwapCurrencyStatus, amountToSwap: String) = sut.onSwap(
        fromSwapCurrencyStatus = fromStatus,
        toSwapCurrencyStatus = buildSwapCurrencyStatus(),
        swapProvider = swapKitProvider(),
        swapData = depositTransferSwapData(),
        amountToSwap = amountToSwap,
        balanceStatus = SwapBalanceStatus.Sufficient,
        fee = tronGaslessSwapFee(fromStatus),
        expressOperationType = ExpressOperationType.SWAP,
        isTangemPayWithdrawal = false,
    )

    private fun swapKitProvider() = buildSwapProvider(type = ExchangeProviderType.DEX_BRIDGE, providerId = "swapkit")

    private fun tronUsdtStatus(): SwapCurrencyStatus = hotStatus(
        buildSwapCurrencyStatus(
            networkRawId = tronNetwork,
            contractAddress = TRON_USDT,
            isCoin = false,
            decimals = DECIMALS,
        ),
    )

    /** Backed by an explicit [UserWallet.Hot] mock so the `is UserWallet.Cold` demo check is false. */
    private fun hotStatus(status: SwapCurrencyStatus) = SwapCurrencyStatus(
        userWallet = mockk<UserWallet.Hot>(relaxed = true),
        status = status.status,
        account = status.account,
    )

    private fun depositTransferSwapData() = swapDataOf(
        txTo = TRON_USDT,
        txData = serializedContractCall(transferCallData(destination = DEPOSIT, amountBaseUnits = 1_000_000L)),
    )

    private fun swapDataOf(txTo: String, txData: String) = SwapDataModel(
        toTokenAmount = SwapAmount(BigDecimal("0.5"), 18),
        transaction = ExpressTransactionModel.DEX(
            fromAmount = SwapAmount(BigDecimal.ONE, DECIMALS),
            toAmount = SwapAmount(BigDecimal("0.5"), 18),
            txValue = "0",
            txId = "tx-id",
            txTo = txTo,
            txExtraId = null,
            txFrom = SENDER,
            txData = txData,
            otherNativeFeeWei = null,
            gas = null,
            allowanceContract = null,
        ),
    )

    private fun transferTxData() = TransactionData.Uncompiled(
        amount = Amount(currencySymbol = "USDT", value = BigDecimal.ONE, decimals = DECIMALS),
        fee = null,
        sourceAddress = SENDER,
        destinationAddress = DEPOSIT,
        contractAddress = TRON_USDT,
    )

    private fun tronGaslessFee() = TransactionFeeExtended(
        transactionFee = TransactionFee.Single(normal = COMPENSATION),
        feeTokenId = mockk(relaxed = true),
        gaslessProtocolData = GaslessProtocolData.Tron(quote = mockk(relaxed = true)),
    )

    private fun tronGaslessSwapFee(feeTokenStatus: SwapCurrencyStatus) = SwapFee(
        fee = COMPENSATION,
        transactionFeeResult = TransactionFeeResult.LoadedExtended(tronGaslessFee()),
        selectedFeeToken = feeTokenStatus.status,
        otherNativeFee = BigDecimal.ZERO,
        feeBucket = FeeBucket.MARKET,
    )

    private companion object {
        const val DECIMALS = 6
        const val TX_HASH = "tron-tx-hash"
        const val EVM_TOKEN = "0x1111111111111111111111111111111111111111"
        val COMPENSATION = Fee.Common(Amount(currencySymbol = "USDT", value = BigDecimal("2.75"), decimals = DECIMALS))
    }
}