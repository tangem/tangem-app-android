package com.tangem.features.account.entry.di

import com.tangem.core.ui.decompose.FeatureComponentFactory
import com.tangem.features.account.AccountFeatureEntry
import com.tangem.features.account.entry.AccountInnerComponentFactory
import com.tangem.features.account.entry.AccountInnerRoute
import com.tangem.features.account.entry.DefaultAccountComponentFactory
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.ClassKey
import dagger.multibindings.IntoMap

@Module
@InstallIn(SingletonComponent::class)
internal interface AccountEntryModule {

    @Binds
    @IntoMap
    @ClassKey(AccountFeatureEntry::class)
    fun bindEntryFactory(factory: DefaultAccountComponentFactory): FeatureComponentFactory<*>

    @Binds
    @IntoMap
    @ClassKey(AccountInnerRoute::class)
    fun bindInnerRouteFactory(factory: AccountInnerComponentFactory): FeatureComponentFactory<*>
}