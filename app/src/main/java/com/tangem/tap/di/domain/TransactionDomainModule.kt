package com.tangem.tap.di.domain

import com.tangem.core.configtoggle.feature.FeatureTogglesManager
import com.tangem.data.wallets.hot.TangemHotWalletSigner
import com.tangem.domain.account.status.provider.NonPortfolioCurrenciesProvider
import com.tangem.domain.account.status.supplier.SingleAccountStatusListSupplier
import com.tangem.domain.account.status.usecase.GetAccountCurrencyStatusUseCase
import com.tangem.domain.account.status.utils.BalanceContributionsRefresher
import com.tangem.domain.account.supplier.SingleAccountListSupplier
import com.tangem.domain.card.repository.CardSdkConfigRepository
import com.tangem.domain.common.wallets.UserWalletsListRepository
import com.tangem.domain.demo.models.DemoConfig
import com.tangem.domain.dynamicaddresses.GetDynamicReceiveAddressUseCase
import com.tangem.domain.dynamicaddresses.repository.DynamicAddressesRepository
import com.tangem.domain.jointaccount.gas.JointGasTokenResolver
import com.tangem.domain.jointaccount.gas.SafeTxGasBuilder
import com.tangem.domain.jointaccount.network.JointNetworkReader
import com.tangem.domain.transaction.GaslessYieldRepository
import com.tangem.domain.transaction.usecase.gasless.ResolveGaslessFeePlanUseCase
import com.tangem.domain.networks.single.SingleNetworkStatusFetcher
import com.tangem.domain.networks.single.SingleNetworkStatusSupplier
import com.tangem.domain.notifications.repository.PushNotificationsRepository
import com.tangem.domain.tokens.GetViewedTokenReceiveWarningUseCase
import com.tangem.domain.tokens.MultiWalletCryptoCurrenciesSupplier
import com.tangem.domain.tokens.repository.CurrencyChecksRepository
import com.tangem.domain.transaction.*
import com.tangem.domain.transaction.usecase.*
import com.tangem.domain.transaction.usecase.gasless.*
import com.tangem.domain.transaction.usecase.joint.EstimateJointOperationFeeUseCase
import com.tangem.domain.walletmanager.WalletManagersFacade
import com.tangem.domain.wallets.registration.WalletDeviceLinkRepository
import com.tangem.domain.wallets.usecase.EnsureWalletLinkedUseCase
import com.tangem.domain.wallets.usecase.GetUserWalletUseCase
import com.tangem.tap.domain.transaction.DefaultTransactionFeatureToggles
import com.tangem.utils.coroutines.AppCoroutineScope
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Suppress("TooManyFunctions", "LargeClass")
@Module
@InstallIn(SingletonComponent::class)
internal object TransactionDomainModule {

    @Provides
    @Singleton
    fun provideGetFeeUseCase(walletManagersFacade: WalletManagersFacade): GetFeeUseCase {
        return GetFeeUseCase(
            walletManagersFacade = walletManagersFacade,
            demoConfig = DemoConfig,
        )
    }

    @Provides
    @Singleton
    fun provideGetEthSpecificFeeUseCase(walletManagersFacade: WalletManagersFacade): GetEthSpecificFeeUseCase {
        return GetEthSpecificFeeUseCase(walletManagersFacade = walletManagersFacade)
    }

    @Provides
    @Singleton
    fun provideSendTransactionUseCase(
        cardSdkConfigRepository: CardSdkConfigRepository,
        transactionRepository: TransactionRepository,
        walletManagersFacade: WalletManagersFacade,
        singleNetworkStatusFetcher: SingleNetworkStatusFetcher,
        balanceContributionsRefresher: BalanceContributionsRefresher,
        signerProvider: TransactionSignerProvider,
        pushNotificationsRepository: PushNotificationsRepository,
        appScope: AppCoroutineScope,
    ): SendTransactionUseCase {
        return SendTransactionUseCase(
            demoConfig = DemoConfig,
            cardSdkConfigRepository = cardSdkConfigRepository,
            transactionRepository = transactionRepository,
            walletManagersFacade = walletManagersFacade,
            singleNetworkStatusFetcher = singleNetworkStatusFetcher,
            balanceContributionsRefresher = balanceContributionsRefresher,
            parallelUpdatingScope = appScope,
            signerProvider = signerProvider,
            pushNotificationsRepository = pushNotificationsRepository,
        )
    }

