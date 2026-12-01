package com.tangem.data.card.di

import com.tangem.core.remote.ApiSerialization
import com.tangem.core.remote.RetrofitApiSpec
import com.tangem.core.remote.RetrofitFactory
import com.tangem.core.remote.build
import com.tangem.core.remote.config.TangemGatewayApiConfig
import com.tangem.data.card.TransactionSignerFactory
import com.tangem.data.card.attestation.CardVerificationApi
import com.tangem.data.card.attestation.DefaultCardTangemApiService
import com.tangem.data.card.DefaultCardRepository
import com.tangem.data.card.DefaultCardSdkConfigRepository
import com.tangem.data.card.sdk.CardSdkProvider
import com.tangem.datasource.local.preferences.AppPreferencesStore
import com.tangem.store.datasource.preferences.StorePreferencesKeys
import com.tangem.domain.card.repository.CardRepository
import com.tangem.domain.card.repository.CardSdkConfigRepository
import com.tangem.operations.attestation.api.TangemApiService
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
internal object CardDataModule {

    @Provides
    @Singleton
    fun provideCardSdkConfigRepository(
        cardSdkProvider: CardSdkProvider,
        transactionSignerFactory: TransactionSignerFactory,
    ): CardSdkConfigRepository {
        return DefaultCardSdkConfigRepository(
            cardSdkProvider = cardSdkProvider,
            transactionSignerFactory = transactionSignerFactory,
        )
    }

    @Provides
    @Singleton
    fun provideCardRepository(
        appPreferencesStore: AppPreferencesStore,
        storePreferencesKeys: StorePreferencesKeys,
    ): CardRepository {
        return DefaultCardRepository(
            appPreferencesStore = appPreferencesStore,
            storePreferencesKeys = storePreferencesKeys,
        )
    }

    @Provides
    @Singleton
    fun provideCardVerificationApi(factory: RetrofitFactory): CardVerificationApi {
        return factory.build(
            RetrofitApiSpec(
                apiConfigId = TangemGatewayApiConfig.TANGEM_TECH_ID,
                shouldApplyTimeoutAnnotations = false,
                shouldUseSessionAuth = true,
                serialization = ApiSerialization.KOTLINX,
            ),
        )
    }

    @Provides
    @Singleton
    fun provideTangemApiService(service: DefaultCardTangemApiService): TangemApiService = service
}