package com.tangem.data.tangempay.di

import android.content.Context
import androidx.datastore.dataStoreFile
import com.tangem.core.local.datastore.DeleteObsoleteFileMigration
import com.tangem.core.local.datastore.KotlinxDataStoreSerializer
import com.tangem.core.local.datastore.RuntimeSharedStore
import com.tangem.core.remote.json.NetworkJson
import com.tangem.data.common.quote.QuotesFetcher
import com.tangem.data.tangempay.DefaultTangemPayEligibilityManager
import com.tangem.data.tangempay.DefaultTangemPayRemoteDataSource
import com.tangem.data.tangempay.TangemPayUserWalletDataCleaner
import com.tangem.data.tangempay.converter.PaymentAccountStatusValueDMConverter
import com.tangem.data.tangempay.datasource.DefaultTangemPayAuthDataSource
import com.tangem.data.tangempay.entity.DefaultTangemPayCurrencyFactory
import com.tangem.data.tangempay.flow.DefaultPaymentAccountStatusFetcher
import com.tangem.data.tangempay.flow.DefaultPaymentAccountStatusProducer
import com.tangem.data.tangempay.repository.*
import com.tangem.data.tangempay.store.CashbackSummaryStore
import com.tangem.data.tangempay.store.DefaultAccountRecentsStore
import com.tangem.data.tangempay.store.DefaultBankWithdrawAttemptStore
import com.tangem.data.tangempay.store.DefaultKycAdditionalInfoPopupStore
import com.tangem.data.tangempay.store.DefaultMoonpayWithdrawDraftStore
import com.tangem.data.tangempay.store.DefaultTangemPayKycStore
import com.tangem.data.tangempay.store.PaymentAccountStatusesStore
import com.tangem.data.tangempay.store.TangemPayStorage
import com.tangem.data.tangempay.usecase.DefaultGetTangemPayCustomerIdUseCase
import com.tangem.data.tangempay.usecase.DefaultTangemPayWithdrawUseCase
import com.tangem.data.tangempay.usecase.DefaultTangemPayWithdrawWithSwapUseCase
import com.tangem.datasource.local.preferences.AppPreferencesStore
import com.tangem.datasource.utils.AppDataStoreFactory
import com.tangem.domain.account.supplier.SingleAccountListSupplier
import com.tangem.domain.common.wallets.UserWalletDataCleaner
import com.tangem.domain.common.wallets.UserWalletsListRepository
import com.tangem.domain.tangempay.TangemPayCurrencyFactory
import com.tangem.domain.tangempay.TangemPayEligibilityManager
import com.tangem.domain.tangempay.datasource.TangemPayAuthDataSource
import com.tangem.domain.tangempay.datasource.TangemPayRemoteDataSource
import com.tangem.domain.tangempay.flow.PaymentAccountStatusCache
import com.tangem.domain.tangempay.flow.PaymentAccountStatusFetcher
import com.tangem.domain.tangempay.flow.PaymentAccountStatusProducer
import com.tangem.domain.tangempay.flow.PaymentAccountStatusSupplier
import com.tangem.domain.tangempay.repository.*
import com.tangem.domain.tangempay.usecase.*
import com.tangem.domain.tangempay.usecase.bankofframp.*
import com.tangem.domain.tangempay.usecase.recents.GetRecentTokenTransfersUseCase
import com.tangem.domain.tangempay.usecase.recents.RecordTokenTransferFromSendUseCase
import com.tangem.domain.tangempay.usecase.recents.RecordTokenTransferFromSwapUseCase
import com.tangem.domain.quotes.single.SingleQuoteStatusSupplier
import com.tangem.domain.tangempay.GetTangemPayCustomerIdUseCase
import com.tangem.domain.tangempay.TangemPayWithdrawUseCase
import com.tangem.domain.tangempay.TangemPayWithdrawWithSwapUseCase
import com.tangem.feature.swap.domain.api.SwapRepository
import com.tangem.features.tangempay.TangemPayFeatureToggles
import com.tangem.spend.datasource.tangempay.TangemPayApi
import com.tangem.spend.datasource.tangempay.store.entity.CashbackSummaryDM
import com.tangem.spend.datasource.preferences.SpendPreferencesKeys
import com.tangem.spend.datasource.tangempay.entity.PaymentAccountStatusValueDM
import com.tangem.utils.annotations.RemoveWithToggle
import com.tangem.utils.coroutines.AppCoroutineScope
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import com.tangem.data.tangempay.store.DefaultLocallyCompletedOrderStepsStore
import com.tangem.data.tangempay.store.DefaultOrdersStore
import com.tangem.domain.tangempay.order.LocallyCompletedOrderStepsStore
import com.tangem.domain.tangempay.order.ActiveOrdersRegistry
import com.tangem.domain.tangempay.usecase.order.ApplyActiveOrdersUseCase
import com.tangem.domain.tangempay.order.OrderPoller
import com.tangem.domain.tangempay.order.OrdersStore
import com.tangem.domain.tangempay.usecase.order.RestoreOrdersUseCase
import com.tangem.domain.tangempay.usecase.order.CancelOrderUseCase
import com.tangem.domain.tangempay.usecase.order.StartOrderUseCase
import com.tangem.domain.tangempay.order.TangemPayOrderRepository
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
internal interface TangemPayDataModule {

