package com.tangem.tap.di.domain

import com.tangem.domain.polymarket.PolymarketBridgeRepository
import com.tangem.domain.polymarket.PolymarketCredentialsLock
import com.tangem.domain.polymarket.PolymarketActivityRepository
import com.tangem.domain.polymarket.PolymarketCredentialsStore
import com.tangem.domain.polymarket.PolymarketDepositWalletLock
import com.tangem.domain.polymarket.PolymarketCollateralCurrencyFactory
import com.tangem.domain.polymarket.PolymarketRedeemRepository
import com.tangem.domain.polymarket.PolymarketRepository
import com.tangem.domain.polymarket.PolymarketCryptoPriceRepository
import com.tangem.domain.polymarket.PolymarketLiveQuotesRepository
import com.tangem.domain.polymarket.PolymarketServerClock
import com.tangem.domain.polymarket.PolymarketSessionKeyRepository
import com.tangem.domain.polymarket.PolymarketPositionsRepository
import com.tangem.domain.polymarket.PolymarketWithdrawRepository
import com.tangem.domain.polymarket.PredictionWithdrawalStore
import com.tangem.domain.polymarket.asClock
import com.tangem.domain.polymarket.derivation.PolymarketDepositWalletDeriver
import com.tangem.domain.polymarket.derivation.PolymarketEoaDeriver
import com.tangem.domain.polymarket.flow.PredictionAccountStatusFetcher
import com.tangem.domain.polymarket.flow.DefaultPredictionPositionsUpdater
import com.tangem.domain.polymarket.flow.PredictionPositionsUpdateEmitter
import com.tangem.domain.polymarket.flow.PredictionPositionsUpdateListener
import com.tangem.domain.polymarket.interactor.GetPolymarketBalanceInteractor
import com.tangem.domain.polymarket.interactor.ManagePolymarketSessionKeyInteractor
import com.tangem.domain.polymarket.interactor.ReconcilePolymarketSessionKeysInteractor
import com.tangem.domain.polymarket.PolymarketHeldPositionsStore
import com.tangem.domain.polymarket.PolymarketOnboardedStore
import com.tangem.domain.polymarket.usecase.ObservePolymarketHeldPositionsUseCase
import com.tangem.domain.polymarket.usecase.ReportPolymarketOrderUseCase
import com.tangem.domain.polymarket.PredictionDepositAddressWriter
import com.tangem.domain.polymarket.PredictionDepositRequisitesStore
import com.tangem.domain.polymarket.interactor.RefreshPredictionDepositRequisitesInteractor
import com.tangem.domain.polymarket.interactor.RunPolymarketOnboardingInteractor
import com.tangem.domain.polymarket.interactor.SignPolymarketSessionKeyBatchesInteractor
import com.tangem.domain.polymarket.interactor.SignPredictionOrderInteractor
import com.tangem.domain.polymarket.interactor.SubmitPredictionClaimInteractor
import com.tangem.domain.polymarket.interactor.SubmitPredictionOrderInteractor
import com.tangem.domain.polymarket.interactor.SubmitPredictionWithdrawalInteractor
import com.tangem.domain.polymarket.model.PredictionTransferCallCodec
import com.tangem.domain.polymarket.signing.PolymarketSigningSession
import com.tangem.domain.polymarket.signing.PolymarketTypedDataSigner
import com.tangem.domain.polymarket.walletlink.PolymarketWalletRelinker
import com.tangem.domain.polymarket.usecase.AwaitDelayedPredictionOrderUseCase
import com.tangem.domain.polymarket.usecase.BuildPredictionOrderDraftUseCase
import com.tangem.domain.polymarket.usecase.CheckPolymarketGeoblockUseCase
import com.tangem.domain.polymarket.usecase.CheckPredictionBuyRefusalUseCase
import com.tangem.domain.polymarket.usecase.CheckPredictionSellRefusalUseCase
import com.tangem.domain.polymarket.usecase.CheckPredictionWithdrawAvailabilityUseCase
import com.tangem.domain.polymarket.usecase.CreatePolymarketPositionsSessionUseCase
import com.tangem.domain.polymarket.usecase.CreatePolymarketActivitySessionUseCase
import com.tangem.domain.polymarket.usecase.DeployDepositWalletUseCase
import com.tangem.domain.polymarket.usecase.DeriveApiCredentialsUseCase
import com.tangem.domain.polymarket.usecase.DerivePolymarketAddressesUseCase
import com.tangem.domain.polymarket.usecase.GetAllPolymarketActivityUseCase
import com.tangem.domain.polymarket.usecase.GetPolymarketApiCredentialsUseCase
import com.tangem.domain.polymarket.usecase.GetPolymarketCategoriesUseCase
import com.tangem.domain.polymarket.usecase.GetPolymarketCollateralCurrencyUseCase
import com.tangem.domain.polymarket.usecase.GetPolymarketEventUseCase
import com.tangem.domain.polymarket.usecase.GetPolymarketPositionUseCase
import com.tangem.domain.polymarket.usecase.GetPolymarketSoccerEventUseCase
import com.tangem.domain.polymarket.usecase.GetPolymarketEventsBatchFlowUseCase
import com.tangem.domain.polymarket.usecase.GetPolymarketRelayerNonceUseCase
import com.tangem.domain.polymarket.usecase.GetPredictionOrderMarketUseCase
import com.tangem.domain.polymarket.usecase.GetPredictionLiveBuyTermsUseCase
import com.tangem.domain.polymarket.usecase.GetPredictionOrderQuoteUseCase
import com.tangem.domain.polymarket.usecase.AwaitPredictionOrderWindowEndUseCase
import com.tangem.domain.polymarket.usecase.GetPredictionTradingPermissionUseCase
import com.tangem.domain.polymarket.usecase.GetPredictionWithdrawDestinationsUseCase
import com.tangem.domain.polymarket.usecase.GetPredictionWithdrawSourceStatusUseCase
import com.tangem.domain.polymarket.usecase.GetPredictionWithdrawalStateUseCase
import com.tangem.domain.polymarket.usecase.InvalidatePolymarketCredentialsUseCase
import com.tangem.domain.polymarket.usecase.ObservePolymarketCredentialsPresenceUseCase
import com.tangem.domain.polymarket.usecase.ObservePolymarketFastTradingUseCase
import com.tangem.domain.polymarket.usecase.ObservePolymarketFastTradingBannerUseCase
import com.tangem.domain.polymarket.usecase.DismissPolymarketFastTradingBannerUseCase
import com.tangem.domain.polymarket.usecase.ObservePolymarketSessionKeyOperationStateUseCase
import com.tangem.domain.polymarket.usecase.ObservePolymarketSessionKeyOperationUseCase
import com.tangem.domain.polymarket.usecase.ObservePredictionOrderSessionKeyWindowUseCase
import com.tangem.domain.polymarket.usecase.ObservePolymarketSessionKeyOutcomeUseCase
import com.tangem.domain.polymarket.usecase.ObservePolymarketCryptoPricesUseCase
import com.tangem.domain.polymarket.usecase.ObservePolymarketLiveQuotesUseCase
import com.tangem.domain.polymarket.usecase.ObservePredictionsFeedAvailabilityUseCase
import com.tangem.domain.polymarket.usecase.GetPolymarketEligibleWalletsUseCase
import com.tangem.domain.common.wallets.UserWalletsListRepository
import com.tangem.domain.polymarket.usecase.ReconcilePredictionDepositsUseCase
import com.tangem.domain.polymarket.usecase.SearchPolymarketEventsUseCase
import com.tangem.domain.polymarket.usecase.GetPolymarketWalletStatusUseCase
import com.tangem.domain.polymarket.usecase.PlacePredictionOrderUseCase
import com.tangem.domain.polymarket.usecase.RefreshPolymarketFastTradingUseCase
import com.tangem.domain.polymarket.usecase.StartPolymarketSessionKeyOperationUseCase
import com.tangem.domain.polymarket.usecase.AcknowledgePolymarketSessionKeyOutcomeUseCase
import com.tangem.domain.polymarket.sessionkey.PolymarketDeviceIdProvider
import com.tangem.domain.polymarket.sessionkey.PolymarketOnboardingAuthorizationSigning
import com.tangem.domain.polymarket.sessionkey.PolymarketPendingAuthorizationStore
import com.tangem.domain.polymarket.sessionkey.PolymarketSessionCredentialsProvider
import com.tangem.domain.polymarket.sessionkey.PolymarketSessionKeyStateService
import com.tangem.domain.polymarket.sessionkey.PolymarketFastTradingBannerStore
import com.tangem.domain.polymarket.sessionkey.PolymarketSessionKeyStore
import com.tangem.domain.polymarket.sessionkey.PolymarketSessionKeyTradingStore
import com.tangem.domain.polymarket.sessionkey.operation.PolymarketSessionKeyOperationRunner
import com.tangem.domain.polymarket.usecase.GetPredictionOrderSigningPreferenceUseCase
import com.tangem.domain.polymarket.usecase.GetPredictionOrderSigningRouteUseCase
import com.tangem.domain.polymarket.usecase.ConfirmPreparedSessionKeySigningUseCase
import com.tangem.domain.polymarket.usecase.PreparePredictionOrderSessionKeySigningUseCase
import com.tangem.domain.polymarket.usecase.ReportPolymarketSessionKeyRefusedUseCase
import com.tangem.domain.polymarket.usecase.SubmitApprovalsUseCase
import com.tangem.domain.polymarket.usecase.SyncBalanceAllowanceUseCase
import com.tangem.domain.polymarket.usecase.ValidatePredictionOrderUseCase
import com.tangem.utils.coroutines.AppCoroutineScope
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
@Suppress("TooManyFunctions", "LargeClass")
internal object PolymarketDomainModule {

