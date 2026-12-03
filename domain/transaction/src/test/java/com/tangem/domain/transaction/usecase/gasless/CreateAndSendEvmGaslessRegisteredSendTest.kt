package com.tangem.domain.transaction.usecase.gasless

import arrow.core.Either
import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.blockchain.blockchains.ethereum.EthereumTransactionExtras
import com.tangem.blockchain.common.Amount
import com.tangem.blockchain.common.Blockchain
import com.tangem.blockchain.common.Token
import com.tangem.blockchain.common.TransactionData
import com.tangem.blockchain.common.smartcontract.CompiledSmartContractCallData
import com.tangem.blockchain.common.transaction.Fee
import com.tangem.blockchain.common.transaction.TransactionFee
import com.tangem.common.extensions.hexToBytes
import com.tangem.domain.transaction.error.GaslessSendFailure
import com.tangem.domain.transaction.error.GaslessServiceException
import com.tangem.domain.transaction.error.SendTransactionError
import com.tangem.domain.transaction.models.Eip7702Authorization
import com.tangem.domain.transaction.models.GaslessBatchTransactionData
import com.tangem.domain.transaction.models.GaslessFeePlan
import com.tangem.domain.transaction.models.GaslessPayload
import com.tangem.domain.transaction.models.GaslessProtocolData
import com.tangem.domain.transaction.models.GaslessSignedPayload
import com.tangem.domain.transaction.models.GaslessSignedTransactionResult
import com.tangem.domain.transaction.models.GaslessTransactionData
import com.tangem.domain.transaction.models.TransactionFeeExtended
import io.mockk.coEvery
import io.mockk.coVerify
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.yield
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.math.BigDecimal
import java.math.BigInteger
import kotlin.coroutines.cancellation.CancellationException

internal class CreateAndSendEvmGaslessRegisteredSendTest : EvmGaslessSendTestBase() {

    private val tokenFee = Fee.Ethereum.TokenCurrency(
        amount = Amount(
            token = Token(symbol = "USDC", contractAddress = USDC_CONTRACT, decimals = 6),
            value = BigDecimal("0.5"),
        ),
        gasLimit = BigInteger("300000"),
        coinPriceInToken = BigInteger("2000000000"),
        feeTransferGasLimit = BigInteger("60000"),
        baseGas = BigInteger("21000"),
    )

    private val events = mutableListOf<String>()
    private val registered = mutableListOf<GaslessSignedPayload>()
    private val requestedTransactions = mutableListOf<GaslessTransactionData>()
    private val requestedBatches = mutableListOf<GaslessBatchTransactionData>()
    private val requestedSignatures = mutableListOf<String>()
    private val requestedAuthorizations = mutableListOf<Eip7702Authorization>()
    private val requestedDeliveries = mutableListOf<Boolean>()

    @BeforeEach
    fun resetRegistered() {
        events.clear()
        registered.clear()
        requestedTransactions.clear()
        requestedBatches.clear()
        requestedSignatures.clear()
        requestedAuthorizations.clear()
        requestedDeliveries.clear()
        coEvery {
            gaslessTransactionRepository.signGaslessTransaction(
                gaslessTransactionData = capture(requestedTransactions),
                signature = capture(requestedSignatures),
                userAddress = SOURCE_ADDRESS,
                network = usdc.network,
                eip7702Auth = capture(requestedAuthorizations),
                isSingleDelivery = capture(requestedDeliveries),
            )
        } coAnswers {
            events += REQUESTED
            GaslessSignedTransactionResult(txHash = TX_HASH)
        }
        coEvery {
            gaslessTransactionRepository.signGaslessBatchTransaction(
                gaslessBatchTransactionData = capture(requestedBatches),
                signature = capture(requestedSignatures),
                userAddress = SOURCE_ADDRESS,
                network = usdc.network,
                eip7702Auth = capture(requestedAuthorizations),
                isSingleDelivery = capture(requestedDeliveries),
            )
        } coAnswers {
            events += REQUESTED
            GaslessSignedTransactionResult(txHash = TX_HASH)
        }
    }

