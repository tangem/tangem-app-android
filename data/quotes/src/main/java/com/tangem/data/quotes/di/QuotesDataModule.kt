package com.tangem.data.quotes.di

import com.tangem.core.local.datastore.RuntimeSharedStore
import com.tangem.data.common.quote.QuotesFetcher
import com.tangem.data.quotes.multi.DefaultMultiQuoteUpdater
import com.tangem.data.quotes.repository.DefaultQuotesRepository
import com.tangem.data.quotes.store.DefaultQuotesStatusesStore
import com.tangem.data.quotes.store.QuotesStatusesStore
import com.tangem.datasource.api.tangemTech.models.QuotesResponse
import com.tangem.datasource.appcurrency.AppCurrencyResponseStore
import com.tangem.datasource.utils.AppDataStoreFactory
import com.tangem.datasource.utils.create
import com.tangem.domain.quotes.GetCurrencyUSDQuoteUseCase
import com.tangem.domain.quotes.GetFiatUSDRateUseCase
import com.tangem.domain.quotes.IsHighNetworkFeeUseCase
import com.tangem.domain.quotes.QuotesRepository
import com.tangem.domain.quotes.multi.MultiQuoteStatusFetcher
import com.tangem.domain.quotes.multi.MultiQuoteUpdater
import com.tangem.utils.coroutines.AppCoroutineScope
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
internal object QuotesDataModule {

    @Singleton
    @Provides
    fun provideQuotesStoreV2(appScope: AppCoroutineScope, dataStoreFactory: AppDataStoreFactory): QuotesStatusesStore {
        return DefaultQuotesStatusesStore(
            runtimeStore = RuntimeSharedStore(),
            persistenceDataStore = dataStoreFactory.create(
                defaultValue = emptyMap<String, QuotesResponse.Quote>(),
                fileName = "quotes",
            ),
            scope = appScope,
        )
    }

    @Singleton
    @Provides
    fun providesQuotesRepository(
        quotesStatusesStore: QuotesStatusesStore,
        quotesFetcher: QuotesFetcher,
    ): QuotesRepository {
        return DefaultQuotesRepository(quotesStatusesStore = quotesStatusesStore, quotesFetcher = quotesFetcher)
    }

    @Singleton
    @Provides
    fun bindMultiQuoteUpdater(
        appCurrencyResponseStore: AppCurrencyResponseStore,
        quotesStatusesStore: QuotesStatusesStore,
        multiQuoteStatusFetcher: MultiQuoteStatusFetcher,
        coroutineScope: AppCoroutineScope,
    ): MultiQuoteUpdater {
        return DefaultMultiQuoteUpdater(
            appCurrencyResponseStore = appCurrencyResponseStore,
            quotesStatusesStore = quotesStatusesStore,
            multiQuoteStatusFetcher = multiQuoteStatusFetcher,
            coroutineScope = coroutineScope,
        )
    }

    @Singleton
    @Provides
    fun provideGetCurrencyUSDQuoteUseCase(quotesRepository: QuotesRepository): GetCurrencyUSDQuoteUseCase {
        return GetCurrencyUSDQuoteUseCase(quotesRepository)
    }

    @Singleton
    @Provides
    fun provideGetFiatUSDRateUseCase(quotesRepository: QuotesRepository): GetFiatUSDRateUseCase {
        return GetFiatUSDRateUseCase(quotesRepository)
    }

    @Singleton
    @Provides
    fun provideIsHighNetworkFeeUseCase(
        getCurrencyUSDQuoteUseCase: GetCurrencyUSDQuoteUseCase,
    ): IsHighNetworkFeeUseCase {
        return IsHighNetworkFeeUseCase(getCurrencyUSDQuoteUseCase)
    }
}