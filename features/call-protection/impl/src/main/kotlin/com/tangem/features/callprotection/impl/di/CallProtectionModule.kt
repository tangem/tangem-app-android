package com.tangem.features.callprotection.impl.di

import com.tangem.core.decompose.di.ModelComponent
import com.tangem.core.decompose.model.Model
import com.tangem.features.callprotection.CallProtectionComponent
import com.tangem.features.callprotection.impl.DefaultCallProtectionComponent
import com.tangem.features.callprotection.impl.model.CallProtectionModel
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.ClassKey
import dagger.multibindings.IntoMap
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
internal interface CallProtectionFeatureModule {

    @Binds
    @Singleton
    fun bindFactory(factory: DefaultCallProtectionComponent.Factory): CallProtectionComponent.Factory
}

@Module
@InstallIn(ModelComponent::class)
internal interface CallProtectionModelModule {

    @Binds
    @IntoMap
    @ClassKey(CallProtectionModel::class)
    fun bindModel(model: CallProtectionModel): Model
}