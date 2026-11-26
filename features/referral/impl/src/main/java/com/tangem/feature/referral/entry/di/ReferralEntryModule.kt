package com.tangem.feature.referral.entry.di

import com.tangem.core.ui.decompose.FeatureComponentFactory
import com.tangem.feature.referral.api.ReferralFeatureEntry
import com.tangem.feature.referral.entry.DefaultReferralComponentFactory
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.ClassKey
import dagger.multibindings.IntoMap

@Module
@InstallIn(SingletonComponent::class)
internal interface ReferralEntryModule {

    @Binds
    @IntoMap
    @ClassKey(ReferralFeatureEntry::class)
    fun bindEntryFactory(factory: DefaultReferralComponentFactory): FeatureComponentFactory<*>
}