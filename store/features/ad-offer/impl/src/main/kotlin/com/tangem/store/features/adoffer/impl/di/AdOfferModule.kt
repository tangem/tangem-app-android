package com.tangem.store.features.adoffer.impl.di

import com.tangem.core.configtoggle.feature.FeatureTogglesManager
import com.tangem.store.features.adoffer.api.AdOfferFeatureToggles
import com.tangem.store.features.adoffer.impl.DefaultAdOfferFeatureToggles
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
internal interface AdOfferModule {

    companion object {

        @Provides
        @Singleton
        fun provideAdOfferFeatureToggles(featureTogglesManager: FeatureTogglesManager): AdOfferFeatureToggles {
            return DefaultAdOfferFeatureToggles(featureTogglesManager)
        }
    }
}