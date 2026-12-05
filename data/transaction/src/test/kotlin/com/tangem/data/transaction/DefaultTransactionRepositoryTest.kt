package com.tangem.data.transaction

import com.google.common.truth.Truth.assertThat
import com.tangem.blockchain.blockchains.ethereum.EthereumSignedTransaction
import com.tangem.blockchain.blockchains.ethereum.EthereumTransactionExtras
import com.tangem.blockchain.blockchains.ethereum.EthereumWalletManager
import com.tangem.blockchain.common.Amount
import com.tangem.blockchain.common.AmountType
import com.tangem.blockchain.common.Blockchain
import com.tangem.blockchain.common.BlockchainSdkError
import com.tangem.blockchain.common.Token
import com.tangem.blockchain.common.TransactionData
import com.tangem.blockchain.common.TransactionSender
import com.tangem.blockchain.common.TransactionSigner
import com.tangem.blockchain.common.Wallet
import com.tangem.blockchain.common.WalletManager
import com.tangem.blockchain.common.smartcontract.CompiledSmartContractCallData
import com.tangem.blockchain.common.smartcontract.SmartContractCallData
import com.tangem.blockchain.common.transaction.TransactionSendResult
import com.tangem.blockchain.common.transaction.TransactionsSendResult
import com.tangem.blockchain.extensions.Result
import com.tangem.blockchain.yieldsupply.providers.ethereum.yield.EthereumYieldSupplySendCallData
import com.tangem.blockchain.yieldsupply.providers.ethereum.yield.EthereumYieldSupplyUpgradeToAndCallCallData
import com.tangem.blockchain.yieldsupply.providers.ethereum.yield.unwrapYieldModuleUpgrade
import com.tangem.domain.models.network.Network
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.transaction.models.SignedEvmTransaction
import com.tangem.domain.walletmanager.WalletManagersFacade
import com.tangem.test.core.ProvideTestModels
import com.tangem.utils.coroutines.TestingCoroutineDispatcherProvider
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import java.math.BigDecimal
import java.math.BigInteger

internal class DefaultTransactionRepositoryTest {