    @Provides
    fun provideObservePolymarketLiveQuotesUseCase(
        repository: PolymarketLiveQuotesRepository,
    ): ObservePolymarketLiveQuotesUseCase = ObservePolymarketLiveQuotesUseCase(repository)

    @Provides
    fun provideObservePolymarketCryptoPricesUseCase(
        repository: PolymarketCryptoPriceRepository,
    ): ObservePolymarketCryptoPricesUseCase = ObservePolymarketCryptoPricesUseCase(repository)

    @Provides
    @Singleton
    fun provideCreatePolymarketActivitySessionUseCase(
        repository: PolymarketActivityRepository,
        deriveAddresses: DerivePolymarketAddressesUseCase,
        dispatchers: CoroutineDispatcherProvider,
    ): CreatePolymarketActivitySessionUseCase = CreatePolymarketActivitySessionUseCase(
        repository = repository,
        deriveAddresses = deriveAddresses,
        dispatchers = dispatchers,
    )

    @Provides
    @Singleton
    fun provideGetAllPolymarketActivityUseCase(
        repository: PolymarketActivityRepository,
        deriveAddresses: DerivePolymarketAddressesUseCase,
    ): GetAllPolymarketActivityUseCase = GetAllPolymarketActivityUseCase(
        repository = repository,
        deriveAddresses = deriveAddresses,
    )

