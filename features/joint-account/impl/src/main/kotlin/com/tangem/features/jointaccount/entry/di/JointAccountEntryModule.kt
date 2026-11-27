package com.tangem.features.jointaccount.entry.di

import com.tangem.core.ui.decompose.FeatureComponentFactory
import com.tangem.features.jointaccount.JointAccountFeatureEntry
import com.tangem.features.jointaccount.entry.DefaultJointAccountComponentFactory
import com.tangem.features.jointaccount.entry.JointAccountInnerComponentFactory
import com.tangem.features.jointaccount.entry.JointAccountInnerRoute
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.ClassKey
import dagger.multibindings.IntoMap

@Module
@InstallIn(SingletonComponent::class)
internal interface JointAccountEntryModule {

    @Binds
    @IntoMap
    @ClassKey(JointAccountFeatureEntry::class)
    fun bindEntryFactory(factory: DefaultJointAccountComponentFactory): FeatureComponentFactory<*>

    @Binds
    @IntoMap
    @ClassKey(JointAccountInnerRoute::class)
    fun bindInnerRouteFactory(factory: JointAccountInnerComponentFactory): FeatureComponentFactory<*>
}