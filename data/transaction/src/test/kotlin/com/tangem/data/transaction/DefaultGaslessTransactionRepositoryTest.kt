package com.tangem.data.transaction

import com.google.common.truth.Truth.assertThat
import com.tangem.data.common.currency.ResponseCryptoCurrenciesFactory
import com.tangem.core.remote.response.ApiResponse
import com.tangem.core.remote.response.ApiResponseError
import com.tangem.core.remote.response.decode
import com.tangem.grow.datasource.gasless.GaslessTxServiceApi
import com.tangem.grow.datasource.gasless.GaslessTxServiceApiV2
import com.tangem.grow.datasource.gasless.SingleDeliveryJsonBody
import com.tangem.grow.datasource.gasless.models.GaslessFeeRecipient
import com.tangem.grow.datasource.gasless.models.GaslessServiceResponse
import com.tangem.grow.datasource.gasless.models.GaslessSignedTransactionResultDTO
import com.tangem.grow.datasource.gasless.models.GaslessBatchTransactionRequest
import com.tangem.grow.datasource.gasless.models.GaslessTransactionRequest
import com.tangem.domain.transaction.models.GaslessBatchTransactionData
import com.tangem.domain.models.network.Network
import com.tangem.domain.transaction.models.GaslessSignedTransactionResult
import com.tangem.domain.transaction.models.GaslessTransactionData
import com.tangem.domain.transaction.error.GaslessServiceException
import com.tangem.test.core.network.createNetworkJsonCodec
import com.tangem.utils.coroutines.TestingCoroutineDispatcherProvider
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.coVerifyOrder
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import okio.Buffer
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import java.math.BigInteger

internal class DefaultGaslessTransactionRepositoryTest {

    private val gaslessTxServiceApi: GaslessTxServiceApi = mockk()
    private val gaslessTxServiceApiV2: GaslessTxServiceApiV2 = mockk()
    private val responseCryptoCurrenciesFactory: ResponseCryptoCurrenciesFactory = mockk()
    private val jsonCodec = createNetworkJsonCodec()
    private val network: Network = mockk {
        every { id } returns Network.ID(value = "ethereum", derivationPath = Network.DerivationPath.None)
    }

    @BeforeEach
    fun resetMocks() {
        clearMocks(gaslessTxServiceApi, gaslessTxServiceApiV2, responseCryptoCurrenciesFactory)
    }

    private fun createRepository() = DefaultGaslessTransactionRepository(
        gaslessTxServiceApi = gaslessTxServiceApi,
        gaslessTxServiceApiV2 = gaslessTxServiceApiV2,
        coroutineDispatcherProvider = TestingCoroutineDispatcherProvider(),
        responseCryptoCurrenciesFactory = responseCryptoCurrenciesFactory,
        jsonCodec = jsonCodec,
    )

    private fun stubFeeRecipientSuccess(address: String) {
        coEvery { gaslessTxServiceApi.getFeeRecipient() } returns ApiResponse.Success(
            data = GaslessServiceResponse(
                result = GaslessFeeRecipient(address = address),
                isSuccess = true,
                timestamp = "2026-06-11T00:00:00.000Z",
            ),
        )
    }

    private fun stubFeeRecipientFailure() {
        coEvery { gaslessTxServiceApi.getFeeRecipient() } returns
            errorResponse(ApiResponseError.NetworkException())
    }

    private fun stubFeeRecipientHttpError(code: ApiResponseError.HttpException.Code) {
        coEvery { gaslessTxServiceApi.getFeeRecipient() } returns errorResponse(
            ApiResponseError.HttpException(code = code, message = null, errorBody = null),
        )
    }

    @Test
    fun `GIVEN backend returns recipient WHEN getGaslessFeeAddresses THEN hardcoded plus backend address`() = runTest {
        // Arrange
        stubFeeRecipientSuccess(BACKEND_ADDRESS)
        val repository = createRepository()

        // Act
        val actual = repository.getGaslessFeeAddresses()

        // Assert
        assertThat(actual).containsExactly(HARDCODED_ADDRESS_1, HARDCODED_ADDRESS_2, TRON_ADDRESS, BACKEND_ADDRESS)
    }

    @Test
    fun `GIVEN backend fails WHEN getGaslessFeeAddresses THEN hardcoded addresses only`() = runTest {
        // Arrange
        stubFeeRecipientFailure()
        val repository = createRepository()

        // Act
        val actual = repository.getGaslessFeeAddresses()

        // Assert
        assertThat(actual).containsExactly(HARDCODED_ADDRESS_1, HARDCODED_ADDRESS_2, TRON_ADDRESS)
    }

    @Test
    fun `GIVEN backend fails then recovers WHEN called twice THEN second call includes backend address`() = runTest {
        // Arrange
        stubFeeRecipientFailure()
        val repository = createRepository()
        val firstResult = repository.getGaslessFeeAddresses()
        stubFeeRecipientSuccess(BACKEND_ADDRESS)

        // Act
        val secondResult = repository.getGaslessFeeAddresses()

        // Assert
        assertThat(firstResult).containsExactly(HARDCODED_ADDRESS_1, HARDCODED_ADDRESS_2, TRON_ADDRESS)
        assertThat(secondResult).containsExactly(HARDCODED_ADDRESS_1, HARDCODED_ADDRESS_2, TRON_ADDRESS, BACKEND_ADDRESS)
    }

