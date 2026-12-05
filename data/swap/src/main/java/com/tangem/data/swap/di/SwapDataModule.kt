package com.tangem.data.swap.di

import com.squareup.moshi.Moshi
import com.tangem.data.common.currency.ResponseCryptoCurrenciesFactory
import com.tangem.data.common.network.NetworkFactory
import com.tangem.data.express.converter.ExpressErrorConverter
import com.tangem.data.swap.DefaultExchangeIntentRepository
import com.tangem.data.swap.DefaultSwapErrorResolver
import com.tangem.data.swap.DefaultSwapRepositoryV2
import com.tangem.data.swap.DefaultSwapTransactionRepository
import com.tangem.data.swap.converter.ExchangeIntentConverter
import com.tangem.data.swap.converter.ExpressRateTypeConverter
import com.tangem.grow.datasource.express.ExpressUtils
import com.tangem.grow.datasource.express.TangemExpressApi
import com.tangem.grow.datasource.express.models.response.ExpressErrorResponse
import com.tangem.grow.datasource.crypto.DataSignatureVerifier
import com.tangem.grow.datasource.preferences.GrowPreferencesKeys
import com.tangem.core.remote.moshi.NetworkMoshi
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
    fun provideSwapErrorResolver(@NetworkMoshi moshi: Moshi): SwapErrorResolver {
        val jsonAdapter = moshi.adapter(ExpressErrorResponse::class.java)
        return DefaultSwapErrorResolver(
            ExpressErrorConverter(jsonAdapter),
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
        @NetworkMoshi moshi: Moshi,
    ): SwapRepositoryV2 {
        return DefaultSwapRepositoryV2(
            tangemExpressApi = tangemExpressApi,
            expressRepository = expressRepository,
            expressExchangeSentRepository = expressExchangeSentRepository,
            coroutineDispatcher = coroutineDispatcher,
            expressUtils = expressUtils,
            dataSignatureVerifier = dataSignatureVerifier,
            moshi = moshi,
            singleQuoteStatusSupplier = singleQuoteStatusSupplier,
            singleQuoteStatusFetcher = singleQuoteStatusFetcher,
            walletManagersFacade = walletManagersFacade,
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