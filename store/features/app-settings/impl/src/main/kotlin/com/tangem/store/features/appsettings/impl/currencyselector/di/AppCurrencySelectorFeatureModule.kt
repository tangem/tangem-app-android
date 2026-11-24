package com.tangem.store.features.appsettings.impl.currencyselector.di

import com.tangem.core.decompose.model.Model
import com.tangem.store.features.appsettings.impl.currencyselector.DefaultAppCurrencySelectorComponent
import com.tangem.store.features.appsettings.impl.currencyselector.api.AppCurrencySelectorComponent
import com.tangem.store.features.appsettings.impl.currencyselector.model.AppCurrencySelectorModel
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.ClassKey
import dagger.multibindings.IntoMap

@Module
@InstallIn(SingletonComponent::class)
internal interface AppCurrencySelectorFeatureModule {

    @Binds
    fun bindFactory(impl: DefaultAppCurrencySelectorComponent.Factory): AppCurrencySelectorComponent.Factory

    @Binds
    @IntoMap
    @ClassKey(AppCurrencySelectorModel::class)
    fun bindModel(model: AppCurrencySelectorModel): Model
}