    @Test
    fun `GIVEN one call WHEN sendRegistered THEN the request sent once is the payload registered before it`() =
        runTest {
            // Arrange
            val calls = listOf(call(REDEEM_DATA))

            // Act
            val actual = sendRegistered(calls)

            // Assert
            assertThat(actual).isEqualTo(TX_HASH.right())
            assertThat(events).containsExactly(REGISTERED, REQUESTED).inOrder()
            assertThat(registered).containsExactly(
                signedPayload(GaslessPayload.Single(requestedTransactions.single())),
            )
            assertThat(requestedTransactions.single().nonce).isEqualTo(CHAIN_NONCE)
            assertThat(requestedDeliveries).containsExactly(true)
            coVerify(exactly = 1) { pendingTransactionHandler.addPendingGaslessTransaction(any(), TX_HASH) }
        }

    @Test
    fun `GIVEN two calls WHEN sendRegistered THEN the batch registered is the one sent, calls in order`() = runTest {
        // Arrange
        val calls = listOf(call(APPROVE_DATA), call(REDEEM_DATA))

        // Act
        val actual = sendRegistered(calls)

        // Assert
        assertThat(actual).isEqualTo(TX_HASH.right())
        assertThat(events).containsExactly(REGISTERED, REQUESTED).inOrder()
        assertThat(registered).containsExactly(signedPayload(GaslessPayload.Batch(requestedBatches.single())))
        assertThat(requestedBatches.single().transactions.map { it.gasLimit })
            .containsExactly(BigInteger("70000"), BigInteger("230000"))
            .inOrder()
        assertThat(requestedDeliveries).containsExactly(true)
    }

    @Test
    fun `GIVEN registration refused WHEN sendRegistered THEN not sent and nothing requested`() = runTest {
        // Arrange
        val calls = listOf(call(REDEEM_DATA))

        // Act
        val actual = sendRegistered(calls, isRegistered = false)

        // Assert
        val expected = GaslessSendFailure.NotSent(
            SendTransactionError.DataError("Signed gasless payload is not registered"),
        )
        assertThat(actual).isEqualTo(expected.left())
        assertThat(events).containsExactly(REGISTERED)
    }

    @Test
    fun `GIVEN registration throws WHEN sendRegistered THEN not sent and nothing requested`() = runTest {
        // Arrange
        val register: suspend (GaslessSignedPayload) -> Boolean = { error("backend is down") }

        // Act
        val actual = sut.sendRegistered(
            userWallet = userWallet,
            transactionDataList = listOf(call(REDEEM_DATA)),
            fee = feeFor(callCount = 1),
            register = register,
        )

        // Assert
        val expected = GaslessSendFailure.NotSent(SendTransactionError.DataError("backend is down"))
        assertThat(actual).isEqualTo(expected.left())
        assertThat(events).isEmpty()
    }

    @Test
    fun `GIVEN registration times out WHEN sendRegistered THEN not sent and nothing requested`() = runTest {
        // Arrange
        val register: suspend (GaslessSignedPayload) -> Boolean = { throw CancellationException("timed out") }

        // Act
        val actual = sut.sendRegistered(
            userWallet = userWallet,
            transactionDataList = listOf(call(REDEEM_DATA)),
            fee = feeFor(callCount = 1),
            register = register,
        )

        // Assert
        val expected = GaslessSendFailure.NotSent(SendTransactionError.DataError("timed out"))
        assertThat(actual).isEqualTo(expected.left())
        assertThat(events).isEmpty()
    }

