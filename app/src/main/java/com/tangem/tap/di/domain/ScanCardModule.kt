package com.tangem.tap.di.domain

import com.tangem.core.decompose.di.ModelComponent
import com.tangem.domain.card.ScanCardProcessor
import com.tangem.tap.domain.scanCard.DefaultScanCardProcessor
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn

/** Model-level, so the scan opens onboarding with the router of the screen that started it */
@Module
@InstallIn(ModelComponent::class)
internal interface ScanCardModule {

    @Binds
    fun bindScanCardProcessor(scanCardProcessor: DefaultScanCardProcessor): ScanCardProcessor
}