    @Provides
    @Singleton
    fun provideCreatePolymarketPositionsSessionUseCase(
        repository: PolymarketPositionsRepository,
        deriveAddresses: DerivePolymarketAddressesUseCase,
        updateListener: PredictionPositionsUpdateListener,
        dispatchers: CoroutineDispatcherProvider,
    ): CreatePolymarketPositionsSessionUseCase = CreatePolymarketPositionsSessionUseCase(
        repository = repository,
        deriveAddresses = deriveAddresses,
        updateListener = updateListener,
        dispatchers = dispatchers,
    )

    @Provides
    @Singleton
    fun providePredictionPositionsUpdater(): DefaultPredictionPositionsUpdater = DefaultPredictionPositionsUpdater()

    @Provides
    @Singleton
    fun providePredictionPositionsUpdateEmitter(
        impl: DefaultPredictionPositionsUpdater,
    ): PredictionPositionsUpdateEmitter = impl

    @Provides
    @Singleton
    fun providePredictionPositionsUpdateListener(
        impl: DefaultPredictionPositionsUpdater,
    ): PredictionPositionsUpdateListener = impl

    @Provides
    fun provideObservePolymarketHeldPositionsUseCase(
        store: PolymarketHeldPositionsStore,
        repository: PolymarketPositionsRepository,
        deriveAddresses: DerivePolymarketAddressesUseCase,
        updateListener: PredictionPositionsUpdateListener,
        dispatchers: CoroutineDispatcherProvider,
    ): ObservePolymarketHeldPositionsUseCase = ObservePolymarketHeldPositionsUseCase(
        store = store,
        repository = repository,
        deriveAddresses = deriveAddresses,
        updateListener = updateListener,
        dispatchers = dispatchers,
    )

    @Provides
    fun provideReportPolymarketOrderUseCase(
        store: PolymarketHeldPositionsStore,
        positionsUpdateEmitter: PredictionPositionsUpdateEmitter,
    ): ReportPolymarketOrderUseCase = ReportPolymarketOrderUseCase(
        store = store,
        positionsUpdateEmitter = positionsUpdateEmitter,
    )

    @Provides
    @Singleton
    fun provideGetPolymarketEventsBatchFlowUseCase(
        polymarketRepository: PolymarketRepository,
    ): GetPolymarketEventsBatchFlowUseCase {
        return GetPolymarketEventsBatchFlowUseCase(polymarketRepository = polymarketRepository)
    }

    @Provides
    @Singleton
    fun provideGetPolymarketCollateralCurrencyUseCase(
        collateralCurrencyFactory: PolymarketCollateralCurrencyFactory,
    ): GetPolymarketCollateralCurrencyUseCase {
        return GetPolymarketCollateralCurrencyUseCase(collateralCurrencyFactory = collateralCurrencyFactory)
    }

    @Provides
    @Singleton
    fun provideGetPolymarketEventUseCase(polymarketRepository: PolymarketRepository): GetPolymarketEventUseCase {
        return GetPolymarketEventUseCase(polymarketRepository = polymarketRepository)
    }

    @Provides
    @Singleton
    fun provideGetPolymarketSoccerEventUseCase(
        polymarketRepository: PolymarketRepository,
    ): GetPolymarketSoccerEventUseCase {
        return GetPolymarketSoccerEventUseCase(polymarketRepository = polymarketRepository)
    }

    @Provides
    @Singleton
    fun provideSearchPolymarketEventsUseCase(
        polymarketRepository: PolymarketRepository,
    ): SearchPolymarketEventsUseCase {
        return SearchPolymarketEventsUseCase(polymarketRepository = polymarketRepository)
    }

    @Provides
    @Singleton
    fun provideGetPolymarketCategoriesUseCase(
        polymarketRepository: PolymarketRepository,
    ): GetPolymarketCategoriesUseCase {
        return GetPolymarketCategoriesUseCase(polymarketRepository = polymarketRepository)
    }

    @Provides
    @Singleton
    fun provideCheckPolymarketGeoblockUseCase(
        polymarketRepository: PolymarketRepository,
    ): CheckPolymarketGeoblockUseCase = CheckPolymarketGeoblockUseCase(polymarketRepository = polymarketRepository)

    @Provides
    @Singleton
    fun provideGetPredictionTradingPermissionUseCase(
        checkPolymarketGeoblockUseCase: CheckPolymarketGeoblockUseCase,
    ): GetPredictionTradingPermissionUseCase = GetPredictionTradingPermissionUseCase(
        checkGeoblock = checkPolymarketGeoblockUseCase,
    )

    @Provides
    @Singleton
    fun provideGetPredictionOrderMarketUseCase(
        getPolymarketEventUseCase: GetPolymarketEventUseCase,
        getPolymarketSoccerEventUseCase: GetPolymarketSoccerEventUseCase,
    ): GetPredictionOrderMarketUseCase = GetPredictionOrderMarketUseCase(
        getEvent = getPolymarketEventUseCase,
        getSoccerEvent = getPolymarketSoccerEventUseCase,
    )

    @Provides
    @Singleton
    fun provideAwaitPredictionOrderWindowEndUseCase(
        clock: PolymarketServerClock,
    ): AwaitPredictionOrderWindowEndUseCase = AwaitPredictionOrderWindowEndUseCase(clock = clock)

