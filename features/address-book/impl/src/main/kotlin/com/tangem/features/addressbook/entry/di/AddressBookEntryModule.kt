package com.tangem.features.addressbook.entry.di

import com.tangem.core.ui.decompose.FeatureComponentFactory
import com.tangem.features.addressbook.AddressBookFeatureEntry
import com.tangem.features.addressbook.entry.DefaultAddressBookComponentFactory
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.ClassKey
import dagger.multibindings.IntoMap

@Module
@InstallIn(SingletonComponent::class)
internal interface AddressBookEntryModule {

    @Binds
    @IntoMap
    @ClassKey(AddressBookFeatureEntry::class)
    fun bindEntryFactory(factory: DefaultAddressBookComponentFactory): FeatureComponentFactory<*>
}