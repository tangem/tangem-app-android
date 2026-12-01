package com.tangem.data.promo.di

import com.tangem.core.local.datastore.RuntimeSharedStore
import com.tangem.data.promo.DefaultPromoRepository
import com.tangem.datasource.api.tangemTech.TangemTechApi
import com.tangem.core.remote.response.NetworkErrorBodyDecoder
import com.tangem.domain.promo.PromoRepository
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object PromoDataModule {

    @Provides
    @Singleton
    fun providePromoRepository(
        tangemApi: TangemTechApi,
        errorBodyDecoder: NetworkErrorBodyDecoder,
        dispatchers: CoroutineDispatcherProvider,
    ): PromoRepository {
        return DefaultPromoRepository(
            tangemApi = tangemApi,
            errorBodyDecoder = errorBodyDecoder,
            campaignsStore = RuntimeSharedStore(),
            dispatchers = dispatchers,
        )
    }
}