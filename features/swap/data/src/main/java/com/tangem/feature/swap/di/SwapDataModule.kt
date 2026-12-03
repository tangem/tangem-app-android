package com.tangem.feature.swap.di

import com.squareup.moshi.Moshi
import com.tangem.core.remote.response.NetworkJsonCodec
import com.tangem.data.common.currency.ResponseCryptoCurrenciesFactory
import com.tangem.data.common.network.NetworkFactory
import com.tangem.data.common.txhistory.ExpressHistoryRepository
import com.tangem.data.express.analytics.ExpressCallAnalyticsTracker
import com.tangem.grow.datasource.express.ExpressUtils
import com.tangem.grow.datasource.express.TangemExpressApi
import com.tangem.store.datasource.config.StoreEnvironmentConfig
import com.tangem.store.datasource.surveysparrow.SurveySparrowApi
import com.tangem.grow.datasource.crypto.DataSignatureVerifier
import com.tangem.grow.datasource.preferences.GrowPreferencesKeys
import com.tangem.core.remote.moshi.NetworkMoshi
import com.tangem.datasource.local.preferences.AppPreferencesStore
import com.tangem.datasource.utils.AppDataStoreFactory
import com.tangem.datasource.utils.create
import com.tangem.domain.express.ExpressExchangeSentRepository
import com.tangem.domain.account.supplier.SingleAccountListSupplier
import com.tangem.feature.swap.DefaultSwapFeedbackRepository
import com.tangem.feature.swap.DefaultSwapRepository
import com.tangem.feature.swap.DefaultSwapTransactionRepository
import com.tangem.feature.swap.NoOpSwapFeedbackRemoteSource
import com.tangem.feature.swap.SurveySparrowSwapFeedbackRemoteSource
import com.tangem.feature.swap.SwapRatingsDTO
import com.tangem.feature.swap.converters.ErrorsDataConverter
import com.tangem.feature.swap.domain.SwapTransactionRepository
import com.tangem.feature.swap.domain.api.SwapFeedbackRepository
import com.tangem.feature.swap.domain.api.SwapRepository
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
internal class SwapDataModule {

    @Provides
    @Singleton
    internal fun provideSwapRepository(
        tangemExpressApi: TangemExpressApi,
        coroutineDispatcher: CoroutineDispatcherProvider,
        dataSignature: DataSignatureVerifier,
        errorsDataConverter: ErrorsDataConverter,
        @NetworkMoshi moshi: Moshi,
        jsonDecoder: NetworkJsonCodec,
        appPreferencesStore: AppPreferencesStore,
        growPreferencesKeys: GrowPreferencesKeys,
        expressUtils: ExpressUtils,
        expressHistoryRepository: ExpressHistoryRepository,
        expressExchangeSentRepository: ExpressExchangeSentRepository,
        expressCallAnalyticsTracker: ExpressCallAnalyticsTracker,
    ): SwapRepository {
        return DefaultSwapRepository(
            tangemExpressApi = tangemExpressApi,
            coroutineDispatcher = coroutineDispatcher,
            errorsDataConverter = errorsDataConverter,
            dataSignatureVerifier = dataSignature,
            moshi = moshi,
            jsonDecoder = jsonDecoder,
            appPreferencesStore = appPreferencesStore,
            growPreferencesKeys = growPreferencesKeys,
            expressUtils = expressUtils,
            expressHistoryRepository = expressHistoryRepository,
            expressExchangeSentRepository = expressExchangeSentRepository,
            expressCallAnalyticsTracker = expressCallAnalyticsTracker,
        )
    }

    @Provides
    @Singleton
    fun provideSwapTransactionRepository(
        appPreferencesStore: AppPreferencesStore,
        responseCryptoCurrenciesFactory: ResponseCryptoCurrenciesFactory,
        networkFactory: NetworkFactory,
        singleAccountListSupplier: SingleAccountListSupplier,
        dispatcherProvider: CoroutineDispatcherProvider,
        growPreferencesKeys: GrowPreferencesKeys,
    ): SwapTransactionRepository {
        return DefaultSwapTransactionRepository(
            appPreferencesStore = appPreferencesStore,
            responseCryptoCurrenciesFactory = responseCryptoCurrenciesFactory,
            networkFactory = networkFactory,
            singleAccountListSupplier = singleAccountListSupplier,
            dispatchers = dispatcherProvider,
            growPreferencesKeys = growPreferencesKeys,
        )
    }

    @Provides
    @Singleton
    internal fun provideErrorsConverter(errorBodyDecoder: NetworkJsonCodec): ErrorsDataConverter {
        return ErrorsDataConverter(errorBodyDecoder)
    }

    @Provides
    @Singleton
    internal fun provideSwapFeedbackRepository(
        api: SurveySparrowApi,
        storeEnvironmentConfig: StoreEnvironmentConfig,
        dataStoreFactory: AppDataStoreFactory,
        dispatchers: CoroutineDispatcherProvider,
    ): SwapFeedbackRepository {
        val config = storeEnvironmentConfig.surveySparrowSwapRating
        val remoteSource = if (config != null) {
            SurveySparrowSwapFeedbackRemoteSource(api = api, config = config)
        } else {
            NoOpSwapFeedbackRemoteSource()
        }
        return DefaultSwapFeedbackRepository(
            remoteSource = remoteSource,
            store = dataStoreFactory.create(defaultValue = SwapRatingsDTO(), fileName = "swap_ratings"),
            dispatchers = dispatchers,
        )
    }
}