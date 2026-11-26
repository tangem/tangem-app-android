package com.tangem.feature.qrscanning.entry.di

import com.tangem.core.ui.decompose.FeatureComponentFactory
import com.tangem.feature.qrscanning.QrScanningFeatureEntry
import com.tangem.feature.qrscanning.entry.DefaultQrScanningComponentFactory
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.ClassKey
import dagger.multibindings.IntoMap

@Module
@InstallIn(SingletonComponent::class)
internal interface QrScanningEntryModule {

    @Binds
    @IntoMap
    @ClassKey(QrScanningFeatureEntry::class)
    fun bindEntryFactory(factory: DefaultQrScanningComponentFactory): FeatureComponentFactory<*>
}