    private val walletManagersFacade: WalletManagersFacade = mockk()
    private val walletManager: WalletManager = mockk()
    private val wallet: Wallet = mockk()

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class CreateTransferTransaction {

        @Suppress("DEPRECATION")
        @BeforeEach
        fun resetMocks() {
            clearMocks(walletManagersFacade, walletManager, wallet)

            coEvery {
                walletManagersFacade.getOrCreateWalletManager(
                    userWalletId = userWalletId,
                    blockchain = Blockchain.Ethereum,
                    derivationPath = network.derivationPath.value,
                )
            } returns walletManager
            every { walletManager.wallet } returns wallet
            every { wallet.address } returns OWNER_ADDRESS
            coEvery { walletManager.getYieldModuleAddress() } returns MODULE_ADDRESS
            coEvery {
                walletManagersFacade.wrapYieldSendWithModuleUpgrade(
                    userWalletId = userWalletId,
                    network = network,
                    callData = any(),
                )
            } answers {
                EthereumYieldSupplyUpgradeToAndCallCallData(
                    newImplementation = LATEST_IMPLEMENTATION,
                    innerCallData = thirdArg(),
                )
            }
        }

        @Test
        fun `GIVEN yield send WHEN createTransferTransaction THEN sends the call wrapped by the facade`() =
            runTest {
                // Arrange
                val repository = createRepository()

                // Act
                val actual = repository.createTransfer(amount = yieldSupplyAmount)

                // Assert
                val callData = actual.callData()
                assertThat(callData).isInstanceOf(EthereumYieldSupplyUpgradeToAndCallCallData::class.java)
                assertThat(callData.unwrapYieldModuleUpgrade())
                    .isInstanceOf(EthereumYieldSupplySendCallData::class.java)
            }

        @Test
        fun `GIVEN token transfer WHEN createTransferTransaction THEN not wrapped`() = runTest {
            // Arrange
            val repository = createRepository()

            // Act
            val actual = repository.createTransfer(amount = Amount(token = token, value = BigDecimal.ONE))

            // Assert
            assertThat(actual.callData()).isNotInstanceOf(EthereumYieldSupplyUpgradeToAndCallCallData::class.java)
            coVerify(exactly = 0) { walletManagersFacade.wrapYieldSendWithModuleUpgrade(any(), any(), any()) }
        }

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN coin transfer WHEN createTransferTransaction THEN extras carry nonce only on EVM`(
            model: CoinTransferModel,
        ) = runTest {
            // Arrange
            coEvery {
                walletManagersFacade.getOrCreateWalletManager(
                    userWalletId = userWalletId,
                    blockchain = model.blockchain,
                    derivationPath = model.network.derivationPath.value,
                )
            } returns walletManager
            val repository = createRepository()

            // Act
            val actual = repository.createTransferTransaction(
                amount = Amount(value = BigDecimal.ONE, blockchain = model.blockchain),
                fee = null,
                memo = null,
                destination = DESTINATION_ADDRESS,
                userWalletId = userWalletId,
                network = model.network,
                nonce = model.nonce,
            )

            // Assert
            assertThat(actual.extras).isEqualTo(model.expectedExtras)
        }

        @Test
        fun `GIVEN token transfer with custom nonce WHEN createTransferTransaction THEN extras carry the nonce`() =
            runTest {
                // Arrange
                val repository = createRepository()

                // Act
                val actual = repository.createTransfer(
                    amount = Amount(token = token, value = BigDecimal.ONE),
                    nonce = CUSTOM_NONCE,
                )

                // Assert
                assertThat((actual.extras as EthereumTransactionExtras).nonce).isEqualTo(CUSTOM_NONCE)
            }

        private fun provideTestModels() = listOf(
            CoinTransferModel(
                blockchain = Blockchain.Ethereum,
                network = network,
                nonce = CUSTOM_NONCE,
                expectedExtras = EthereumTransactionExtras(nonce = CUSTOM_NONCE),
            ),
            CoinTransferModel(
                blockchain = Blockchain.Ethereum,
                network = network,
                nonce = null,
                expectedExtras = null,
            ),
            CoinTransferModel(
                blockchain = Blockchain.Bitcoin,
                network = bitcoinNetwork,
                nonce = CUSTOM_NONCE,
                expectedExtras = null,
            ),
        )
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class SendMultipleTransactions {

        private val sender: WalletManager = mockk(moreInterfaces = arrayOf(TransactionSender::class))
        private val signer: TransactionSigner = mockk()

        @Suppress("DEPRECATION")
        @BeforeEach
        fun resetMocks() {
            clearMocks(walletManagersFacade, sender)

            coEvery {
                walletManagersFacade.getOrCreateWalletManager(
                    userWalletId = userWalletId,
                    blockchain = Blockchain.Ethereum,
                    derivationPath = network.derivationPath.value,
                )
            } returns sender
            every { walletManagersFacade.resetYieldSendUpgradeDecision(any(), any()) } returns Unit
        }

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN sent transactions WHEN sendMultipleTransactions THEN resets upgrade decision after a sent upgrade`(
            model: SendModel,
        ) = runTest {
            // Arrange
            val transaction = TransactionData.Uncompiled(
                amount = Amount(token = token, value = BigDecimal.ONE),
                sourceAddress = OWNER_ADDRESS,
                destinationAddress = MODULE_ADDRESS,
                fee = null,
                extras = EthereumTransactionExtras(callData = model.callData),
            )
            coEvery {
                (sender as TransactionSender).sendMultiple(
                    transactionDataList = listOf(transaction),
                    signer = signer,
                    sendMode = TransactionSender.MultipleTransactionSendMode.DEFAULT,
                )
            } returns model.sendResult

            // Act
            createRepository().sendMultipleTransactions(
                txsData = listOf(transaction),
                signer = signer,
                userWalletId = userWalletId,
                network = network,
                sendMode = TransactionSender.MultipleTransactionSendMode.DEFAULT,
            )

            // Assert
            verify(exactly = if (model.isDecisionReset) 1 else 0) {
                walletManagersFacade.resetYieldSendUpgradeDecision(userWalletId, network)
            }
        }

        private fun provideTestModels() = listOf(
            SendModel(callData = upgradeWrappedCallData, sendResult = sendSuccess, isDecisionReset = true),
            SendModel(callData = bareCallData, sendResult = sendSuccess, isDecisionReset = false),
            SendModel(
                callData = upgradeWrappedCallData,
                sendResult = Result.Failure(BlockchainSdkError.FailedToSendException),
                isDecisionReset = false,
            ),
        )
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class SignEvmBatch {

        private val ethereumWalletManager: EthereumWalletManager = mockk()
        private val signer: TransactionSigner = mockk()
        private val transactions: List<TransactionData> = listOf(mockk(), mockk())

        @BeforeEach
        fun resetMocks() {
            clearMocks(walletManagersFacade, walletManager, ethereumWalletManager)
        }

        @Test
        fun `GIVEN EVM wallet manager WHEN signEvmBatch THEN returns the signed batch in order`() = runTest {
            // Arrange
            stubWalletManager(ethereumWalletManager)
            coEvery { ethereumWalletManager.signMultipleForBroadcast(transactions, signer) } returns Result.Success(
                listOf(
                    EthereumSignedTransaction(rawTransaction = "0x01", txHash = "0xaa", nonce = 7.toBigInteger()),
                    EthereumSignedTransaction(rawTransaction = "0x02", txHash = "0xbb", nonce = 8.toBigInteger()),
                ),
            )

            // Act
            val actual = createRepository().signEvmBatch(transactions, signer, userWalletId, network)

            // Assert
            assertThat(actual).isEqualTo(
                Result.Success(
                    listOf(
                        SignedEvmTransaction(rawTransaction = "0x01", txHash = "0xaa", nonce = 7.toBigInteger()),
                        SignedEvmTransaction(rawTransaction = "0x02", txHash = "0xbb", nonce = 8.toBigInteger()),
                    ),
                ),
            )
        }

        @Test
        fun `GIVEN signing fails WHEN signEvmBatch THEN returns the SDK failure`() = runTest {
            // Arrange
            val failure = Result.Failure(BlockchainSdkError.FailedToBuildTx)
            stubWalletManager(ethereumWalletManager)
            coEvery { ethereumWalletManager.signMultipleForBroadcast(transactions, signer) } returns failure

            // Act
            val actual = createRepository().signEvmBatch(transactions, signer, userWalletId, network)

            // Assert
            assertThat(actual).isEqualTo(failure)
        }

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN no EVM wallet manager WHEN signEvmBatch THEN fails without throwing`(model: FailureModel) =
            runTest {
                // Arrange
                stubWalletManager(model.walletManager)

                // Act
                val actual = createRepository().signEvmBatch(transactions, signer, userWalletId, network)

                // Assert
                assertThat(actual).isInstanceOf(Result.Failure::class.java)
                assertThat((actual as Result.Failure).error).isInstanceOf(model.expectedError)
            }

        private fun provideTestModels() = listOf(
            FailureModel(walletManager = walletManager, expectedError = BlockchainSdkError.UnsupportedOperation::class.java),
            FailureModel(walletManager = null, expectedError = BlockchainSdkError.CustomError::class.java),
        )
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class GetEvmPendingNonce {

        private val ethereumWalletManager: EthereumWalletManager = mockk()

        @BeforeEach
        fun resetMocks() {
            clearMocks(walletManagersFacade, walletManager, ethereumWalletManager)
        }

        @Test
        fun `GIVEN EVM wallet manager WHEN getEvmPendingNonce THEN returns the pending nonce`() = runTest {
            // Arrange
            stubWalletManager(ethereumWalletManager)
            coEvery { ethereumWalletManager.getPendingNonce() } returns Result.Success(7.toBigInteger())

            // Act
            val actual = createRepository().getEvmPendingNonce(userWalletId, network)

            // Assert
            assertThat(actual).isEqualTo(Result.Success(7.toBigInteger()))
        }

        @Test
        fun `GIVEN the read fails WHEN getEvmPendingNonce THEN returns the SDK failure`() = runTest {
            // Arrange
            val failure = Result.Failure(BlockchainSdkError.CustomError("timeout"))
            stubWalletManager(ethereumWalletManager)
            coEvery { ethereumWalletManager.getPendingNonce() } returns failure

            // Act
            val actual = createRepository().getEvmPendingNonce(userWalletId, network)

            // Assert
            assertThat(actual).isEqualTo(failure)
        }

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN no EVM wallet manager WHEN getEvmPendingNonce THEN fails without throwing`(model: FailureModel) =
            runTest {
                // Arrange
                stubWalletManager(model.walletManager)

                // Act
                val actual = createRepository().getEvmPendingNonce(userWalletId, network)

                // Assert
                assertThat(actual).isInstanceOf(Result.Failure::class.java)
                assertThat((actual as Result.Failure).error).isInstanceOf(model.expectedError)
            }

        private fun provideTestModels() = listOf(
            FailureModel(walletManager = walletManager, expectedError = BlockchainSdkError.UnsupportedOperation::class.java),
            FailureModel(walletManager = null, expectedError = BlockchainSdkError.CustomError::class.java),
        )
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class BroadcastSignedTransaction {

        @BeforeEach
        fun resetMocks() {
            clearMocks(walletManagersFacade, walletManager)
        }

        @Test
        fun `GIVEN broadcast succeeds WHEN broadcastSignedTransaction THEN returns the transaction hash`() = runTest {
            // Arrange
            stubWalletManager(walletManager)
            coEvery { walletManager.broadcastTransaction(RAW_TRANSACTION) } returns
                Result.Success(TransactionSendResult(hash = TX_HASH))

            // Act
            val actual = createRepository().broadcastSignedTransaction(RAW_TRANSACTION, userWalletId, network)

            // Assert
            assertThat(actual).isEqualTo(Result.Success(TX_HASH))
        }

        @Test
        fun `GIVEN broadcast fails WHEN broadcastSignedTransaction THEN returns the SDK failure`() = runTest {
            // Arrange
            val failure = Result.Failure(BlockchainSdkError.FailedToSendException)
            stubWalletManager(walletManager)
            coEvery { walletManager.broadcastTransaction(RAW_TRANSACTION) } returns failure

            // Act
            val actual = createRepository().broadcastSignedTransaction(RAW_TRANSACTION, userWalletId, network)

            // Assert
            assertThat(actual).isEqualTo(failure)
        }

        @Test
        fun `GIVEN no wallet manager WHEN broadcastSignedTransaction THEN fails without throwing`() = runTest {
            // Arrange
            stubWalletManager(null)

            // Act
            val actual = createRepository().broadcastSignedTransaction(RAW_TRANSACTION, userWalletId, network)

            // Assert
            assertThat(actual).isInstanceOf(Result.Failure::class.java)
            assertThat((actual as Result.Failure).error).isInstanceOf(BlockchainSdkError.CustomError::class.java)
        }
    }

    @Suppress("DEPRECATION")
    private fun stubWalletManager(manager: WalletManager?) {
        coEvery { walletManagersFacade.getOrCreateWalletManager(userWalletId = userWalletId, network = network) } returns
            manager
    }

    data class FailureModel(
        val walletManager: WalletManager?,
        val expectedError: Class<out BlockchainSdkError>,
    )

    data class CoinTransferModel(
        val blockchain: Blockchain,
        val network: Network,
        val nonce: BigInteger?,
        val expectedExtras: EthereumTransactionExtras?,
    )

    data class SendModel(
        val callData: SmartContractCallData,
        val sendResult: Result<TransactionsSendResult>,
        val isDecisionReset: Boolean,
    )

    private fun createRepository() = DefaultTransactionRepository(
        tangemTechApi = mockk(),
        walletManagersFacade = walletManagersFacade,
        dispatchers = TestingCoroutineDispatcherProvider(),
    )

    private suspend fun DefaultTransactionRepository.createTransfer(
        amount: Amount,
        nonce: BigInteger? = null,
    ): TransactionData.Uncompiled = createTransferTransaction(
        amount = amount,
        fee = null,
        memo = null,
        destination = DESTINATION_ADDRESS,
        userWalletId = userWalletId,
        network = network,
        nonce = nonce,
    )

    private fun TransactionData.Uncompiled.callData(): SmartContractCallData =
        requireNotNull((extras as EthereumTransactionExtras).callData)

    private companion object {
        const val OWNER_ADDRESS = "0x1111111111111111111111111111111111111111"
        const val MODULE_ADDRESS = "0x2222222222222222222222222222222222222222"
        const val DESTINATION_ADDRESS = "0x3333333333333333333333333333333333333333"
        const val LATEST_IMPLEMENTATION = "0x5555555555555555555555555555555555555555"
        const val RAW_TRANSACTION = "0x02f8"
        const val TX_HASH = "0xabc"

        val userWalletId = UserWalletId(stringValue = "011")

        val network = Network(
            id = Network.ID(value = "ethereum", derivationPath = Network.DerivationPath.None),
            name = "Ethereum",
            currencySymbol = "ETH",
            derivationPath = Network.DerivationPath.None,
            isTestnet = false,
            standardType = Network.StandardType.ERC20,
            hasFiatFeeRate = false,
            canHandleTokens = true,
            transactionExtrasType = Network.TransactionExtrasType.NONE,
            nameResolvingType = Network.NameResolvingType.NONE,
        )

        val CUSTOM_NONCE: BigInteger = BigInteger.valueOf(13)

        val bitcoinNetwork = network.copy(
            id = Network.ID(value = "bitcoin", derivationPath = Network.DerivationPath.None),
            name = "Bitcoin",
            currencySymbol = "BTC",
            standardType = Network.StandardType.Unspecified("bitcoin"),
            canHandleTokens = false,
        )

        val token = Token(
            name = "USD Coin",
            symbol = "USDC",
            contractAddress = "0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48",
            decimals = 6,
        )

        val bareCallData = CompiledSmartContractCallData(byteArrayOf(1, 2, 3))
        val upgradeWrappedCallData = EthereumYieldSupplyUpgradeToAndCallCallData(
            newImplementation = LATEST_IMPLEMENTATION,
            innerCallData = bareCallData,
        )
        val sendSuccess = Result.Success(TransactionsSendResult(hashes = listOf("0xhash")))

        val yieldSupplyAmount = Amount(
            currencySymbol = token.symbol,
            value = BigDecimal.ONE,
            decimals = token.decimals,
            type = AmountType.TokenYieldSupply(
                token = token,
                isActive = true,
                isInitialized = true,
                isAllowedToSpend = true,
            ),
        )
    }
}