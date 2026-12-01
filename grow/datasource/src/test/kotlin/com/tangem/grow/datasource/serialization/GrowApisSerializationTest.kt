package com.tangem.grow.datasource.serialization

import com.tangem.grow.datasource.ethpool.P2PEthPoolApi
import com.tangem.grow.datasource.express.TangemExpressApi
import com.tangem.grow.datasource.gasless.GaslessTxServiceApi
import com.tangem.grow.datasource.gasless.GaslessTxServiceApiV2
import com.tangem.grow.datasource.gasless.SolanaGaslessApi
import com.tangem.grow.datasource.gasless.TronGaslessApi
import com.tangem.grow.datasource.moonpay.MoonPayApi
import com.tangem.grow.datasource.onramp.OnrampApi
import com.tangem.grow.datasource.polymarket.PolymarketApi
import com.tangem.grow.datasource.polymarket.bridge.PolymarketBridgeApi
import com.tangem.grow.datasource.polymarket.clob.PolymarketClobApi
import com.tangem.grow.datasource.polymarket.data.PolymarketDataApi
import com.tangem.grow.datasource.polymarket.relayer.PolymarketRelayerApi
import com.tangem.grow.datasource.stakekit.StakeKitApi
import com.tangem.grow.datasource.yield.YieldIncentivesApi
import com.tangem.grow.datasource.yield.YieldSupplyApi
import com.tangem.test.core.ProvideTestModels
import com.tangem.test.core.network.assertRetrofitApiSerializable
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import kotlin.reflect.KClass

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class GrowApisSerializationTest {

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN Grow API WHEN look up kotlinx serializers THEN every body and response has one`(api: KClass<*>) {
        assertRetrofitApiSerializable(api)
    }

    private fun provideTestModels(): List<KClass<*>> = listOf(
        MoonPayApi::class,
        GaslessTxServiceApi::class,
        GaslessTxServiceApiV2::class,
        TronGaslessApi::class,
        SolanaGaslessApi::class,
        TangemExpressApi::class,
        OnrampApi::class,
        StakeKitApi::class,
        YieldSupplyApi::class,
        YieldIncentivesApi::class,
        P2PEthPoolApi::class,
        PolymarketApi::class,
        PolymarketBridgeApi::class,
        PolymarketDataApi::class,
        PolymarketRelayerApi::class,
        PolymarketClobApi::class,
    )
}