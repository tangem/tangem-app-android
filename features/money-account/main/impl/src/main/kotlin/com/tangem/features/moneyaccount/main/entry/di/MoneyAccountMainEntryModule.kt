package com.tangem.features.moneyaccount.main.entry.di

import com.tangem.core.ui.decompose.FeatureComponentFactory
import com.tangem.features.moneyaccount.main.component.MoneyAccountEurVerifiedFeatureEntry
import com.tangem.features.moneyaccount.main.entry.DefaultMoneyAccountEurVerifiedComponentFactory
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.ClassKey
import dagger.multibindings.IntoMap

@Module
@InstallIn(SingletonComponent::class)
internal interface MoneyAccountMainEntryModule {

    @Binds
    @IntoMap
    @ClassKey(MoneyAccountEurVerifiedFeatureEntry::class)
    fun bindEurVerifiedEntryFactory(factory: DefaultMoneyAccountEurVerifiedComponentFactory): FeatureComponentFactory<*>
}