    @Provides
    @Singleton
    fun provideSignAndBroadcastPsbtUseCase(
        cardSdkConfigRepository: CardSdkConfigRepository,
        walletManagersFacade: WalletManagersFacade,
        singleNetworkStatusFetcher: SingleNetworkStatusFetcher,
        tangemHotWalletSignerFactory: TangemHotWalletSigner.Factory,
    ): SignAndBroadcastPsbtUseCase {
        return SignAndBroadcastPsbtUseCase(
            cardSdkConfigRepository = cardSdkConfigRepository,
            walletManagersFacade = walletManagersFacade,
            singleNetworkStatusFetcher = singleNetworkStatusFetcher,
            getHotTransactionSigner = tangemHotWalletSignerFactory::create,
        )
    }

    @Provides
    @Singleton
    fun provideAssociateAssetUseCase(
        cardSdkConfigRepository: CardSdkConfigRepository,
        walletManagersFacade: WalletManagersFacade,
        singleNetworkStatusSupplier: SingleNetworkStatusSupplier,
        multiWalletCryptoCurrenciesSupplier: MultiWalletCryptoCurrenciesSupplier,
        tangemHotWalletSignerFactory: TangemHotWalletSigner.Factory,
    ): AssociateAssetUseCase {
        return AssociateAssetUseCase(
            cardSdkConfigRepository = cardSdkConfigRepository,
            walletManagersFacade = walletManagersFacade,
            singleNetworkStatusSupplier = singleNetworkStatusSupplier,
            multiWalletCryptoCurrenciesSupplier = multiWalletCryptoCurrenciesSupplier,
            getHotTransactionSigner = tangemHotWalletSignerFactory::create,
        )
    }

    @Provides
    @Singleton
    fun provideRetryTransactionUseCase(
        cardSdkConfigRepository: CardSdkConfigRepository,
        walletManagersFacade: WalletManagersFacade,
        tangemHotWalletSignerFactory: TangemHotWalletSigner.Factory,
    ): RetryIncompleteTransactionUseCase {
        return RetryIncompleteTransactionUseCase(
            cardSdkConfigRepository = cardSdkConfigRepository,
            walletManagersFacade = walletManagersFacade,
            getHotTransactionSigner = tangemHotWalletSignerFactory::create,
        )
    }

    @Provides
    @Singleton
    fun provideOpenTrustlineUseCase(
        cardSdkConfigRepository: CardSdkConfigRepository,
        walletManagersFacade: WalletManagersFacade,
        tangemHotWalletSignerFactory: TangemHotWalletSigner.Factory,
    ): OpenTrustlineUseCase {
        return OpenTrustlineUseCase(
            cardSdkConfigRepository = cardSdkConfigRepository,
            walletManagersFacade = walletManagersFacade,
            getHotTransactionSigner = tangemHotWalletSignerFactory::create,
        )
    }

    @Provides
    @Singleton
    fun provideDismissIncompleteTransactionUseCase(
        walletManagersFacade: WalletManagersFacade,
    ): DismissIncompleteTransactionUseCase {
        return DismissIncompleteTransactionUseCase(
            walletManagersFacade = walletManagersFacade,
        )
    }

    @Provides
    @Singleton
    fun provideCreateTransactionUseCase(transactionRepository: TransactionRepository): CreateTransactionUseCase {
        return CreateTransactionUseCase(transactionRepository)
    }

    @Provides
    @Singleton
    fun provideCreateTransactionExtrasUseCase(
        transactionRepository: TransactionRepository,
    ): CreateTransactionDataExtrasUseCase {
        return CreateTransactionDataExtrasUseCase(transactionRepository)
    }

    @Provides
    @Singleton
    fun provideEstimateFeeUseCase(walletManagersFacade: WalletManagersFacade): EstimateFeeUseCase {
        return EstimateFeeUseCase(
            walletManagersFacade = walletManagersFacade,
            demoConfig = DemoConfig,
        )
    }

    @Provides
    @Singleton
    fun provideIsFeeApproximateUseCase(feeRepository: FeeRepository): IsFeeApproximateUseCase {
        return IsFeeApproximateUseCase(feeRepository)
    }

    @Provides
    @Singleton
    fun provideValidateTransactionUseCase(transactionRepository: TransactionRepository): ValidateTransactionUseCase {
        return ValidateTransactionUseCase(transactionRepository)
    }

