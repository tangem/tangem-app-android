package com.tangem.data.staking

import androidx.datastore.preferences.core.emptyPreferences
import com.google.common.truth.Truth.assertThat
import com.tangem.core.remote.response.ApiResponse
import com.tangem.core.remote.response.ApiResponseError
import com.tangem.core.remote.response.ApiResponseError.HttpException.Code
import com.tangem.data.staking.StakeKitRepositoryFixtures.apiError
import com.tangem.datasource.local.preferences.utils.getObjectListSync
import com.tangem.domain.staking.model.UnsubmittedTransactionMetadata
import com.tangem.grow.datasource.preferences.GrowPreferencesKeys
import com.tangem.grow.datasource.stakekit.StakeKitApi
import com.tangem.grow.datasource.stakekit.models.request.SubmitTransactionHashRequestBody
import com.tangem.test.core.ProvideTestModels
import com.tangem.test.core.datastore.MockStateDataStore
import com.tangem.test.core.datastore.createAppPreferencesStore
import com.tangem.utils.coroutines.TestingCoroutineDispatcherProvider
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.coVerifyOrder
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

internal class DefaultStakeKitTransactionHashRepositoryTest {

    private val dispatchers = TestingCoroutineDispatcherProvider()
    private val stakeKitApi: StakeKitApi = mockk()
    private val keys = GrowPreferencesKeys()
    private val prefs = createAppPreferencesStore(
        dispatchers = dispatchers,
        preferencesDataStore = MockStateDataStore(emptyPreferences()),
    )

    private val repository = DefaultStakeKitTransactionHashRepository(
        stakeKitApi = stakeKitApi,
        appPreferencesStore = prefs,
        growPreferencesKeys = keys,
        dispatchers = dispatchers,
    )

    private suspend fun seed(vararg items: UnsubmittedTransactionMetadata) {
        prefs.editData { it.setObjectList(keys.unsubmittedTransactionsKey, items.toList()) }
    }

    private suspend fun stored(): List<UnsubmittedTransactionMetadata> =
        prefs.getObjectListSync(keys.unsubmittedTransactionsKey)

    private fun bodyOf(hash: String) = SubmitTransactionHashRequestBody(hash = hash)

    @Test
    fun `GIVEN hash WHEN submitHash THEN api called with hash body`() = runTest {
        // Arrange
        coEvery { stakeKitApi.submitTransactionHash(any(), any()) } returns ApiResponse.Success(Unit)

        // Act
        repository.submitHash("tx-a", "0xa")

        // Assert
        coVerify { stakeKitApi.submitTransactionHash("tx-a", bodyOf("0xa")) }
    }

    @Test
    fun `GIVEN api error WHEN submitHash THEN error cause thrown`() = runTest {
        // Arrange
        val cause = ApiResponseError.NetworkException()
        coEvery { stakeKitApi.submitTransactionHash(any(), any()) } returns apiError(cause)

        // Act
        val actual = runCatching { repository.submitHash("tx-a", "0xa") }.exceptionOrNull()

        // Assert
        assertThat(actual).isSameInstanceAs(cause)
    }

    @Test
    fun `GIVEN empty prefs WHEN storeUnsubmittedHash twice THEN both kept in order`() = runTest {
        // Act
        repository.storeUnsubmittedHash(A)
        repository.storeUnsubmittedHash(B)

        // Assert
        assertThat(stored()).containsExactly(A, B).inOrder()
    }

    @Test
    fun `GIVEN no saved hashes WHEN sendUnsubmittedHashes THEN api not called`() = runTest {
        // Act
        repository.sendUnsubmittedHashes()

        // Assert
        coVerify(exactly = 0) { stakeKitApi.submitTransactionHash(any(), any()) }
    }

    @Test
    fun `GIVEN saved hashes and api success WHEN sendUnsubmittedHashes THEN all submitted and removed`() = runTest {
        // Arrange
        seed(A, B)
        coEvery { stakeKitApi.submitTransactionHash(any(), any()) } returns ApiResponse.Success(Unit)

        // Act
        repository.sendUnsubmittedHashes()

        // Assert
        assertThat(stored()).isEmpty()
        coVerifyOrder {
            stakeKitApi.submitTransactionHash("tx-a", bodyOf("0xa"))
            stakeKitApi.submitTransactionHash("tx-b", bodyOf("0xb"))
        }
    }

