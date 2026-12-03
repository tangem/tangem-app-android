package com.tangem.data.polymarket.di

import com.tangem.data.polymarket.DefaultPolymarketBridgeRepository
import com.tangem.data.polymarket.DefaultPolymarketActivityRepository
import com.tangem.data.polymarket.DefaultPolymarketCryptoPriceRepository
import com.tangem.data.polymarket.DefaultPolymarketLiveScoresRepository
import com.tangem.data.polymarket.DefaultPolymarketLiveQuotesRepository
import com.tangem.data.polymarket.DefaultPolymarketRepository
import com.tangem.data.polymarket.DefaultPolymarketServerClock
import com.tangem.data.polymarket.DefaultPolymarketPriceHistoryRepository
import com.tangem.data.polymarket.DefaultPolymarketPositionsRepository
import com.tangem.data.polymarket.DefaultPolymarketRedeemRepository
import com.tangem.data.polymarket.DefaultPolymarketSessionKeyRepository
import com.tangem.data.polymarket.DefaultPolymarketWithdrawRepository
import com.tangem.data.polymarket.builder.DefaultPredictionTransferCallCodec
import com.tangem.data.polymarket.entity.DefaultPolymarketCollateralCurrencyFactory
import com.tangem.data.polymarket.derivation.DefaultPolymarketDepositWalletDeriver
import com.tangem.data.polymarket.derivation.DefaultPolymarketEoaDeriver
import com.tangem.data.polymarket.flow.DefaultPredictionAccountStatusFetcher
import com.tangem.data.polymarket.flow.DefaultPredictionAccountStatusProducer
import com.tangem.data.polymarket.price.DefaultPolymarketPriceCredentialsSource
import com.tangem.data.polymarket.quote.PolymarketQuoteStore
import com.tangem.data.polymarket.store.DefaultPolymarketBridgeAssetsStore
import com.tangem.data.polymarket.store.DefaultPredictionDepositAddressWriter
import com.tangem.data.polymarket.store.DefaultPredictionDepositRequisitesStore
import com.tangem.domain.polymarket.PolymarketBridgeAssetsStore
import com.tangem.domain.polymarket.PolymarketActivityRepository
import com.tangem.domain.polymarket.PolymarketCollateralCurrencyFactory
import com.tangem.domain.polymarket.PolymarketBridgeRepository
import com.tangem.domain.polymarket.PolymarketRedeemRepository
import com.tangem.domain.polymarket.PolymarketCryptoPriceRepository
import com.tangem.domain.polymarket.PolymarketLiveScoresRepository
import com.tangem.domain.polymarket.PolymarketLiveQuotesRepository
import com.tangem.domain.polymarket.PolymarketRepository
import com.tangem.domain.polymarket.PolymarketServerClock
import com.tangem.domain.polymarket.PolymarketPriceHistoryRepository
import com.tangem.domain.polymarket.PolymarketSessionKeyRepository
import com.tangem.domain.polymarket.PolymarketWithdrawRepository
import com.tangem.domain.polymarket.PredictionDepositAddressWriter
import com.tangem.domain.polymarket.PredictionDepositRequisitesStore
import com.tangem.domain.polymarket.PredictionWithdrawalStore
import com.tangem.domain.polymarket.PolymarketPositionsRepository
import com.tangem.domain.polymarket.derivation.PolymarketDepositWalletDeriver
import com.tangem.domain.polymarket.derivation.PolymarketEoaDeriver
import com.tangem.domain.polymarket.flow.DefaultPredictionFundingWindow
import com.tangem.domain.polymarket.flow.PredictionAccountStatusFetcher
import com.tangem.domain.polymarket.flow.PredictionAccountStatusProducer
import com.tangem.domain.polymarket.flow.PredictionAccountStatusSupplier
import com.tangem.domain.polymarket.flow.PredictionBalancePoller
import com.tangem.domain.polymarket.flow.PredictionFundingWindow
import com.tangem.domain.polymarket.flow.PredictionWithdrawalTracker
import com.tangem.domain.polymarket.interactor.SubmitPredictionWithdrawalInteractor
import com.tangem.domain.polymarket.model.PredictionBalancePollingConfig
import com.tangem.domain.polymarket.model.PredictionTransferCallCodec
import com.tangem.domain.polymarket.model.PredictionWithdrawalTrackingConfig
import com.tangem.domain.polymarket.usecase.GetPolymarketPriceHistoryUseCase
import com.tangem.domain.polymarket.usecase.GetPredictionWithdrawalStateUseCase
import com.tangem.domain.polymarket.usecase.ReconcilePredictionDepositsUseCase
import com.tangem.grow.datasource.polymarket.PolymarketApiResponseObserver
import com.tangem.grow.datasource.polymarket.socket.PolymarketPriceCredentialsSource
import com.tangem.utils.coroutines.AppCoroutineScope
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton
import kotlin.time.TimeSource

