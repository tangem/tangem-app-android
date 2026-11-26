package com.tangem.feature.stories.impl.entry.di

import com.tangem.core.ui.decompose.FeatureComponentFactory
import com.tangem.feature.stories.api.StoriesFeatureEntry
import com.tangem.feature.stories.impl.entry.DefaultStoriesComponentFactory
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.ClassKey
import dagger.multibindings.IntoMap

@Module
@InstallIn(SingletonComponent::class)
internal interface StoriesEntryModule {

    @Binds
    @IntoMap
    @ClassKey(StoriesFeatureEntry::class)
    fun bindEntryFactory(factory: DefaultStoriesComponentFactory): FeatureComponentFactory<*>
}