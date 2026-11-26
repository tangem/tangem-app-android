package com.tangem.data.express.di

import com.squareup.moshi.Moshi
import com.tangem.data.express.DefaultExpressExchangeSentRepository
import com.tangem.data.express.DefaultExpressFeatureToggles
import com.tangem.data.express.DefaultExpressRepository
import com.tangem.data.express.DefaultExpressServiceFetcher
import com.tangem.data.express.converter.ExpressErrorConverter
import com.tangem.data.express.error.DefaultExpressErrorResolver
import com.tangem.grow.datasource.express.TangemExpressApi
import com.tangem.grow.datasource.express.models.response.ExpressErrorResponse
import com.tangem.core.remote.moshi.NetworkMoshi
import com.tangem.grow.datasource.express.ExpressUtils
import com.tangem.store.datasource.txhistory.db.dao.ExpressHistoryDao
import com.tangem.domain.express.ExpressErrorResolver
import com.tangem.domain.express.ExpressExchangeSentRepository
import com.tangem.domain.express.ExpressFeatureToggles
import com.tangem.domain.express.ExpressRepository
import com.tangem.domain.express.ExpressServiceFetcher
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
internal object ExpressDataModule {

    @Provides
    @Singleton
    fun provideExpressErrorResolver(@NetworkMoshi moshi: Moshi): ExpressErrorResolver {
        val jsonAdapter = moshi.adapter(ExpressErrorResponse::class.java)
        return DefaultExpressErrorResolver(
            ExpressErrorConverter(jsonAdapter),
        )
    }

    @Provides
    @Singleton
    fun provideExpressRepository(
        tangemExpressApi: TangemExpressApi,
        expressHistoryDao: ExpressHistoryDao,
        expressUtils: ExpressUtils,
        dispatchers: CoroutineDispatcherProvider,
    ): ExpressRepository {
        return DefaultExpressRepository(
            tangemExpressApi = tangemExpressApi,
            expressHistoryDao = expressHistoryDao,
            expressUtils = expressUtils,
            dispatchers = dispatchers,
        )
    }

    @Provides
    @Singleton
    fun provideExpressServiceFetcher(impl: DefaultExpressServiceFetcher): ExpressServiceFetcher {
        return impl
    }

    @Provides
    @Singleton
    fun provideExpressExchangeSentRepository(
        impl: DefaultExpressExchangeSentRepository,
    ): ExpressExchangeSentRepository {
        return impl
    }

    @Provides
    @Singleton
    fun provideExpressFeatureToggles(impl: DefaultExpressFeatureToggles): ExpressFeatureToggles {
        return impl
    }
}