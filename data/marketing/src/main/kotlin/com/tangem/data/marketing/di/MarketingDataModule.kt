package com.tangem.data.marketing.di

import com.tangem.data.common.wallet.WalletServerBinder
import com.tangem.data.marketing.DefaultDemandSurveyRepository
import com.tangem.data.marketing.DefaultMarketingRepository
import com.tangem.data.marketing.DefaultMarketingUidBindingRepository
import com.tangem.data.marketing.DefaultPromoPageRepository
import com.tangem.data.marketing.converter.MarketingCampaignConverter
import com.tangem.data.marketing.store.DefaultMarketingCampaignsCacheStore
import com.tangem.data.marketing.store.DefaultMarketingDismissStore
import com.tangem.data.marketing.store.MarketingCampaignsCacheStore
import com.tangem.data.marketing.store.MarketingDismissStore
import com.tangem.datasource.api.marketing.models.MarketingCampaignsCacheEntry
import com.tangem.datasource.api.tangemTech.TangemTechApi
import com.tangem.datasource.local.preferences.AppPreferencesStore
import com.tangem.datasource.utils.AppDataStoreFactory
import com.tangem.datasource.utils.create
import com.tangem.domain.common.wallets.UserWalletsListRepository
import com.tangem.domain.marketing.DemandSurveyRepository
import com.tangem.domain.marketing.MarketingRepository
import com.tangem.domain.marketing.MarketingUidBindingRepository
import com.tangem.domain.marketing.PromoPageRepository
import com.tangem.utils.coroutines.AppCoroutineScope
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
internal object MarketingDataModule {

    @Provides
    @Singleton
    fun provideMarketingCampaignsCacheStore(dataStoreFactory: AppDataStoreFactory): MarketingCampaignsCacheStore =
        DefaultMarketingCampaignsCacheStore(
            dataStore = dataStoreFactory.create(
                defaultValue = emptyMap<String, MarketingCampaignsCacheEntry>(),
                fileName = "marketing_campaigns_cache",
            ),
        )

    @Provides
    @Singleton
    fun provideMarketingDismissStore(dataStoreFactory: AppDataStoreFactory): MarketingDismissStore {
        return DefaultMarketingDismissStore(
            dataStore = dataStoreFactory.create(
                defaultValue = emptySet<Int>(),
                fileName = "marketing_dismissed_banner_ids",
            ),
        )
    }

    @Provides
    @Singleton
    fun provideMarketingRepository(
        tangemTechApi: TangemTechApi,
        cacheStore: MarketingCampaignsCacheStore,
        dismissStore: MarketingDismissStore,
        dispatchers: CoroutineDispatcherProvider,
        appCoroutineScope: AppCoroutineScope,
    ): MarketingRepository = DefaultMarketingRepository(
        tangemTechApi = tangemTechApi,
        cacheStore = cacheStore,
        dismissStore = dismissStore,
        converter = MarketingCampaignConverter(),
        dispatchers = dispatchers,
        appCoroutineScope = appCoroutineScope,
    )

    @Provides
    @Singleton
    fun provideMarketingUidBindingRepository(
        tangemTechApi: TangemTechApi,
        userWalletsListRepository: UserWalletsListRepository,
        walletServerBinder: WalletServerBinder,
    ): MarketingUidBindingRepository = DefaultMarketingUidBindingRepository(
        tangemTechApi = tangemTechApi,
        userWalletsListRepository = userWalletsListRepository,
        walletServerBinder = walletServerBinder,
    )

    @Provides
    @Singleton
    fun providePromoPageRepository(appPreferencesStore: AppPreferencesStore): PromoPageRepository =
        DefaultPromoPageRepository(appPreferencesStore = appPreferencesStore)

    @Provides
    @Singleton
    fun provideDemandSurveyRepository(
        tangemTechApi: TangemTechApi,
        dispatchers: CoroutineDispatcherProvider,
    ): DemandSurveyRepository = DefaultDemandSurveyRepository(tangemTechApi = tangemTechApi, dispatchers = dispatchers)
}