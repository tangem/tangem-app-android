package com.tangem.features.disclaimer.impl.entry.di

import com.tangem.core.ui.decompose.FeatureComponentFactory
import com.tangem.features.disclaimer.api.components.DisclaimerFeatureEntry
import com.tangem.features.disclaimer.impl.entry.DefaultDisclaimerComponentFactory
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.ClassKey
import dagger.multibindings.IntoMap

@Module
@InstallIn(SingletonComponent::class)
internal interface DisclaimerEntryModule {

    @Binds
    @IntoMap
    @ClassKey(DisclaimerFeatureEntry::class)
    fun bindEntryFactory(factory: DefaultDisclaimerComponentFactory): FeatureComponentFactory<*>
}