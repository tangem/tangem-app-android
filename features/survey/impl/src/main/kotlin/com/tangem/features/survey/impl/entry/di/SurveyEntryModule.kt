package com.tangem.features.survey.impl.entry.di

import com.tangem.core.ui.decompose.FeatureComponentFactory
import com.tangem.features.survey.impl.entry.SurveyInnerComponentFactory
import com.tangem.features.survey.impl.entry.SurveyInnerRoute
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.ClassKey
import dagger.multibindings.IntoMap

@Module
@InstallIn(SingletonComponent::class)
internal interface SurveyEntryModule {

    @Binds
    @IntoMap
    @ClassKey(SurveyInnerRoute::class)
    fun bindInnerRouteFactory(factory: SurveyInnerComponentFactory): FeatureComponentFactory<*>
}