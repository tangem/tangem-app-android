package com.tangem.data.jointaccount.gas

import com.google.common.truth.Truth.assertThat
import com.tangem.core.remote.config.ApiEnvironment
import com.tangem.core.remote.config.ApiEnvironmentConfig
import com.tangem.core.remote.config.TangemGatewayApiConfig
import com.tangem.core.remote.config.managers.ApiConfigsManager
import com.tangem.core.remote.response.ApiResponse
import com.tangem.core.remote.response.ApiResponseError
import com.tangem.store.datasource.jointaccount.JointAccountApi
import com.tangem.store.datasource.jointaccount.models.JointFeeRecipientDto
import com.tangem.utils.coroutines.TestingCoroutineDispatcherProvider
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

internal class DefaultJointRefundReceiverProviderTest {

    private val jointAccountApi: JointAccountApi = mockk()
    private val apiConfigsManager: ApiConfigsManager = mockk()

    private val provider = DefaultJointRefundReceiverProvider(
        jointAccountApi = jointAccountApi,
        apiConfigsManager = apiConfigsManager,
        dispatchers = TestingCoroutineDispatcherProvider(),
    )

    @BeforeEach
    fun resetMocks() = runTest {
        clearMocks(jointAccountApi, apiConfigsManager)
        provider.invalidate()
        setEnvironment(ApiEnvironment.PROD)
        coEvery { jointAccountApi.getFeeRecipient() } returns answer(TREASURY)
    }

    @Test
    fun `GIVEN the address read once WHEN refundReceiver again THEN the backend is not asked twice`() = runTest {
        // Act
        val first = provider.refundReceiver()
        val second = provider.refundReceiver()

        // Assert
        assertThat(listOf(first, second)).containsExactly(TREASURY, TREASURY)
        coVerify(exactly = 1) { jointAccountApi.getFeeRecipient() }
    }

    @Test
    fun `GIVEN the address invalidated WHEN refundReceiver THEN the one the backend names now`() = runTest {
        // Arrange
        provider.refundReceiver()
        coEvery { jointAccountApi.getFeeRecipient() } returns answer(NEW_TREASURY)

        // Act
        provider.invalidate()
        val actual = provider.refundReceiver()

        // Assert
        assertThat(actual).isEqualTo(NEW_TREASURY)
    }

    @Test
    fun `GIVEN another environment WHEN refundReceiver THEN its own treasury is read`() = runTest {
        // Arrange
        provider.refundReceiver()
        setEnvironment(ApiEnvironment.DEV)
        coEvery { jointAccountApi.getFeeRecipient() } returns answer(NEW_TREASURY)

        // Act
        val actual = provider.refundReceiver()

        // Assert
        assertThat(actual).isEqualTo(NEW_TREASURY)
    }

    @Test
    fun `GIVEN the backend fails and nothing remembered WHEN refundReceiver THEN it throws and asks again later`() =
        runTest {
            // Arrange
            val cause = ApiResponseError.NetworkException()
            @Suppress("UNCHECKED_CAST")
            coEvery { jointAccountApi.getFeeRecipient() } returnsMany listOf(
                ApiResponse.Error(cause = cause) as ApiResponse<JointFeeRecipientDto>,
                answer(TREASURY),
            )

            // Act
            val failure = runCatching { provider.refundReceiver() }.exceptionOrNull()
            val actual = provider.refundReceiver()

            // Assert
            assertThat(failure).isEqualTo(cause)
            assertThat(actual).isEqualTo(TREASURY)
        }

    private fun setEnvironment(environment: ApiEnvironment) {
        every { apiConfigsManager.getEnvironmentConfig(TangemGatewayApiConfig.TANGEM_TECH_ID) } returns
            ApiEnvironmentConfig(environment = environment, baseUrl = "https://api.tangem.org/")
    }

    private fun answer(address: String): ApiResponse<JointFeeRecipientDto> {
        return ApiResponse.Success(JointFeeRecipientDto(feeRecipientAddress = address))
    }

    private companion object {
        const val TREASURY = "0x15c3b7e41cf1cdadb1af22a43eb3e9168e432a2d"
        const val NEW_TREASURY = "0x5f2c435df8d00d0cf842a52dd166b1dcd69734c2"
    }
}