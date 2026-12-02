package com.tangem.store.datasource.di

import com.tangem.core.remote.ApiSerialization
import com.tangem.core.remote.RetrofitApiSpec
import com.tangem.core.remote.RetrofitFactory
import com.tangem.core.remote.Timeouts
import com.tangem.core.remote.build
import com.tangem.core.remote.config.ApiConfig
import com.tangem.core.remote.config.TangemGatewayApiConfig
import com.tangem.core.remote.featuretoggles.NetworkFeatureToggles
import com.tangem.core.remote.header.CardAuthHeaderProvider
import com.tangem.core.remote.header.TangemApiKeyHeaderProvider
import com.tangem.core.remote.moshi.NetworkMoshiConfigurer
import com.tangem.datasource.api.tangemTech.TangemTechApi
import com.tangem.store.datasource.addressbook.AddressBookApi
import com.tangem.store.datasource.blockaid.BlockAidApi
import com.tangem.store.datasource.config.BlockAid
import com.tangem.store.datasource.config.News
import com.tangem.store.datasource.config.TangemTech
import com.tangem.store.datasource.config.StoreEnvironmentConfig
import com.tangem.store.datasource.config.SurveySparrow
import com.tangem.store.datasource.jointaccount.JointAccountApi
import com.tangem.store.datasource.markets.TangemTechMarketsApi
import com.tangem.store.datasource.markets.addCoinIndicatorsEnumFallbackAdapters
import com.tangem.store.datasource.news.NewsApi
import com.tangem.store.datasource.surveysparrow.SurveySparrowApi
import com.tangem.utils.annotations.RemoveWithToggle
import com.tangem.utils.info.AppInfoProvider
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoMap
import dagger.multibindings.IntoSet
import dagger.multibindings.StringKey
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
internal object StoreDatasourceModule {

    private const val TIMEOUT_60_SECONDS = 60L

    private val NetworkFeatureToggles.serialization: ApiSerialization
        get() = if (isKotlinxSerializationEnabled) ApiSerialization.KOTLINX else ApiSerialization.MOSHI

    @Provides
    @IntoMap
    @StringKey(TangemGatewayApiConfig.TANGEM_TECH_KEY)
    fun provideTangemTechConfig(
        apiKeyHeaderProvider: TangemApiKeyHeaderProvider,
        cardAuthHeaderProvider: CardAuthHeaderProvider,
        appInfoProvider: AppInfoProvider,
    ): ApiConfig {
        return TangemTech(
            apiKeyHeader = apiKeyHeaderProvider,
            cardAuthHeader = cardAuthHeaderProvider,
            appInfoProvider = appInfoProvider,
        )
    }

    @Provides
    @Singleton
    fun provideTangemTechApi(factory: RetrofitFactory, networkFeatureToggles: NetworkFeatureToggles): TangemTechApi {
        return factory.build(
            RetrofitApiSpec(
                apiConfigId = TangemGatewayApiConfig.TANGEM_TECH_ID,
                shouldApplyTimeoutAnnotations = false,
                shouldUseSessionAuth = true,
                serialization = networkFeatureToggles.serialization,
            ),
        )
    }

    @Provides
    @IntoMap
    @StringKey(SurveySparrow.KEY)
    fun provideSurveySparrowConfig(storeEnvironmentConfig: StoreEnvironmentConfig): ApiConfig {
        return SurveySparrow(storeEnvironmentConfig)
    }

    @Provides
    @Singleton
    fun provideSurveySparrowApi(
        factory: RetrofitFactory,
        networkFeatureToggles: NetworkFeatureToggles,
    ): SurveySparrowApi {
        return factory.build(
            RetrofitApiSpec(
                apiConfigId = SurveySparrow.ID,
                shouldApplyTimeoutAnnotations = false,
                shouldUseSessionAuth = false,
                isLoggable = false,
                serialization = networkFeatureToggles.serialization,
            ),
        )
    }

    @Provides
    @IntoMap
    @StringKey(BlockAid.KEY)
    fun provideBlockAidConfig(storeEnvironmentConfig: StoreEnvironmentConfig): ApiConfig {
        return BlockAid(storeEnvironmentConfig)
    }

    @Provides
    @Singleton
    fun provideBlockAidApi(factory: RetrofitFactory, networkFeatureToggles: NetworkFeatureToggles): BlockAidApi {
        return factory.build(
            RetrofitApiSpec(
                apiConfigId = BlockAid.ID,
                shouldApplyTimeoutAnnotations = false,
                shouldUseSessionAuth = false,
                serialization = networkFeatureToggles.serialization,
            ),
        )
    }

    @Provides
    @IntoMap
    @StringKey(News.KEY)
    fun provideNewsConfig(
        apiKeyHeaderProvider: TangemApiKeyHeaderProvider,
        appInfoProvider: AppInfoProvider,
    ): ApiConfig {
        return News(
            apiKeyHeader = apiKeyHeaderProvider,
            appInfoProvider = appInfoProvider,
        )
    }

    @Provides
    @Singleton
    fun provideNewsApi(factory: RetrofitFactory, networkFeatureToggles: NetworkFeatureToggles): NewsApi {
        return factory.build(
            RetrofitApiSpec(
                apiConfigId = News.ID,
                shouldApplyTimeoutAnnotations = false,
                shouldUseSessionAuth = true,
                serialization = networkFeatureToggles.serialization,
            ),
        )
    }

    @Provides
    @Singleton
    fun provideAddressBookApi(factory: RetrofitFactory, networkFeatureToggles: NetworkFeatureToggles): AddressBookApi {
        return factory.build(
            RetrofitApiSpec(
                apiConfigId = TangemGatewayApiConfig.TANGEM_TECH_ID,
                shouldApplyTimeoutAnnotations = false,
                shouldUseSessionAuth = true,
                serialization = networkFeatureToggles.serialization,
            ),
        )
    }

    @Provides
    @Singleton
    fun provideJointAccountApi(
        factory: RetrofitFactory,
        networkFeatureToggles: NetworkFeatureToggles,
    ): JointAccountApi {
        return factory.build(
            RetrofitApiSpec(
                apiConfigId = TangemGatewayApiConfig.TANGEM_TECH_ID,
                shouldApplyTimeoutAnnotations = false,
                shouldUseSessionAuth = true,
                serialization = networkFeatureToggles.serialization,
            ),
        )
    }

    @Provides
    @Singleton
    fun provideTangemTechMarketsApi(
        factory: RetrofitFactory,
        networkFeatureToggles: NetworkFeatureToggles,
    ): TangemTechMarketsApi {
        return factory.build(
            RetrofitApiSpec(
                apiConfigId = TangemGatewayApiConfig.TANGEM_TECH_ID,
                shouldApplyTimeoutAnnotations = false,
                shouldUseSessionAuth = true,
                timeouts = Timeouts(
                    callTimeoutSeconds = TIMEOUT_60_SECONDS,
                    connectTimeoutSeconds = TIMEOUT_60_SECONDS,
                    readTimeoutSeconds = TIMEOUT_60_SECONDS,
                ),
                shouldSaveLogs = false,
                serialization = networkFeatureToggles.serialization,
            ),
        )
    }

    @RemoveWithToggle("AND_20241_KOTLINX_NETWORK_ENABLED")
    @Provides
    @IntoSet
    fun provideCoinIndicatorsEnumFallbackConfigurer(): NetworkMoshiConfigurer {
        return NetworkMoshiConfigurer { it.addCoinIndicatorsEnumFallbackAdapters() }
    }
}