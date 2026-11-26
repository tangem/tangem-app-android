package com.tangem.features.kyc.entry.di

import com.tangem.core.ui.decompose.FeatureComponentFactory
import com.tangem.features.kyc.KycFeatureEntry
import com.tangem.features.kyc.entry.DefaultKycComponentFactory
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.ClassKey
import dagger.multibindings.IntoMap

@Module
@InstallIn(SingletonComponent::class)
internal interface KycEntryModule {

    @Binds
    @IntoMap
    @ClassKey(KycFeatureEntry::class)
    fun bindEntryFactory(factory: DefaultKycComponentFactory): FeatureComponentFactory<*>
}