package com.tangem.features.tangempay.di

import com.tangem.core.decompose.di.ModelComponent
import com.tangem.core.decompose.model.Model
import com.tangem.features.tangempay.component.kyc.KycRejectedModel
import com.tangem.features.tangempay.model.TangemPayAccountsBlockModel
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
    @ClassKey(KycRejectedModel::class)
    fun bindKycRejectedModel(model: KycRejectedModel): Model
}