    @Provides
    @Singleton
    fun provideGetPredictionLiveBuyTermsUseCase(
        polymarketRepository: PolymarketRepository,
        getPredictionOrderQuoteUseCase: GetPredictionOrderQuoteUseCase,
    ): GetPredictionLiveBuyTermsUseCase = GetPredictionLiveBuyTermsUseCase(
        repository = polymarketRepository,
        getQuote = getPredictionOrderQuoteUseCase,
    )

    @Provides
    @Singleton
    fun provideGetPolymarketPositionUseCase(
        deriveAddresses: DerivePolymarketAddressesUseCase,
        repository: PolymarketPositionsRepository,
    ): GetPolymarketPositionUseCase = GetPolymarketPositionUseCase(
        deriveAddresses = deriveAddresses,
        repository = repository,
    )

    @Provides
    @Singleton
    fun provideGetPolymarketRelayerNonceUseCase(
        polymarketRepository: PolymarketRepository,
    ): GetPolymarketRelayerNonceUseCase = GetPolymarketRelayerNonceUseCase(
        polymarketRepository = polymarketRepository,
    )

    @Provides
    @Singleton
    fun provideDerivePolymarketAddressesUseCase(
        eoaDeriver: PolymarketEoaDeriver,
        depositWalletDeriver: PolymarketDepositWalletDeriver,
    ): DerivePolymarketAddressesUseCase = DerivePolymarketAddressesUseCase(
        eoaDeriver = eoaDeriver,
        depositWalletDeriver = depositWalletDeriver,
    )

    @Provides
    @Singleton
    fun provideGetPolymarketWalletStatusUseCase(
        polymarketRepository: PolymarketRepository,
    ): GetPolymarketWalletStatusUseCase = GetPolymarketWalletStatusUseCase(
        polymarketRepository = polymarketRepository,
    )

    @Provides
    @Singleton
    fun provideDeployDepositWalletUseCase(polymarketRepository: PolymarketRepository): DeployDepositWalletUseCase =
        DeployDepositWalletUseCase(
            polymarketRepository = polymarketRepository,
        )

    @Provides
    @Singleton
    fun provideGetPolymarketApiCredentialsUseCase(
        credentialsStore: PolymarketCredentialsStore,
    ): GetPolymarketApiCredentialsUseCase = GetPolymarketApiCredentialsUseCase(
        credentialsStore = credentialsStore,
    )

    @Provides
    @Singleton
    fun provideInvalidatePolymarketCredentialsUseCase(
        credentialsStore: PolymarketCredentialsStore,
    ): InvalidatePolymarketCredentialsUseCase = InvalidatePolymarketCredentialsUseCase(
        credentialsStore = credentialsStore,
    )

    @Provides
    @Singleton
    fun provideObservePolymarketCredentialsPresenceUseCase(
        credentialsStore: PolymarketCredentialsStore,
    ): ObservePolymarketCredentialsPresenceUseCase = ObservePolymarketCredentialsPresenceUseCase(
        credentialsStore = credentialsStore,
    )

    @Provides
    @Singleton
    fun provideDeriveApiCredentialsUseCase(
        polymarketRepository: PolymarketRepository,
        credentialsStore: PolymarketCredentialsStore,
        credentialsLock: PolymarketCredentialsLock,
    ): DeriveApiCredentialsUseCase = DeriveApiCredentialsUseCase(
        polymarketRepository = polymarketRepository,
        credentialsStore = credentialsStore,
        credentialsLock = credentialsLock,
    )

    @Provides
    @Singleton
    fun providePolymarketCredentialsLock(): PolymarketCredentialsLock = PolymarketCredentialsLock()

    @Provides
    @Singleton
    fun provideSubmitApprovalsUseCase(polymarketRepository: PolymarketRepository): SubmitApprovalsUseCase =
        SubmitApprovalsUseCase(polymarketRepository = polymarketRepository)

    @Provides
    @Singleton
    fun provideSyncBalanceAllowanceUseCase(polymarketRepository: PolymarketRepository): SyncBalanceAllowanceUseCase =
        SyncBalanceAllowanceUseCase(polymarketRepository = polymarketRepository)

    @Provides
    @Singleton
    fun provideBuildPredictionOrderDraftUseCase(): BuildPredictionOrderDraftUseCase = BuildPredictionOrderDraftUseCase()

    @Provides
    @Singleton
    fun provideValidatePredictionOrderUseCase(): ValidatePredictionOrderUseCase = ValidatePredictionOrderUseCase()

    @Provides
    @Singleton
    fun provideSignPredictionOrderInteractor(
        buildDraft: BuildPredictionOrderDraftUseCase,
        validateOrder: ValidatePredictionOrderUseCase,
        signer: PolymarketTypedDataSigner,
    ): SignPredictionOrderInteractor = SignPredictionOrderInteractor(
        buildDraft = buildDraft,
        validateOrder = validateOrder,
        signer = signer,
    )

    @Provides
    @Singleton
    fun providePlacePredictionOrderUseCase(
        polymarketRepository: PolymarketRepository,
        getApiCredentials: GetPolymarketApiCredentialsUseCase,
        invalidateCredentials: InvalidatePolymarketCredentialsUseCase,
        credentialsLock: PolymarketCredentialsLock,
        sessionCredentialsProvider: PolymarketSessionCredentialsProvider,
        clock: PolymarketServerClock,
    ): PlacePredictionOrderUseCase = PlacePredictionOrderUseCase(
        polymarketRepository = polymarketRepository,
        getApiCredentials = getApiCredentials,
        invalidateCredentials = invalidateCredentials,
        credentialsLock = credentialsLock,
        sessionCredentialsProvider = sessionCredentialsProvider,
        clock = clock,
    )

