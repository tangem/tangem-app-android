package com.tangem.data.express

import androidx.datastore.preferences.core.emptyPreferences
import com.google.common.truth.Truth.assertThat
import com.squareup.moshi.Moshi
import com.tangem.core.remote.response.ApiResponse
import com.tangem.core.remote.response.ApiResponseError
import com.tangem.core.remote.response.ApiResponseError.HttpException
import com.tangem.data.express.converter.ExpressErrorConverter
import com.tangem.data.express.error.DefaultExpressErrorResolver
import com.tangem.data.express.models.PendingExchangeSentDTO
import com.tangem.datasource.local.preferences.AppPreferencesStore
import com.tangem.datasource.local.preferences.utils.getObjectListSync
import com.tangem.datasource.local.preferences.utils.storeObjectList
import com.tangem.domain.common.wallets.UserWalletsListRepository
import com.tangem.domain.express.ExpressFeatureToggles
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.grow.datasource.express.ExpressUtils
import com.tangem.grow.datasource.express.TangemExpressApi
import com.tangem.grow.datasource.express.models.request.ExchangeSentRequestBody
import com.tangem.grow.datasource.express.models.response.ExchangeSentResponseBody
import com.tangem.grow.datasource.express.models.response.ExpressErrorResponse
import com.tangem.grow.datasource.preferences.GrowPreferencesKeys
import com.tangem.test.core.ProvideTestModels
import com.tangem.test.core.TestAppCoroutineScope
import com.tangem.test.core.datastore.MockStateDataStore
import com.tangem.test.core.datastore.createAppPreferencesStore
import com.tangem.test.core.datastore.legacyDataStoreMoshi
import com.tangem.utils.coroutines.TestingCoroutineDispatcherProvider
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class DefaultExpressExchangeSentRepositoryTest {

    private val tangemExpressApi: TangemExpressApi = mockk()
    private val expressUtils: ExpressUtils = mockk()
    private val userWalletsListRepository: UserWalletsListRepository = mockk()
    private val expressFeatureToggles: ExpressFeatureToggles = mockk()
    private val growPreferencesKeys = GrowPreferencesKeys()
    private val dispatchers = TestingCoroutineDispatcherProvider()
    private val expressErrorResolver = DefaultExpressErrorResolver(
        ExpressErrorConverter(legacyDataStoreMoshi.adapter(ExpressErrorResponse::class.java)),
    )

    private val userWallet: UserWallet = mockk {
        every { walletId } returns UserWalletId(WALLET_ID)
    }

    private lateinit var appPreferencesStore: AppPreferencesStore

    @BeforeEach
    fun setUp() {
        clearMocks(tangemExpressApi, expressUtils, userWalletsListRepository, expressFeatureToggles)
        coEvery { expressUtils.getRefCode(any()) } returns null
        every { expressUtils.getBatchId(any()) } returns null
        every { expressFeatureToggles.isExchangeSentResendEnabled } returns true
        coEvery { userWalletsListRepository.userWalletsSync() } returns listOf(userWallet)

        // The store holds the pending reports, so every test starts from an empty one
        appPreferencesStore = createAppPreferencesStore(
            moshi = Moshi.Builder().build(),
            dispatchers = dispatchers,
            preferencesDataStore = MockStateDataStore(default = emptyPreferences()),
        )
    }

    @Test
    fun `GIVEN request in flight WHEN send THEN report is stored before the call`() = runTest {
        // Arrange
        val repository = createRepository()
        var storedDuringCall: List<PendingExchangeSentDTO>? = null
        coEvery { tangemExpressApi.exchangeSent(any(), any(), any(), any()) } coAnswers {
            storedDuringCall = storedReports()
            accepted()
        }

        // Act
        repository.sendReport()

        // Assert
        assertThat(storedDuringCall).containsExactly(pendingReport)
    }

    @Test
    fun `GIVEN express accepts WHEN send THEN report is removed`() = runTest {
        // Arrange
        val repository = createRepository()
        coEvery { tangemExpressApi.exchangeSent(any(), any(), any(), any()) } returns accepted()

        // Act
        repository.sendReport()

        // Assert
        assertThat(storedReports()).isEmpty()
        coVerify(exactly = 1) {
            tangemExpressApi.exchangeSent(userWalletId = WALLET_ID, refCode = null, batchId = null, body = request)
        }
    }

    @Test
    fun `GIVEN card ref code and batch id WHEN send THEN exchange-sent carries both headers`() = runTest {
        // Arrange
        val repository = createRepository()
        coEvery { expressUtils.getRefCode(userWallet) } returns "ref"
        every { expressUtils.getBatchId(userWallet) } returns "AF990015"
        coEvery { tangemExpressApi.exchangeSent(any(), any(), any(), any()) } returns accepted()

        // Act
        repository.sendReport()

        // Assert
        coVerify(exactly = 1) {
            tangemExpressApi.exchangeSent(userWalletId = WALLET_ID, refCode = "ref", batchId = "AF990015", body = request)
        }
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN express fails WHEN send THEN throws and keeps the report unless express refused it`(
        model: FailureModel,
    ) = runTest {
        // Arrange
        val repository = createRepository()
        coEvery { tangemExpressApi.exchangeSent(any(), any(), any(), any()) } returns failed(model.error)

        // Act
        val actual = runCatching { repository.sendReport() }.exceptionOrNull()

        // Assert
        assertThat(actual).isEqualTo(model.error)
        val expected = if (model.isKept) listOf(pendingReport) else emptyList()
        assertThat(storedReports()).isEqualTo(expected)
    }

    @Test
    fun `GIVEN first attempt fails WHEN 5 seconds pass THEN report is retried and removed once accepted`() = runTest {
        // Arrange
        val repository = createRepository()
        coEvery { tangemExpressApi.exchangeSent(any(), any(), any(), any()) } returnsMany listOf(
            failed(httpException(HttpException.Code.BAD_REQUEST, errorBody = "{}")),
            accepted(),
        )

        // Act
        runCatching { repository.sendReport() }
        advanceTimeBy(RETRY_5_S)
        runCurrent()

        // Assert
        assertThat(storedReports()).isEmpty()
        coVerify(exactly = 2) { tangemExpressApi.exchangeSent(any(), any(), any(), any()) }
    }

    @Test
    fun `GIVEN retries at 5 and 30 seconds fail WHEN 120 seconds more pass THEN third retry is accepted`() = runTest {
        // Arrange
        val repository = createRepository()
        val networkError = failed(ApiResponseError.NetworkException())
        coEvery { tangemExpressApi.exchangeSent(any(), any(), any(), any()) } returnsMany listOf(
            networkError,
            networkError,
            networkError,
            accepted(),
        )

        // Act
        runCatching { repository.sendReport() }
        advanceTimeBy(RETRY_5_S)
        runCurrent()
        advanceTimeBy(RETRY_30_S)
        runCurrent()
        advanceTimeBy(RETRY_120_S)
        runCurrent()

        // Assert
        assertThat(storedReports()).isEmpty()
        coVerify(exactly = 4) { tangemExpressApi.exchangeSent(any(), any(), any(), any()) }
    }

    @Test
    fun `GIVEN every retry fails WHEN all retries pass THEN report stays stored and no fifth call is made`() = runTest {
        // Arrange
        val repository = createRepository()
        coEvery { tangemExpressApi.exchangeSent(any(), any(), any(), any()) } returns failed(
            ApiResponseError.NetworkException(),
        )

        // Act
        runCatching { repository.sendReport() }
        advanceTimeBy(RETRY_5_S + RETRY_30_S + RETRY_120_S + RETRY_120_S)
        runCurrent()

        // Assert
        assertThat(storedReports()).containsExactly(pendingReport)
        coVerify(exactly = 4) { tangemExpressApi.exchangeSent(any(), any(), any(), any()) }
    }

    @Test
    fun `GIVEN express refuses on a retry WHEN retries run THEN report is removed and retries stop`() = runTest {
        // Arrange
        val repository = createRepository()
        coEvery { tangemExpressApi.exchangeSent(any(), any(), any(), any()) } returnsMany listOf(
            failed(ApiResponseError.TimeoutException()),
            failed(httpException(HttpException.Code.BAD_REQUEST, errorBody = EXPRESS_ERROR_BODY)),
        )

        // Act
        runCatching { repository.sendReport() }
        advanceTimeBy(RETRY_5_S + RETRY_30_S + RETRY_120_S)
        runCurrent()

        // Assert
        assertThat(storedReports()).isEmpty()
        coVerify(exactly = 2) { tangemExpressApi.exchangeSent(any(), any(), any(), any()) }
    }

    @Test
    fun `GIVEN report delivered by sendPending WHEN retry time comes THEN no retry call is made`() = runTest {
        // Arrange
        val repository = createRepository()
        coEvery { tangemExpressApi.exchangeSent(any(), any(), any(), any()) } returnsMany listOf(
            failed(ApiResponseError.NetworkException()),
            accepted(),
        )
        runCatching { repository.sendReport() }

        // Act
        repository.sendPending()
        advanceTimeBy(RETRY_5_S + RETRY_30_S + RETRY_120_S)
        runCurrent()

        // Assert
        assertThat(storedReports()).isEmpty()
        coVerify(exactly = 2) { tangemExpressApi.exchangeSent(any(), any(), any(), any()) }
    }

    @Test
    fun `GIVEN stored report and network error WHEN sendPending THEN report is kept and not retried`() = runTest {
        // Arrange
        val repository = createRepository()
        storeReport()
        coEvery { tangemExpressApi.exchangeSent(any(), any(), any(), any()) } returns failed(
            ApiResponseError.NetworkException(),
        )

        // Act
        repository.sendPending()
        advanceTimeBy(RETRY_5_S + RETRY_30_S + RETRY_120_S)
        runCurrent()

        // Assert
        assertThat(storedReports()).containsExactly(pendingReport)
        coVerify(exactly = 1) { tangemExpressApi.exchangeSent(any(), any(), any(), any()) }
    }

    @Test
    fun `GIVEN stored report and express accepts WHEN sendPending THEN report is sent and removed`() = runTest {
        // Arrange
        val repository = createRepository()
        storeReport()
        coEvery { tangemExpressApi.exchangeSent(any(), any(), any(), any()) } returns accepted()

        // Act
        repository.sendPending()

        // Assert
        assertThat(storedReports()).isEmpty()
        coVerify(exactly = 1) {
            tangemExpressApi.exchangeSent(userWalletId = WALLET_ID, refCode = null, batchId = null, body = request)
        }
    }

    @Test
    fun `GIVEN stored report of removed wallet WHEN sendPending THEN report is dropped without a call`() = runTest {
        // Arrange
        val repository = createRepository()
        storeReport()
        coEvery { userWalletsListRepository.userWalletsSync() } returns emptyList()

        // Act
        repository.sendPending()

        // Assert
        assertThat(storedReports()).isEmpty()
        coVerify(exactly = 0) { tangemExpressApi.exchangeSent(any(), any(), any(), any()) }
    }

    @Test
    fun `GIVEN toggle off and network error WHEN send THEN throws, stores nothing and does not retry`() = runTest {
        // Arrange
        val repository = createRepository()
        every { expressFeatureToggles.isExchangeSentResendEnabled } returns false
        val error = ApiResponseError.NetworkException()
        coEvery { tangemExpressApi.exchangeSent(any(), any(), any(), any()) } returns failed(error)

        // Act
        val actual = runCatching { repository.sendReport() }.exceptionOrNull()
        advanceTimeBy(RETRY_5_S + RETRY_30_S + RETRY_120_S)
        runCurrent()

        // Assert
        assertThat(actual).isEqualTo(error)
        assertThat(storedReports()).isEmpty()
        coVerify(exactly = 1) { tangemExpressApi.exchangeSent(any(), any(), any(), any()) }
    }

    @Test
    fun `GIVEN toggle off and stored report WHEN sendPending THEN nothing is sent`() = runTest {
        // Arrange
        val repository = createRepository()
        storeReport()
        every { expressFeatureToggles.isExchangeSentResendEnabled } returns false

        // Act
        repository.sendPending()

        // Assert
        coVerify(exactly = 0) { tangemExpressApi.exchangeSent(any(), any(), any(), any()) }
        assertThat(storedReports()).containsExactly(pendingReport)
    }

    private suspend fun storeReport() {
        appPreferencesStore.storeObjectList(key = growPreferencesKeys.pendingExchangeSentKey, value = listOf(pendingReport))
    }

    private fun TestScope.createRepository() = DefaultExpressExchangeSentRepository(
        tangemExpressApi = tangemExpressApi,
        expressUtils = expressUtils,
        userWalletsListRepository = userWalletsListRepository,
        appPreferencesStore = appPreferencesStore,
        growPreferencesKeys = growPreferencesKeys,
        expressFeatureToggles = expressFeatureToggles,
        expressErrorResolver = expressErrorResolver,
        appScope = TestAppCoroutineScope(backgroundScope.coroutineContext),
        dispatchers = dispatchers,
    )

    private suspend fun DefaultExpressExchangeSentRepository.sendReport() {
        send(
            userWallet = userWallet,
            txId = request.txId,
            fromNetwork = request.fromNetwork,
            fromAddress = request.fromAddress,
            payInAddress = request.payinAddress,
            txHash = request.txHash,
            payInExtraId = request.payinExtraId,
        )
    }

    private suspend fun storedReports(): List<PendingExchangeSentDTO> =
        appPreferencesStore.getObjectListSync(key = growPreferencesKeys.pendingExchangeSentKey)

    @Suppress("UNCHECKED_CAST")
    private fun failed(error: ApiResponseError): ApiResponse<ExchangeSentResponseBody> =
        ApiResponse.Error(error) as ApiResponse<ExchangeSentResponseBody>

    private fun accepted(): ApiResponse<ExchangeSentResponseBody> =
        ApiResponse.Success(ExchangeSentResponseBody(id = request.txId, status = "exchange-tx-sent"))

    private fun provideTestModels() = listOf(
        FailureModel(error = ApiResponseError.NetworkException(), isKept = true),
        FailureModel(error = ApiResponseError.TimeoutException(), isKept = true),
        FailureModel(error = ApiResponseError.UnknownException(IllegalStateException()), isKept = true),
        FailureModel(error = httpException(HttpException.Code.BAD_REQUEST, errorBody = "{}"), isKept = true),
        FailureModel(error = httpException(HttpException.Code.BAD_REQUEST, errorBody = null), isKept = true),
        FailureModel(error = httpException(HttpException.Code.INTERNAL_SERVER_ERROR, errorBody = "{}"), isKept = true),
        FailureModel(error = httpException(HttpException.Code.UNAUTHORIZED, errorBody = null), isKept = true),
        FailureModel(
            error = httpException(HttpException.Code.BAD_REQUEST, errorBody = EXPRESS_ERROR_BODY),
            isKept = false,
        ),
        FailureModel(
            error = httpException(
                HttpException.Code.INTERNAL_SERVER_ERROR,
                errorBody = """{"error":{"code":2200,"description":"Internal error"}}""",
            ),
            isKept = true,
        ),
    )

    private fun httpException(code: HttpException.Code, errorBody: String?) =
        HttpException(code = code, message = null, errorBody = errorBody)

    data class FailureModel(val error: ApiResponseError, val isKept: Boolean)

    private companion object {
        const val WALLET_ID = "00ff"
        const val EXPRESS_ERROR_BODY = """{"error":{"code":2010,"description":"Bad request"}}"""

        const val RETRY_5_S = 5_001L
        const val RETRY_30_S = 30_000L
        const val RETRY_120_S = 120_000L

        val request = ExchangeSentRequestBody(
            txId = "express-tx-1",
            fromNetwork = "ethereum",
            fromAddress = "0xFrom",
            payinAddress = "0xPayIn",
            payinExtraId = null,
            txHash = "0xHash",
        )
        val pendingReport = PendingExchangeSentDTO(userWalletId = WALLET_ID, request = request)
    }
}