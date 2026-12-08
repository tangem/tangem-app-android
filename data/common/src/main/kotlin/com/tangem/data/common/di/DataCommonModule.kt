package com.tangem.data.common.di

import com.tangem.blockchainsdk.utils.ExcludedBlockchains
import com.tangem.core.configtoggle.feature.FeatureTogglesManager
import com.tangem.data.common.account.SupportedAccountTypes
import com.tangem.data.common.account.WalletAccountsFetcher
import com.tangem.data.common.cache.etag.DefaultETagsStore
import com.tangem.data.common.cache.etag.ETagsStore
import com.tangem.data.common.cache.etag.WalletAccountsETags
import com.tangem.data.common.currency.*
import com.tangem.domain.common.tokens.CardCryptoCurrencyFactory
import com.tangem.data.common.quote.DefaultQuotesFetcher
import com.tangem.data.common.quote.QuotesFetcher
import com.tangem.data.common.wallet.DefaultWalletServerBinder
import com.tangem.data.common.wallet.WalletServerBinder
import com.tangem.datasource.api.tangemTech.TangemTechApi
import com.tangem.domain.appsflyer.repository.AppsFlyerRepository
import com.tangem.datasource.local.preferences.AppPreferencesStore
import com.tangem.domain.common.wallets.UserWalletsListRepository
import com.tangem.utils.coroutines.AppCoroutineScope
import com.tangem.domain.demo.models.DemoConfig
import com.tangem.domain.jointaccount.address.JointAccountSafeAddressResolver
import com.tangem.domain.walletmanager.WalletManagersFacade
import com.tangem.domain.wallets.repository.WalletsRepository
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import com.tangem.utils.retryer.RetryerPool
import dagger.Lazy
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
internal object DataCommonModule {

    @Provides
    @Singleton
    fun provideCardCryptoCurrencyFactory(
        excludedBlockchains: ExcludedBlockchains,
        userWalletsListRepository: UserWalletsListRepository,
        walletAccountsFetcher: WalletAccountsFetcher,
        responseCryptoCurrenciesFactory: ResponseCryptoCurrenciesFactory,
        supportedAccountTypes: SupportedAccountTypes,
    ): CardCryptoCurrencyFactory {
        return DefaultCardCryptoCurrencyFactory(
            demoConfig = DemoConfig,
            excludedBlockchains = excludedBlockchains,
            userWalletsListRepository = userWalletsListRepository,
            walletAccountsFetcher = walletAccountsFetcher,
            responseCryptoCurrenciesFactory = responseCryptoCurrenciesFactory,
            supportedAccountTypes = supportedAccountTypes,
        )
    }

    @Provides
    @Singleton
    fun provideUserTokensEncricher(
        walletsRepository: WalletsRepository,
        walletManagersFacade: WalletManagersFacade,
        dispatchers: CoroutineDispatcherProvider,
        jointAccountSafeAddressResolver: Lazy<JointAccountSafeAddressResolver>,
    ): UserTokensResponseAddressesEnricher {
        return UserTokensResponseAddressesEnricher(
            walletsRepository = walletsRepository,
            walletManagersFacade = walletManagersFacade,
            dispatchers = dispatchers,
            jointAccountSafeAddressResolver = jointAccountSafeAddressResolver,
        )
    }

    @Provides
    @Singleton
    fun provideUserTokensSaver(
        tangemTechApi: TangemTechApi,
        userWalletsListRepository: UserWalletsListRepository,
        dispatchers: CoroutineDispatcherProvider,
        addressesEnricher: UserTokensResponseAddressesEnricher,
        walletServerBinder: WalletServerBinder,
        appScope: AppCoroutineScope,
        walletAccountsETags: WalletAccountsETags,
        walletTokensLocalStore: WalletTokensLocalStore,
        supportedAccountTypes: SupportedAccountTypes,
        userTokensFeatureToggles: UserTokensFeatureToggles,
    ): UserTokensSaver {
        return UserTokensSaver(
            tangemTechApi = tangemTechApi,
            userWalletsListRepository = userWalletsListRepository,
            dispatchers = dispatchers,
            addressesEnricher = addressesEnricher,
            pushTokensRetryerPool = RetryerPool(
                coroutineScope = appScope,
            ),
            walletServerBinder = walletServerBinder,
            walletAccountsETags = walletAccountsETags,
            walletTokensLocalStore = walletTokensLocalStore,
            supportedAccountTypes = supportedAccountTypes,
            userTokensFeatureToggles = userTokensFeatureToggles,
        )
    }

    @Provides
    @Singleton
    fun provideUserTokensFeatureToggles(featureTogglesManager: FeatureTogglesManager): UserTokensFeatureToggles {
        return DefaultUserTokensFeatureToggles(featureTogglesManager = featureTogglesManager)
    }

    @Provides
    @Singleton
    fun provideQuotesFetcher(tangemTechApi: TangemTechApi, dispatchers: CoroutineDispatcherProvider): QuotesFetcher {
        return DefaultQuotesFetcher(tangemTechApi = tangemTechApi, dispatchers = dispatchers)
    }

    @Provides
    @Singleton
    fun provideETagsStore(appPreferencesStore: AppPreferencesStore): ETagsStore {
        return DefaultETagsStore(appPreferencesStore = appPreferencesStore)
    }

    @Provides
    @Singleton
    fun provideWalletServerBinder(
        userWalletsListRepository: UserWalletsListRepository,
        appsFlyerRepository: AppsFlyerRepository,
        tangemTechApi: TangemTechApi,
        dispatchers: CoroutineDispatcherProvider,
    ): WalletServerBinder {
        return DefaultWalletServerBinder(
            userWalletsListRepository = userWalletsListRepository,
            appsFlyerRepository = appsFlyerRepository,
            tangemTechApi = tangemTechApi,
            dispatchers = dispatchers,
        )
    }
}