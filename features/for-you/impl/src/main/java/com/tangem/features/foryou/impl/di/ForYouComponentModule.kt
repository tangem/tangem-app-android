package com.tangem.features.foryou.impl.di

import com.tangem.core.decompose.model.Model
import com.tangem.features.foryou.EarnPotentialSupplier
import com.tangem.features.foryou.ForYouComponent
import com.tangem.features.foryou.TokenOutlookVariantSupplier
import com.tangem.features.foryou.impl.DefaultForYouComponent
import com.tangem.features.foryou.impl.earn.DefaultEarnPotentialSupplier
import com.tangem.features.foryou.impl.experiment.DefaultTokenOutlookVariantSupplier
import com.tangem.features.foryou.impl.model.ForYouModel
import com.tangem.features.foryou.impl.toggles.DefaultForYouFeatureToggles
import com.tangem.features.foryou.impl.toggles.ForYouFeatureToggles
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.ClassKey
import dagger.multibindings.IntoMap
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
internal interface ForYouComponentModule {

    @Binds
    @Singleton
    fun bindForYouComponent(factory: DefaultForYouComponent.Factory): ForYouComponent.Factory

    @Binds
    @IntoMap
    @ClassKey(ForYouModel::class)
    fun bindForYouModel(impl: ForYouModel): Model

    @Binds
    @Singleton
    fun bindForYouFeatureToggles(impl: DefaultForYouFeatureToggles): ForYouFeatureToggles

    @Binds
    @Singleton
    fun bindTokenOutlookVariantSupplier(impl: DefaultTokenOutlookVariantSupplier): TokenOutlookVariantSupplier

    @Binds
    fun bindEarnPotentialSupplier(impl: DefaultEarnPotentialSupplier): EarnPotentialSupplier
}