    @Test
    fun `GIVEN backend succeeds WHEN called twice THEN fee recipient requested once`() = runTest {
        // Arrange
        stubFeeRecipientSuccess(BACKEND_ADDRESS)
        val repository = createRepository()

        // Act
        repository.getGaslessFeeAddresses()
        repository.getGaslessFeeAddresses()

        // Assert
        coVerify(exactly = 1) { gaslessTxServiceApi.getFeeRecipient() }
    }

    @Test
    fun `GIVEN backend returns 503 WHEN getTokenFeeReceiverAddress THEN throws error with http code`() = runTest {
        // Arrange
        stubFeeRecipientHttpError(ApiResponseError.HttpException.Code.SERVICE_UNAVAILABLE)
        val repository = createRepository()

        // Act
        val actual = runCatching { repository.getTokenFeeReceiverAddress() }.exceptionOrNull()

        // Assert
        assertThat(actual).isInstanceOf(GaslessServiceException::class.java)
        assertThat((actual as GaslessServiceException).httpCode).isEqualTo(503)
    }

    @Test
    fun `GIVEN single delivery WHEN signGaslessTransaction THEN the same request goes as a one-shot body`() = runTest {
        // Arrange
        val request = slot<GaslessTransactionRequest>()
        val body = slot<SingleDeliveryJsonBody>()
        coEvery { gaslessTxServiceApiV2.signGaslessTransaction(capture(request)) } returns signedResponse()
        coEvery { gaslessTxServiceApiV2.signGaslessTransactionOnce(capture(body)) } returns signedResponse()
        val repository = createRepository()
        repository.sign(isSingleDelivery = false)

        // Act
        val actual = repository.sign(isSingleDelivery = true)

        // Assert
        assertThat(actual).isEqualTo(GaslessSignedTransactionResult(txHash = TX_HASH))
        assertThat(body.captured.isOneShot()).isTrue()
        assertThat(body.captured.contentType().toString()).isEqualTo("application/json; charset=UTF-8")
        val sentJson = Buffer().also(body.captured::writeTo).readUtf8()
        assertThat(jsonCodec.decode<GaslessTransactionRequest>(sentJson)).isEqualTo(request.captured)
        coVerifyOrder {
            gaslessTxServiceApiV2.signGaslessTransaction(any())
            gaslessTxServiceApiV2.signGaslessTransactionOnce(any())
        }
        coVerify(exactly = 1) { gaslessTxServiceApiV2.signGaslessTransaction(any()) }
        coVerify(exactly = 1) { gaslessTxServiceApiV2.signGaslessTransactionOnce(any()) }
    }

    @Test
    fun `GIVEN single delivery WHEN signGaslessBatchTransaction THEN the same request goes as a one-shot body`() =
        runTest {
            // Arrange
            val request = slot<GaslessBatchTransactionRequest>()
            val body = slot<SingleDeliveryJsonBody>()
            coEvery { gaslessTxServiceApiV2.signGaslessBatchTransaction(capture(request)) } returns signedResponse()
            coEvery { gaslessTxServiceApiV2.signGaslessBatchTransactionOnce(capture(body)) } returns signedResponse()
            val repository = createRepository()
            repository.signBatch(isSingleDelivery = false)

            // Act
            val actual = repository.signBatch(isSingleDelivery = true)

            // Assert
            assertThat(actual).isEqualTo(GaslessSignedTransactionResult(txHash = TX_HASH))
            assertThat(body.captured.isOneShot()).isTrue()
            val sentJson = Buffer().also(body.captured::writeTo).readUtf8()
            assertThat(jsonCodec.decode<GaslessBatchTransactionRequest>(sentJson)).isEqualTo(request.captured)
            coVerifyOrder {
                gaslessTxServiceApiV2.signGaslessBatchTransaction(any())
                gaslessTxServiceApiV2.signGaslessBatchTransactionOnce(any())
            }
            coVerify(exactly = 1) { gaslessTxServiceApiV2.signGaslessBatchTransaction(any()) }
            coVerify(exactly = 1) { gaslessTxServiceApiV2.signGaslessBatchTransactionOnce(any()) }
        }

    @ParameterizedTest
    @ValueSource(booleans = [true, false])
    fun `GIVEN batch refused before broadcast WHEN signGaslessBatchTransaction THEN error carries its code`(
        isSingleDelivery: Boolean,
    ) = runTest {
        // Arrange
        coEvery { gaslessTxServiceApiV2.signGaslessBatchTransaction(any()) } returns refusal()
        coEvery { gaslessTxServiceApiV2.signGaslessBatchTransactionOnce(any()) } returns refusal()
        val repository = createRepository()

        // Act
        val error = runCatching { repository.signBatch(isSingleDelivery) }.exceptionOrNull()
        val actual = error as? GaslessServiceException

        // Assert
        assertThat(actual?.errorCode).isEqualTo("GAS_ESTIMATION_FAILED")
        assertThat(actual?.isRefusedBeforeBroadcast).isTrue()
    }

