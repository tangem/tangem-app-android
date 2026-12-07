package com.tangem.grow.datasource.di

import androidx.annotation.VisibleForTesting
import com.tangem.core.remote.ApiSerialization
import com.tangem.core.remote.RetrofitApiSpec
import com.tangem.core.remote.RetrofitFactory
import com.tangem.core.remote.Timeouts
import com.tangem.core.remote.build
import com.tangem.core.remote.config.ApiConfig
import com.tangem.core.remote.config.TangemGatewayApiConfig
import com.tangem.core.remote.featuretoggles.NetworkFeatureToggles
import com.tangem.core.remote.header.CardAuthHeaderProvider
import com.tangem.core.remote.moshi.NetworkMoshiConfigurer
import com.tangem.datasource.utils.AppDataStoreFactory
import com.tangem.datasource.utils.create
import com.tangem.grow.datasource.collectibles.CollectiblesApi
import com.tangem.grow.datasource.collectibles.CollectiblesAuthProvider
import com.tangem.grow.datasource.collectibles.models.response.model.DefaultCollectiblesAuthProvider
import com.tangem.grow.datasource.config.*
import com.tangem.grow.datasource.earnvault.EarnVaultApi
import com.tangem.grow.datasource.ethpool.P2PEthPoolApi
import com.tangem.grow.datasource.express.DefaultExpressAuthProvider
import com.tangem.grow.datasource.express.ExpressAuthProvider
import com.tangem.grow.datasource.express.TangemExpressApi
import com.tangem.grow.datasource.gasless.GaslessTxServiceApi
import com.tangem.grow.datasource.gasless.GaslessTxServiceApiV2
import com.tangem.grow.datasource.gasless.SolanaGaslessApi
import com.tangem.grow.datasource.gasless.TronGaslessApi
import com.tangem.grow.datasource.moonpay.MoonPayApi
import com.tangem.grow.datasource.onramp.OnrampApi
import com.tangem.grow.datasource.polymarket.ObservedPolymarketApi
import com.tangem.grow.datasource.polymarket.PolymarketApi
import com.tangem.grow.datasource.polymarket.PolymarketApiResponseObserver
import com.tangem.grow.datasource.polymarket.bridge.PolymarketBridgeApi
import com.tangem.grow.datasource.polymarket.clob.PolymarketClobApi
import com.tangem.grow.datasource.polymarket.data.PolymarketDataApi
import com.tangem.grow.datasource.polymarket.geo.PolymarketGeoApi
import com.tangem.grow.datasource.polymarket.relayer.PolymarketRelayerApi
import com.tangem.grow.datasource.stakekit.StakeKitApi
import com.tangem.grow.datasource.stakekit.addStakeKitEnumFallbackAdapters
import com.tangem.grow.datasource.yield.YieldIncentivesApi
import com.tangem.grow.datasource.yield.YieldSupplyApi
import com.tangem.grow.datasource.yield.local.DefaultYieldMarketsStore
import com.tangem.grow.datasource.yield.local.YieldMarketsStore
import com.tangem.grow.datasource.yield.models.YieldSupplyMarketTokenDto
import com.tangem.utils.annotations.RemoveWithToggle
import com.tangem.utils.info.AppInfoProvider
import com.tangem.utils.time.CurrentTimeProvider
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoMap
import dagger.multibindings.IntoSet
import dagger.multibindings.StringKey
import javax.inject.Singleton

@Suppress("TooManyFunctions", "LargeClass")
@Module
@InstallIn(SingletonComponent::class)
internal object GrowDatasourceModule {

    private const val TIMEOUT_60_SECONDS = 60L
    private const val TIMEOUT_90_SECONDS = 90L
    private const val TIMEOUT_120_SECONDS = 120L

    private val NetworkFeatureToggles.serialization: ApiSerialization
        get() = if (isKotlinxSerializationEnabled) ApiSerialization.KOTLINX else ApiSerialization.MOSHI

    @Provides
    @Singleton
    fun provideExpressAuthProvider(): ExpressAuthProvider {
        return DefaultExpressAuthProvider()
    }

    @Provides
    @Singleton
    fun provideCollectiblesAuthProvider(): CollectiblesAuthProvider {
        return DefaultCollectiblesAuthProvider()
    }

    @Provides
    @IntoMap
    @StringKey(MoonPay.KEY)
    fun provideMoonPayConfig(): ApiConfig {
        return MoonPay()
    }

    @Provides
    @Singleton
    fun provideMoonPayApi(factory: RetrofitFactory, networkFeatureToggles: NetworkFeatureToggles): MoonPayApi {
        return factory.build(
            RetrofitApiSpec(
                apiConfigId = MoonPay.ID,
                shouldApplyTimeoutAnnotations = false,
                shouldUseSessionAuth = false,
                serialization = networkFeatureToggles.serialization,
            ),
        )
    }