    @Provides
    @Singleton
    fun provideGetPredictionOrderSigningRouteUseCase(
        polymarketRepository: PolymarketRepository,
        sessionKeyStore: PolymarketSessionKeyStore,
        tradingStore: PolymarketSessionKeyTradingStore,
        sessionCredentialsProvider: PolymarketSessionCredentialsProvider,
        operationRunner: PolymarketSessionKeyOperationRunner,
        serverClock: PolymarketServerClock,
    ): GetPredictionOrderSigningRouteUseCase = GetPredictionOrderSigningRouteUseCase(
        polymarketRepository = polymarketRepository,
        sessionKeyStore = sessionKeyStore,
        tradingStore = tradingStore,
        sessionCredentialsProvider = sessionCredentialsProvider,
        operationRunner = operationRunner,
        clock = serverClock.asClock(),
    )

    @Provides
    @Singleton
    fun provideReportPolymarketSessionKeyRefusedUseCase(
        tradingStore: PolymarketSessionKeyTradingStore,
        stateService: PolymarketSessionKeyStateService,
    ): ReportPolymarketSessionKeyRefusedUseCase = ReportPolymarketSessionKeyRefusedUseCase(
        tradingStore = tradingStore,
        stateService = stateService,
    )

    @Provides
    @Singleton
    fun provideGetPredictionOrderSigningPreferenceUseCase(): GetPredictionOrderSigningPreferenceUseCase =
        GetPredictionOrderSigningPreferenceUseCase()

    @Provides
    @Singleton
    fun provideObservePredictionOrderSessionKeyWindowUseCase(
        stateService: PolymarketSessionKeyStateService,
        operationRunner: PolymarketSessionKeyOperationRunner,
        tradingStore: PolymarketSessionKeyTradingStore,
        prepareSigning: PreparePredictionOrderSessionKeySigningUseCase,
        serverClock: PolymarketServerClock,
    ): ObservePredictionOrderSessionKeyWindowUseCase = ObservePredictionOrderSessionKeyWindowUseCase(
        stateService = stateService,
        operationRunner = operationRunner,
        tradingStore = tradingStore,
        prepareSigning = prepareSigning,
        clock = serverClock.asClock(),
    )

    @Provides
    @Singleton
    fun providePreparePredictionOrderSessionKeySigningUseCase(
        sessionCredentialsProvider: PolymarketSessionCredentialsProvider,
    ): PreparePredictionOrderSessionKeySigningUseCase = PreparePredictionOrderSessionKeySigningUseCase(
        sessionCredentialsProvider = sessionCredentialsProvider,
    )

    @Provides
    @Singleton
    fun provideConfirmPreparedSessionKeySigningUseCase(
        tradingStore: PolymarketSessionKeyTradingStore,
        operationRunner: PolymarketSessionKeyOperationRunner,
        serverClock: PolymarketServerClock,
    ): ConfirmPreparedSessionKeySigningUseCase = ConfirmPreparedSessionKeySigningUseCase(
        tradingStore = tradingStore,
        operationRunner = operationRunner,
        clock = serverClock.asClock(),
    )

    @Provides
    @Singleton
    fun provideSubmitPredictionOrderInteractor(
        signOrder: SignPredictionOrderInteractor,
        placeOrder: PlacePredictionOrderUseCase,
        getSigningRoute: GetPredictionOrderSigningRouteUseCase,
        confirmPreparedSigning: ConfirmPreparedSessionKeySigningUseCase,
        reportSessionKeyRefused: ReportPolymarketSessionKeyRefusedUseCase,
        operationRunner: PolymarketSessionKeyOperationRunner,
        clock: PolymarketServerClock,
    ): SubmitPredictionOrderInteractor = SubmitPredictionOrderInteractor(
        signOrder = signOrder,
        placeOrder = placeOrder,
        getSigningRoute = getSigningRoute,
        confirmPreparedSigning = confirmPreparedSigning,
        reportSessionKeyRefused = reportSessionKeyRefused,
        operationRunner = operationRunner,
        clock = clock,
    )

    @Provides
    @Singleton
    fun provideAwaitDelayedPredictionOrderUseCase(
        polymarketRepository: PolymarketRepository,
        getApiCredentials: GetPolymarketApiCredentialsUseCase,
    ): AwaitDelayedPredictionOrderUseCase = AwaitDelayedPredictionOrderUseCase(
        polymarketRepository = polymarketRepository,
        getApiCredentials = getApiCredentials,
    )

    @Provides
    @Singleton
    fun provideGetPolymarketBalanceInteractor(
        polymarketRepository: PolymarketRepository,
        getApiCredentials: GetPolymarketApiCredentialsUseCase,
        invalidateCredentials: InvalidatePolymarketCredentialsUseCase,
        credentialsLock: PolymarketCredentialsLock,
    ): GetPolymarketBalanceInteractor = GetPolymarketBalanceInteractor(
        polymarketRepository = polymarketRepository,
        getApiCredentials = getApiCredentials,
        invalidateCredentials = invalidateCredentials,
        credentialsLock = credentialsLock,
    )

