package com.tangem.features.earn.vault.impl.di

import com.tangem.core.decompose.di.ModelComponent
import com.tangem.core.decompose.model.Model
import com.tangem.features.earn.api.EarnUnwrapNoticeComponent
import com.tangem.features.earn.vault.impl.unwrap.DefaultEarnUnwrapNoticeComponent
import com.tangem.features.earn.vault.impl.unwrap.model.VaultUnwrapNoticeModel
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.ClassKey
import dagger.multibindings.IntoMap

@Module
@InstallIn(SingletonComponent::class)
internal interface VaultUnwrapModule {

    @Binds
    fun bindNoticeComponentFactory(impl: DefaultEarnUnwrapNoticeComponent.Factory): EarnUnwrapNoticeComponent.Factory
}

@Module
@InstallIn(ModelComponent::class)
internal interface VaultUnwrapModelModule {

    @Binds
    @IntoMap
    @ClassKey(VaultUnwrapNoticeModel::class)
    fun bindNoticeModel(model: VaultUnwrapNoticeModel): Model
}