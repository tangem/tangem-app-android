package com.tangem.store.features.cardsettings.impl.entry.di

import com.tangem.core.ui.decompose.FeatureComponentFactory
import com.tangem.store.features.cardsettings.api.CardSettingsFeatureEntry
import com.tangem.store.features.cardsettings.impl.entry.DefaultCardSettingsComponentFactory
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.ClassKey
import dagger.multibindings.IntoMap

@Module
@InstallIn(SingletonComponent::class)
internal interface CardSettingsEntryModule {

    @Binds
    @IntoMap
    @ClassKey(CardSettingsFeatureEntry::class)
    fun bindEntryFactory(factory: DefaultCardSettingsComponentFactory): FeatureComponentFactory<*>
}