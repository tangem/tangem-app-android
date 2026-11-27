package com.tangem.features.moneyaccount.entry.di

import com.tangem.core.ui.decompose.FeatureComponentFactory
import com.tangem.features.moneyaccount.details.component.MoneyAccountDetailsFeatureEntry
import com.tangem.features.moneyaccount.entry.DefaultMoneyAccountDetailsComponentFactory
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.ClassKey
import dagger.multibindings.IntoMap

@Module
@InstallIn(SingletonComponent::class)
internal interface MoneyAccountDetailsEntryModule {

    @Binds
    @IntoMap
    @ClassKey(MoneyAccountDetailsFeatureEntry::class)
    fun bindEntryFactory(factory: DefaultMoneyAccountDetailsComponentFactory): FeatureComponentFactory<*>
}