    @Test
    fun `GIVEN caller cancelled while registering WHEN sendRegistered THEN the registered batch is still sent`() =
        runTest {
            // Arrange
            lateinit var sending: Job
            var actual: Either<GaslessSendFailure, String>? = null

            // Act
            sending = launch {
                actual = sut.sendRegistered(
                    userWallet = userWallet,
                    transactionDataList = listOf(call(REDEEM_DATA)),
                    fee = feeFor(callCount = 1),
                ) {
                    sending.cancel()
                    yield()
                    true
                }
            }
            sending.join()

            // Assert
            assertThat(actual).isEqualTo(TX_HASH.right())
            assertThat(requestedDeliveries).containsExactly(true)
            coVerify(exactly = 1) { pendingTransactionHandler.addPendingGaslessTransaction(any(), TX_HASH) }
        }

    @Test
    fun `GIVEN service refuses before broadcast WHEN sendRegistered THEN not sent with the service code`() =
        runTest {
            // Arrange
            coEvery {
                gaslessTransactionRepository.signGaslessTransaction(any(), any(), any(), any(), any(), any())
            } throws GaslessServiceException(
                httpCode = 400,
                message = "Bad Request",
                errorCode = "GAS_ESTIMATION_FAILED",
                isRefusedBeforeBroadcast = true,
            )

            // Act
            val actual = sendRegistered(listOf(call(REDEEM_DATA)))

            // Assert
            val expected = GaslessSendFailure.NotSent(
                cause = SendTransactionError.NetworkError("Bad Request", "400"),
                serviceErrorCode = "GAS_ESTIMATION_FAILED",
            )
            assertThat(actual).isEqualTo(expected.left())
        }

    @Test
    fun `GIVEN service gives no answer WHEN sendRegistered THEN outcome unknown`() = runTest {
        // Arrange
        coEvery {
            gaslessTransactionRepository.signGaslessTransaction(any(), any(), any(), any(), any(), any())
        } throws GaslessServiceException(httpCode = null, message = "Gasless service request timed out")

        // Act
        val actual = sendRegistered(listOf(call(REDEEM_DATA)))

        // Assert
        val expected = GaslessSendFailure.OutcomeUnknown(
            SendTransactionError.NetworkError("Gasless service request timed out", null),
        )
        assertThat(actual).isEqualTo(expected.left())
    }

    private suspend fun sendRegistered(calls: List<TransactionData.Uncompiled>, isRegistered: Boolean = true) =
        sut.sendRegistered(userWallet = userWallet, transactionDataList = calls, fee = feeFor(calls.size)) { payload ->
            events += REGISTERED
            registered += payload
            isRegistered
        }

    private fun signedPayload(payload: GaslessPayload) = GaslessSignedPayload(
        payload = payload,
        signature = requestedSignatures.single(),
        userAddress = SOURCE_ADDRESS,
        chainId = 1,
        eip7702Auth = requestedAuthorizations.single(),
    )

    private fun feeFor(callCount: Int) = TransactionFeeExtended(
        transactionFee = TransactionFee.Single(normal = tokenFee),
        feeTokenId = usdc.id,
        gaslessFeePlan = GaslessFeePlan.TokenPay(feeToken = usdc, fee = tokenFee),
        callGasLimits = listOf(BigInteger("70000"), BigInteger("230000")).takeLast(callCount),
        gaslessProtocolData = GaslessProtocolData.Evm,
    )

    private fun call(data: String) = TransactionData.Uncompiled(
        amount = Amount(value = BigDecimal.ZERO, blockchain = Blockchain.Ethereum),
        fee = null,
        sourceAddress = SOURCE_ADDRESS,
        destinationAddress = VAULT,
        extras = EthereumTransactionExtras(callData = CompiledSmartContractCallData(data.hexToBytes())),
    )

    private companion object {
        const val VAULT = "0xfc9013965447f804042a03ae4b98130a8c300a2f"
        const val APPROVE_DATA = "095ea7b3"
        const val REDEEM_DATA = "ba087652"
        const val REGISTERED = "registered"
        const val REQUESTED = "requested"
    }
}