    @Binds
    @Singleton
    fun bindPaymentAccountStatusCache(store: PaymentAccountStatusesStore): PaymentAccountStatusCache

    @Binds
    @Singleton
    fun bindKycRepository(repository: DefaultKycRepository): KycRepository

    @Binds
    @Singleton
    fun bindReissueCardRepository(repository: DefaultReissueCardRepository): TangemPayReissueCardRepository

    @Binds
    @Singleton
    fun bindCloseCardRepository(repository: DefaultCloseCardRepository): TangemPayCloseCardRepository

    @Binds
    @Singleton
    fun bindIssueCardRepository(repository: DefaultIssueCardRepository): TangemPayIssueCardRepository

    @Binds
    @Singleton
    fun bindTangemPayCryptoCurrencyFactory(factory: DefaultTangemPayCurrencyFactory): TangemPayCurrencyFactory

    @Binds
    @Singleton
    fun bindTangemPayWithdrawWithSwapUseCase(
        impl: DefaultTangemPayWithdrawWithSwapUseCase,
    ): TangemPayWithdrawWithSwapUseCase

    @Binds
    @Singleton
    fun bindTangemPayWithdrawUseCase(impl: DefaultTangemPayWithdrawUseCase): TangemPayWithdrawUseCase

    @Binds
    @Singleton
    fun bindGetTangemPayCustomerIdUseCase(impl: DefaultGetTangemPayCustomerIdUseCase): GetTangemPayCustomerIdUseCase

    @Binds
    @Singleton
    fun bindTangemPayEligibilityManager(impl: DefaultTangemPayEligibilityManager): TangemPayEligibilityManager

    @Binds
    @Singleton
    fun bindPaymentAccountStatusProducerFactory(
        impl: DefaultPaymentAccountStatusProducer.Factory,
    ): PaymentAccountStatusProducer.Factory

    @Binds
    @Singleton
    fun bindTangemPayOrderRepository(repository: DefaultTangemPayOrderRepository): TangemPayOrderRepository

    @Binds
    @Singleton
    fun bindPaymentAccountStatusFetcher(impl: DefaultPaymentAccountStatusFetcher): PaymentAccountStatusFetcher

    @Binds
    @IntoSet
    fun bindTangemPayUserWalletDataCleaner(impl: TangemPayUserWalletDataCleaner): UserWalletDataCleaner

    @Binds
    @Singleton
    fun bindTariffPlanTransitionsRepository(
        repository: DefaultTariffPlanTransitionsRepository,
    ): TangemPayTariffPlanTransitionsRepository

    @Binds
    @Singleton
    fun bindWaitlistRepository(repository: DefaultTangemPayWaitlistRepository): TangemPayWaitlistRepository

    @Binds
    @Singleton
    fun bindTangemPayRemoteDataSource(impl: DefaultTangemPayRemoteDataSource): TangemPayRemoteDataSource

    @Binds
    @Singleton
    fun bindTangemPayAuthDataSource(repository: DefaultTangemPayAuthDataSource): TangemPayAuthDataSource

    @Binds
    @Singleton
    fun bindKycAdditionalInfoPopupStore(store: DefaultKycAdditionalInfoPopupStore): KycAdditionalInfoPopupStore