    @Provides
    @IntoMap
    @StringKey(GaslessTxService.KEY)
    fun provideGaslessConfig(
        growEnvironmentConfig: GrowEnvironmentConfig,
        appInfoProvider: AppInfoProvider,
    ): ApiConfig {
        return GaslessTxService(
            growEnvironmentConfig = growEnvironmentConfig,
            appInfoProvider = appInfoProvider,
        )
    }

    @Provides
    @Singleton
    fun provideGaslessTxServiceApi(
        factory: RetrofitFactory,
        networkFeatureToggles: NetworkFeatureToggles,
    ): GaslessTxServiceApi {
        return factory.build(evmGaslessApiSpec().copy(serialization = networkFeatureToggles.serialization))
    }

    @Provides
    @Singleton
    fun provideGaslessTxServiceApiV2(
        factory: RetrofitFactory,
        networkFeatureToggles: NetworkFeatureToggles,
    ): GaslessTxServiceApiV2 {
        return factory.build(evmGaslessApiSpec().copy(serialization = networkFeatureToggles.serialization))
    }

    @Provides
    @Singleton
    fun provideTronGaslessApi(factory: RetrofitFactory, networkFeatureToggles: NetworkFeatureToggles): TronGaslessApi {
        return factory.build(tronGaslessApiSpec().copy(serialization = networkFeatureToggles.serialization))
    }

    @Provides
    @Singleton
    fun provideSolanaGaslessApi(
        factory: RetrofitFactory,
        networkFeatureToggles: NetworkFeatureToggles,
    ): SolanaGaslessApi {
        return factory.build(solanaGaslessApiSpec().copy(serialization = networkFeatureToggles.serialization))
    }

    @VisibleForTesting
    internal fun evmGaslessApiSpec() = gaslessApiSpec(
        shouldApplyTimeoutAnnotations = false,
        timeouts = Timeouts(
            callTimeoutSeconds = TIMEOUT_60_SECONDS,
            connectTimeoutSeconds = TIMEOUT_60_SECONDS,
            readTimeoutSeconds = TIMEOUT_60_SECONDS,
            writeTimeoutSeconds = TIMEOUT_60_SECONDS,
        ),
    )

    @VisibleForTesting
    internal fun tronGaslessApiSpec() = gaslessApiSpec(
        shouldApplyTimeoutAnnotations = true,
        timeouts = Timeouts(
            callTimeoutSeconds = TIMEOUT_120_SECONDS,
            connectTimeoutSeconds = TIMEOUT_60_SECONDS,
            readTimeoutSeconds = TIMEOUT_60_SECONDS,
            writeTimeoutSeconds = TIMEOUT_60_SECONDS,
        ),
    )

    @VisibleForTesting
    internal fun solanaGaslessApiSpec() = gaslessApiSpec(shouldApplyTimeoutAnnotations = true)

    /**
     * Session auth is on for every gasless client, but it only acts on APIs annotated with
     * [com.tangem.lib.auth.api.RequiresSessionAuth]; the rest keep the static Bearer from [GaslessTxService].
     * Moving a network to DPoP is therefore just annotating its API interface.
     */
    private fun gaslessApiSpec(shouldApplyTimeoutAnnotations: Boolean, timeouts: Timeouts? = null) = RetrofitApiSpec(
        apiConfigId = GaslessTxService.ID,
        shouldApplyTimeoutAnnotations = shouldApplyTimeoutAnnotations,
        shouldUseSessionAuth = true,
        timeouts = timeouts,
    )

    @Provides
    @IntoMap
    @StringKey(Express.KEY)
    fun provideExpressConfig(expressAuthProvider: ExpressAuthProvider, appInfoProvider: AppInfoProvider): ApiConfig {
        return Express(expressAuthProvider = expressAuthProvider, appInfoProvider = appInfoProvider)
    }

    @Provides
    @Singleton
    fun provideExpressApi(factory: RetrofitFactory, networkFeatureToggles: NetworkFeatureToggles): TangemExpressApi {
        return factory.build(expressApiSpec().copy(serialization = networkFeatureToggles.serialization))
    }

    @Provides
    @Singleton
    fun provideOnrampApi(factory: RetrofitFactory, networkFeatureToggles: NetworkFeatureToggles): OnrampApi {
        return factory.build(expressApiSpec().copy(serialization = networkFeatureToggles.serialization))
    }

    private fun expressApiSpec() = RetrofitApiSpec(
        apiConfigId = Express.ID,
        shouldApplyTimeoutAnnotations = false,
        shouldUseSessionAuth = true,
    )