    @Provides
    @Singleton
    fun provideIsSelfSendAvailableUseCase(walletManagersFacade: WalletManagersFacade): IsSelfSendAvailableUseCase {
        return IsSelfSendAvailableUseCase(walletManagersFacade)
    }

    @Provides
    @Singleton
    fun provideCreateApproveTransactionUseCase(
        transactionRepository: TransactionRepository,
    ): CreateApprovalTransactionUseCase {
        return CreateApprovalTransactionUseCase(transactionRepository)
    }

    @Provides
    @Singleton
    fun provideGetAllowanceUseCase(allowanceRepository: AllowanceRepository): GetAllowanceUseCase {
        return GetAllowanceUseCase(allowanceRepository)
    }

    @Provides
    @Singleton
    fun provideGetAllowanceInfoUseCase(allowanceRepository: AllowanceRepository): GetAllowanceInfoUseCase {
        return GetAllowanceInfoUseCase(allowanceRepository)
    }

    @Provides
    @Singleton
    fun provideCreateTransferTransactionUseCase(
        transactionRepository: TransactionRepository,
    ): CreateTransferTransactionUseCase {
        return CreateTransferTransactionUseCase(transactionRepository)
    }

    @Provides
    @Singleton
    fun providePrepareForSendUseCase(
        transactionRepository: TransactionRepository,
        signerProvider: TransactionSignerProvider,
    ): PrepareForSendUseCase {
        return PrepareForSendUseCase(transactionRepository = transactionRepository, signerProvider = signerProvider)
    }

    @Provides
    @Singleton
    fun providePrepareAndSignUseCase(
        transactionRepository: TransactionRepository,
        signerProvider: TransactionSignerProvider,
    ): PrepareAndSignUseCase {
        return PrepareAndSignUseCase(transactionRepository = transactionRepository, signerProvider = signerProvider)
    }

    @Provides
    @Singleton
    fun provideSignEvmBatchUseCase(
        transactionRepository: TransactionRepository,
        signerProvider: TransactionSignerProvider,
    ): SignEvmBatchUseCase {
        return SignEvmBatchUseCase(transactionRepository = transactionRepository, signerProvider = signerProvider)
    }

    @Provides
    @Singleton
    fun provideBroadcastSignedTransactionUseCase(
        transactionRepository: TransactionRepository,
    ): BroadcastSignedTransactionUseCase {
        return BroadcastSignedTransactionUseCase(transactionRepository)
    }

    @Provides
    @Singleton
    fun provideGetEvmPendingNonceUseCase(transactionRepository: TransactionRepository): GetEvmPendingNonceUseCase {
        return GetEvmPendingNonceUseCase(transactionRepository)
    }

    @Provides
    @Singleton
    fun provideSignUseCase(
        walletManagersFacade: WalletManagersFacade,
        cardSdkConfigRepository: CardSdkConfigRepository,
        tangemHotWalletSignerFactory: TangemHotWalletSigner.Factory,
    ): SignUseCase {
        return SignUseCase(
            cardSdkConfigRepository = cardSdkConfigRepository,
            walletManagersFacade = walletManagersFacade,
            getHotTransactionSigner = { tangemHotWalletSignerFactory.create(it) },
        )
    }

    @Provides
    @Singleton
    fun provideVerifySecp256k1MessagesUseCase(): VerifySecp256k1MessagesUseCase {
        return VerifySecp256k1MessagesUseCase()
    }

    @Provides
    @Singleton
    fun provideCreateNFTTransferTransactionUseCase(
        transactionRepository: TransactionRepository,
    ): CreateNFTTransferTransactionUseCase {
        return CreateNFTTransferTransactionUseCase(transactionRepository)
    }

    @Provides
    @Singleton
    fun provideGetEnsNameUseCase(
        walletManagersFacade: WalletManagersFacade,
        walletAddressServiceRepository: WalletAddressServiceRepository,
    ): GetEnsNameUseCase {
        return GetEnsNameUseCase(
            walletManagersFacade = walletManagersFacade,
            walletAddressServiceRepository = walletAddressServiceRepository,
        )
    }