    @Suppress("TooManyFunctions", "LargeClass")
    companion object {

        @Provides
        fun provideGetTangemPayTariffPlanTransitionsUseCase(
            repository: TangemPayTariffPlanTransitionsRepository,
        ): GetTangemPayTariffPlanTransitionsUseCase {
            return GetTangemPayTariffPlanTransitionsUseCase(repository)
        }

        @Provides
        fun provideSetTariffPlanPendingTransitionUseCase(
            repository: TangemPayTariffPlanTransitionsRepository,
            paymentAccountStatusFetcher: PaymentAccountStatusFetcher,
        ): SetTariffPlanPendingTransitionUseCase {
            return SetTariffPlanPendingTransitionUseCase(
                repository = repository,
                paymentAccountStatusFetcher = paymentAccountStatusFetcher,
            )
        }

        @Provides
        fun provideCancelTariffPlanPendingTransitionUseCase(
            repository: TangemPayTariffPlanTransitionsRepository,
            paymentAccountStatusFetcher: PaymentAccountStatusFetcher,
        ): CancelTariffPlanPendingTransitionUseCase {
            return CancelTariffPlanPendingTransitionUseCase(
                repository = repository,
                paymentAccountStatusFetcher = paymentAccountStatusFetcher,
            )
        }

        @Provides
        fun provideGetTangemPayTariffPlanStateUseCase(
            customerOrderRepository: CustomerOrderRepository,
            getTangemPayTariffPlanTransitionsUseCase: GetTangemPayTariffPlanTransitionsUseCase,
        ): GetTangemPayTariffPlanStateUseCase {
            return GetTangemPayTariffPlanStateUseCase(
                customerOrderRepository = customerOrderRepository,
                getTariffPlanTransitions = getTangemPayTariffPlanTransitionsUseCase,
            )
        }

        @Provides
        @Singleton
        fun providePaymentAccountStatusesStore(
            @ApplicationContext context: Context,
            dispatchers: CoroutineDispatcherProvider,
            scope: AppCoroutineScope,
            converter: PaymentAccountStatusValueDMConverter,
            dataStoreFactory: AppDataStoreFactory,
            userWalletsListRepository: UserWalletsListRepository,
        ): PaymentAccountStatusesStore {
            return PaymentAccountStatusesStore(
                runtimeStore = RuntimeSharedStore(),
                persistenceDataStore = dataStoreFactory.create(
                    serializer = KotlinxDataStoreSerializer(
                        defaultValue = emptyMap(),
                        serializer = MapSerializer(String.serializer(), PaymentAccountStatusValueDM.serializer()),
                        json = KotlinxDataStoreSerializer.jsonBuilder { classDiscriminator = "__type" },
                    ),
                    produceFile = { context.dataStoreFile(fileName = "payment_account_statuses_v3") },
                    migrations = listOf(
                        DeleteObsoleteFileMigration { context.dataStoreFile(fileName = "payment_account_statuses") },
                        DeleteObsoleteFileMigration { context.dataStoreFile(fileName = "payment_account_statuses_v2") },
                    ),
                    scope = scope,
                ),
                converter = converter,
                userWalletsListRepository = userWalletsListRepository,
                scope = scope,
            )
        }

        @Provides
        @Singleton
        fun provideCashbackSummaryStore(dataStoreFactory: AppDataStoreFactory): CashbackSummaryStore {
            return CashbackSummaryStore(
                dataStore = dataStoreFactory.create(
                    defaultValue = emptyMap(),
                    serializer = MapSerializer(String.serializer(), CashbackSummaryDM.serializer()),
                    fileName = "tangem_pay_cashback_summary",
                ),
            )
        }

        @Provides
        @Singleton
        fun providePaymentAccountStatusSupplier(
            factory: PaymentAccountStatusProducer.Factory,
        ): PaymentAccountStatusSupplier {
            return object : PaymentAccountStatusSupplier(
                factory = factory,
                keyCreator = { "payment_account_status_${it.userWalletId.stringValue}" },
            ) {}
        }

        @Provides
        fun provideSetTangemPayCardLimitUseCase(
            cardDetailsRepository: TangemPayCardDetailsRepository,
            paymentAccountStatusFetcher: PaymentAccountStatusFetcher,
        ): SetTangemPayCardLimitUseCase {
            return SetTangemPayCardLimitUseCase(cardDetailsRepository, paymentAccountStatusFetcher)
        }

        @Provides
        fun provideUpdateTangemPayCardNameUseCase(
            cardDetailsRepository: TangemPayCardDetailsRepository,
            paymentAccountStatusFetcher: PaymentAccountStatusFetcher,
        ): UpdateTangemPayCardNameUseCase {
            return UpdateTangemPayCardNameUseCase(cardDetailsRepository, paymentAccountStatusFetcher)
        }

        @Provides
        @Singleton
        fun provideProduceTangemPayInitialDataUseCase(
            repository: OnboardingRepository,
        ): ProduceTangemPayInitialDataUseCase {
            return ProduceTangemPayInitialDataUseCase(repository = repository)
        }

        @Provides
        @Singleton
        fun provideProduceTangemPayHotInitialDataUseCase(
            repository: OnboardingRepository,
        ): ProduceTangemPayHotInitialDataUseCase {
            return ProduceTangemPayHotInitialDataUseCase(repository = repository)
        }

        @Provides
        @Singleton
        fun provideIsTangemPaySyncRequiredUseCase(
            paymentAccountStatusFetcher: PaymentAccountStatusFetcher,
            paymentAccountStatusSupplier: PaymentAccountStatusSupplier,
        ): IsTangemPaySyncRequiredUseCase {
            return IsTangemPaySyncRequiredUseCase(
                paymentAccountStatusFetcher = paymentAccountStatusFetcher,
                paymentAccountStatusSupplier = paymentAccountStatusSupplier,
            )
        }

        @Provides
        @Singleton
        fun provideStoreTangemPayInitialDataUseCase(
            repository: OnboardingRepository,
        ): StoreTangemPayInitialDataUseCase {
            return StoreTangemPayInitialDataUseCase(repository = repository)
        }

        @Provides
        fun provideChangeCardFrozenStateUseCase(
            cardDetailsRepository: TangemPayCardDetailsRepository,
            startOrderUseCase: StartOrderUseCase,
        ): ChangeCardFrozenStateUseCase {
            return ChangeCardFrozenStateUseCase(
                cardDetailsRepository = cardDetailsRepository,
                startOrderUseCase = startOrderUseCase,
            )
        }

        @Provides
        @Singleton
        fun provideOrdersStore(
            prefs: AppPreferencesStore,
            spendPreferencesKeys: SpendPreferencesKeys,
            @NetworkJson json: Json,
        ): OrdersStore {
            return DefaultOrdersStore(prefs = prefs, spendPreferencesKeys = spendPreferencesKeys, json = json)
        }

        @Provides
        @Singleton
        fun provideBankWithdrawAttemptStore(
            prefs: AppPreferencesStore,
            spendPreferencesKeys: SpendPreferencesKeys,
            @NetworkJson json: Json,
        ): BankWithdrawAttemptStore {
            return DefaultBankWithdrawAttemptStore(
                prefs = prefs,
                spendPreferencesKeys = spendPreferencesKeys,
                json = json,
            )
        }

        @Provides
        fun provideReportMoonpayTransferSentUseCase(
            orderRepository: TangemPayOrderRepository,
            moonpayWithdrawDraftStore: MoonpayWithdrawDraftStore,
        ): ReportMoonpayTransferSentUseCase {
            return ReportMoonpayTransferSentUseCase(
                orderRepository = orderRepository,
                draftStore = moonpayWithdrawDraftStore,
            )
        }

        @Provides
        @Singleton
        fun provideMoonpayWithdrawDraftStore(
            prefs: AppPreferencesStore,
            spendPreferencesKeys: SpendPreferencesKeys,
            @NetworkJson json: Json,
        ): MoonpayWithdrawDraftStore {
            return DefaultMoonpayWithdrawDraftStore(
                prefs = prefs,
                spendPreferencesKeys = spendPreferencesKeys,
                json = json,
            )
        }

        @Provides
        @Singleton
        fun provideTangemPayKycStore(
            prefs: AppPreferencesStore,
            spendPreferencesKeys: SpendPreferencesKeys,
        ): TangemPayKycStore {
            return DefaultTangemPayKycStore(prefs = prefs, spendPreferencesKeys = spendPreferencesKeys)
        }

        @Provides
        @Singleton
        fun provideActiveOrdersRegistry(): ActiveOrdersRegistry = ActiveOrdersRegistry()

        @Provides
        fun provideApplyActiveOrdersUseCase(activeOrdersRegistry: ActiveOrdersRegistry): ApplyActiveOrdersUseCase {
            return ApplyActiveOrdersUseCase(activeOrdersRegistry = activeOrdersRegistry)
        }

        @Provides
        @Singleton
        fun provideOrderPoller(
            orderRepository: TangemPayOrderRepository,
            ordersStore: OrdersStore,
            activeOrdersRegistry: ActiveOrdersRegistry,
            paymentAccountStatusFetcher: PaymentAccountStatusFetcher,
            appCoroutineScope: AppCoroutineScope,
        ): OrderPoller {
            return OrderPoller(
                orderRepository = orderRepository,
                ordersStore = ordersStore,
                activeOrdersRegistry = activeOrdersRegistry,
                paymentAccountStatusFetcher = paymentAccountStatusFetcher,
                appCoroutineScope = appCoroutineScope,
            )
        }

        @Provides
        fun provideRestoreOrdersUseCase(
            orderRepository: TangemPayOrderRepository,
            ordersStore: OrdersStore,
            orderPoller: OrderPoller,
            onboardingRepository: OnboardingRepository,
            tangemPayFeatureToggles: TangemPayFeatureToggles,
        ): RestoreOrdersUseCase {
            return RestoreOrdersUseCase(
                orderRepository = orderRepository,
                ordersStore = ordersStore,
                orderPoller = orderPoller,
                onboardingRepository = onboardingRepository,
                tangemPayFeatureToggles = tangemPayFeatureToggles,
            )
        }

        @Provides
        fun provideStartOrderUseCase(
            orderRepository: TangemPayOrderRepository,
            orderPoller: OrderPoller,
        ): StartOrderUseCase {
            return StartOrderUseCase(
                orderRepository = orderRepository,
                orderPoller = orderPoller,
            )
        }

        @Provides
        fun provideCancelOrderUseCase(
            orderRepository: TangemPayOrderRepository,
            startOrderUseCase: StartOrderUseCase,
        ): CancelOrderUseCase {
            return CancelOrderUseCase(
                orderRepository = orderRepository,
                startOrderUseCase = startOrderUseCase,
            )
        }

        @Provides
        @Singleton
        fun provideGetPlasticCardDeliveryDatesUseCase(
            orderRepository: TangemPayOrderRepository,
        ): GetPlasticCardDeliveryDatesUseCase {
            return GetPlasticCardDeliveryDatesUseCase(orderRepository = orderRepository)
        }

        @Provides
        @Singleton
        fun provideStartTangemPayPollingUseCase(
            cardDetailsRepository: TangemPayCardDetailsRepository,
            paymentAccountStatusFetcher: PaymentAccountStatusFetcher,
        ): StartTangemPayOrderPollingUseCase {
            return StartTangemPayOrderPollingUseCase(cardDetailsRepository, paymentAccountStatusFetcher)
        }

        @Provides
        fun provideReissueTangemPayCardUseCase(
            reissueCardRepository: TangemPayReissueCardRepository,
            startOrderUseCase: StartOrderUseCase,
        ): ReissueTangemPayCardUseCase {
            return ReissueTangemPayCardUseCase(
                reissueCardRepository = reissueCardRepository,
                startOrderUseCase = startOrderUseCase,
            )
        }

        @Provides
        fun provideCloseTangemPayCardUseCase(
            closeCardRepository: TangemPayCloseCardRepository,
            startOrderUseCase: StartOrderUseCase,
            appCoroutineScope: AppCoroutineScope,
        ): CloseTangemPayCardUseCase {
            return CloseTangemPayCardUseCase(
                closeCardRepository = closeCardRepository,
                startOrderUseCase = startOrderUseCase,
                appCoroutineScope = appCoroutineScope,
            )
        }

        @Provides
        fun provideGetTangemPayCountriesUseCase(
            residencyRepository: TangemPayResidencyRepository,
        ): GetTangemPayCountriesUseCase {
            return GetTangemPayCountriesUseCase(residencyRepository)
        }

        @Provides
        fun provideGetTangemPayRegionsUseCase(
            residencyRepository: TangemPayResidencyRepository,
        ): GetTangemPayRegionsUseCase {
            return GetTangemPayRegionsUseCase(residencyRepository)
        }

        @Provides
        fun provideCheckTangemPayEligibilityUseCase(
            residencyRepository: TangemPayResidencyRepository,
        ): CheckTangemPayEligibilityUseCase {
            return CheckTangemPayEligibilityUseCase(residencyRepository)
        }

        @Provides
        fun provideGetTangemPayProductsAvailabilityForCountryUseCase(
            checkTangemPayEligibilityUseCase: CheckTangemPayEligibilityUseCase,
        ): GetTangemPayProductsAvailabilityForCountryUseCase {
            return GetTangemPayProductsAvailabilityForCountryUseCase(
                checkTangemPayEligibilityUseCase = checkTangemPayEligibilityUseCase,
            )
        }

        @Provides
        fun provideStoreTangemPayCustomerResidencyUseCase(
            onboardingRepository: OnboardingRepository,
            paymentAccountStatusFetcher: PaymentAccountStatusFetcher,
        ): StoreTangemPayCustomerResidencyUseCase {
            return StoreTangemPayCustomerResidencyUseCase(onboardingRepository, paymentAccountStatusFetcher)
        }

        @Provides
        fun provideClearTangemPayCustomerResidencyUseCase(
            onboardingRepository: OnboardingRepository,
            paymentAccountStatusFetcher: PaymentAccountStatusFetcher,
        ): ClearTangemPayCustomerResidencyUseCase {
            return ClearTangemPayCustomerResidencyUseCase(onboardingRepository, paymentAccountStatusFetcher)
        }

        @Provides
        fun provideJoinTangemPayWaitlistUseCase(
            waitlistRepository: TangemPayWaitlistRepository,
            onboardingRepository: OnboardingRepository,
            paymentAccountStatusFetcher: PaymentAccountStatusFetcher,
        ): JoinTangemPayWaitlistUseCase {
            return JoinTangemPayWaitlistUseCase(waitlistRepository, onboardingRepository, paymentAccountStatusFetcher)
        }

        @Provides
        fun provideGetCustomerOffersUseCase(
            customerOffersRepository: CustomerOffersRepository,
        ): GetCustomerOffersUseCase {
            return GetCustomerOffersUseCase(customerOffersRepository)
        }

        @Provides
        fun provideResolveTangemPayCampaignUseCase(
            onboardingRepository: OnboardingRepository,
            campaignRepository: TangemPayCampaignRepository,
            eligibilityManager: TangemPayEligibilityManager,
            getCustomerOffersUseCase: GetCustomerOffersUseCase,
        ): ResolveTangemPayCampaignUseCase {
            return ResolveTangemPayCampaignUseCase(
                onboardingRepository = onboardingRepository,
                campaignRepository = campaignRepository,
                eligibilityManager = eligibilityManager,
                getCustomerOffersUseCase = getCustomerOffersUseCase,
            )
        }

        @Provides
        fun provideGetCashbackSummaryUseCase(cashbackRepository: CashbackRepository): GetCashbackSummaryUseCase {
            return GetCashbackSummaryUseCase(cashbackRepository)
        }

        @Provides
        fun provideObserveCashbackSummaryUseCase(
            cashbackRepository: CashbackRepository,
        ): ObserveCashbackSummaryUseCase {
            return ObserveCashbackSummaryUseCase(cashbackRepository)
        }

        @Provides
        fun provideGetCashbackDeactivationDismissedUseCase(
            cashbackRepository: CashbackRepository,
        ): GetCashbackDeactivationDismissedUseCase {
            return GetCashbackDeactivationDismissedUseCase(cashbackRepository)
        }

        @Provides
        fun provideSetCashbackDeactivationDismissedUseCase(
            cashbackRepository: CashbackRepository,
        ): SetCashbackDeactivationDismissedUseCase {
            return SetCashbackDeactivationDismissedUseCase(cashbackRepository)
        }

        @Provides
        fun provideRestoreActiveCardOrdersUseCase(
            customerOrderRepository: CustomerOrderRepository,
            issueCardRepository: TangemPayIssueCardRepository,
            startTangemPayOrderPollingUseCase: StartTangemPayOrderPollingUseCase,
            tangemPayFeatureToggles: TangemPayFeatureToggles,
            appCoroutineScope: AppCoroutineScope,
        ): RestoreActiveCardOrdersUseCase {
            return RestoreActiveCardOrdersUseCase(
                customerOrderRepository = customerOrderRepository,
                issueCardRepository = issueCardRepository,
                startTangemPayOrderPollingUseCase = startTangemPayOrderPollingUseCase,
                tangemPayFeatureToggles = tangemPayFeatureToggles,
                appCoroutineScope = appCoroutineScope,
            )
        }

        @Provides
        fun provideIssueAdditionalCardUseCase(
            customerOffersRepository: CustomerOffersRepository,
            customerOrderRepository: CustomerOrderRepository,
            issueCardRepository: TangemPayIssueCardRepository,
            startTangemPayOrderPollingUseCase: StartTangemPayOrderPollingUseCase,
            appCoroutineScope: AppCoroutineScope,
        ): IssueAdditionalCardUseCase {
            return IssueAdditionalCardUseCase(
                customerOffersRepository = customerOffersRepository,
                customerOrderRepository = customerOrderRepository,
                issueCardRepository = issueCardRepository,
                startTangemPayOrderPollingUseCase = startTangemPayOrderPollingUseCase,
                appCoroutineScope = appCoroutineScope,
            )
        }

        @Provides
        fun provideIssuePlasticCardUseCase(
            customerOffersRepository: CustomerOffersRepository,
            customerOrderRepository: CustomerOrderRepository,
            issueCardRepository: TangemPayIssueCardRepository,
            startTangemPayOrderPollingUseCase: StartTangemPayOrderPollingUseCase,
            appCoroutineScope: AppCoroutineScope,
        ): IssuePlasticCardUseCase {
            return IssuePlasticCardUseCase(
                customerOffersRepository = customerOffersRepository,
                customerOrderRepository = customerOrderRepository,
                issueCardRepository = issueCardRepository,
                startTangemPayOrderPollingUseCase = startTangemPayOrderPollingUseCase,
                appCoroutineScope = appCoroutineScope,
            )
        }

        @Provides
        @Suppress("LongParameterList")
        fun provideReissuePlasticCardUseCase(
            startOrderUseCase: StartOrderUseCase,
            customerOrderRepository: CustomerOrderRepository,
            reissueCardRepository: TangemPayReissueCardRepository,
            startTangemPayOrderPollingUseCase: StartTangemPayOrderPollingUseCase,
            tangemPayFeatureToggles: TangemPayFeatureToggles,
            appCoroutineScope: AppCoroutineScope,
        ): ReissuePlasticCardUseCase {
            return ReissuePlasticCardUseCase(
                startOrderUseCase = startOrderUseCase,
                customerOrderRepository = customerOrderRepository,
                reissueCardRepository = reissueCardRepository,
                startTangemPayOrderPollingUseCase = startTangemPayOrderPollingUseCase,
                tangemPayFeatureToggles = tangemPayFeatureToggles,
                appCoroutineScope = appCoroutineScope,
            )
        }

        @Provides
        fun provideActivatePlasticCardUseCase(
            startOrderUseCase: StartOrderUseCase,
            customerOrderRepository: CustomerOrderRepository,
            startTangemPayOrderPollingUseCase: StartTangemPayOrderPollingUseCase,
            paymentAccountStatusFetcher: PaymentAccountStatusFetcher,
            tangemPayFeatureToggles: TangemPayFeatureToggles,
            appCoroutineScope: AppCoroutineScope,
        ): ActivatePlasticCardUseCase {
            return ActivatePlasticCardUseCase(
                startOrderUseCase = startOrderUseCase,
                customerOrderRepository = customerOrderRepository,
                startTangemPayOrderPollingUseCase = startTangemPayOrderPollingUseCase,
                paymentAccountStatusFetcher = paymentAccountStatusFetcher,
                tangemPayFeatureToggles = tangemPayFeatureToggles,
                appCoroutineScope = appCoroutineScope,
            )
        }

        @Provides
        fun provideCreateVirtualAccountOrderUseCase(
            onboardingRepository: OnboardingRepository,
            pollingUseCase: StartTangemPayOrderPollingUseCase,
            paymentAccountStatusFetcher: PaymentAccountStatusFetcher,
            appCoroutineScope: AppCoroutineScope,
        ): CreateVirtualAccountOrderUseCase {
            return CreateVirtualAccountOrderUseCase(
                onboardingRepository = onboardingRepository,
                pollingUseCase = pollingUseCase,
                paymentAccountStatusFetcher = paymentAccountStatusFetcher,
                appCoroutineScope = appCoroutineScope,
            )
        }

        @Provides
        fun provideDismissVirtualAccountOrderFailureUseCase(
            onboardingRepository: OnboardingRepository,
            paymentAccountStatusFetcher: PaymentAccountStatusFetcher,
        ): DismissVirtualAccountOrderFailureUseCase {
            return DismissVirtualAccountOrderFailureUseCase(
                onboardingRepository = onboardingRepository,
                paymentAccountStatusFetcher = paymentAccountStatusFetcher,
            )
        }

        @Provides
        @RemoveWithToggle(toggleName = "AND_19752_BANK_DETAILS_SCREEN_LOADING_ENABLED")
        fun provideGetBankCredentialsUseCase(onboardingRepository: OnboardingRepository): GetBankCredentialsUseCase {
            return GetBankCredentialsUseCase(onboardingRepository = onboardingRepository)
        }

        @Provides
        fun provideGetCustomerSummaryUseCase(
            customerSummaryRepository: CustomerSummaryRepository,
        ): GetCustomerSummaryUseCase {
            return GetCustomerSummaryUseCase(customerSummaryRepository = customerSummaryRepository)
        }

        @Provides
        fun provideGetTangemPayFiatRateUseCase(
            singleQuoteStatusSupplier: SingleQuoteStatusSupplier,
        ): GetTangemPayFiatRateUseCase {
            return GetTangemPayFiatRateUseCase(singleQuoteStatusSupplier = singleQuoteStatusSupplier)
        }

        @Provides
        fun provideResolvePaymentAccountStatusFromSummaryUseCase(
            onboardingRepository: OnboardingRepository,
            getTangemPayTariffPlanStateUseCase: GetTangemPayTariffPlanStateUseCase,
            tangemPayCurrencyFactory: TangemPayCurrencyFactory,
            getTangemPayFiatRateUseCase: GetTangemPayFiatRateUseCase,
            paymentAccountStatusesStore: PaymentAccountStatusesStore,
        ): ResolvePaymentAccountStatusFromSummaryUseCase {
            return ResolvePaymentAccountStatusFromSummaryUseCase(
                onboardingRepository = onboardingRepository,
                getTangemPayTariffPlanStateUseCase = getTangemPayTariffPlanStateUseCase,
                tangemPayCurrencyFactory = tangemPayCurrencyFactory,
                getTangemPayFiatRateUseCase = getTangemPayFiatRateUseCase,
                paymentAccountStatusCache = paymentAccountStatusesStore,
            )
        }

        @Provides
        @Singleton
        fun provideLocallyCompletedOrderStepsStore(
            prefs: AppPreferencesStore,
            spendPreferencesKeys: SpendPreferencesKeys,
        ): LocallyCompletedOrderStepsStore {
            return DefaultLocallyCompletedOrderStepsStore(prefs = prefs, spendPreferencesKeys = spendPreferencesKeys)
        }

        @Provides
        fun provideResolveMoneyAccountStatusFromSummaryUseCase(
            orderRepository: TangemPayOrderRepository,
            locallyCompletedOrderStepsStore: LocallyCompletedOrderStepsStore,
        ): ResolveMoneyAccountStatusFromSummaryUseCase {
            return ResolveMoneyAccountStatusFromSummaryUseCase(
                orderRepository = orderRepository,
                locallyCompletedOrderStepsStore = locallyCompletedOrderStepsStore,
            )
        }

        @Provides
        fun provideGetAccountFeesUseCase(onboardingRepository: OnboardingRepository): GetAccountFeesUseCase {
            return GetAccountFeesUseCase(onboardingRepository = onboardingRepository)
        }

        @Provides
        fun provideGetOnrampFeesUseCase(getAccountFeesUseCase: GetAccountFeesUseCase): GetOnrampFeesUseCase {
            return GetOnrampFeesUseCase(getAccountFeesUseCase = getAccountFeesUseCase)
        }

        @Provides
        fun provideCancelTangemPayOrderUseCase(
            customerOrderRepository: CustomerOrderRepository,
            startTangemPayOrderPollingUseCase: StartTangemPayOrderPollingUseCase,
        ): CancelTangemPayOrderUseCase {
            return CancelTangemPayOrderUseCase(
                customerOrderRepository = customerOrderRepository,
                startTangemPayOrderPollingUseCase = startTangemPayOrderPollingUseCase,
            )
        }

        @Provides
        fun provideCreatePaymentNetworkContractUseCase(
            customerOrderRepository: CustomerOrderRepository,
            pollingUseCase: StartTangemPayOrderPollingUseCase,
            appCoroutineScope: AppCoroutineScope,
        ): CreatePaymentNetworkContractUseCase {
            return CreatePaymentNetworkContractUseCase(
                customerOrderRepository = customerOrderRepository,
                pollingUseCase = pollingUseCase,
                appCoroutineScope = appCoroutineScope,
            )
        }

        @Provides
        fun provideCreateTariffPlanTransitionOrderUseCase(
            customerOrderRepository: CustomerOrderRepository,
            issueCardRepository: TangemPayIssueCardRepository,
            startTangemPayOrderPollingUseCase: StartTangemPayOrderPollingUseCase,
            appCoroutineScope: AppCoroutineScope,
            paymentAccountStatusFetcher: PaymentAccountStatusFetcher,
        ): CreateTariffPlanTransitionOrderUseCase {
            return CreateTariffPlanTransitionOrderUseCase(
                customerOrderRepository = customerOrderRepository,
                issueCardRepository = issueCardRepository,
                startTangemPayOrderPollingUseCase = startTangemPayOrderPollingUseCase,
                paymentAccountStatusFetcher = paymentAccountStatusFetcher,
                appCoroutineScope = appCoroutineScope,
            )
        }

        @Provides
        fun provideCreateOnboardingOrderUseCase(
            customerOrderRepository: CustomerOrderRepository,
        ): CreateOnboardingOrderUseCase {
            return CreateOnboardingOrderUseCase(customerOrderRepository = customerOrderRepository)
        }

        @Provides
        fun provideSubmitTariffTransitionUseCase(
            createTransitionOrder: CreateTariffPlanTransitionOrderUseCase,
            setPendingTransition: SetTariffPlanPendingTransitionUseCase,
        ): SubmitTariffTransitionUseCase {
            return SubmitTariffTransitionUseCase(
                createTransitionOrder = createTransitionOrder,
                setPendingTransition = setPendingTransition,
            )
        }

        @Provides
        fun provideGetCurrentTariffUseCase(onboardingRepository: OnboardingRepository): GetCurrentTariffUseCase {
            return GetCurrentTariffUseCase(onboardingRepository = onboardingRepository)
        }

        @Provides
        @Singleton
        fun provideTangemPayResidencyRepository(
            repository: DefaultTangemPayResidencyRepository,
        ): TangemPayResidencyRepository = CachingTangemPayResidencyRepository(origin = repository)

        @Suppress("LongParameterList")
        @Provides
        @Singleton
        fun provideTangemPayWithdrawRepository(
            tangemPayApi: TangemPayApi,
            requestHelper: TangemPayRequestPerformer,
            authDataSource: TangemPayAuthDataSource,
            quotesFetcher: QuotesFetcher,
            tangemPayStorage: TangemPayStorage,
            swapRepository: SwapRepository,
            orderRepository: CustomerOrderRepository,
            withdrawSourceResolver: WithdrawSourceResolver,
            withdrawPollingScope: AppCoroutineScope,
        ): TangemPayWithdrawRepository {
            return DefaultTangemPayWithdrawRepository(
                tangemPayApi = tangemPayApi,
                requestHelper = requestHelper,
                authDataSource = authDataSource,
                quotesFetcher = quotesFetcher,
                tangemPayStorage = tangemPayStorage,
                swapRepository = swapRepository,
                orderRepository = orderRepository,
                withdrawSourceResolver = withdrawSourceResolver,
                withdrawPollingScope = withdrawPollingScope,
            )
        }

        @Provides
        @Singleton
        fun provideAccountRecentsStore(
            prefs: AppPreferencesStore,
            spendPreferencesKeys: SpendPreferencesKeys,
            @NetworkJson json: Json,
        ): AccountRecentsStore {
            return DefaultAccountRecentsStore(
                prefs = prefs,
                spendPreferencesKeys = spendPreferencesKeys,
                json = json,
            )
        }

        @Provides
        fun provideGetRecentTokenTransfersUseCase(
            recentsStore: AccountRecentsStore,
            singleAccountListSupplier: SingleAccountListSupplier,
        ): GetRecentTokenTransfersUseCase {
            return GetRecentTokenTransfersUseCase(
                recentsStore = recentsStore,
                singleAccountListSupplier = singleAccountListSupplier,
            )
        }

        @Provides
        fun provideRecordTokenTransferFromSwapUseCase(
            recentsStore: AccountRecentsStore,
        ): RecordTokenTransferFromSwapUseCase {
            return RecordTokenTransferFromSwapUseCase(recentsStore = recentsStore)
        }

        @Provides
        fun provideRecordTokenTransferFromSendUseCase(
            recentsStore: AccountRecentsStore,
            paymentAccountStatusSupplier: PaymentAccountStatusSupplier,
        ): RecordTokenTransferFromSendUseCase {
            return RecordTokenTransferFromSendUseCase(
                recentsStore = recentsStore,
                paymentAccountStatusSupplier = paymentAccountStatusSupplier,
            )
        }

        @Provides
        fun provideGetBankAccountsUseCase(repository: BankOfframpRepository): GetBankAccountsUseCase {
            return GetBankAccountsUseCase(repository = repository)
        }

        @Provides
        fun provideGetRecentBankAccountsUseCase(repository: BankOfframpRepository): GetRecentBankAccountsUseCase {
            return GetRecentBankAccountsUseCase(repository = repository)
        }

        @Provides
        fun provideGetBankOfframpOptionsUseCase(repository: BankOfframpRepository): GetBankOfframpOptionsUseCase {
            return GetBankOfframpOptionsUseCase(repository = repository)
        }

        @Provides
        fun provideCreateBankOfframpOrderUseCase(
            repository: BankOfframpOrderRepository,
        ): CreateBankOfframpOrderUseCase {
            return CreateBankOfframpOrderUseCase(repository = repository)
        }

        @Provides
        fun provideAwaitBankOfframpSignatureUseCase(
            repository: BankOfframpOrderRepository,
        ): AwaitBankOfframpSignatureUseCase {
            return AwaitBankOfframpSignatureUseCase(repository = repository)
        }

        @Provides
        fun provideSignBankOfframpOrderUseCase(
            repository: BankOfframpOrderRepository,
            authDataSource: TangemPayAuthDataSource,
            userWalletsListRepository: UserWalletsListRepository,
        ): SignBankOfframpOrderUseCase {
            return SignBankOfframpOrderUseCase(
                repository = repository,
                authDataSource = authDataSource,
                userWalletsListRepository = userWalletsListRepository,
            )
        }

        @Provides
        fun provideCancelBankOfframpOrderUseCase(
            repository: BankOfframpOrderRepository,
        ): CancelBankOfframpOrderUseCase {
            return CancelBankOfframpOrderUseCase(repository = repository)
        }

        @Provides
        fun provideFindActiveBankOfframpOrderUseCase(
            repository: CustomerOrderRepository,
        ): FindActiveBankOfframpOrderUseCase {
            return FindActiveBankOfframpOrderUseCase(repository = repository)
        }
    }
}