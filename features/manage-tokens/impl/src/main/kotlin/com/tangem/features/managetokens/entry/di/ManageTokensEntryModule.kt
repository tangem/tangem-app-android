package com.tangem.features.managetokens.entry.di

import com.tangem.core.ui.decompose.FeatureComponentFactory
import com.tangem.features.managetokens.component.ManageTokensFeatureEntry
import com.tangem.features.managetokens.entry.DefaultManageTokensComponentFactory
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.ClassKey
import dagger.multibindings.IntoMap

@Module
@InstallIn(SingletonComponent::class)
internal interface ManageTokensEntryModule {

    @Binds
    @IntoMap
    @ClassKey(ManageTokensFeatureEntry::class)
    fun bindEntryFactory(factory: DefaultManageTokensComponentFactory): FeatureComponentFactory<*>
}