    @Provides
    @Singleton
    fun provideReceiveAddressesFactory(
        getEnsNameUseCase: GetEnsNameUseCase,
        getViewedTokenReceiveWarningUseCase: GetViewedTokenReceiveWarningUseCase,
        getDynamicReceiveAddressUseCase: GetDynamicReceiveAddressUseCase,
        dynamicAddressesRepository: DynamicAddressesRepository,
        userWalletsListRepository: UserWalletsListRepository,
    ): ReceiveAddressesFactory {
        return ReceiveAddressesFactory(
            getEnsNameUseCase = getEnsNameUseCase,
            getViewedTokenReceiveWarningUseCase = getViewedTokenReceiveWarningUseCase,
            getDynamicReceiveAddressUseCase = getDynamicReceiveAddressUseCase,
            dynamicAddressesRepository = dynamicAddressesRepository,
            userWalletsListRepository = userWalletsListRepository,
        )
    }

    @Provides
    @Singleton
    fun provideGetReverseResolvedEnsAddressUseCase(
        walletAddressServiceRepository: WalletAddressServiceRepository,
    ): GetReverseResolvedEnsAddressUseCase {
        return GetReverseResolvedEnsAddressUseCase(walletAddressServiceRepository)
    }

    @Provides
    @Singleton
    fun sendLargeSolanaTransactionUseCase(
        cardSdkConfigRepository: CardSdkConfigRepository,
        walletManagersFacade: WalletManagersFacade,
    ): SendLargeSolanaTransactionUseCase {
        return SendLargeSolanaTransactionUseCase(cardSdkConfigRepository, walletManagersFacade)
    }

    @Provides
    @Singleton
    fun provideGetAvailableFeeTokensUseCase(
        gaslessTransactionRepository: GaslessTransactionRepository,
        singleAccountStatusListSupplier: SingleAccountStatusListSupplier,
        nonPortfolioCurrenciesProvider: NonPortfolioCurrenciesProvider,
        currencyChecksRepository: CurrencyChecksRepository,
        isTronGaslessSupportedUseCase: IsTronGaslessSupportedUseCase,
    ): GetAvailableFeeTokensUseCase {
        return GetAvailableFeeTokensUseCase(
            singleAccountStatusListSupplier = singleAccountStatusListSupplier,
            nonPortfolioCurrenciesProvider = nonPortfolioCurrenciesProvider,
            gaslessTransactionRepository = gaslessTransactionRepository,
            currencyChecksRepository = currencyChecksRepository,
            isTronGaslessSupportedUseCase = isTronGaslessSupportedUseCase,
        )
    }

    @Provides
    @Singleton
    fun provideResolveGaslessFeePlanUseCase(
        gaslessYieldRepository: GaslessYieldRepository,
    ): ResolveGaslessFeePlanUseCase {
        return ResolveGaslessFeePlanUseCase(gaslessYieldRepository = gaslessYieldRepository)
    }

    @Provides
    @Singleton
    fun provideEvmGaslessFeeResolver(
        walletManagersFacade: WalletManagersFacade,
        gaslessTransactionRepository: GaslessTransactionRepository,
        gaslessYieldRepository: GaslessYieldRepository,
        resolveGaslessFeePlanUseCase: ResolveGaslessFeePlanUseCase,
    ): EvmGaslessFeeResolver {
        return EvmGaslessFeeResolver(
            walletManagersFacade = walletManagersFacade,
            demoConfig = DemoConfig,
            gaslessTransactionRepository = gaslessTransactionRepository,
            gaslessYieldRepository = gaslessYieldRepository,
            resolveGaslessFeePlanUseCase = resolveGaslessFeePlanUseCase,
        )
    }

    @Provides
    @Singleton
    fun provideTransactionFeatureToggles(featureTogglesManager: FeatureTogglesManager): TransactionFeatureToggles {
        return DefaultTransactionFeatureToggles(featureTogglesManager)
    }

    @Provides
    @Singleton
    fun provideTronGaslessFeeResolver(
        getTronGaslessFeeUseCase: GetTronGaslessFeeUseCase,
        isTronGaslessSupportedUseCase: IsTronGaslessSupportedUseCase,
        transactionFeatureToggles: TransactionFeatureToggles,
    ): TronGaslessFeeResolver {
        return TronGaslessFeeResolver(
            getTronGaslessFeeUseCase = getTronGaslessFeeUseCase,
            isTronGaslessSupportedUseCase = isTronGaslessSupportedUseCase,
            transactionFeatureToggles = transactionFeatureToggles,
        )
    }

