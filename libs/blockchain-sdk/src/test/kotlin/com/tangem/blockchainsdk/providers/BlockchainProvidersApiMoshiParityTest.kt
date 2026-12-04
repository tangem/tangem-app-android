@file:RemoveWithToggle("AND_20241_KOTLINX_NETWORK_ENABLED")

package com.tangem.blockchainsdk.providers

import com.google.common.truth.Truth.assertThat
import com.tangem.blockchainsdk.BlockchainProvidersResponse
import com.tangem.blockchainsdk.di.BlockchainSDKFactoryModule
import com.tangem.blockchainsdk.providers.models.ProviderModel
import com.tangem.test.core.network.assertDecodesLikeMoshi
import com.tangem.test.core.network.assertFailsToDecodeLikeMoshi
import com.tangem.test.core.network.assertWireNamesLikeMoshi
import com.tangem.test.core.network.legacyNetworkMoshi
import com.tangem.utils.annotations.RemoveWithToggle
import org.junit.jupiter.api.Test

internal class BlockchainProvidersApiMoshiParityTest {

    private val moshi = legacyNetworkMoshi(BlockchainSDKFactoryModule.provideBlockchainSdkMoshiConfigurer())

    @Test
    fun `GIVEN providers API WHEN compare property names THEN kotlinx uses the Moshi ones`() {
        assertWireNamesLikeMoshi(BlockchainProvidersApi::class)
    }

    @Test
    fun `GIVEN public and private providers WHEN decode THEN kotlinx reads them as Moshi does`() {
        assertDecodesLikeMoshi<BlockchainProvidersResponse>(
            payload = """
                {"ethereum":[{"type":"private","name":"nownodes"},{"type":"public","url":"https://rpc.example.com"}],
                "solana":[{"type":"public","url":"https://solana.example.com"}],"bitcoin":[]}
            """.trimIndent(),
            moshi = moshi,
        )
    }

    @Test
    fun `GIVEN provider type unknown to the app WHEN decode THEN kotlinx reads it as unsupported as Moshi does`() {
        // Act
        val actual = assertDecodesLikeMoshi<BlockchainProvidersResponse>(
            payload = """{"ethereum":[{"type":"grpc","host":"node"},{"type":"public","url":"https://rpc"}]}""",
            moshi = moshi,
        )

        // Assert
        assertThat(actual).isEqualTo(
            mapOf("ethereum" to listOf(ProviderModel.UnsupportedType, ProviderModel.Public(url = "https://rpc"))),
        )
    }

    @Test
    fun `GIVEN provider without a type WHEN decode THEN kotlinx fails as Moshi does`() {
        assertFailsToDecodeLikeMoshi<BlockchainProvidersResponse>(
            payload = """{"ethereum":[{"url":"https://rpc"}]}""",
            moshi = moshi,
        )
    }
}