    @Provides
    @Singleton
    @Suppress("LongParameterList")
    fun provideRunPolymarketOnboardingInteractor(
        signingSession: PolymarketSigningSession,
        deriveAddresses: DerivePolymarketAddressesUseCase,
        getWalletStatus: GetPolymarketWalletStatusUseCase,
        getRelayerNonce: GetPolymarketRelayerNonceUseCase,
        deployDepositWallet: DeployDepositWalletUseCase,
        getApiCredentials: GetPolymarketApiCredentialsUseCase,
        deriveApiCredentials: DeriveApiCredentialsUseCase,
        submitApprovals: SubmitApprovalsUseCase,
        syncBalanceAllowance: SyncBalanceAllowanceUseCase,
        polymarketOnboardedStore: PolymarketOnboardedStore,
        predictionAccountStatusFetcher: PredictionAccountStatusFetcher,
        fastTradingSigning: PolymarketOnboardingAuthorizationSigning,
        walletRelinker: PolymarketWalletRelinker,
        depositWalletLock: PolymarketDepositWalletLock,
        serverClock: PolymarketServerClock,
    ): RunPolymarketOnboardingInteractor = RunPolymarketOnboardingInteractor(
        signingSession = signingSession,
        deriveAddresses = deriveAddresses,
        getWalletStatus = getWalletStatus,
        getRelayerNonce = getRelayerNonce,
        deployDepositWallet = deployDepositWallet,
        getApiCredentials = getApiCredentials,
        deriveApiCredentials = deriveApiCredentials,
        submitApprovals = submitApprovals,
        syncBalanceAllowance = syncBalanceAllowance,
        polymarketOnboardedStore = polymarketOnboardedStore,
        predictionAccountStatusFetcher = predictionAccountStatusFetcher,
        fastTradingSigning = fastTradingSigning,
        walletRelinker = walletRelinker,
        depositWalletLock = depositWalletLock,
        clock = serverClock.asClock(),
    )

    @Provides
    @Singleton
    fun providePolymarketOnboardingAuthorizationSigning(
        sessionKeyStore: PolymarketSessionKeyStore,
        deviceIdProvider: PolymarketDeviceIdProvider,
        getRelayerNonce: GetPolymarketRelayerNonceUseCase,
        serverClock: PolymarketServerClock,
    ): PolymarketOnboardingAuthorizationSigning = PolymarketOnboardingAuthorizationSigning(
        sessionKeyStore = sessionKeyStore,
        deviceIdProvider = deviceIdProvider,
        getRelayerNonce = getRelayerNonce,
        clock = serverClock.asClock(),
    )

    @Provides
    @Singleton
    fun provideRefreshPredictionDepositRequisitesInteractor(
        bridgeRepository: PolymarketBridgeRepository,
        deriveAddresses: DerivePolymarketAddressesUseCase,
        requisitesStore: PredictionDepositRequisitesStore,
        depositAddressWriter: PredictionDepositAddressWriter,
    ): RefreshPredictionDepositRequisitesInteractor = RefreshPredictionDepositRequisitesInteractor(
        bridgeRepository = bridgeRepository,
        deriveAddresses = deriveAddresses,
        requisitesStore = requisitesStore,
        depositAddressWriter = depositAddressWriter,
    )

    @Provides
    @Singleton
    fun provideCheckPredictionBuyRefusalUseCase(
        getBalance: GetPolymarketBalanceInteractor,
    ): CheckPredictionBuyRefusalUseCase = CheckPredictionBuyRefusalUseCase(getBalance = getBalance)

    @Provides
    @Singleton
    fun provideCheckPredictionSellRefusalUseCase(
        positionsRepository: PolymarketPositionsRepository,
    ): CheckPredictionSellRefusalUseCase = CheckPredictionSellRefusalUseCase(positionsRepository = positionsRepository)

    @Provides
    @Singleton
    fun provideCheckPredictionWithdrawAvailabilityUseCase(
        bridgeRepository: PolymarketBridgeRepository,
        deriveAddresses: DerivePolymarketAddressesUseCase,
    ): CheckPredictionWithdrawAvailabilityUseCase = CheckPredictionWithdrawAvailabilityUseCase(
        bridgeRepository = bridgeRepository,
        deriveAddresses = deriveAddresses,
    )

    @Provides
    @Singleton
    fun provideGetPredictionWithdrawSourceStatusUseCase(
        deriveAddresses: DerivePolymarketAddressesUseCase,
    ): GetPredictionWithdrawSourceStatusUseCase = GetPredictionWithdrawSourceStatusUseCase(
        deriveAddresses = deriveAddresses,
    )

    @Provides
    @Singleton
    fun provideReconcilePredictionDepositsUseCase(
        activityRepository: PolymarketActivityRepository,
        deriveAddresses: DerivePolymarketAddressesUseCase,
    ): ReconcilePredictionDepositsUseCase = ReconcilePredictionDepositsUseCase(
        activityRepository = activityRepository,
        deriveAddresses = deriveAddresses,
    )

    @Provides
    @Singleton
    fun provideGetPredictionWithdrawDestinationsUseCase(
        bridgeRepository: PolymarketBridgeRepository,
        collateralCurrencyFactory: PolymarketCollateralCurrencyFactory,
    ): GetPredictionWithdrawDestinationsUseCase = GetPredictionWithdrawDestinationsUseCase(
        bridgeRepository = bridgeRepository,
        collateralCurrencyFactory = collateralCurrencyFactory,
    )

    @Provides
    @Singleton
    fun provideGetPredictionWithdrawalStateUseCase(
        withdrawRepository: PolymarketWithdrawRepository,
    ): GetPredictionWithdrawalStateUseCase = GetPredictionWithdrawalStateUseCase(
        repository = withdrawRepository,
    )

