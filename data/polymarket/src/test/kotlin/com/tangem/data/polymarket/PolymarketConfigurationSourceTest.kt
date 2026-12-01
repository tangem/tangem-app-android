package com.tangem.data.polymarket

import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.core.remote.response.ApiResponse
import com.tangem.core.remote.response.ApiResponseError
import com.tangem.domain.core.error.DataError
import com.tangem.grow.datasource.polymarket.PolymarketApi
import com.tangem.grow.datasource.polymarket.models.PolymarketConfigurationResponse
import com.tangem.test.core.ProvideTestModels
import com.tangem.test.core.createTestingCoroutineDispatcherProvider
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class PolymarketConfigurationSourceTest {

    private val api: PolymarketApi = mockk()

    @BeforeEach
    fun resetMocks() {
        clearMocks(api)
    }

    @Test
    fun `GIVEN configuration served WHEN asked twice THEN network is hit once and key state is updated`() = runTest {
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
        assertThat(source.chainlinkApiKey.value).isEqualTo(CHAINLINK_KEY)
        coVerify(exactly = 1) { api.getConfiguration(WALLET_ID) }
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN raw chainlinkApiKey WHEN loaded THEN it is trimmed and validated against PolyBolt format`(
        model: ChainlinkKeyModel,
    ) = runTest {
        // Arrange
        val source = PolymarketConfigurationSource(api, createTestingCoroutineDispatcherProvider())
        coEvery { api.getConfiguration(WALLET_ID) } returns ApiResponse.Success(
            PolymarketConfigurationResponse(builderCode = BUILDER_CODE, chainlinkApiKey = model.raw),
        )

        // Act
        val actual = source.get(WALLET_ID)

        // Assert
        assertThat(actual).isEqualTo(
            PolymarketConfiguration(builderCode = BUILDER_CODE, chainlinkApiKey = model.expected).right(),
        )
        assertThat(source.chainlinkApiKey.value).isEqualTo(model.expected)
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
        val keyAfterFailure = source.chainlinkApiKey.value
        val second = source.get(WALLET_ID)

        // Assert
        assertThat(first.leftOrNull()).isInstanceOf(DataError.NetworkError.NoInternetConnection::class.java)
        assertThat(keyAfterFailure).isNull()
        assertThat(second).isEqualTo(
            PolymarketConfiguration(builderCode = BUILDER_CODE, chainlinkApiKey = CHAINLINK_KEY).right(),
        )
        assertThat(source.chainlinkApiKey.value).isEqualTo(CHAINLINK_KEY)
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
    fun `GIVEN configuration with a Chainlink key WHEN converted to string THEN the key value is not exposed`() {
        // Arrange
        val config = PolymarketConfiguration(builderCode = BUILDER_CODE, chainlinkApiKey = CHAINLINK_KEY)

        // Act
        val rendered = config.toString()

        // Assert
        assertThat(rendered).doesNotContain(CHAINLINK_KEY)
        assertThat(rendered).contains("hasChainlinkApiKey=true")
    }

    @Suppress("UNCHECKED_CAST")
    private fun networkError(): ApiResponse<PolymarketConfigurationResponse> =
        ApiResponse.Error(ApiResponseError.NetworkException()) as ApiResponse<PolymarketConfigurationResponse>

    data class ChainlinkKeyModel(val raw: String?, val expected: String?)

    private fun provideTestModels() = listOf(
        ChainlinkKeyModel(raw = null, expected = null),
        ChainlinkKeyModel(raw = "", expected = null),
        ChainlinkKeyModel(raw = "   ", expected = null),
        ChainlinkKeyModel(raw = "  $CHAINLINK_KEY\n", expected = CHAINLINK_KEY),
        ChainlinkKeyModel(raw = "bad\nkey", expected = null),
        ChainlinkKeyModel(raw = "не-ascii", expected = null),
        ChainlinkKeyModel(raw = "a".repeat(512), expected = "a".repeat(512)),
        ChainlinkKeyModel(raw = "a".repeat(513), expected = null),
    )

    private companion object {
        const val WALLET_ID = "wallet-id"
        const val BUILDER_CODE = "0x01"
        const val CHAINLINK_KEY = "chainlink-key"
    }
}