    @Provides
    @IntoMap
    @StringKey(StakeKit.KEY)
    fun provideStakeKitConfig(growEnvironmentConfig: GrowEnvironmentConfig): ApiConfig {
        return StakeKit(growEnvironmentConfig)
    }

    @Provides
    @Singleton
    fun provideStakeKitApi(factory: RetrofitFactory, networkFeatureToggles: NetworkFeatureToggles): StakeKitApi {
        return factory.build(
            RetrofitApiSpec(
                apiConfigId = StakeKit.ID,
                shouldApplyTimeoutAnnotations = false,
                shouldUseSessionAuth = false,
                timeouts = Timeouts(
                    callTimeoutSeconds = TIMEOUT_60_SECONDS,
                    connectTimeoutSeconds = TIMEOUT_60_SECONDS,
                    readTimeoutSeconds = TIMEOUT_60_SECONDS,
                    writeTimeoutSeconds = TIMEOUT_60_SECONDS,
                ),
                serialization = networkFeatureToggles.serialization,
            ),
        )
    }

    @RemoveWithToggle("AND_20241_KOTLINX_NETWORK_ENABLED")
    @Provides
    @IntoSet
    fun provideStakeKitEnumFallbackConfigurer(): NetworkMoshiConfigurer {
        return NetworkMoshiConfigurer { it.addStakeKitEnumFallbackAdapters() }
    }

    @Provides
    @IntoMap
    @StringKey(YieldSupply.KEY)
    fun provideYieldSupplyConfig(
        growEnvironmentConfig: GrowEnvironmentConfig,
        cardAuthHeaderProvider: CardAuthHeaderProvider,
        appInfoProvider: AppInfoProvider,
    ): ApiConfig {
        return YieldSupply(
            growEnvironmentConfig = growEnvironmentConfig,
            cardAuthHeader = cardAuthHeaderProvider,
            appInfoProvider = appInfoProvider,
        )
    }

    @Provides
    @Singleton
    fun provideYieldSupplyApi(factory: RetrofitFactory, networkFeatureToggles: NetworkFeatureToggles): YieldSupplyApi {
        return factory.build(
            RetrofitApiSpec(
                apiConfigId = YieldSupply.ID,
                shouldApplyTimeoutAnnotations = true,
                shouldUseSessionAuth = false,
                serialization = networkFeatureToggles.serialization,
            ),
        )
    }

    @Provides
    @Singleton
    fun provideYieldIncentivesApi(
        factory: RetrofitFactory,
        networkFeatureToggles: NetworkFeatureToggles,
    ): YieldIncentivesApi {
        return factory.build(
            RetrofitApiSpec(
                apiConfigId = YieldSupply.ID,
                shouldApplyTimeoutAnnotations = true,
                shouldUseSessionAuth = false,
                serialization = networkFeatureToggles.serialization,
            ),
        )
    }

    @Provides
    @Singleton
    fun provideEarnVaultApi(factory: RetrofitFactory): EarnVaultApi {
        return factory.build(
            RetrofitApiSpec(
                apiConfigId = YieldSupply.ID,
                shouldApplyTimeoutAnnotations = true,
                shouldUseSessionAuth = false,
                serialization = ApiSerialization.KOTLINX,
            ),
        )
    }

    @Provides
    @Singleton
    fun provideYieldMarketsStore(dataStoreFactory: AppDataStoreFactory): YieldMarketsStore {
        return DefaultYieldMarketsStore(
            persistenceStore = dataStoreFactory.create(
                defaultValue = emptyList<YieldSupplyMarketTokenDto>(),
                fileName = "yield_markets_cache",
            ),
        )
    }

    @Provides
    @IntoMap
    @StringKey(P2PEthPool.KEY)
    fun provideP2PEthPoolConfig(growEnvironmentConfig: GrowEnvironmentConfig): ApiConfig {
        return P2PEthPool(growEnvironmentConfig)
    }

    @Provides
    @Singleton
    fun provideP2PEthPoolApi(factory: RetrofitFactory, networkFeatureToggles: NetworkFeatureToggles): P2PEthPoolApi {
        return factory.build(
            RetrofitApiSpec(
                apiConfigId = P2PEthPool.ID,
                shouldApplyTimeoutAnnotations = false,
                shouldUseSessionAuth = false,
                timeouts = Timeouts(
                    callTimeoutSeconds = TIMEOUT_90_SECONDS,
                    connectTimeoutSeconds = TIMEOUT_90_SECONDS,
                    readTimeoutSeconds = TIMEOUT_90_SECONDS,
                    writeTimeoutSeconds = TIMEOUT_90_SECONDS,
                ),
                serialization = networkFeatureToggles.serialization,
            ),
        )
    }

    @Provides
    @IntoMap
    @StringKey(PolymarketWeb.KEY)
    fun providePolymarketWebConfig(): ApiConfig {
        return PolymarketWeb()
    }

