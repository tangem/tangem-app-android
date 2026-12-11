package com.tangem.store.features.adoffer.impl.di

import com.tangem.core.analytics.api.AppsFlyerDeepLinkValueHandler
import com.tangem.core.analytics.api.AppsFlyerResponseHandler
import com.tangem.store.features.adoffer.api.AdOfferKeyReceiver
import com.tangem.store.features.adoffer.api.AdOfferService
import com.tangem.store.features.adoffer.api.AdOfferTesterTools
import com.tangem.store.features.adoffer.impl.DefaultAdOfferKeyReceiver
import com.tangem.store.features.adoffer.impl.DefaultAdOfferService
import com.tangem.store.features.adoffer.impl.DefaultAdOfferTesterTools
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
internal interface AdOfferModule {

    @Binds
    @Singleton
    fun bindAdOfferKeyReceiver(impl: DefaultAdOfferKeyReceiver): AdOfferKeyReceiver

    @Binds
    @IntoSet
    fun bindAppsFlyerDeepLinkValueHandler(impl: DefaultAdOfferKeyReceiver): AppsFlyerDeepLinkValueHandler

    @Binds
    @IntoSet
    fun bindAppsFlyerResponseHandler(impl: DefaultAdOfferKeyReceiver): AppsFlyerResponseHandler

    @Binds
    @Singleton
    fun bindAdOfferService(impl: DefaultAdOfferService): AdOfferService

    @Binds
    fun bindAdOfferTesterTools(impl: DefaultAdOfferTesterTools): AdOfferTesterTools
}