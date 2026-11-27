package com.tangem.tap.di

import android.content.Context
import com.tangem.core.analytics.api.AnalyticsExceptionHandler
import com.tangem.tap.common.deeplink.DefaultDeeplinkLauncher
import com.tangem.core.decompose.utils.ForegroundActivityProvider
import com.tangem.core.navigation.deeplink.DeeplinkLauncher
import com.tangem.core.navigation.finisher.AppFinisher
import com.tangem.core.navigation.url.UrlOpener
import com.tangem.domain.wallets.usecase.TangemShopOpener
import com.tangem.features.tester.api.TestPushEmitter
import com.tangem.tap.ForegroundActivityObserver
import com.tangem.utils.coroutines.AppCoroutineScope
import com.tangem.tap.common.finisher.AndroidAppFinisher
import com.tangem.tap.common.shop.DefaultShopPromoCodesFeatureToggles
import com.tangem.tap.common.shop.DefaultTangemShopOpener
import com.tangem.tap.common.shop.ShopPromoCodesFeatureToggles
import com.tangem.tap.common.url.CustomTabsUrlOpener
import com.tangem.tap.core.DefaultAppCoroutineScope
import com.tangem.tap.common.pushes.DefaultTestPushEmitter
import com.tangem.tap.data.DefaultAppInfoProvider
import com.tangem.utils.info.AppInfoProvider
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
internal interface UtilsModule {

    @Binds
    fun provideAppScope(defaultAppScope: DefaultAppCoroutineScope): AppCoroutineScope

    @Binds
    @Singleton
    fun bindAppInfoProvider(impl: DefaultAppInfoProvider): AppInfoProvider

    @Binds
    @Singleton
    fun bindTestPushEmitter(impl: DefaultTestPushEmitter): TestPushEmitter

    @Binds
    @Singleton
    fun bindForegroundActivityProvider(impl: ForegroundActivityObserver): ForegroundActivityProvider

    @Binds
    @Singleton
    fun bindTangemShopOpener(impl: DefaultTangemShopOpener): TangemShopOpener

    @Binds
    @Singleton
    fun bindShopPromoCodesFeatureToggles(impl: DefaultShopPromoCodesFeatureToggles): ShopPromoCodesFeatureToggles

    companion object {

        @Provides
        @Singleton
        fun provideUrlOpener(foregroundActivityProvider: ForegroundActivityProvider): UrlOpener =
            CustomTabsUrlOpener(foregroundActivityProvider)

        @Provides
        @Singleton
        fun provideAppFinisher(
            @ApplicationContext context: Context,
            foregroundActivityProvider: ForegroundActivityProvider,
        ): AppFinisher = AndroidAppFinisher(context, foregroundActivityProvider)

        @Provides
        @Singleton
        fun provideDeeplinkLauncher(
            @ApplicationContext context: Context,
            urlOpener: UrlOpener,
            analyticsExceptionHandler: AnalyticsExceptionHandler,
        ): DeeplinkLauncher = DefaultDeeplinkLauncher(context, urlOpener, analyticsExceptionHandler)
    }
}