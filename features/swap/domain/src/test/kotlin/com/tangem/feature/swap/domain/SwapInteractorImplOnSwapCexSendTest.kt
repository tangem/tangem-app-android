package com.tangem.feature.swap.domain

import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.blockchain.common.Amount
import com.tangem.blockchain.common.Blockchain
import com.tangem.blockchain.common.TransactionData
import com.tangem.blockchain.common.TransactionExtras
import com.tangem.blockchain.common.transaction.Fee
import com.tangem.blockchain.common.transaction.TransactionFee
import com.tangem.blockchainsdk.utils.getSupportedTransactionExtras
import com.tangem.blockchainsdk.utils.toNetworkId
import com.tangem.domain.express.models.ExpressOperationType
import com.tangem.domain.models.currency.CryptoCurrencyStatus
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.swap.models.SwapCurrencyStatus
import com.tangem.domain.tangempay.TangemPayWithdrawExchangeState
import com.tangem.domain.transaction.error.GetFeeError
import com.tangem.domain.transaction.error.SendTransactionError
import com.tangem.domain.transaction.models.GaslessProtocolData
import com.tangem.domain.transaction.models.TransactionFeeExtended
import com.tangem.domain.transaction.models.tron.TronGaslessQuote
import com.tangem.feature.swap.domain.fee.TransactionFeeResult
import com.tangem.feature.swap.domain.models.SwapAmount
import com.tangem.feature.swap.domain.models.domain.ExchangeProviderType
import com.tangem.feature.swap.domain.models.domain.SwapBalanceStatus
import com.tangem.feature.swap.domain.models.domain.SwapDataModel
import com.tangem.feature.swap.domain.models.ui.FeeBucket
import com.tangem.feature.swap.domain.models.ui.SwapFee
import com.tangem.feature.swap.domain.models.ui.SwapTransactionState
import com.tangem.test.core.ProvideTestModels
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import java.math.BigDecimal

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class SwapInteractorImplOnSwapCexSendTest : SwapInteractorImplTestBase() {

    private val tronNetwork = Blockchain.Tron.toNetworkId()
    private val txData = mockk<TransactionData.Uncompiled>(relaxed = true) {
        every { extras } returns null
    }

    @BeforeEach
    fun setup() {
        clearMocks(
            sendTransactionUseCase,
            createAndSendGaslessTransactionUseCase,
            createTransferTransactionUseCase,
            getFeeUseCase,
            getFeePaidCryptoCurrencyStatusSyncUseCase,
        )
        coEvery {
            getFeeUseCase(
                userWallet = any(), network = any(), transactionData = any(),
                spenderAddress = any(), isSimulateEstimation = any(),
            )
        } returns TransactionFee.Single(normal = trxFee(QUOTED_FEE)).right()
        coEvery { getFeePaidCryptoCurrencyStatusSyncUseCase(any(), any()) } returns trxStatus(balance = "50").right()
        every { isDemoCardUseCase(any()) } returns false
        every { swapFeatureToggles.isTronClientEnergyEnabled } returns true
        every { swapFeatureToggles.isTronLowerFeeTypeEnabled } returns true
        stubExchangeData(buildCexSwapData(txExtraId = null, txTo = CEX_DEPOSIT_ADDRESS))
        coEvery {
            createTransferTransactionUseCase(
                amount = any(), fee = any(), memo = any(),
                destination = any(), userWalletId = any(), network = any(),
            )
        } returns txData.right()
        coEvery {
            repository.exchangeSent(
                userWallet = any(), txId = any(), fromNetwork = any(), fromAddress = any(),
                payInAddress = any(), txHash = any(), payInExtraId = any(),
            )
        } returns Unit.right()
        coEvery { createAndSendGaslessTransactionUseCase(any(), any(), any()) } returns GASLESS_TX_HASH.right()
        coEvery { sendTransactionUseCase(txData = any(), userWallet = any(), network = any()) } returns
            NATIVE_TX_HASH.right()
    }

    @Test
    fun `GIVEN fee with Tron gasless quote WHEN onSwap CEX THEN sends via gasless dispatcher`() = runTest {
        // Arrange
        val fromStatus = hotTronTokenStatus()
        val feeExtended = TransactionFeeExtended(
            transactionFee = TransactionFee.Single(normal = mockk<Fee.Common>(relaxed = true)),
            feeTokenId = fromStatus.currency.id,
            gaslessProtocolData = GaslessProtocolData.Tron(quote = mockk<TronGaslessQuote>(relaxed = true)),
        )

        // Act
        val result = onSwapCex(fromStatus, swapFee(feeExtended, feeToken = fromStatus.status))

        // Assert
        assertThat(result).isInstanceOf(SwapTransactionState.TxSent::class.java)
        coVerify(exactly = 1) {
            createAndSendGaslessTransactionUseCase(
                transactionData = txData,
                userWallet = fromStatus.userWallet,
                fee = feeExtended,
            )
        }
        coVerify(exactly = 0) { sendTransactionUseCase(txData = any(), userWallet = any(), network = any()) }
    }

    @Test
    fun `GIVEN EVM token fee WHEN onSwap CEX THEN sends via gasless dispatcher`() = runTest {
        // Arrange
        val fromStatus = hotTronTokenStatus()
        val feeExtended = TransactionFeeExtended(
            transactionFee = TransactionFee.Single(normal = mockk<Fee.Ethereum.TokenCurrency>(relaxed = true)),
            feeTokenId = fromStatus.currency.id,
            gaslessProtocolData = GaslessProtocolData.Evm,
        )

        // Act
        val result = onSwapCex(fromStatus, swapFee(feeExtended, feeToken = fromStatus.status))

        // Assert
        assertThat(result).isInstanceOf(SwapTransactionState.TxSent::class.java)
        coVerify(exactly = 1) {
            createAndSendGaslessTransactionUseCase(
                transactionData = txData,
                userWallet = fromStatus.userWallet,
                fee = feeExtended,
            )
        }
        coVerify(exactly = 0) { sendTransactionUseCase(txData = any(), userWallet = any(), network = any()) }
    }

    @Test
    fun `GIVEN native fee WHEN onSwap CEX THEN sends a regular transaction`() = runTest {
        // Arrange
        val fromStatus = hotTronTokenStatus()
        val nativeFee = SwapFee(
            fee = mockk<Fee.Common>(relaxed = true),
            transactionFeeResult = TransactionFeeResult.Loaded(fee = mockk<TransactionFee.Single>(relaxed = true)),
            selectedFeeToken = buildSwapCurrencyStatus(networkRawId = tronNetwork).status,
            otherNativeFee = BigDecimal.ZERO,
            feeBucket = FeeBucket.MARKET,
        )

        // Act
        val result = onSwapCex(fromStatus, nativeFee)

        // Assert
        assertThat(result).isInstanceOf(SwapTransactionState.TxSent::class.java)
        val network = fromStatus.currency.network
        coVerify(exactly = 1) {
            sendTransactionUseCase(txData = txData, userWallet = fromStatus.userWallet, network = network)
        }
        coVerify(exactly = 0) { createAndSendGaslessTransactionUseCase(any(), any(), any()) }
    }

    @Test
    fun `GIVEN re-estimated Tron fee higher and TRX covers it WHEN onSwap CEX THEN transaction is sent`() = runTest {
        // Arrange
        val fromStatus = hotTronTokenStatus()
        stubReestimatedFee(REESTIMATED_FEE)

        // Act
        val result = onSwapCex(fromStatus, nativeSwapFee())

        // Assert
        assertThat(result).isInstanceOf(SwapTransactionState.TxSent::class.java)
        coVerify(exactly = 1) {
            sendTransactionUseCase(txData = txData, userWallet = fromStatus.userWallet, network = any())
        }
    }

    @Test
    fun `GIVEN re-estimated Tron fee higher and TRX short WHEN onSwap CEX THEN not sent and error returned`() =
        runTest {
            // Arrange
            val fromStatus = hotTronTokenStatus()
            stubReestimatedFee(REESTIMATED_FEE)
            coEvery { getFeePaidCryptoCurrencyStatusSyncUseCase(any(), any()) } returns
                trxStatus(balance = "5").right()

            // Act
            val result = onSwapCex(fromStatus, nativeSwapFee())

            // Assert
            assertThat(result).isEqualTo(
                SwapTransactionState.Error.TransactionError(
                    SendTransactionError.DataError("Not enough TRX to pay the network fee"),
                ),
            )
            coVerify(exactly = 0) { sendTransactionUseCase(txData = any(), userWallet = any(), network = any()) }
        }

    @Test
    fun `GIVEN Tron TRX fee toggles off and TRX short WHEN onSwap CEX THEN sent without re-estimation`() =
        runTest {
            // Arrange
            val fromStatus = hotTronTokenStatus()
            every { swapFeatureToggles.isTronClientEnergyEnabled } returns false
            every { swapFeatureToggles.isTronLowerFeeTypeEnabled } returns false
            stubReestimatedFee(REESTIMATED_FEE)
            coEvery { getFeePaidCryptoCurrencyStatusSyncUseCase(any(), any()) } returns
                trxStatus(balance = "5").right()

            // Act
            val result = onSwapCex(fromStatus, nativeSwapFee())

            // Assert
            assertThat(result).isInstanceOf(SwapTransactionState.TxSent::class.java)
            coVerify(exactly = 0) {
                getFeeUseCase(
                    userWallet = any(), network = any(), transactionData = any(),
                    spenderAddress = any(), isSimulateEstimation = any(),
                )
            }
        }

    @Test
    fun `GIVEN Tron fee re-estimation fails WHEN onSwap CEX THEN sends with the quoted fee`() = runTest {
        // Arrange
        val fromStatus = hotTronTokenStatus()
        coEvery {
            getFeeUseCase(
                userWallet = any(), network = any(), transactionData = any(),
                spenderAddress = any(), isSimulateEstimation = any(),
            )
        } returns GetFeeError.UnknownError.left()

        // Act
        val result = onSwapCex(fromStatus, nativeSwapFee())

        // Assert
        assertThat(result).isInstanceOf(SwapTransactionState.TxSent::class.java)
        coVerify(exactly = 1) {
            sendTransactionUseCase(txData = txData, userWallet = fromStatus.userWallet, network = any())
        }
    }

    @Test
    fun `GIVEN non-Tron native fee WHEN onSwap CEX THEN fee is not re-estimated`() = runTest {
        // Arrange
        val ethStatus = buildSwapCurrencyStatus(contractAddress = "0xUsdt", isCoin = false, decimals = 6)
        val fromStatus = SwapCurrencyStatus(
            userWallet = mockk<UserWallet.Hot>(relaxed = true),
            status = ethStatus.status,
            account = ethStatus.account,
        )

        // Act
        val result = onSwapCex(fromStatus, nativeSwapFee())

        // Assert
        assertThat(result).isInstanceOf(SwapTransactionState.TxSent::class.java)
        coVerify(exactly = 0) {
            getFeeUseCase(
                userWallet = any(), network = any(), transactionData = any(),
                spenderAddress = any(), isSimulateEstimation = any(),
            )
        }
        coVerify(exactly = 1) { sendTransactionUseCase(txData = txData, userWallet = any(), network = any()) }
    }

    @Test
    fun `GIVEN TRX coin swap WHEN onSwap CEX THEN fee is not re-estimated`() = runTest {
        // Arrange
        val trxStatus = buildSwapCurrencyStatus(networkRawId = tronNetwork, decimals = 6)
        val fromStatus = SwapCurrencyStatus(
            userWallet = mockk<UserWallet.Hot>(relaxed = true),
            status = trxStatus.status,
            account = trxStatus.account,
        )
        stubReestimatedFee(REESTIMATED_FEE)

        // Act
        val result = onSwapCex(fromStatus, nativeSwapFee())

        // Assert
        assertThat(result).isInstanceOf(SwapTransactionState.TxSent::class.java)
        coVerify(exactly = 0) {
            getFeeUseCase(
                userWallet = any(), network = any(), transactionData = any(),
                spenderAddress = any(), isSimulateEstimation = any(),
            )
        }
        coVerify(exactly = 1) { sendTransactionUseCase(txData = txData, userWallet = any(), network = any()) }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class ExtraIdOnNetworkWithoutMemo {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN extra id on network without memo WHEN onSwap CEX THEN refused before the transfer is built`(
            model: SourceModel,
        ) = runTest {
            // Arrange
            stubExchangeData(buildCexSwapData(txExtraId = EXTRA_ID, txTo = CEX_DEPOSIT_ADDRESS))

            // Act
            val result = onSwapCex(hotStatus(model.blockchain, model.isCoin), nativeSwapFee())

            // Assert
            assertThat(result).isEqualTo(SwapTransactionState.Error.UnknownError)
            coVerify(exactly = 0) {
                createTransferTransactionUseCase(
                    amount = any(), fee = any(), memo = any(),
                    destination = any(), userWalletId = any(), network = any(),
                )
            }
            coVerify(exactly = 0) { sendTransactionUseCase(txData = any(), userWallet = any(), network = any()) }
            coVerify(exactly = 0) { createAndSendGaslessTransactionUseCase(any(), any(), any()) }
        }

        private fun provideTestModels() = listOf(
            SourceModel(blockchain = Blockchain.Polygon, isCoin = false),
            SourceModel(blockchain = Blockchain.Polygon, isCoin = true),
            SourceModel(blockchain = Blockchain.Tron, isCoin = false),
        )
    }

    @Nested
    inner class ExtraIdOnTangemPayWithdrawal {

        @Test
        fun `GIVEN extra id WHEN onSwap CEX Tangem Pay withdrawal THEN refused`() = runTest {
            // Arrange
            stubExchangeData(buildCexSwapData(txExtraId = EXTRA_ID, txTo = CEX_DEPOSIT_ADDRESS))

            // Act
            val result = onSwapCex(
                fromStatus = hotStatus(Blockchain.TON, isCoin = false),
                fee = null,
                isTangemPayWithdrawal = true,
            )

            // Assert
            assertThat(result).isEqualTo(SwapTransactionState.Error.UnknownError)
        }

        @Test
        fun `GIVEN no extra id WHEN onSwap CEX Tangem Pay withdrawal THEN withdrawal data returned`() = runTest {
            // Arrange
            val fromStatus = hotStatus(Blockchain.TON, isCoin = false)
            val toStatus = buildSwapCurrencyStatus()
            val exchangeData = buildCexSwapData(txExtraId = null, txTo = CEX_DEPOSIT_ADDRESS)
            val amount = SwapAmount(BigDecimal("10"), 6)
            every { amountFormatter.formatSwapAmountToUI(any(), any()) } returns FORMATTED_AMOUNT
            stubExchangeData(exchangeData)

            // Act
            val result = onSwapCex(
                fromStatus = fromStatus,
                fee = null,
                isTangemPayWithdrawal = true,
                toStatus = toStatus,
            )

            // Assert
            assertThat(result).isEqualTo(
                SwapTransactionState.TangemPayWithdrawalData(
                    cryptoAmount = amount.value,
                    cexAddress = CEX_DEPOSIT_ADDRESS,
                    fromAmount = FORMATTED_AMOUNT,
                    fromAmountValue = amount.value,
                    toAmount = FORMATTED_AMOUNT,
                    toAmountValue = exchangeData.toTokenAmount.value,
                    storeData = SwapTransactionState.TangemPayWithdrawalData.StoreTransactionData(
                        fromSwapCurrencyStatus = fromStatus,
                        toSwapCurrencyStatus = toStatus,
                        amount = amount,
                        swapProvider = buildSwapProvider(ExchangeProviderType.CEX),
                        swapDataModel = exchangeData,
                        txExternalUrl = "https://explorer/tx",
                        txExternalId = "ext-id",
                        averageDuration = null,
                    ),
                    exchangeData = TangemPayWithdrawExchangeState(
                        txId = "cex-tx-id",
                        fromNetwork = fromStatus.currency.network.rawId,
                        fromAddress = "0xTestAddress",
                        payInAddress = CEX_DEPOSIT_ADDRESS,
                        payInExtraId = null,
                    ),
                ),
            )
        }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class ExtraIdCarriedOrAbsent {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN extra id the network carries or no extra id WHEN onSwap CEX THEN built with that memo and sent`(
            model: SentModel,
        ) = runTest {
            // Arrange
            val fromStatus = hotStatus(model.blockchain, model.isCoin)
            val builtTxData = mockk<TransactionData.Uncompiled>(relaxed = true) {
                every { extras } returns model.builtExtras
            }
            stubExchangeData(buildCexSwapData(txExtraId = model.txExtraId, txTo = CEX_DEPOSIT_ADDRESS))
            stubTransferTransaction(builtTxData)

            // Act
            val result = onSwapCex(fromStatus, nativeSwapFee())

            // Assert
            val network = fromStatus.currency.network
            assertThat(result).isInstanceOf(SwapTransactionState.TxSent::class.java)
            coVerify(exactly = 1) {
                createTransferTransactionUseCase(
                    amount = any(), fee = any(), memo = model.expectedMemo,
                    destination = CEX_DEPOSIT_ADDRESS, userWalletId = any(), network = network,
                )
            }
            coVerify(exactly = 1) {
                sendTransactionUseCase(txData = builtTxData, userWallet = fromStatus.userWallet, network = any())
            }
        }

        @Test
        fun `GIVEN extra id the built transfer does not carry WHEN onSwap CEX THEN refused before sending`() =
            runTest {
                // Arrange
                val builtTxData = mockk<TransactionData.Uncompiled>(relaxed = true) {
                    every { extras } returns null
                }
                stubExchangeData(buildCexSwapData(txExtraId = "not-a-tag", txTo = CEX_DEPOSIT_ADDRESS))
                stubTransferTransaction(builtTxData)

                // Act
                val result = onSwapCex(hotStatus(Blockchain.XRP, isCoin = true), nativeSwapFee())

                // Assert
                assertThat(result).isEqualTo(SwapTransactionState.Error.UnknownError)
                coVerify(exactly = 0) { sendTransactionUseCase(txData = any(), userWallet = any(), network = any()) }
                coVerify(exactly = 0) { createAndSendGaslessTransactionUseCase(any(), any(), any()) }
            }

        private fun provideTestModels() = listOf(
            SentModel(Blockchain.TON, isCoin = true, txExtraId = EXTRA_ID, expectedMemo = EXTRA_ID),
            SentModel(Blockchain.TON, isCoin = false, txExtraId = EXTRA_ID, expectedMemo = EXTRA_ID),
            SentModel(Blockchain.XRP, isCoin = true, txExtraId = EXTRA_ID, expectedMemo = EXTRA_ID),
            SentModel(Blockchain.TON, isCoin = true, txExtraId = null, expectedMemo = null),
            SentModel(Blockchain.Polygon, isCoin = false, txExtraId = null, expectedMemo = null),
            SentModel(Blockchain.Polygon, isCoin = true, txExtraId = null, expectedMemo = null),
        )
    }

    data class SourceModel(val blockchain: Blockchain, val isCoin: Boolean)

    data class SentModel(
        val blockchain: Blockchain,
        val isCoin: Boolean,
        val txExtraId: String?,
        val expectedMemo: String?,
    ) {
        val builtExtras: TransactionExtras? = expectedMemo?.let { mockk<TransactionExtras>() }
    }

    private fun hotStatus(blockchain: Blockchain, isCoin: Boolean): SwapCurrencyStatus {
        val status = buildSwapCurrencyStatus(
            networkRawId = blockchain.toNetworkId(),
            contractAddress = if (isCoin) "0" else TOKEN_CONTRACT,
            isCoin = isCoin,
            decimals = 6,
            transactionExtrasType = blockchain.getSupportedTransactionExtras(),
        )
        return SwapCurrencyStatus(
            userWallet = mockk<UserWallet.Hot>(relaxed = true),
            status = status.status,
            account = status.account,
        )
    }

    private fun stubTransferTransaction(builtTxData: TransactionData.Uncompiled) {
        coEvery {
            createTransferTransactionUseCase(
                amount = any(), fee = any(), memo = any(),
                destination = any(), userWalletId = any(), network = any(),
            )
        } returns builtTxData.right()
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class SentDealId {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN CEX-like swap WHEN onSwap THEN TxSent carries the deal created at confirm`(model: SentDealIdModel) =
            runTest {
                // Arrange
                stubExchangeData(buildCexSwapData(txTo = CEX_DEPOSIT_ADDRESS, txId = CONFIRMED_DEAL_ID))
                val ethStatus = buildSwapCurrencyStatus(contractAddress = "0xUsdt", isCoin = false, decimals = 6)
                val fromStatus = SwapCurrencyStatus(
                    userWallet = mockk<UserWallet.Hot>(relaxed = true),
                    status = ethStatus.status,
                    account = ethStatus.account,
                )

                // Act
                val result = sut.onSwap(
                    fromSwapCurrencyStatus = fromStatus,
                    toSwapCurrencyStatus = buildSwapCurrencyStatus(),
                    swapProvider = buildSwapProvider(model.providerType),
                    swapData = model.quotedSwapData,
                    amountToSwap = "10",
                    balanceStatus = SwapBalanceStatus.Sufficient,
                    fee = nativeSwapFee(),
                    expressOperationType = ExpressOperationType.SWAP,
                    isTangemPayWithdrawal = false,
                )

                // Assert
                assertThat((result as SwapTransactionState.TxSent).txId).isEqualTo(CONFIRMED_DEAL_ID)
            }

        private fun provideTestModels() = listOf(
            SentDealIdModel(providerType = ExchangeProviderType.CEX, quotedSwapData = null),
            SentDealIdModel(
                providerType = ExchangeProviderType.DEX,
                quotedSwapData = buildCexSwapData(txTo = CEX_DEPOSIT_ADDRESS, txId = "quoted-deal-id"),
            ),
        )
    }

    data class SentDealIdModel(val providerType: ExchangeProviderType, val quotedSwapData: SwapDataModel?)

    private fun stubReestimatedFee(value: String) {
        coEvery {
            getFeeUseCase(
                userWallet = any(), network = any(), transactionData = any(),
                spenderAddress = any(), isSimulateEstimation = any(),
            )
        } returns TransactionFee.Single(normal = trxFee(value)).right()
    }

    private fun nativeSwapFee(): SwapFee = SwapFee(
        fee = trxFee(QUOTED_FEE),
        transactionFeeResult = TransactionFeeResult.Loaded(
            fee = TransactionFee.Single(normal = trxFee(QUOTED_FEE)),
        ),
        selectedFeeToken = trxStatus(balance = "50"),
        otherNativeFee = BigDecimal.ZERO,
        feeBucket = FeeBucket.MARKET,
    )

    private fun trxFee(value: String): Fee = Fee.Common(Amount(BigDecimal(value), Blockchain.Tron))

    private fun trxStatus(balance: String): CryptoCurrencyStatus =
        buildSwapCurrencyStatus(networkRawId = tronNetwork, amount = BigDecimal(balance), decimals = 6).status

    private suspend fun onSwapCex(
        fromStatus: SwapCurrencyStatus,
        fee: SwapFee?,
        isTangemPayWithdrawal: Boolean = false,
        toStatus: SwapCurrencyStatus = buildSwapCurrencyStatus(),
    ): SwapTransactionState = sut.onSwap(
        fromSwapCurrencyStatus = fromStatus,
        toSwapCurrencyStatus = toStatus,
        swapProvider = buildSwapProvider(ExchangeProviderType.CEX),
        swapData = null,
        amountToSwap = "10",
        balanceStatus = SwapBalanceStatus.Sufficient,
        fee = fee,
        expressOperationType = ExpressOperationType.SWAP,
        isTangemPayWithdrawal = isTangemPayWithdrawal,
    )

    private fun swapFee(feeExtended: TransactionFeeExtended, feeToken: CryptoCurrencyStatus): SwapFee = SwapFee(
        fee = feeExtended.transactionFee.normal,
        transactionFeeResult = TransactionFeeResult.LoadedExtended(feeExtended),
        selectedFeeToken = feeToken,
        otherNativeFee = BigDecimal.ZERO,
        feeBucket = FeeBucket.MARKET,
    )

    private fun hotTronTokenStatus(): SwapCurrencyStatus {
        val status = buildSwapCurrencyStatus(
            networkRawId = tronNetwork,
            contractAddress = USDT_CONTRACT,
            isCoin = false,
            decimals = 6,
        )
        return SwapCurrencyStatus(
            userWallet = mockk<UserWallet.Hot>(relaxed = true),
            status = status.status,
            account = status.account,
        )
    }

    private companion object {
        const val USDT_CONTRACT = "TR7NHqjeKQxGTCi8q8ZY4pL8otSzgjLj6t"
        const val TOKEN_CONTRACT = "0x3c499c542cEF5E3811e1192ce70d8cC03d5c3359"
        const val EXTRA_ID = "123456"
        const val CEX_DEPOSIT_ADDRESS = "TCexDepositAddress"
        const val FORMATTED_AMOUNT = "10 USDC"
        const val GASLESS_TX_HASH = "gasless-hash"
        const val NATIVE_TX_HASH = "native-hash"
        const val QUOTED_FEE = "6.4"
        const val REESTIMATED_FEE = "13"
        const val CONFIRMED_DEAL_ID = "confirmed-deal-id"
    }
}