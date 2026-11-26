package com.tangem.feature.usedesk.entry.di

import com.tangem.core.ui.decompose.FeatureComponentFactory
import com.tangem.feature.usedesk.api.UsedeskFeatureEntry
import com.tangem.feature.usedesk.entry.DefaultUsedeskComponentFactory
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.ClassKey
import dagger.multibindings.IntoMap

@Module
@InstallIn(SingletonComponent::class)
internal interface UsedeskEntryModule {

    @Binds
    @IntoMap
    @ClassKey(UsedeskFeatureEntry::class)
    fun bindEntryFactory(factory: DefaultUsedeskComponentFactory): FeatureComponentFactory<*>
}