package com.tangem.store.features.shop.impl.di

import com.tangem.core.analytics.api.AppsFlyerLinkParamsHandler
import com.tangem.core.configtoggle.feature.FeatureTogglesManager
import com.tangem.domain.wallets.usecase.TangemShopOpener
import com.tangem.store.features.shop.api.ShopPromoCodesFeatureToggles
import com.tangem.store.features.shop.impl.DefaultShopPromoCodesFeatureToggles
import com.tangem.store.features.shop.impl.DefaultTangemShopOpener
import com.tangem.store.features.shop.impl.ShopPromoCodesLinkParamsHandler
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
internal interface ShopModule {

    @Binds
    @Singleton
    fun bindTangemShopOpener(impl: DefaultTangemShopOpener): TangemShopOpener

    @Binds
    @IntoSet
    fun bindAppsFlyerLinkParamsHandler(impl: ShopPromoCodesLinkParamsHandler): AppsFlyerLinkParamsHandler

    companion object {

        @Provides
        @Singleton
        fun provideShopPromoCodesFeatureToggles(
            featureTogglesManager: FeatureTogglesManager,
        ): ShopPromoCodesFeatureToggles {
            return DefaultShopPromoCodesFeatureToggles(featureTogglesManager)
        }
    }
}