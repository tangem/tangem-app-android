package com.tangem.features.tangempay.di

import com.tangem.core.decompose.di.ModelComponent
import com.tangem.core.decompose.model.Model
import com.tangem.features.tangempay.model.TangemPayAccountsBlockModel
import com.tangem.features.tangempay.model.TangemPayKycStatusModel
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.multibindings.ClassKey
import dagger.multibindings.IntoMap

@Module
@InstallIn(ModelComponent::class)
internal interface TangemPayMainModelModule {

    @Binds
    @IntoMap
    @ClassKey(TangemPayAccountsBlockModel::class)
    fun bindTangemPayAccountsBlockModel(model: TangemPayAccountsBlockModel): Model

    @Binds
    @IntoMap
    @ClassKey(TangemPayKycStatusModel::class)
    fun bindTangemPayKycStatusModel(model: TangemPayKycStatusModel): Model
}