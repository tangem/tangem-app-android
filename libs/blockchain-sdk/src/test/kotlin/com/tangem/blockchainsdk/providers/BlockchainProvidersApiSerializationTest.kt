package com.tangem.blockchainsdk.providers

import com.tangem.test.core.network.assertRetrofitApiSerializable
import org.junit.jupiter.api.Test

internal class BlockchainProvidersApiSerializationTest {

    @Test
    fun `GIVEN providers API WHEN look up kotlinx serializers THEN the response has one`() {
        assertRetrofitApiSerializable(BlockchainProvidersApi::class)
    }
}