    @Provides
    @Singleton
    fun provideGetFeeForGaslessUseCase(
        getFeeUseCase: GetFeeUseCase,
        singleAccountStatusListSupplier: SingleAccountStatusListSupplier,
        nonPortfolioCurrenciesProvider: NonPortfolioCurrenciesProvider,
        currencyChecksRepository: CurrencyChecksRepository,
        evmGaslessFeeResolver: EvmGaslessFeeResolver,
        tronGaslessFeeResolver: TronGaslessFeeResolver,
    ): GetFeeForGaslessUseCase {
        return GetFeeForGaslessUseCase(
            singleAccountStatusListSupplier = singleAccountStatusListSupplier,
            nonPortfolioCurrenciesProvider = nonPortfolioCurrenciesProvider,
            currencyChecksRepository = currencyChecksRepository,
            getFeeUseCase = getFeeUseCase,
            evmGaslessFeeResolver = evmGaslessFeeResolver,
            tronGaslessFeeResolver = tronGaslessFeeResolver,
        )
    }

    @Provides
    @Singleton
    fun provideIsTronGaslessSupportedUseCase(
        tronGaslessTransactionRepository: TronGaslessTransactionRepository,
    ): IsTronGaslessSupportedUseCase {
        return IsTronGaslessSupportedUseCase(repository = tronGaslessTransactionRepository)
    }

    @Provides
    @Singleton
    fun provideGetTronGaslessFeeUseCase(
        tronGaslessTransactionRepository: TronGaslessTransactionRepository,
    ): GetTronGaslessFeeUseCase {
        return GetTronGaslessFeeUseCase(tronGaslessTransactionRepository = tronGaslessTransactionRepository)
    }

    @Provides
    @Singleton
    fun provideCreateAndSendTronGaslessTransactionUseCase(
        transactionRepository: TransactionRepository,
        tronGaslessTransactionRepository: TronGaslessTransactionRepository,
        singleAccountListSupplier: SingleAccountListSupplier,
        signerProvider: TransactionSignerProvider,
    ): CreateAndSendTronGaslessTransactionUseCase {
        return CreateAndSendTronGaslessTransactionUseCase(
            transactionRepository = transactionRepository,
            tronGaslessTransactionRepository = tronGaslessTransactionRepository,
            singleAccountListSupplier = singleAccountListSupplier,
            signerProvider = signerProvider,
        )
    }

    @Provides
    @Singleton
    fun provideCreateAndSendSolanaGaslessTransactionUseCase(
        solanaGaslessTransactionRepository: SolanaGaslessTransactionRepository,
        singleNetworkStatusFetcher: SingleNetworkStatusFetcher,
        signerProvider: TransactionSignerProvider,
        walletDeviceLinkRepository: WalletDeviceLinkRepository,
        ensureWalletLinkedUseCase: EnsureWalletLinkedUseCase,
        getUserWalletUseCase: GetUserWalletUseCase,
    ): CreateAndSendSolanaGaslessTransactionUseCase {
        return CreateAndSendSolanaGaslessTransactionUseCase(
            solanaGaslessTransactionRepository = solanaGaslessTransactionRepository,
            singleNetworkStatusFetcher = singleNetworkStatusFetcher,
            signerProvider = signerProvider,
            walletDeviceLinkRepository = walletDeviceLinkRepository,
            ensureWalletLinkedUseCase = ensureWalletLinkedUseCase,
            getUserWalletUseCase = getUserWalletUseCase,
        )
    }

    @Provides
    @Singleton
    fun provideGetFeeForTokenUseCase(
        singleAccountStatusListSupplier: SingleAccountStatusListSupplier,
        nonPortfolioCurrenciesProvider: NonPortfolioCurrenciesProvider,
        currencyChecksRepository: CurrencyChecksRepository,
        evmGaslessFeeResolver: EvmGaslessFeeResolver,
        tronGaslessFeeResolver: TronGaslessFeeResolver,
    ): GetFeeForTokenUseCase {
        return GetFeeForTokenUseCase(
            singleAccountStatusListSupplier = singleAccountStatusListSupplier,
            nonPortfolioCurrenciesProvider = nonPortfolioCurrenciesProvider,
            currencyChecksRepository = currencyChecksRepository,
            evmGaslessFeeResolver = evmGaslessFeeResolver,
            tronGaslessFeeResolver = tronGaslessFeeResolver,
        )
    }

    @Provides
    @Singleton
    fun provideIsEvmGaslessFeeSupportedForNetwork(
        currencyChecksRepository: CurrencyChecksRepository,
    ): IsEvmGaslessFeeSupportedForNetwork {
        return IsEvmGaslessFeeSupportedForNetwork(currencyChecksRepository)
    }

