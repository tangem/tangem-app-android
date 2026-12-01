package com.tangem.data.polymarket

import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.core.remote.response.ApiResponse
import com.tangem.core.remote.response.ApiResponseError
import com.tangem.grow.datasource.polymarket.PolymarketApi
import com.tangem.grow.datasource.polymarket.models.PolymarketConfigurationResponse
import com.tangem.test.core.createTestingCoroutineDispatcherProvider
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test

internal class PolymarketConfigurationSourceTest {

    private val api: PolymarketApi = mockk()

    @Test
    fun `GIVEN configuration served WHEN asked twice THEN network is hit once and both fields are cached`() = runTest {
        // Arrange
        val source = PolymarketConfigurationSource(api, createTestingCoroutineDispatcherProvider())
        coEvery { api.getConfiguration(WALLET_ID) } returns ApiResponse.Success(
            PolymarketConfigurationResponse(builderCode = BUILDER_CODE, chainlinkApiKey = CHAINLINK_KEY),
        )

        // Act
        val first = source.get(WALLET_ID)
        val second = source.get(WALLET_ID)

        // Assert
        val expected = PolymarketConfiguration(builderCode = BUILDER_CODE, chainlinkApiKey = CHAINLINK_KEY).right()
        assertThat(first).isEqualTo(expected)
        assertThat(second).isEqualTo(expected)
        coVerify(exactly = 1) { api.getConfiguration(WALLET_ID) }
    }

    @Test
    fun `GIVEN blank chainlinkApiKey WHEN loaded THEN it is normalized to null`() = runTest {
        // Arrange
        val source = PolymarketConfigurationSource(api, createTestingCoroutineDispatcherProvider())
        coEvery { api.getConfiguration(WALLET_ID) } returns ApiResponse.Success(
            PolymarketConfigurationResponse(builderCode = BUILDER_CODE, chainlinkApiKey = "   "),
        )

        // Act
        val actual = source.get(WALLET_ID)

        // Assert
        assertThat(actual).isEqualTo(
            PolymarketConfiguration(builderCode = BUILDER_CODE, chainlinkApiKey = null).right(),
        )
    }

    @Test
    fun `GIVEN configuration call fails WHEN asked again THEN failure is not cached and retried`() = runTest {
        // Arrange
        val source = PolymarketConfigurationSource(api, createTestingCoroutineDispatcherProvider())
        coEvery { api.getConfiguration(WALLET_ID) } returnsMany listOf(
            networkError(),
            ApiResponse.Success(
                PolymarketConfigurationResponse(builderCode = BUILDER_CODE, chainlinkApiKey = CHAINLINK_KEY),
            ),
        )

        // Act
        val first = source.get(WALLET_ID)
        val second = source.get(WALLET_ID)

        // Assert
        assertThat(first.isLeft()).isTrue()
        assertThat(second).isEqualTo(
            PolymarketConfiguration(builderCode = BUILDER_CODE, chainlinkApiKey = CHAINLINK_KEY).right(),
        )
        coVerify(exactly = 2) { api.getConfiguration(WALLET_ID) }
    }

    @Test
    fun `GIVEN concurrent cold reads WHEN configuration is fetched THEN only one network call runs`() = runTest {
        // Arrange
        val source = PolymarketConfigurationSource(api, createTestingCoroutineDispatcherProvider())
        val gate = CompletableDeferred<ApiResponse<PolymarketConfigurationResponse>>()
        coEvery { api.getConfiguration(WALLET_ID) } coAnswers { gate.await() }

        // Act
        val first = async { source.get(WALLET_ID) }
        val second = async { source.get(WALLET_ID) }
        gate.complete(
            ApiResponse.Success(
                PolymarketConfigurationResponse(builderCode = BUILDER_CODE, chainlinkApiKey = CHAINLINK_KEY),
            ),
        )

        // Assert
        val expected = PolymarketConfiguration(builderCode = BUILDER_CODE, chainlinkApiKey = CHAINLINK_KEY).right()
        assertThat(first.await()).isEqualTo(expected)
        assertThat(second.await()).isEqualTo(expected)
        coVerify(exactly = 1) { api.getConfiguration(WALLET_ID) }
    }

    @Test
    fun `GIVEN cached configuration WHEN refreshed THEN a new response replaces the cached value`() = runTest {
        // Arrange
        val source = PolymarketConfigurationSource(api, createTestingCoroutineDispatcherProvider())
        coEvery { api.getConfiguration(WALLET_ID) } returnsMany listOf(
            ApiResponse.Success(PolymarketConfigurationResponse(builderCode = BUILDER_CODE, chainlinkApiKey = null)),
            ApiResponse.Success(
                PolymarketConfigurationResponse(builderCode = BUILDER_CODE, chainlinkApiKey = CHAINLINK_KEY),
            ),
        )
        source.get(WALLET_ID)

        // Act
        val refreshed = source.refresh(WALLET_ID)
        val cached = source.get(WALLET_ID)

        // Assert
        val expected = PolymarketConfiguration(builderCode = BUILDER_CODE, chainlinkApiKey = CHAINLINK_KEY).right()
        assertThat(refreshed).isEqualTo(expected)
        assertThat(cached).isEqualTo(expected)
        coVerify(exactly = 2) { api.getConfiguration(WALLET_ID) }
    }

    @Test
    fun `GIVEN cached configuration WHEN refresh fails THEN cache is cleared so the next read retries`() = runTest {
        // Arrange
        val source = PolymarketConfigurationSource(api, createTestingCoroutineDispatcherProvider())
        coEvery { api.getConfiguration(WALLET_ID) } returnsMany listOf(
            ApiResponse.Success(PolymarketConfigurationResponse(builderCode = BUILDER_CODE, chainlinkApiKey = "old")),
            networkError(),
            ApiResponse.Success(
                PolymarketConfigurationResponse(builderCode = BUILDER_CODE, chainlinkApiKey = CHAINLINK_KEY),
            ),
        )
        source.get(WALLET_ID)

        // Act
        val failedRefresh = source.refresh(WALLET_ID)
        val retried = source.get(WALLET_ID)

        // Assert
        assertThat(failedRefresh.isLeft()).isTrue()
        assertThat(retried).isEqualTo(
            PolymarketConfiguration(builderCode = BUILDER_CODE, chainlinkApiKey = CHAINLINK_KEY).right(),
        )
        coVerify(exactly = 3) { api.getConfiguration(WALLET_ID) }
    }

    @Suppress("UNCHECKED_CAST")
    private fun networkError(): ApiResponse<PolymarketConfigurationResponse> =
        ApiResponse.Error(ApiResponseError.NetworkException()) as ApiResponse<PolymarketConfigurationResponse>

    private companion object {
        const val WALLET_ID = "wallet-id"
        const val BUILDER_CODE = "0x01"
        const val CHAINLINK_KEY = "chainlink-key"
    }
}