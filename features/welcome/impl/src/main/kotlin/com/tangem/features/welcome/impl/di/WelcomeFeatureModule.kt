package com.tangem.features.welcome.impl.di

import com.tangem.core.decompose.di.ModelComponent
import com.tangem.core.decompose.model.Model
import com.tangem.features.welcome.WelcomeComponent
import com.tangem.features.welcome.analytics.ExternalSignInAnalyticsEvents
import com.tangem.features.welcome.impl.DefaultWelcomeComponent
import com.tangem.features.welcome.impl.analytics.DefaultExternalSignInAnalyticsEvents
import com.tangem.features.welcome.impl.model.WelcomeModel
import com.tangem.features.welcome.impl.unlock.DefaultUnlockWalletErrorHandler
import com.tangem.features.welcome.unlock.UnlockWalletErrorHandler
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.ClassKey
import dagger.multibindings.IntoMap

@Module
@InstallIn(SingletonComponent::class)
internal interface WelcomeFeatureModule {

    @Binds
    fun bindComponentFactory(impl: DefaultWelcomeComponent.Factory): WelcomeComponent.Factory

    @Binds
    fun bindExternalSignInAnalyticsEvents(impl: DefaultExternalSignInAnalyticsEvents): ExternalSignInAnalyticsEvents

    @Binds
    fun bindUnlockWalletErrorHandler(impl: DefaultUnlockWalletErrorHandler): UnlockWalletErrorHandler
}

@Module
@InstallIn(ModelComponent::class)
internal interface ModelModule {

    @Binds
    @IntoMap
    @ClassKey(WelcomeModel::class)
    fun provideModel(model: WelcomeModel): Model
}