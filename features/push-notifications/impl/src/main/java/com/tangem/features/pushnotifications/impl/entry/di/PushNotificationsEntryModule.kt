package com.tangem.features.pushnotifications.impl.entry.di

import com.tangem.core.ui.decompose.FeatureComponentFactory
import com.tangem.features.pushnotifications.api.PushNotificationsEntry
import com.tangem.features.pushnotifications.impl.entry.DefaultPushNotificationsComponentFactory
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.ClassKey
import dagger.multibindings.IntoMap

@Module
@InstallIn(SingletonComponent::class)
internal interface PushNotificationsEntryModule {

    @Binds
    @IntoMap
    @ClassKey(PushNotificationsEntry::class)
    fun bindEntryFactory(factory: DefaultPushNotificationsComponentFactory): FeatureComponentFactory<*>
}