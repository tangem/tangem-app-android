package com.tangem.feature.referral.di

import com.tangem.core.configtoggle.feature.FeatureTogglesManager
import com.tangem.feature.referral.api.ReferralFeatureToggles
import com.tangem.feature.referral.toggles.DefaultReferralFeatureToggles
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
internal object ReferralFeatureTogglesModule {

    @Provides
    @Singleton
    fun provideReferralFeatureToggles(featureTogglesManager: FeatureTogglesManager): ReferralFeatureToggles {
        return DefaultReferralFeatureToggles(featureTogglesManager)
    }
}