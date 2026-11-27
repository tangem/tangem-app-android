package com.tangem.features.feed.entry.di

import com.tangem.core.ui.decompose.FeatureComponentFactory
import com.tangem.features.feed.entry.DefaultFeedComponentFactory
import com.tangem.features.feed.entry.FeedInnerComponentFactory
import com.tangem.features.feed.entry.FeedInnerRoute
import com.tangem.features.feed.entry.components.FeedFeatureEntry
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.ClassKey
import dagger.multibindings.IntoMap

@Module
@InstallIn(SingletonComponent::class)
internal interface FeedEntryModule {

    @Binds
    @IntoMap
    @ClassKey(FeedFeatureEntry::class)
    fun bindEntryFactory(factory: DefaultFeedComponentFactory): FeatureComponentFactory<*>

    @Binds
    @IntoMap
    @ClassKey(FeedInnerRoute::class)
    fun bindInnerRouteFactory(factory: FeedInnerComponentFactory): FeatureComponentFactory<*>
}