@Module
@InstallIn(SingletonComponent::class)
@Suppress("TooManyFunctions")
internal interface PolymarketDataModule {

    @Binds
    @Singleton
    fun bindPolymarketActivityRepository(impl: DefaultPolymarketActivityRepository): PolymarketActivityRepository

    @Binds
    @Singleton
    fun bindPolymarketPositionsRepository(impl: DefaultPolymarketPositionsRepository): PolymarketPositionsRepository

    @Binds
    @Singleton
    fun bindPolymarketRepository(impl: DefaultPolymarketRepository): PolymarketRepository

    @Binds
    fun bindServerClock(impl: DefaultPolymarketServerClock): PolymarketServerClock

    @Binds
    fun bindApiResponseObserver(impl: DefaultPolymarketServerClock): PolymarketApiResponseObserver

    @Binds
    fun bindPriceHistoryRepository(impl: DefaultPolymarketPriceHistoryRepository): PolymarketPriceHistoryRepository

    @Binds
    @Singleton
    fun bindPolymarketLiveScoresRepository(impl: DefaultPolymarketLiveScoresRepository): PolymarketLiveScoresRepository

    @Binds
    @Singleton
    fun bindLiveQuotesRepository(impl: DefaultPolymarketLiveQuotesRepository): PolymarketLiveQuotesRepository

    @Binds
    fun bindCryptoPriceRepository(impl: DefaultPolymarketCryptoPriceRepository): PolymarketCryptoPriceRepository

    @Binds
    fun bindPriceCredentialsSource(impl: DefaultPolymarketPriceCredentialsSource): PolymarketPriceCredentialsSource

    @Binds
    @Singleton
    fun bindPolymarketBridgeRepository(impl: DefaultPolymarketBridgeRepository): PolymarketBridgeRepository

    @Binds
    @Singleton
    fun bindPolymarketBridgeAssetsStore(impl: DefaultPolymarketBridgeAssetsStore): PolymarketBridgeAssetsStore

    @Binds
    @Singleton
    fun bindPolymarketCollateralCurrencyFactory(
        impl: DefaultPolymarketCollateralCurrencyFactory,
    ): PolymarketCollateralCurrencyFactory

    @Binds
    @Singleton
    fun bindPolymarketDepositWalletDeriver(impl: DefaultPolymarketDepositWalletDeriver): PolymarketDepositWalletDeriver

    @Binds
    @Singleton
    fun bindPolymarketEoaDeriver(impl: DefaultPolymarketEoaDeriver): PolymarketEoaDeriver

    @Binds
    @Singleton
    fun bindPredictionAccountStatusProducerFactory(
        impl: DefaultPredictionAccountStatusProducer.Factory,
    ): PredictionAccountStatusProducer.Factory

    @Binds
    @Singleton
    fun bindPredictionAccountStatusFetcher(impl: DefaultPredictionAccountStatusFetcher): PredictionAccountStatusFetcher