    @Provides
    @Singleton
    fun provideSubmitPredictionWithdrawalInteractor(
        bridgeRepository: PolymarketBridgeRepository,
        withdrawRepository: PolymarketWithdrawRepository,
        polymarketRepository: PolymarketRepository,
        signer: PolymarketTypedDataSigner,
        store: PredictionWithdrawalStore,
        codec: PredictionTransferCallCodec,
        depositWalletLock: PolymarketDepositWalletLock,
        walletRelinker: PolymarketWalletRelinker,
        serverClock: PolymarketServerClock,
    ): SubmitPredictionWithdrawalInteractor = SubmitPredictionWithdrawalInteractor(
        bridgeRepository = bridgeRepository,
        withdrawRepository = withdrawRepository,
        polymarketRepository = polymarketRepository,
        signer = signer,
        store = store,
        codec = codec,
        depositWalletLock = depositWalletLock,
        walletRelinker = walletRelinker,
        clock = serverClock.asClock(),
    )

    @Provides
    @Singleton
    fun provideSubmitPredictionClaimInteractor(
        redeemRepository: PolymarketRedeemRepository,
        polymarketRepository: PolymarketRepository,
        positionsRepository: PolymarketPositionsRepository,
        signer: PolymarketTypedDataSigner,
        depositWalletLock: PolymarketDepositWalletLock,
        serverClock: PolymarketServerClock,
    ): SubmitPredictionClaimInteractor = SubmitPredictionClaimInteractor(
        redeemRepository = redeemRepository,
        polymarketRepository = polymarketRepository,
        positionsRepository = positionsRepository,
        signer = signer,
        depositWalletLock = depositWalletLock,
        currentTimeMillis = serverClock::nowMillis,
    )

    @Provides
    @Singleton
    fun providePolymarketDepositWalletLock(
        pendingAuthorizations: PolymarketPendingAuthorizationStore,
        withdrawalStore: PredictionWithdrawalStore,
        appCoroutineScope: AppCoroutineScope,
        serverClock: PolymarketServerClock,
    ): PolymarketDepositWalletLock = PolymarketDepositWalletLock(
        pendingAuthorizations = pendingAuthorizations,
        withdrawals = withdrawalStore,
        appScope = appCoroutineScope,
        clock = serverClock.asClock(),
    )

    @Provides
    @Singleton
    fun provideSignPolymarketSessionKeyBatchesInteractor(
        signingSession: PolymarketSigningSession,
        deriveAddresses: DerivePolymarketAddressesUseCase,
        getRelayerNonce: GetPolymarketRelayerNonceUseCase,
        getApiCredentials: GetPolymarketApiCredentialsUseCase,
        serverClock: PolymarketServerClock,
    ): SignPolymarketSessionKeyBatchesInteractor = SignPolymarketSessionKeyBatchesInteractor(
        signingSession = signingSession,
        deriveAddresses = deriveAddresses,
        getRelayerNonce = getRelayerNonce,
        getApiCredentials = getApiCredentials,
        clock = serverClock.asClock(),
    )

    @Provides
    @Singleton
    fun provideManagePolymarketSessionKeyInteractor(
        signBatches: SignPolymarketSessionKeyBatchesInteractor,
        sessionKeyRepository: PolymarketSessionKeyRepository,
        polymarketRepository: PolymarketRepository,
        sessionKeyStore: PolymarketSessionKeyStore,
        deviceIdProvider: PolymarketDeviceIdProvider,
        sessionCredentialsProvider: PolymarketSessionCredentialsProvider,
        tradingStore: PolymarketSessionKeyTradingStore,
        getApiCredentials: GetPolymarketApiCredentialsUseCase,
        deriveApiCredentials: DeriveApiCredentialsUseCase,
        depositWalletLock: PolymarketDepositWalletLock,
        pendingAuthorizations: PolymarketPendingAuthorizationStore,
        walletRelinker: PolymarketWalletRelinker,
        serverClock: PolymarketServerClock,
    ): ManagePolymarketSessionKeyInteractor = ManagePolymarketSessionKeyInteractor(
        signBatches = signBatches,
        sessionKeyRepository = sessionKeyRepository,
        polymarketRepository = polymarketRepository,
        sessionKeyStore = sessionKeyStore,
        deviceIdProvider = deviceIdProvider,
        sessionCredentialsProvider = sessionCredentialsProvider,
        tradingStore = tradingStore,
        getApiCredentials = getApiCredentials,
        deriveApiCredentials = deriveApiCredentials,
        depositWalletLock = depositWalletLock,
        pendingAuthorizations = pendingAuthorizations,
        walletRelinker = walletRelinker,
        clock = serverClock.asClock(),
    )

    @Provides
    @Singleton
    fun provideReconcilePolymarketSessionKeysInteractor(
        polymarketRepository: PolymarketRepository,
        sessionKeyRepository: PolymarketSessionKeyRepository,
        sessionKeyStore: PolymarketSessionKeyStore,
        deviceIdProvider: PolymarketDeviceIdProvider,
        tradingStore: PolymarketSessionKeyTradingStore,
        deriveAddresses: DerivePolymarketAddressesUseCase,
        getApiCredentials: GetPolymarketApiCredentialsUseCase,
        serverClock: PolymarketServerClock,
    ): ReconcilePolymarketSessionKeysInteractor = ReconcilePolymarketSessionKeysInteractor(
        polymarketRepository = polymarketRepository,
        sessionKeyRepository = sessionKeyRepository,
        sessionKeyStore = sessionKeyStore,
        deviceIdProvider = deviceIdProvider,
        tradingStore = tradingStore,
        deriveAddresses = deriveAddresses,
        getApiCredentials = getApiCredentials,
        clock = serverClock.asClock(),
    )