    @Provides
    @Singleton
    fun provideTransactionSignerProvider(
        cardSdkConfigRepository: CardSdkConfigRepository,
        tangemHotWalletSignerFactory: TangemHotWalletSigner.Factory,
    ): TransactionSignerProvider {
        return TransactionSignerProvider(
            cardSdkConfigRepository = cardSdkConfigRepository,
            getHotWalletSigner = tangemHotWalletSignerFactory::create,
        )
    }

    @Provides
    @Singleton
    fun provideCreateAndSendEvmGaslessTransactionUseCase(
        walletManagersFacade: WalletManagersFacade,
        gaslessTransactionRepository: GaslessTransactionRepository,
        singleAccountListSupplier: SingleAccountListSupplier,
        nonPortfolioCurrenciesProvider: NonPortfolioCurrenciesProvider,
        signerProvider: TransactionSignerProvider,
    ): CreateAndSendEvmGaslessTransactionUseCase {
        return CreateAndSendEvmGaslessTransactionUseCase(
            walletManagersFacade = walletManagersFacade,
            singleAccountListSupplier = singleAccountListSupplier,
            nonPortfolioCurrenciesProvider = nonPortfolioCurrenciesProvider,
            gaslessTransactionRepository = gaslessTransactionRepository,
            signerProvider = signerProvider,
        )
    }

    @Provides
    @Singleton
    fun provideGetEvmTransactionExecutionUseCase(
        walletManagersFacade: WalletManagersFacade,
    ): GetEvmTransactionExecutionUseCase {
        return GetEvmTransactionExecutionUseCase(walletManagersFacade = walletManagersFacade)
    }

    @Provides
    @Singleton
    fun provideGetGaslessExecutorNonceUseCase(
        walletManagersFacade: WalletManagersFacade,
    ): GetGaslessExecutorNonceUseCase {
        return GetGaslessExecutorNonceUseCase(walletManagersFacade = walletManagersFacade)
    }

    @Provides
    @Singleton
    fun provideCreateAndSendGaslessTransactionUseCase(
        createAndSendEvmGaslessTransactionUseCase: CreateAndSendEvmGaslessTransactionUseCase,
        createAndSendTronGaslessTransactionUseCase: CreateAndSendTronGaslessTransactionUseCase,
        createAndSendSolanaGaslessTransactionUseCase: CreateAndSendSolanaGaslessTransactionUseCase,
    ): CreateAndSendGaslessTransactionUseCase {
        return CreateAndSendGaslessTransactionUseCase(
            createAndSendEvmGaslessTransactionUseCase = createAndSendEvmGaslessTransactionUseCase,
            createAndSendTronGaslessTransactionUseCase = createAndSendTronGaslessTransactionUseCase,
            createAndSendSolanaGaslessTransactionUseCase = createAndSendSolanaGaslessTransactionUseCase,
        )
    }

    @Provides
    @Singleton
    fun provideEstimateFeeForTokenUseCase(
        walletManagersFacade: WalletManagersFacade,
        gaslessTransactionRepository: GaslessTransactionRepository,
        gaslessYieldRepository: GaslessYieldRepository,
        singleAccountStatusListSupplier: SingleAccountStatusListSupplier,
        nonPortfolioCurrenciesProvider: NonPortfolioCurrenciesProvider,
        currencyChecksRepository: CurrencyChecksRepository,
        resolveGaslessFeePlanUseCase: ResolveGaslessFeePlanUseCase,
    ): EstimateFeeForTokenUseCase {
        return EstimateFeeForTokenUseCase(
            gaslessTransactionRepository = gaslessTransactionRepository,
            gaslessYieldRepository = gaslessYieldRepository,
            walletManagersFacade = walletManagersFacade,
            demoConfig = DemoConfig,
            singleAccountStatusListSupplier = singleAccountStatusListSupplier,
            nonPortfolioCurrenciesProvider = nonPortfolioCurrenciesProvider,
            currencyChecksRepository = currencyChecksRepository,
            resolveGaslessFeePlanUseCase = resolveGaslessFeePlanUseCase,
        )
    }

