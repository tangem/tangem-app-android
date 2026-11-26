package com.tangem.feature.tokendetails.entry.di

import com.tangem.core.ui.decompose.FeatureComponentFactory
import com.tangem.feature.tokendetails.entry.DefaultTokenDetailsComponentFactory
import com.tangem.features.tokendetails.TokenDetailsFeatureEntry
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.ClassKey
import dagger.multibindings.IntoMap

@Module
@InstallIn(SingletonComponent::class)
internal interface TokenDetailsEntryModule {

    @Binds
    @IntoMap
    @ClassKey(TokenDetailsFeatureEntry::class)
    fun bindEntryFactory(factory: DefaultTokenDetailsComponentFactory): FeatureComponentFactory<*>
}