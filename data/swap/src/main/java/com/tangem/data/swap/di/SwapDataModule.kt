package com.tangem.data.swap.di

import com.tangem.core.remote.response.NetworkJsonCodec
import com.tangem.data.common.currency.ResponseCryptoCurrenciesFactory
import com.tangem.data.common.network.NetworkFactory
import com.tangem.data.express.analytics.ExpressCallAnalyticsTracker
import com.tangem.data.express.converter.ExpressErrorConverter
import com.tangem.data.swap.DefaultExchangeIntentRepository
import com.tangem.data.swap.DefaultSwapErrorResolver
import com.tangem.data.swap.DefaultSwapRepositoryV2
import com.tangem.data.swap.DefaultSwapTransactionRepository
import com.tangem.data.swap.converter.ExchangeIntentConverter
import com.tangem.data.swap.converter.ExpressRateTypeConverter
import com.tangem.grow.datasource.express.ExpressUtils
import com.tangem.grow.datasource.express.TangemExpressApi
import com.tangem.grow.datasource.crypto.DataSignatureVerifier
import com.tangem.grow.datasource.preferences.GrowPreferencesKeys
import com.tangem.datasource.local.preferences.AppPreferencesStore
import com.tangem.domain.account.supplier.MultiAccountListSupplier
import com.tangem.domain.express.ExpressErrorResolver
import com.tangem.domain.express.ExpressExchangeSentRepository
import com.tangem.domain.express.ExpressRepository
import com.tangem.domain.quotes.single.SingleQuoteStatusFetcher
import com.tangem.domain.quotes.single.SingleQuoteStatusSupplier
import com.tangem.domain.swap.ExchangeIntentRepository
import com.tangem.domain.swap.SwapErrorResolver
import com.tangem.domain.swap.SwapRepositoryV2
import com.tangem.domain.swap.SwapTransactionRepository
import com.tangem.domain.walletmanager.WalletManagersFacade
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@InstallIn(SingletonComponent::class)
@Module
internal object SwapDataModule {

    @Provides
    @Singleton
    fun provideSwapErrorResolver(errorBodyDecoder: NetworkJsonCodec): SwapErrorResolver {
        return DefaultSwapErrorResolver(
            ExpressErrorConverter(errorBodyDecoder),
        )
    }

    @Provides
    @Singleton
    fun provideSwapRepository(
        tangemExpressApi: TangemExpressApi,
        expressRepository: ExpressRepository,
        expressExchangeSentRepository: ExpressExchangeSentRepository,
        coroutineDispatcher: CoroutineDispatcherProvider,
        expressUtils: ExpressUtils,
        dataSignatureVerifier: DataSignatureVerifier,
        singleQuoteStatusSupplier: SingleQuoteStatusSupplier,
        singleQuoteStatusFetcher: SingleQuoteStatusFetcher,
        walletManagersFacade: WalletManagersFacade,
        jsonDecoder: NetworkJsonCodec,
        expressCallAnalyticsTracker: ExpressCallAnalyticsTracker,
    ): SwapRepositoryV2 {
        return DefaultSwapRepositoryV2(
            tangemExpressApi = tangemExpressApi,
            expressRepository = expressRepository,
            expressExchangeSentRepository = expressExchangeSentRepository,
            coroutineDispatcher = coroutineDispatcher,
            expressUtils = expressUtils,
            dataSignatureVerifier = dataSignatureVerifier,
            jsonDecoder = jsonDecoder,
            singleQuoteStatusSupplier = singleQuoteStatusSupplier,
            singleQuoteStatusFetcher = singleQuoteStatusFetcher,
            walletManagersFacade = walletManagersFacade,
            expressCallAnalyticsTracker = expressCallAnalyticsTracker,
        )
    }

    @Provides
    @Singleton
    fun provideSwapTransactionRepository(
        appPreferencesStore: AppPreferencesStore,
        responseCryptoCurrenciesFactory: ResponseCryptoCurrenciesFactory,
        networkFactory: NetworkFactory,
        multiAccountListSupplier: MultiAccountListSupplier,
        dispatchers: CoroutineDispatcherProvider,
        growPreferencesKeys: GrowPreferencesKeys,
    ): SwapTransactionRepository {
        return DefaultSwapTransactionRepository(
            appPreferencesStore = appPreferencesStore,
            responseCryptoCurrenciesFactory = responseCryptoCurrenciesFactory,
            networkFactory = networkFactory,
            multiAccountListSupplier = multiAccountListSupplier,
            dispatchers = dispatchers,
            growPreferencesKeys = growPreferencesKeys,
        )
    }

    @Provides
    @Singleton
    fun provideExchangeIntentRepository(
        tangemExpressApi: TangemExpressApi,
        expressErrorResolver: ExpressErrorResolver,
    ): ExchangeIntentRepository {
        return DefaultExchangeIntentRepository(
            tangemExpressApi = tangemExpressApi,
            exchangeIntentConverter = ExchangeIntentConverter(rateTypeConverter = ExpressRateTypeConverter()),
            expressErrorResolver = expressErrorResolver,
        )
    }
}