package com.tangem.features.tokenreceive.di

import com.tangem.core.decompose.di.ModelComponent
import com.tangem.core.decompose.model.Model
import com.tangem.features.tokenreceive.TokenReceiveComponent
import com.tangem.features.tokenreceive.component.DefaultTokenReceiveComponent
import com.tangem.features.tokenreceive.helper.model.ChooseExchangeModel
import com.tangem.features.tokenreceive.helper.model.ReceiveHelperInstructionModel
import com.tangem.features.tokenreceive.helper.model.ReceiveHelperModel
import com.tangem.features.tokenreceive.model.TokenReceiveAssetsModel
import com.tangem.features.tokenreceive.model.TokenReceiveModel
import com.tangem.features.tokenreceive.model.TokenReceiveQrCodeModel
import com.tangem.features.tokenreceive.model.TokenReceiveScreenModel
import com.tangem.features.tokenreceive.model.TokenReceiveWarningModel
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.ClassKey
import dagger.multibindings.IntoMap
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
internal interface ComponentModule {

    @Binds
    @Singleton
    fun bindComponent(factory: DefaultTokenReceiveComponent.Factory): TokenReceiveComponent.Factory
}

@Module
@InstallIn(ModelComponent::class)
internal interface ModelModule {

    @Binds
    @IntoMap
    @ClassKey(TokenReceiveModel::class)
    fun bindsTokenReceiveModel(model: TokenReceiveModel): Model

    @Binds
    @IntoMap
    @ClassKey(TokenReceiveAssetsModel::class)
    fun bindsTokenReceiveAssetsModel(model: TokenReceiveAssetsModel): Model

    @Binds
    @IntoMap
    @ClassKey(TokenReceiveQrCodeModel::class)
    fun bindsTokenReceiveQrCodeModel(model: TokenReceiveQrCodeModel): Model

    @Binds
    @IntoMap
    @ClassKey(TokenReceiveScreenModel::class)
    fun bindsTokenReceiveScreenModel(model: TokenReceiveScreenModel): Model

    @Binds
    @IntoMap
    @ClassKey(TokenReceiveWarningModel::class)
    fun bindsTokenReceiveWarningModel(model: TokenReceiveWarningModel): Model

    @Binds
    @IntoMap
    @ClassKey(ChooseExchangeModel::class)
    fun bindsChooseExchangeModel(model: ChooseExchangeModel): Model

    @Binds
    @IntoMap
    @ClassKey(ReceiveHelperInstructionModel::class)
    fun bindsReceiveHelperInstructionModel(model: ReceiveHelperInstructionModel): Model

    @Binds
    @IntoMap
    @ClassKey(ReceiveHelperModel::class)
    fun bindsReceiveHelperModel(model: ReceiveHelperModel): Model
}