    @Provides
    @Singleton
    fun providePolymarketSessionKeyStateService(
        reconcile: ReconcilePolymarketSessionKeysInteractor,
        appCoroutineScope: AppCoroutineScope,
        serverClock: PolymarketServerClock,
    ): PolymarketSessionKeyStateService = PolymarketSessionKeyStateService(
        reconcile = reconcile,
        scope = appCoroutineScope,
        clock = serverClock.asClock(),
    )

    @Provides
    @Singleton
    fun providePolymarketSessionKeyOperationRunner(
        manage: ManagePolymarketSessionKeyInteractor,
        stateService: PolymarketSessionKeyStateService,
        sessionKeyStore: PolymarketSessionKeyStore,
        bannerStore: PolymarketFastTradingBannerStore,
        pendingAuthorizations: PolymarketPendingAuthorizationStore,
        tradingStore: PolymarketSessionKeyTradingStore,
        appCoroutineScope: AppCoroutineScope,
        serverClock: PolymarketServerClock,
    ): PolymarketSessionKeyOperationRunner = PolymarketSessionKeyOperationRunner(
        manage = manage,
        stateService = stateService,
        sessionKeyStore = sessionKeyStore,
        bannerStore = bannerStore,
        pendingAuthorizations = pendingAuthorizations,
        tradingStore = tradingStore,
        appScope = appCoroutineScope,
        clock = serverClock.asClock(),
    )

    @Provides
    @Singleton
    fun provideObservePolymarketFastTradingUseCase(
        stateService: PolymarketSessionKeyStateService,
        runner: PolymarketSessionKeyOperationRunner,
    ): ObservePolymarketFastTradingUseCase = ObservePolymarketFastTradingUseCase(
        stateService = stateService,
        runner = runner,
    )

    @Provides
    @Singleton
    fun provideObservePredictionsFeedAvailabilityUseCase(
        userWalletsListRepository: UserWalletsListRepository,
        getPolymarketEligibleWallets: GetPolymarketEligibleWalletsUseCase,
        polymarketOnboardedStore: PolymarketOnboardedStore,
    ): ObservePredictionsFeedAvailabilityUseCase = ObservePredictionsFeedAvailabilityUseCase(
        userWalletsListRepository = userWalletsListRepository,
        getPolymarketEligibleWallets = getPolymarketEligibleWallets,
        polymarketOnboardedStore = polymarketOnboardedStore,
    )

    @Provides
    @Singleton
    fun provideRefreshPolymarketFastTradingUseCase(
        stateService: PolymarketSessionKeyStateService,
    ): RefreshPolymarketFastTradingUseCase = RefreshPolymarketFastTradingUseCase(stateService = stateService)

    @Provides
    @Singleton
    fun provideObservePolymarketFastTradingBannerUseCase(
        observeFastTrading: ObservePolymarketFastTradingUseCase,
        bannerStore: PolymarketFastTradingBannerStore,
        serverClock: PolymarketServerClock,
    ): ObservePolymarketFastTradingBannerUseCase = ObservePolymarketFastTradingBannerUseCase(
        observeFastTrading = observeFastTrading,
        bannerStore = bannerStore,
        clock = serverClock.asClock(),
    )

    @Provides
    @Singleton
    fun provideDismissPolymarketFastTradingBannerUseCase(
        bannerStore: PolymarketFastTradingBannerStore,
        serverClock: PolymarketServerClock,
    ): DismissPolymarketFastTradingBannerUseCase = DismissPolymarketFastTradingBannerUseCase(
        bannerStore = bannerStore,
        clock = serverClock.asClock(),
    )

    @Provides
    @Singleton
    fun provideObservePolymarketSessionKeyOutcomeUseCase(
        runner: PolymarketSessionKeyOperationRunner,
    ): ObservePolymarketSessionKeyOutcomeUseCase = ObservePolymarketSessionKeyOutcomeUseCase(runner = runner)

    @Provides
    @Singleton
    fun provideObservePolymarketSessionKeyOperationStateUseCase(
        runner: PolymarketSessionKeyOperationRunner,
    ): ObservePolymarketSessionKeyOperationStateUseCase =
        ObservePolymarketSessionKeyOperationStateUseCase(runner = runner)

    @Provides
    @Singleton
    fun provideObservePolymarketSessionKeyOperationUseCase(
        runner: PolymarketSessionKeyOperationRunner,
    ): ObservePolymarketSessionKeyOperationUseCase = ObservePolymarketSessionKeyOperationUseCase(runner = runner)

    @Provides
    @Singleton
    fun provideAcknowledgePolymarketSessionKeyOutcomeUseCase(
        runner: PolymarketSessionKeyOperationRunner,
    ): AcknowledgePolymarketSessionKeyOutcomeUseCase = AcknowledgePolymarketSessionKeyOutcomeUseCase(runner = runner)

    @Provides
    @Singleton
    fun provideStartPolymarketSessionKeyOperationUseCase(
        runner: PolymarketSessionKeyOperationRunner,
    ): StartPolymarketSessionKeyOperationUseCase = StartPolymarketSessionKeyOperationUseCase(runner = runner)
}