package com.tangem.features.jointaccount.di

import com.tangem.core.configtoggle.feature.FeatureTogglesManager
import com.tangem.features.jointaccount.DefaultJointAccountFeatureToggles
import com.tangem.features.jointaccount.JointAccountFeatureToggles
import com.tangem.features.jointaccount.shortflow.DefaultJointAccountShortFlowAvailability
import com.tangem.features.jointaccount.shortflow.JointAccountShortFlowAvailability
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
internal object JointAccountFeatureTogglesModule {

    @Provides
    @Singleton
    fun provideJointAccountFeatureToggles(featureTogglesManager: FeatureTogglesManager): JointAccountFeatureToggles {
        return DefaultJointAccountFeatureToggles(featureTogglesManager = featureTogglesManager)
    }
}

@Module
@InstallIn(SingletonComponent::class)
internal interface JointAccountShortFlowModule {

    @Binds
    fun bindJointAccountShortFlowAvailability(
        availability: DefaultJointAccountShortFlowAvailability,
    ): JointAccountShortFlowAvailability
}