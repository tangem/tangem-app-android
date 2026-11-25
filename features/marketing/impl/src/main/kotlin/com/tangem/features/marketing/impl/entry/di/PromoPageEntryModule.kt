package com.tangem.features.marketing.impl.entry.di

import com.tangem.core.ui.decompose.FeatureComponentFactory
import com.tangem.features.marketing.api.promopage.PromoPageEntry
import com.tangem.features.marketing.impl.entry.DefaultPromoPageComponentFactory
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.ClassKey
import dagger.multibindings.IntoMap

@Module
@InstallIn(SingletonComponent::class)
internal interface PromoPageEntryModule {

    @Binds
    @IntoMap
    @ClassKey(PromoPageEntry::class)
    fun bindEntryFactory(factory: DefaultPromoPageComponentFactory): FeatureComponentFactory<*>
}