    @Provides
    @IntoMap
    @StringKey(PolymarketData.KEY)
    fun providePolymarketDataConfig(): ApiConfig {
        return PolymarketData()
    }

    @Provides
    @IntoMap
    @StringKey(PolymarketRelayer.KEY)
    fun providePolymarketRelayerConfig(): ApiConfig {
        return PolymarketRelayer()
    }

    @Provides
    @IntoMap
    @StringKey(PolymarketClob.KEY)
    fun providePolymarketClobConfig(): ApiConfig {
        return PolymarketClob()
    }

    @Provides
    @IntoMap
    @StringKey(PolymarketBridge.KEY)
    fun providePolymarketBridgeConfig(): ApiConfig {
        return PolymarketBridge()
    }

    @Provides
    @Singleton
    fun providePolymarketBridgeApi(
        factory: RetrofitFactory,
        networkFeatureToggles: NetworkFeatureToggles,
    ): PolymarketBridgeApi {
        return factory.build(
            RetrofitApiSpec(
                apiConfigId = PolymarketBridge.ID,
                shouldApplyTimeoutAnnotations = false,
                shouldUseSessionAuth = false,
                serialization = networkFeatureToggles.serialization,
            ),
        )
    }

    @Provides
    @Singleton
    fun providePolymarketApi(
        factory: RetrofitFactory,
        networkFeatureToggles: NetworkFeatureToggles,
        responseObserver: PolymarketApiResponseObserver,
        deviceClock: CurrentTimeProvider,
    ): PolymarketApi {
        // Polymarket BFF Discovery lives on the main Tangem gateway — reuse the TangemTech config.
        val api: PolymarketApi = factory.build(
            RetrofitApiSpec(
                apiConfigId = TangemGatewayApiConfig.TANGEM_TECH_ID,
                shouldApplyTimeoutAnnotations = false,
                shouldUseSessionAuth = true,
                serialization = networkFeatureToggles.serialization,
            ),
        )
        return ObservedPolymarketApi(delegate = api, observer = responseObserver, deviceClock = deviceClock)
    }

    @Provides
    @Singleton
    fun providePolymarketGeoApi(factory: RetrofitFactory): PolymarketGeoApi {
        return factory.build(
            RetrofitApiSpec(
                apiConfigId = PolymarketWeb.ID,
                shouldApplyTimeoutAnnotations = false,
                shouldUseSessionAuth = false,
                serialization = ApiSerialization.KOTLINX,
            ),
        )
    }

    @Provides
    @Singleton
    fun providePolymarketDataApi(
        factory: RetrofitFactory,
        networkFeatureToggles: NetworkFeatureToggles,
    ): PolymarketDataApi {
        return factory.build(
            RetrofitApiSpec(
                apiConfigId = PolymarketData.ID,
                shouldApplyTimeoutAnnotations = false,
                shouldUseSessionAuth = false,
                serialization = networkFeatureToggles.serialization,
            ),
        )
    }

    @Provides
    @Singleton
    fun providePolymarketRelayerApi(
        factory: RetrofitFactory,
        networkFeatureToggles: NetworkFeatureToggles,
    ): PolymarketRelayerApi {
        return factory.build(
            RetrofitApiSpec(
                apiConfigId = PolymarketRelayer.ID,
                shouldApplyTimeoutAnnotations = false,
                shouldUseSessionAuth = false,
                serialization = networkFeatureToggles.serialization,
            ),
        )
    }

    @Provides
    @Singleton
    fun providePolymarketClobApi(
        factory: RetrofitFactory,
        networkFeatureToggles: NetworkFeatureToggles,
    ): PolymarketClobApi {
        return factory.build(
            RetrofitApiSpec(
                apiConfigId = PolymarketClob.ID,
                shouldApplyTimeoutAnnotations = false,
                shouldUseSessionAuth = false,
                shouldSaveLogs = false,
                serialization = networkFeatureToggles.serialization,
            ),
        )
    }

    @Provides
    @IntoMap
    @StringKey(Collectibles.KEY)
    fun provideCollectiblesConfig(
        collectiblesAuthProvider: CollectiblesAuthProvider,
        appInfoProvider: AppInfoProvider,
    ): ApiConfig {
        return Collectibles(
            collectiblesAuthProvider = collectiblesAuthProvider,
            appInfoProvider = appInfoProvider,
        )
    }

    @Provides
    @Singleton
    fun provideCollectiblesApi(factory: RetrofitFactory): CollectiblesApi {
        return factory.build(
            RetrofitApiSpec(
                apiConfigId = Collectibles.ID,
                shouldApplyTimeoutAnnotations = true,
                shouldUseSessionAuth = true,
                serialization = ApiSerialization.KOTLINX,
            ),
        )
    }
}