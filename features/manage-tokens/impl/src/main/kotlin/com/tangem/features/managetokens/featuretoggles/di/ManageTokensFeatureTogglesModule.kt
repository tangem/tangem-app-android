package com.tangem.features.managetokens.featuretoggles.di

import com.tangem.features.managetokens.featuretoggles.DefaultManageTokensFeatureToggles
import com.tangem.features.managetokens.featuretoggles.ManageTokensFeatureToggles
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
internal interface ManageTokensFeatureTogglesModule {

    @Binds
    @Singleton
    fun bindManageTokensFeatureToggles(impl: DefaultManageTokensFeatureToggles): ManageTokensFeatureToggles
}