    @Provides
    @Singleton
    fun provideEstimateFeeForGaslessTxUseCase(
        walletManagersFacade: WalletManagersFacade,
        gaslessTransactionRepository: GaslessTransactionRepository,
        gaslessYieldRepository: GaslessYieldRepository,
        singleAccountStatusListSupplier: SingleAccountStatusListSupplier,
        nonPortfolioCurrenciesProvider: NonPortfolioCurrenciesProvider,
        estimateFeeUseCase: EstimateFeeUseCase,
        currencyChecksRepository: CurrencyChecksRepository,
        resolveGaslessFeePlanUseCase: ResolveGaslessFeePlanUseCase,
    ): EstimateFeeForGaslessTxUseCase {
        return EstimateFeeForGaslessTxUseCase(
            gaslessTransactionRepository = gaslessTransactionRepository,
            gaslessYieldRepository = gaslessYieldRepository,
            walletManagersFacade = walletManagersFacade,
            demoConfig = DemoConfig,
            singleAccountStatusListSupplier = singleAccountStatusListSupplier,
            nonPortfolioCurrenciesProvider = nonPortfolioCurrenciesProvider,
            estimateFeeUseCase = estimateFeeUseCase,
            currencyChecksRepository = currencyChecksRepository,
            resolveGaslessFeePlanUseCase = resolveGaslessFeePlanUseCase,
        )
    }

    @Provides
    @Singleton
    fun provideEstimateJointOperationFeeUseCase(
        getAccountCurrencyStatusUseCase: GetAccountCurrencyStatusUseCase,
        gasBuilder: SafeTxGasBuilder,
        networkReader: JointNetworkReader,
        gasTokenResolver: JointGasTokenResolver,
    ): EstimateJointOperationFeeUseCase {
        return EstimateJointOperationFeeUseCase(
            getAccountCurrencyStatusUseCase = getAccountCurrencyStatusUseCase,
            gasBuilder = gasBuilder,
            networkReader = networkReader,
            gasTokenResolver = gasTokenResolver,
        )
    }

    @Provides
    @Singleton
    fun provideEstimateFeeForGaslessBatchUseCase(
        walletManagersFacade: WalletManagersFacade,
        gaslessTransactionRepository: GaslessTransactionRepository,
        gaslessYieldRepository: GaslessYieldRepository,
        singleAccountStatusListSupplier: SingleAccountStatusListSupplier,
        nonPortfolioCurrenciesProvider: NonPortfolioCurrenciesProvider,
        currencyChecksRepository: CurrencyChecksRepository,
        resolveGaslessFeePlanUseCase: ResolveGaslessFeePlanUseCase,
    ): EstimateFeeForGaslessBatchUseCase {
        return EstimateFeeForGaslessBatchUseCase(
            walletManagersFacade = walletManagersFacade,
            demoConfig = DemoConfig,
            gaslessTransactionRepository = gaslessTransactionRepository,
            gaslessYieldRepository = gaslessYieldRepository,
            singleAccountStatusListSupplier = singleAccountStatusListSupplier,
            nonPortfolioCurrenciesProvider = nonPortfolioCurrenciesProvider,
            currencyChecksRepository = currencyChecksRepository,
            resolveGaslessFeePlanUseCase = resolveGaslessFeePlanUseCase,
        )
    }

    @Provides
    @Singleton
    fun provideSignCloreMessageUseCase(
        walletManagersFacade: WalletManagersFacade,
        cardSdkConfigRepository: CardSdkConfigRepository,
        tangemHotWalletSignerFactory: TangemHotWalletSigner.Factory,
    ): SignCloreMessageUseCase {
        return SignCloreMessageUseCase(
            walletManagersFacade = walletManagersFacade,
            cardSdkConfigRepository = cardSdkConfigRepository,
            getHotWalletSigner = tangemHotWalletSignerFactory::create,
        )
    }

    @Provides
    @Singleton
    fun provideGetSendIntentUseCase(sendIntentRepository: SendIntentRepository): GetSendIntentUseCase {
        return GetSendIntentUseCase(sendIntentRepository = sendIntentRepository)
    }

    @Provides
    @Singleton
    fun provideCompleteSendIntentUseCase(sendIntentRepository: SendIntentRepository): CompleteSendIntentUseCase {
        return CompleteSendIntentUseCase(sendIntentRepository = sendIntentRepository)
    }

    @Provides
    @Singleton
    fun provideReportSendIntentHashUseCase(sendIntentRepository: SendIntentRepository): ReportSendIntentHashUseCase {
        return ReportSendIntentHashUseCase(sendIntentRepository = sendIntentRepository)
    }
}