    @Test
    fun `GIVEN first submit throws WHEN sendUnsubmittedHashes THEN failed hash kept and next removed`() = runTest {
        // Arrange
        seed(A, B)
        coEvery { stakeKitApi.submitTransactionHash("tx-a", any()) } throws IllegalStateException("boom")
        coEvery { stakeKitApi.submitTransactionHash("tx-b", any()) } returns ApiResponse.Success(Unit)

        // Act
        repository.sendUnsubmittedHashes()

        // Assert
        assertThat(stored()).containsExactly(A)
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class ApiErrorOnRetry {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN saved hashes and first submit fails WHEN sendUnsubmittedHashes THEN failed hash removed only on not found`(
            model: ApiErrorModel,
        ) = runTest {
            // Arrange
            seed(A, B)
            coEvery { stakeKitApi.submitTransactionHash("tx-a", any()) } returns apiError(model.cause)
            coEvery { stakeKitApi.submitTransactionHash("tx-b", any()) } returns ApiResponse.Success(Unit)

            // Act
            repository.sendUnsubmittedHashes()

            // Assert
            assertThat(stored()).isEqualTo(model.expectedStored)
        }

        private fun provideTestModels() = listOf(
            ApiErrorModel(cause = ApiResponseError.NetworkException(), expectedStored = listOf(A)),
            ApiErrorModel(cause = ApiResponseError.TimeoutException(), expectedStored = listOf(A)),
            ApiErrorModel(
                cause = ApiResponseError.UnknownException(IllegalStateException("boom")),
                expectedStored = listOf(A),
            ),
            ApiErrorModel(cause = httpError(Code.INTERNAL_SERVER_ERROR), expectedStored = listOf(A)),
            ApiErrorModel(cause = httpError(Code.SERVICE_UNAVAILABLE), expectedStored = listOf(A)),
            ApiErrorModel(cause = httpError(Code.UNAUTHORIZED), expectedStored = listOf(A)),
            ApiErrorModel(cause = httpError(Code.FORBIDDEN), expectedStored = listOf(A)),
            ApiErrorModel(cause = httpError(Code.REQUEST_TIMEOUT), expectedStored = listOf(A)),
            ApiErrorModel(cause = httpError(Code.TOO_MANY_REQUESTS), expectedStored = listOf(A)),
            ApiErrorModel(cause = httpError(Code.BAD_REQUEST), expectedStored = listOf(A)),
            ApiErrorModel(cause = httpError(Code.NOT_FOUND), expectedStored = emptyList()),
            ApiErrorModel(cause = httpError(Code.CONFLICT), expectedStored = listOf(A)),
            ApiErrorModel(cause = httpError(Code.UNPROCESSABLE_ENTITY), expectedStored = listOf(A)),
        )

        private fun httpError(code: Code) =
            ApiResponseError.HttpException(code = code, message = null, errorBody = null)
    }

    data class ApiErrorModel(
        val cause: ApiResponseError,
        val expectedStored: List<UnsubmittedTransactionMetadata>,
    ) {
        override fun toString(): String = when (cause) {
            is ApiResponseError.HttpException -> "HTTP ${cause.code.numericCode}"
            else -> cause::class.simpleName.orEmpty()
        }
    }

    @Nested
    inner class RetryRoundTrip {

        @Test
        fun `GIVEN retry fails with network error WHEN sendUnsubmittedHashes called again with success THEN hash removed after second retry`() =
            runTest {
                // Arrange
                repository.storeUnsubmittedHash(A)
                coEvery { stakeKitApi.submitTransactionHash(any(), any()) } returns
                    apiError(ApiResponseError.NetworkException()) andThen ApiResponse.Success(Unit)

                // Act
                repository.sendUnsubmittedHashes()
                val afterFirstRetry = stored()
                repository.sendUnsubmittedHashes()

                // Assert
                assertThat(afterFirstRetry).containsExactly(A)
                assertThat(stored()).isEmpty()
            }

        @Test
        fun `GIVEN retry throws WHEN sendUnsubmittedHashes called again with success THEN hash submitted on second retry and removed`() =
            runTest {
                // Arrange
                repository.storeUnsubmittedHash(A)
                coEvery { stakeKitApi.submitTransactionHash(any(), any()) } throws
                    IllegalStateException("boom") andThen ApiResponse.Success(Unit)

                // Act
                repository.sendUnsubmittedHashes()
                val afterFirstRetry = stored()
                repository.sendUnsubmittedHashes()

                // Assert
                assertThat(afterFirstRetry).containsExactly(A)
                assertThat(stored()).isEmpty()
                coVerify(exactly = 2) { stakeKitApi.submitTransactionHash("tx-a", any()) }
            }

        @Test
        fun `GIVEN two entries with same transaction id WHEN sendUnsubmittedHashes succeeds THEN both submitted and both removed`() =
            runTest {
                // Arrange
                repository.storeUnsubmittedHash(A)
                val duplicate = UnsubmittedTransactionMetadata(transactionHash = "0xa2", transactionId = "tx-a")
                repository.storeUnsubmittedHash(duplicate)
                coEvery { stakeKitApi.submitTransactionHash(any(), any()) } returns ApiResponse.Success(Unit)

                // Act
                repository.sendUnsubmittedHashes()

                // Assert
                coVerify(exactly = 2) { stakeKitApi.submitTransactionHash("tx-a", any()) }
                assertThat(stored()).isEmpty()
            }
    }

    private companion object {

        val A = UnsubmittedTransactionMetadata(transactionHash = "0xa", transactionId = "tx-a")
        val B = UnsubmittedTransactionMetadata(transactionHash = "0xb", transactionId = "tx-b")
    }
}