package com.tangem.store.features.appsettings.impl.di

import com.tangem.core.decompose.model.Model
import com.tangem.store.features.appsettings.impl.DefaultAppSettingsComponent
import com.tangem.store.features.appsettings.api.AppSettingsComponent
import com.tangem.store.features.appsettings.impl.model.AppSettingsModel
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.ClassKey
import dagger.multibindings.IntoMap

@Module
@InstallIn(SingletonComponent::class)
internal interface AppSettingsFeatureModule {

    @Binds
    fun bindFactory(impl: DefaultAppSettingsComponent.Factory): AppSettingsComponent.Factory

    @Binds
    @IntoMap
    @ClassKey(AppSettingsModel::class)
    fun bindModel(model: AppSettingsModel): Model
}