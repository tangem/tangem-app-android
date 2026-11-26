package com.tangem.features.introduction.impl.entry.di

import com.tangem.core.ui.decompose.FeatureComponentFactory
import com.tangem.features.introduction.IntroductionFeatureEntry
import com.tangem.features.introduction.impl.entry.DefaultIntroductionComponentFactory
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.ClassKey
import dagger.multibindings.IntoMap

@Module
@InstallIn(SingletonComponent::class)
internal interface IntroductionEntryModule {

    @Binds
    @IntoMap
    @ClassKey(IntroductionFeatureEntry::class)
    fun bindEntryFactory(factory: DefaultIntroductionComponentFactory): FeatureComponentFactory<*>
}