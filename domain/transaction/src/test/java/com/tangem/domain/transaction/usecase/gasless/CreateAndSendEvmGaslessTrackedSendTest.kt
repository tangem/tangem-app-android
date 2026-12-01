package com.tangem.domain.transaction.usecase.gasless

import arrow.core.Either
import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.blockchain.blockchains.ethereum.EthereumTransactionExtras
import com.tangem.blockchain.blockchains.ethereum.gasless.EthereumGaslessDataProvider
import com.tangem.blockchain.blockchains.ethereum.models.EIP7702AuthorizationData
import com.tangem.blockchain.blockchains.ethereum.tokenmethods.TransferERC20TokenCallData
import com.tangem.blockchain.common.Amount
import com.tangem.blockchain.common.Blockchain
import com.tangem.blockchain.common.BlockchainSdkError
import com.tangem.blockchain.common.PendingTransactionHandler
import com.tangem.blockchain.common.Token
import com.tangem.blockchain.common.TransactionData
import com.tangem.blockchain.common.TransactionSigner
import com.tangem.blockchain.common.Wallet
import com.tangem.blockchain.common.WalletManager
import com.tangem.blockchain.common.transaction.Fee
import com.tangem.blockchain.common.transaction.TransactionFee
import com.tangem.blockchain.extensions.Result
import com.tangem.blockchain.yieldsupply.providers.ethereum.yield.EthereumYieldSupplyUpgradeToAndCallCallData
import com.tangem.common.CompletionResult
import com.tangem.common.card.EllipticCurve
import com.tangem.common.core.TangemSdkError
import com.tangem.common.test.domain.token.MockCryptoCurrencyFactory
import com.tangem.crypto.CryptoUtils
import com.tangem.crypto.Secp256k1
import com.tangem.domain.account.status.provider.NonPortfolioCurrenciesProvider
import com.tangem.domain.account.supplier.SingleAccountListSupplier
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.transaction.GaslessTransactionRepository
import com.tangem.domain.transaction.error.GaslessSendFailure
import com.tangem.domain.transaction.error.GaslessServiceException
import com.tangem.domain.transaction.error.SendTransactionError
import com.tangem.domain.transaction.models.GaslessApproval
import com.tangem.domain.transaction.models.GaslessBatchTransactionData
import com.tangem.domain.transaction.models.GaslessFeePlan
import com.tangem.domain.transaction.models.GaslessProtocolData
import com.tangem.domain.transaction.models.GaslessSignedMessage
import com.tangem.domain.transaction.models.GaslessSignedTransactionResult
import com.tangem.domain.transaction.models.GaslessTransactionData
import com.tangem.domain.transaction.models.GaslessYieldWithdraw
import com.tangem.domain.transaction.models.TransactionFeeExtended
import com.tangem.domain.transaction.usecase.TransactionSignerProvider
import com.tangem.domain.walletmanager.WalletManagersFacade
import com.tangem.test.core.ProvideTestModels
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.yield
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import java.math.BigDecimal
import java.math.BigInteger

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class CreateAndSendEvmGaslessTrackedSendTest {

    private val walletManagersFacade: WalletManagersFacade = mockk()
    private val singleAccountListSupplier: SingleAccountListSupplier = mockk()
    private val nonPortfolioCurrenciesProvider: NonPortfolioCurrenciesProvider = mockk()
    private val gaslessTransactionRepository: GaslessTransactionRepository = mockk()
    private val signerProvider: TransactionSignerProvider = mockk()
    private val signer: TransactionSigner = mockk()
    private val walletManager: WalletManager = mockk(
        moreInterfaces = arrayOf(EthereumGaslessDataProvider::class, PendingTransactionHandler::class),
    )
    private val gaslessDataProvider = walletManager as EthereumGaslessDataProvider
    private val pendingTransactionHandler = walletManager as PendingTransactionHandler

    private val sut = CreateAndSendEvmGaslessTransactionUseCase(
        walletManagersFacade = walletManagersFacade,
        singleAccountListSupplier = singleAccountListSupplier,
        nonPortfolioCurrenciesProvider = nonPortfolioCurrenciesProvider,
        gaslessTransactionRepository = gaslessTransactionRepository,
        signerProvider = signerProvider,
    )

    private val userWalletId = UserWalletId(stringValue = "0123456789")
    private val userWallet: UserWallet = mockk { every { walletId } returns userWalletId }
    private val usdc = MockCryptoCurrencyFactory().createToken(
        blockchain = Blockchain.Ethereum,
        contractAddress = USDC_CONTRACT,
        symbol = "USDC",
        decimals = 6,
    )
    private val usdcAmount = Amount(
        token = Token(symbol = "USDC", contractAddress = USDC_CONTRACT, decimals = 6),
        value = BigDecimal("10"),
    )
    private val transactionData = TransactionData.Uncompiled(
        amount = usdcAmount,
        fee = null,
        sourceAddress = SOURCE_ADDRESS,
        destinationAddress = RECIPIENT,
        extras = EthereumTransactionExtras(callData = TransferERC20TokenCallData(RECIPIENT, usdcAmount)),
        contractAddress = USDC_CONTRACT,
    )
    private val tokenFee = Fee.Ethereum.TokenCurrency(
        amount = usdcAmount.copy(value = BigDecimal("0.5")),
        gasLimit = BigInteger("100000"),
        coinPriceInToken = BigInteger("2000000000"),
        feeTransferGasLimit = BigInteger("60000"),
        baseGas = BigInteger("21000"),
    )
    private val fee = TransactionFeeExtended(
        transactionFee = TransactionFee.Single(normal = tokenFee),
        feeTokenId = usdc.id,
        gaslessFeePlan = GaslessFeePlan.TokenPay(feeToken = usdc, fee = tokenFee),
        callGasLimits = listOf(BigInteger("60000")),
        gaslessProtocolData = GaslessProtocolData.Evm,
    )

    private val events = mutableListOf<String>()
    private val signedHashes = mutableListOf<ByteArray>()
    private val requestedTransactions = mutableListOf<GaslessTransactionData>()
    private val requestedDeliveries = mutableListOf<Boolean>()
    private val signedMessages = mutableListOf<GaslessSignedMessage>()

    @BeforeAll
    fun initCrypto() {
        CryptoUtils.initCrypto()
    }

    @BeforeEach
    fun resetMocks() {
        clearMocks(
            walletManagersFacade,
            singleAccountListSupplier,
            nonPortfolioCurrenciesProvider,
            gaslessTransactionRepository,
            signerProvider,
            signer,
            walletManager,
        )
        events.clear()
        signedHashes.clear()
        requestedTransactions.clear()
        requestedDeliveries.clear()
        signedMessages.clear()
        every { walletManager.wallet.blockchain } returns Blockchain.Ethereum
        every { walletManager.wallet.publicKey } returns Wallet.PublicKey(
            seedKey = CryptoUtils.generatePublicKey(PRIVATE_KEY, EllipticCurve.Secp256k1),
            derivationType = null,
        )
        coEvery { singleAccountListSupplier.getSyncOrNull(userWalletId) } returns null
        coEvery { nonPortfolioCurrenciesProvider.findCurrency(userWalletId, usdc.id) } returns usdc
        coEvery { walletManagersFacade.getOrCreateWalletManager(userWalletId, usdc.network) } returns walletManager
        coEvery { gaslessDataProvider.getGaslessContractNonce(SOURCE_ADDRESS) } returns Result.Success(CHAIN_NONCE)
        coEvery { gaslessDataProvider.prepareEIP7702AuthorizationData(isV2 = true) } returns Result.Success(
            EIP7702AuthorizationData(
                chainId = 1,
                nonce = BigInteger.ZERO,
                data = ByteArray(size = 32) { 2 },
                executorAddress = EXECUTOR,
            ),
        )
        coEvery { pendingTransactionHandler.addPendingGaslessTransaction(any(), any()) } returns Unit
        coEvery { gaslessTransactionRepository.getTokenFeeReceiverAddress() } returns FEE_RECEIVER
        every { gaslessTransactionRepository.getChainIdForNetwork(usdc.network) } returns 1
        every { signerProvider(userWallet) } returns signer
        coEvery { signer.sign(any<List<ByteArray>>(), any()) } coAnswers {
            val hashes = firstArg<List<ByteArray>>()
            signedHashes += hashes
            CompletionResult.Success(hashes.map { Secp256k1.ecdsaSignDigest(it, PRIVATE_KEY) })
        }
        coEvery {
            gaslessTransactionRepository.signGaslessTransaction(
                gaslessTransactionData = capture(requestedTransactions),
                signature = any(),
                userAddress = SOURCE_ADDRESS,
                network = usdc.network,
                eip7702Auth = any(),
                isSingleDelivery = capture(requestedDeliveries),
            )
        } coAnswers {
            events += REQUESTED
            GaslessSignedTransactionResult(txHash = TX_HASH)
        }
    }

    @Test
    fun `GIVEN executor nonce WHEN sendTracked THEN signed with it without reading the nonce`() = runTest {
        // Act
        val actual = sendTracked(executorNonce = PINNED_NONCE)

        // Assert
        assertThat(actual).isEqualTo(TX_HASH.right())
        assertThat(requestedTransactions.map(GaslessTransactionData::nonce)).containsExactly(PINNED_NONCE)
        assertThat(signedMessages.map(GaslessSignedMessage::executorNonce)).containsExactly(PINNED_NONCE)
        coVerify(exactly = 0) { gaslessDataProvider.getGaslessContractNonce(any()) }
    }

    @Test
    fun `GIVEN no executor nonce WHEN sendTracked THEN message reported before the single-delivery request`() =
        runTest {
            // Act
            val actual = sendTracked(executorNonce = null)

            // Assert
            assertThat(actual).isEqualTo(TX_HASH.right())
            assertThat(signedMessages).containsExactly(
                GaslessSignedMessage(
                    executorNonce = CHAIN_NONCE,
                    eip712Hash = "0x" + signedHashes.first().joinToString(separator = "") { "%02x".format(it) },
                    sourceAddress = SOURCE_ADDRESS,
                ),
            )
            assertThat(requestedTransactions.map(GaslessTransactionData::nonce)).containsExactly(CHAIN_NONCE)
            assertThat(requestedDeliveries).containsExactly(true)
            assertThat(events).containsExactly(SIGNED, REQUESTED).inOrder()
        }

    @Test
    fun `GIVEN two executor nonces WHEN sendTracked with each THEN different messages are signed`() = runTest {
        // Act
        sendTracked(executorNonce = PINNED_NONCE)
        sendTracked(executorNonce = CHAIN_NONCE)

        // Assert
        val hashes = signedMessages.map(GaslessSignedMessage::eip712Hash)
        assertThat(hashes).hasSize(2)
        assertThat(hashes.toSet()).hasSize(2)
    }

    @Test
    fun `GIVEN fee plan with an approval WHEN sendTracked THEN the batch carries the given nonce in one delivery`() =
        runTest {
            // Arrange
            val batches = mutableListOf<GaslessBatchTransactionData>()
            val deliveries = mutableListOf<Boolean>()
            coEvery {
                gaslessTransactionRepository.signGaslessBatchTransaction(
                    gaslessBatchTransactionData = capture(batches),
                    signature = any(),
                    userAddress = SOURCE_ADDRESS,
                    network = usdc.network,
                    eip7702Auth = any(),
                    isSingleDelivery = capture(deliveries),
                )
            } returns GaslessSignedTransactionResult(txHash = TX_HASH)
            val batchFee = fee.copy(
                gaslessFeePlan = GaslessFeePlan.TokenPay(
                    feeToken = usdc,
                    fee = tokenFee,
                    approval = GaslessApproval(spenderAddress = EXECUTOR, approvalTransaction = transactionData),
                ),
                approveGasLimit = BigInteger("50000"),
            )

            // Act
            val actual = sut.sendTracked(
                userWallet = userWallet,
                transactionData = transactionData,
                fee = batchFee,
                executorNonce = PINNED_NONCE,
                onSigned = { message -> signedMessages += message },
            )

            // Assert
            assertThat(actual).isEqualTo(TX_HASH.right())
            assertThat(batches.map(GaslessBatchTransactionData::nonce)).containsExactly(PINNED_NONCE)
            assertThat(batches.single().transactions).hasSize(2)
            assertThat(deliveries).containsExactly(true)
            assertThat(signedMessages.map(GaslessSignedMessage::executorNonce)).containsExactly(PINNED_NONCE)
            coVerify(exactly = 0) { gaslessDataProvider.getGaslessContractNonce(any()) }
        }

    @Test
    fun `GIVEN request throws cancellation WHEN sendTracked THEN the cancellation is not swallowed`() =
        runTest {
            // Arrange
            coEvery {
                gaslessTransactionRepository.signGaslessTransaction(any(), any(), any(), any(), any(), any())
            } throws CancellationException("screen closed")

            // Act
            val error = runCatching { sendTracked(executorNonce = null) }.exceptionOrNull()

            // Assert
            assertThat(error).isInstanceOf(CancellationException::class.java)
            assertThat(events).containsExactly(SIGNED)
        }

    @Test
    fun `GIVEN caller cancelled while the request is in flight WHEN sendTracked THEN the answer still arrives`() =
        runTest {
            // Arrange
            lateinit var sending: Job
            var actual: Either<GaslessSendFailure, String>? = null
            coEvery {
                gaslessTransactionRepository.signGaslessTransaction(any(), any(), any(), any(), any(), any())
            } coAnswers {
                sending.cancel()
                yield()
                GaslessSignedTransactionResult(txHash = TX_HASH)
            }

            // Act
            sending = launch { actual = sendTracked(executorNonce = null) }
            sending.join()

            // Assert
            assertThat(actual).isEqualTo(TX_HASH.right())
            coVerify(exactly = 1) { pendingTransactionHandler.addPendingGaslessTransaction(any(), TX_HASH) }
        }

    @Test
    fun `GIVEN caller cancelled while the card signs WHEN sendTracked THEN nothing is reported or requested`() =
        runTest {
            // Arrange
            lateinit var sending: Job
            coEvery { signer.sign(any<List<ByteArray>>(), any()) } coAnswers {
                sending.cancel()
                val hashes = firstArg<List<ByteArray>>()
                CompletionResult.Success(hashes.map { Secp256k1.ecdsaSignDigest(it, PRIVATE_KEY) })
            }

            // Act
            sending = launch { sendTracked(executorNonce = null) }
            sending.join()

            // Assert
            assertThat(sending.isCancelled).isTrue()
            assertThat(events).isEmpty()
            coVerify(exactly = 0) {
                gaslessTransactionRepository.signGaslessTransaction(any(), any(), any(), any(), any(), any())
            }
        }

    @Test
    fun `GIVEN fee withdraw upgrades the yield module WHEN sendTracked THEN the upgrade decision is reset`() = runTest {
        // Arrange
        coEvery {
            gaslessTransactionRepository.signGaslessBatchTransaction(any(), any(), any(), any(), any(), any())
        } returns GaslessSignedTransactionResult(txHash = TX_HASH)
        every { walletManagersFacade.resetYieldSendUpgradeDecision(userWalletId, usdc.network) } returns Unit
        val upgradingFee = fee.copy(
            gaslessFeePlan = GaslessFeePlan.TokenPay(
                feeToken = usdc,
                fee = tokenFee,
                yieldWithdraw = GaslessYieldWithdraw(
                    amount = BigInteger.ONE,
                    callData = EthereumYieldSupplyUpgradeToAndCallCallData(
                        newImplementation = EXECUTOR,
                        innerCallData = TransferERC20TokenCallData(RECIPIENT, usdcAmount),
                    ),
                    moduleAddress = MODULE,
                ),
            ),
            withdrawGasLimit = BigInteger("150000"),
        )

        // Act
        val actual = sut.sendTracked(
            userWallet = userWallet,
            transactionData = transactionData,
            fee = upgradingFee,
            executorNonce = PINNED_NONCE,
            onSigned = {},
        )

        // Assert
        assertThat(actual).isEqualTo(TX_HASH.right())
        verify(exactly = 1) { walletManagersFacade.resetYieldSendUpgradeDecision(userWalletId, usdc.network) }
    }

    @Test
    fun `GIVEN nonce read fails WHEN sendTracked THEN not sent and nothing signed`() = runTest {
        // Arrange
        val error = BlockchainSdkError.CustomError("rpc is down")
        coEvery { gaslessDataProvider.getGaslessContractNonce(SOURCE_ADDRESS) } returns Result.Failure(error)

        // Act
        val actual = sendTracked(executorNonce = null)

        // Assert
        val expected = GaslessSendFailure.NotSent(SendTransactionError.DataError(error.message))
        assertThat(actual).isEqualTo(expected.left())
        coVerify(exactly = 0) { signer.sign(any<List<ByteArray>>(), any()) }
        assertThat(events).isEmpty()
    }

    @Test
    fun `GIVEN nonce read fails WHEN invoke THEN zero nonce signed and sent as before`() = runTest {
        // Arrange
        coEvery { gaslessDataProvider.getGaslessContractNonce(SOURCE_ADDRESS) } returns
            Result.Failure(BlockchainSdkError.CustomError("rpc is down"))

        // Act
        val actual = sut(userWallet = userWallet, transactionData = transactionData, fee = fee)

        // Assert
        assertThat(actual).isEqualTo(TX_HASH.right())
        assertThat(requestedTransactions.map(GaslessTransactionData::nonce)).containsExactly(BigInteger.ZERO)
        assertThat(requestedDeliveries).containsExactly(false)
    }

    @Test
    fun `GIVEN signature cancelled WHEN sendTracked THEN cancelled and nothing reported or requested`() = runTest {
        // Arrange
        coEvery { signer.sign(any<List<ByteArray>>(), any()) } returns
            CompletionResult.Failure(TangemSdkError.UserCancelled())

        // Act
        val actual = sendTracked(executorNonce = null)

        // Assert
        assertThat(actual).isEqualTo(GaslessSendFailure.Cancelled.left())
        assertThat(events).isEmpty()
    }

    @Test
    fun `GIVEN signed message cannot be recorded WHEN sendTracked THEN not sent and no request`() = runTest {
        // Act
        val actual = sut.sendTracked(
            userWallet = userWallet,
            transactionData = transactionData,
            fee = fee,
            executorNonce = null,
        ) {
            error("disk is full")
        }

        // Assert
        val expected = GaslessSendFailure.NotSent(SendTransactionError.DataError("disk is full"))
        assertThat(actual).isEqualTo(expected.left())
        assertThat(events).isEmpty()
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN request fails WHEN sendTracked THEN not sent only when the service refused before broadcast`(
        model: RequestFailureModel,
    ) = runTest {
        // Arrange
        coEvery {
            gaslessTransactionRepository.signGaslessTransaction(any(), any(), any(), any(), any(), any())
        } throws model.throwable

        // Act
        val actual = sendTracked(executorNonce = null)

        // Assert
        assertThat(actual).isEqualTo(model.expected.left())
        assertThat(events).containsExactly(SIGNED)
    }

    @Test
    fun `GIVEN sent transaction cannot be recorded locally WHEN sendTracked THEN its hash is still returned`() =
        runTest {
            // Arrange
            coEvery { pendingTransactionHandler.addPendingGaslessTransaction(any(), any()) } throws
                IllegalStateException("no wallet")

            // Act
            val actual = sendTracked(executorNonce = null)

            // Assert
            assertThat(actual).isEqualTo(TX_HASH.right())
        }

    @Test
    fun `GIVEN sent transaction cannot be recorded locally WHEN invoke THEN data error as before`() = runTest {
        // Arrange
        coEvery { pendingTransactionHandler.addPendingGaslessTransaction(any(), any()) } throws
            IllegalStateException("no wallet")

        // Act
        val actual = sut(userWallet = userWallet, transactionData = transactionData, fee = fee)

        // Assert
        assertThat(actual).isEqualTo(SendTransactionError.DataError("no wallet").left())
    }

    private suspend fun sendTracked(executorNonce: BigInteger?) = sut.sendTracked(
        userWallet = userWallet,
        transactionData = transactionData,
        fee = fee,
        executorNonce = executorNonce,
        onSigned = { message ->
            events += SIGNED
            signedMessages += message
        },
    )

    private fun provideTestModels() = listOf(
        RequestFailureModel(
            throwable = GaslessServiceException(
                httpCode = 400,
                message = "Bad Request",
                errorCode = "GAS_ESTIMATION_FAILED",
                isRefusedBeforeBroadcast = true,
            ),
            expected = GaslessSendFailure.NotSent(
                cause = SendTransactionError.NetworkError("Bad Request", "400"),
                serviceErrorCode = "GAS_ESTIMATION_FAILED",
            ),
        ),
        RequestFailureModel(
            throwable = GaslessServiceException(httpCode = 400, message = "Bad Request", errorCode = "CONFLICT"),
            expected = GaslessSendFailure.OutcomeUnknown(
                cause = SendTransactionError.NetworkError("Bad Request", "400"),
                serviceErrorCode = "CONFLICT",
            ),
        ),
        RequestFailureModel(
            throwable = GaslessServiceException(httpCode = null, message = "Gasless service request timed out"),
            expected = GaslessSendFailure.OutcomeUnknown(
                SendTransactionError.NetworkError("Gasless service request timed out", null),
            ),
        ),
        RequestFailureModel(
            throwable = IllegalArgumentException("Tx hash must not be blank"),
            expected = GaslessSendFailure.OutcomeUnknown(
                SendTransactionError.DataError("Tx hash must not be blank"),
            ),
        ),
    )

    data class RequestFailureModel(val throwable: Throwable, val expected: GaslessSendFailure)

    private companion object {
        const val USDC_CONTRACT = "0xa0b86991c6218b36c1d19d4a2e9eb0ce3606eb48"
        const val SOURCE_ADDRESS = "0x7f56aab66955bc02cc6b2870d4cddc12b0221c55"
        const val RECIPIENT = "0xfc9013965447f804042a03ae4b98130a8c300a2f"
        const val EXECUTOR = "0x5b38da6a701c568545dcfcb03fcb875f56beddc4"
        const val MODULE = "0x1111111111111111111111111111111111111111"
        const val FEE_RECEIVER = "0x3a1f7e2c9b4d5e6f80912a3b4c5d6e7f8091a2b3"
        const val TX_HASH = "0xhash"
        const val SIGNED = "signed"
        const val REQUESTED = "requested"
        val PRIVATE_KEY = ByteArray(size = 32) { 1 }
        val CHAIN_NONCE: BigInteger = BigInteger.valueOf(41)
        val PINNED_NONCE: BigInteger = BigInteger.valueOf(40)
    }
}