    @ParameterizedTest
    @ValueSource(booleans = [true, false])
    fun `GIVEN answer without success WHEN signGaslessTransaction THEN error does not rule a broadcast out`(
        isSingleDelivery: Boolean,
    ) = runTest {
        // Arrange
        coEvery { gaslessTxServiceApiV2.signGaslessTransaction(any()) } returns signedResponse(isSuccess = false)
        coEvery { gaslessTxServiceApiV2.signGaslessTransactionOnce(any()) } returns signedResponse(isSuccess = false)
        val repository = createRepository()

        // Act
        val actual = runCatching { repository.sign(isSingleDelivery) }.exceptionOrNull() as? GaslessServiceException

        // Assert
        assertThat(actual?.isRefusedBeforeBroadcast).isFalse()
        assertThat(actual?.httpCode).isNull()
    }

    @ParameterizedTest
    @ValueSource(booleans = [true, false])
    fun `GIVEN service refuses before broadcast WHEN signGaslessTransaction THEN error carries its code`(
        isSingleDelivery: Boolean,
    ) = runTest {
        // Arrange
        coEvery { gaslessTxServiceApiV2.signGaslessTransaction(any()) } returns refusal()
        coEvery { gaslessTxServiceApiV2.signGaslessTransactionOnce(any()) } returns refusal()
        val repository = createRepository()

        // Act
        val actual = runCatching { repository.sign(isSingleDelivery) }.exceptionOrNull() as? GaslessServiceException

        // Assert
        assertThat(actual?.errorCode).isEqualTo("GAS_ESTIMATION_FAILED")
        assertThat(actual?.isRefusedBeforeBroadcast).isTrue()
        assertThat(actual?.httpCode).isEqualTo(400)
        assertThat(actual?.message).isEqualTo("Bad Request")
    }

    private suspend fun DefaultGaslessTransactionRepository.sign(isSingleDelivery: Boolean) = signGaslessTransaction(
        gaslessTransactionData = GaslessTransactionData(
            transaction = TRANSACTION,
            fee = FEE,
            nonce = BigInteger.valueOf(7),
        ),
        signature = "0xsignature",
        userAddress = "0x0000000000000000000000000000000000000001",
        network = network,
        eip7702Auth = null,
        isSingleDelivery = isSingleDelivery,
    )

    private suspend fun DefaultGaslessTransactionRepository.signBatch(isSingleDelivery: Boolean) =
        signGaslessBatchTransaction(
            gaslessBatchTransactionData = GaslessBatchTransactionData(
                transactions = listOf(TRANSACTION, TRANSACTION.copy(gasLimit = BigInteger("70000"))),
                fee = FEE,
                nonce = BigInteger.valueOf(7),
            ),
            signature = "0xsignature",
            userAddress = "0x0000000000000000000000000000000000000001",
            network = network,
            eip7702Auth = null,
            isSingleDelivery = isSingleDelivery,
        )

    private fun refusal() = errorResponse<GaslessServiceResponse<GaslessSignedTransactionResultDTO>>(
        ApiResponseError.HttpException(
            code = ApiResponseError.HttpException.Code.BAD_REQUEST,
            message = null,
            errorBody = """{"success":false,"error":{"code":"GAS_ESTIMATION_FAILED","message":"reverted"}}""",
        ),
    )

    @Suppress("UNCHECKED_CAST")
    private fun <T : Any> errorResponse(cause: ApiResponseError): ApiResponse<T> =
        ApiResponse.Error(cause = cause) as ApiResponse<T>

    private fun signedResponse(isSuccess: Boolean = true) = ApiResponse.Success(
        data = GaslessServiceResponse(
            result = GaslessSignedTransactionResultDTO(txHash = TX_HASH),
            isSuccess = isSuccess,
            timestamp = "2026-06-11T00:00:00.000Z",
        ),
    )

    private companion object {
        const val TX_HASH = "0xhash"
        val TRANSACTION = GaslessTransactionData.Transaction(
            to = "0x0000000000000000000000000000000000000002",
            value = BigInteger.ZERO,
            gasLimit = BigInteger("60000"),
            data = byteArrayOf(1, 2, 3),
        )
        val FEE = GaslessTransactionData.Fee(
            feeToken = "0x0000000000000000000000000000000000000003",
            maxTokenFee = BigInteger("500000"),
            coinPriceInToken = BigInteger("2000000000"),
            feeTransferGasLimit = BigInteger("60000"),
            baseGas = BigInteger("60000"),
            feeReceiver = "0x1111111111111111111111111111111111111111",
        )
        const val HARDCODED_ADDRESS_1 = "0xFc719364BcCdc92D055d8C3164eF1ab4f5A9182c"
        const val HARDCODED_ADDRESS_2 = "0xAf722F46145fbb106379d506ED3a5B96f110c8E5"
        const val TRON_ADDRESS = "TSWsmaEDgWaE2VsP9tCBGh5GbBRbrdHSuZ"
        const val BACKEND_ADDRESS = "0x1111111111111111111111111111111111111111"
    }
}