    @Binds
    @Singleton
    fun bindPredictionDepositRequisitesStore(
        impl: DefaultPredictionDepositRequisitesStore,
    ): PredictionDepositRequisitesStore

    @Binds
    @Singleton
    fun bindPredictionDepositAddressWriter(impl: DefaultPredictionDepositAddressWriter): PredictionDepositAddressWriter

    @Binds
    @Singleton
    fun bindPolymarketWithdrawRepository(impl: DefaultPolymarketWithdrawRepository): PolymarketWithdrawRepository

    @Binds
    @Singleton
    fun bindPolymarketSessionKeyRepository(impl: DefaultPolymarketSessionKeyRepository): PolymarketSessionKeyRepository

    @Binds
    @Singleton
    fun bindPolymarketRedeemRepository(impl: DefaultPolymarketRedeemRepository): PolymarketRedeemRepository

    @Binds
    @Singleton
    fun bindPredictionTransferCallCodec(impl: DefaultPredictionTransferCallCodec): PredictionTransferCallCodec

    companion object {

        @Provides
        fun providePriceHistoryUseCase(repository: PolymarketPriceHistoryRepository): GetPolymarketPriceHistoryUseCase =
            GetPolymarketPriceHistoryUseCase(repository)

        @Provides
        @Singleton
        fun provideQuoteStore(): PolymarketQuoteStore = PolymarketQuoteStore(TimeSource.Monotonic)

        @Provides
        @Singleton
        fun providePredictionAccountStatusSupplier(
            factory: PredictionAccountStatusProducer.Factory,
        ): PredictionAccountStatusSupplier {
            return object : PredictionAccountStatusSupplier(
                factory = factory,
                keyCreator = { params -> "prediction_account_status_${params.userWalletId.stringValue}" },
            ) {}
        }

        @Provides
        @Singleton
        fun providePredictionBalancePollingConfig(): PredictionBalancePollingConfig = PredictionBalancePollingConfig()

        @Provides
        @Singleton
        fun providePredictionBalancePoller(
            statusFetcher: PredictionAccountStatusFetcher,
            fundingWindow: PredictionFundingWindow,
            reconcileDeposits: ReconcilePredictionDepositsUseCase,
            config: PredictionBalancePollingConfig,
            appScope: AppCoroutineScope,
        ): PredictionBalancePoller = PredictionBalancePoller(
            statusFetcher = statusFetcher,
            fundingWindow = fundingWindow,
            reconcileDeposits = reconcileDeposits,
            config = config,
            appScope = appScope,
        )

        @Provides
        @Singleton
        fun providePredictionWithdrawalTrackingConfig(): PredictionWithdrawalTrackingConfig =
            PredictionWithdrawalTrackingConfig()

        @Provides
        @Singleton
        fun providePredictionWithdrawalTracker(
            store: PredictionWithdrawalStore,
            submitInteractor: SubmitPredictionWithdrawalInteractor,
            getState: GetPredictionWithdrawalStateUseCase,
            config: PredictionWithdrawalTrackingConfig,
            appScope: AppCoroutineScope,
        ): PredictionWithdrawalTracker = PredictionWithdrawalTracker(
            store = store,
            submitInteractor = submitInteractor,
            getState = getState,
            config = config,
            appScope = appScope,
        )

        @Provides
        @Singleton
        fun providePredictionFundingWindow(
            predictionAccountStatusSupplier: PredictionAccountStatusSupplier,
            reconcileDeposits: ReconcilePredictionDepositsUseCase,
            config: PredictionBalancePollingConfig,
            appScope: AppCoroutineScope,
        ): PredictionFundingWindow = DefaultPredictionFundingWindow(
            predictionAccountStatusSupplier = predictionAccountStatusSupplier,
            reconcileDeposits = reconcileDeposits,
            config = config,
            appScope = appScope,
        )
    }
}