package com.tangem.features.pushnotificationsettings.impl.entry.di

import com.tangem.core.ui.decompose.FeatureComponentFactory
import com.tangem.features.pushnotificationsettings.component.PushNotificationSettingsFeatureEntry
import com.tangem.features.pushnotificationsettings.impl.entry.DefaultPushNotificationSettingsComponentFactory
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.ClassKey
import dagger.multibindings.IntoMap

@Module
@InstallIn(SingletonComponent::class)
internal interface PushNotificationSettingsEntryModule {

    @Binds
    @IntoMap
    @ClassKey(PushNotificationSettingsFeatureEntry::class)
    fun bindEntryFactory(factory: DefaultPushNotificationSettingsComponentFactory): FeatureComponentFactory<*>
}