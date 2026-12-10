package com.tangem.data.moneyaccount.di

import android.content.Context
import androidx.datastore.dataStoreFile
import com.tangem.data.moneyaccount.cleaner.MoneyAccountUserWalletDataCleaner
import com.tangem.data.moneyaccount.contribution.MoneyAccountContributions
import com.tangem.data.moneyaccount.converter.MoneyAccountStatusValueDMConverter
import com.tangem.data.moneyaccount.currency.DefaultMoneyAccountCurrencyFactory
import com.tangem.data.moneyaccount.currency.MoneyAccountCurrenciesFetcher
import com.tangem.data.moneyaccount.currency.MoneyAccountCurrenciesProvider
import com.tangem.data.moneyaccount.flow.DefaultMoneyAccountStatusFetcher
import com.tangem.data.moneyaccount.flow.DefaultMoneyAccountStatusProducer
import com.tangem.data.moneyaccount.repository.DefaultMoneyAccountActivationRepository
import com.tangem.data.moneyaccount.store.MoneyAccountStatusesStore
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.local.datastore.KotlinxDataStoreSerializer
import com.tangem.core.local.datastore.RuntimeSharedStore
import com.tangem.domain.account.status.provider.NonPortfolioCurrenciesFetcher
import com.tangem.domain.account.status.provider.NonPortfolioCurrenciesProvider
import com.tangem.domain.account.supplier.SingleAccountListSupplier
import com.tangem.domain.common.wallets.UserWalletDataCleaner
import com.tangem.domain.common.wallets.UserWalletsListRepository
import com.tangem.spend.datasource.tangempay.entity.MoneyAccountStatusValueDM
import com.tangem.datasource.utils.AppDataStoreFactory
import com.tangem.domain.models.currency.balance.BalanceContributionFetcher
import com.tangem.domain.models.currency.balance.BalanceContributionProvider
import com.tangem.domain.models.yield.supply.YieldSupplyBalanceFetcher
import com.tangem.domain.models.yield.supply.YieldSupplyBalanceProvider
import com.tangem.domain.moneyaccount.analytics.MoneyAccountOfferAnalyticsSender
import com.tangem.domain.moneyaccount.currency.MoneyAccountCurrencyFactory
import com.tangem.domain.moneyaccount.flow.MoneyAccountStatusFetcher
import com.tangem.domain.moneyaccount.flow.MoneyAccountStatusProducer
import com.tangem.domain.moneyaccount.flow.MoneyAccountStatusSupplier
import com.tangem.domain.networks.single.SingleNetworkStatusFetcher
import com.tangem.domain.networks.single.SingleNetworkStatusSupplier
import com.tangem.domain.quotes.single.SingleQuoteStatusFetcher
import com.tangem.domain.quotes.single.SingleQuoteStatusSupplier
import com.tangem.domain.tangempay.flow.PaymentAccountStatusFetcher
import com.tangem.domain.tangempay.flow.PaymentAccountStatusSupplier
import com.tangem.domain.tangempay.order.LocallyCompletedOrderStepsStore
import com.tangem.domain.tangempay.order.TangemPayOrderRepository
import com.tangem.domain.tangempay.repository.OnboardingRepository
import com.tangem.domain.tangempay.repository.TangemPayWithdrawRepository
import com.tangem.domain.tangempay.usecase.GetCustomerSummaryUseCase
import com.tangem.domain.tangempay.usecase.GetOnrampFeesUseCase
import com.tangem.domain.tangempay.usecase.ProduceTangemPayInitialDataUseCase
import com.tangem.domain.tangempay.usecase.RestoreActiveCardOrdersUseCase
import com.tangem.domain.tangempay.usecase.bankofframp.ReportMoonpayTransferSentUseCase
import com.tangem.domain.tangempay.usecase.order.RestoreOrdersUseCase
import com.tangem.domain.moneyaccount.repository.MoneyAccountActivationRepository
import com.tangem.domain.moneyaccount.usecase.AcceptMoneyAccountTermsUseCase
import com.tangem.domain.moneyaccount.usecase.ActivateMoneyAccountUseCase
import com.tangem.domain.moneyaccount.usecase.CompleteMoneyAccountVerificationUseCase
import com.tangem.domain.moneyaccount.usecase.FetchTangemPayAccountStatusesUseCase
import com.tangem.domain.moneyaccount.usecase.GetBankDetailsUseCase
import com.tangem.domain.moneyaccount.usecase.GetMoneyAccountBalanceUseCase
import com.tangem.domain.moneyaccount.usecase.GetTangemPayProductsAvailabilityUseCase
import com.tangem.domain.moneyaccount.usecase.IsMoneyAccountPathOccupiedUseCase
import com.tangem.domain.moneyaccount.usecase.IssueMoneyAccountUseCase
import com.tangem.domain.moneyaccount.usecase.PollTangemPayAccountStatusesUseCase
import com.tangem.domain.moneyaccount.usecase.RenewTangemPaySessionUseCase
import com.tangem.domain.moneyaccount.usecase.RunTangemPayMainSyncUseCase
import com.tangem.domain.moneyaccount.usecase.SignAccountIssueWalletMessageUseCase
import com.tangem.domain.moneyaccount.usecase.StartTangemPayOnboardingUseCase
import com.tangem.domain.tangempay.usecase.CreateOnboardingOrderUseCase
import com.tangem.domain.tangempay.datasource.TangemPayAuthDataSource
import com.tangem.domain.tangempay.repository.CustomerOrderRepository
import com.tangem.utils.coroutines.AppCoroutineScope
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import javax.inject.Singleton
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlin.time.TimeSource

@Module
@InstallIn(SingletonComponent::class)
internal interface MoneyAccountDataModule {

    @Binds
    @Singleton
    fun bindMoneyAccountStatusProducerFactory(
        impl: DefaultMoneyAccountStatusProducer.Factory,
    ): MoneyAccountStatusProducer.Factory

    @Binds
    @Singleton
    fun bindMoneyAccountStatusFetcher(impl: DefaultMoneyAccountStatusFetcher): MoneyAccountStatusFetcher

    @Binds
    @Singleton
    fun bindNonPortfolioCurrenciesFetcher(impl: MoneyAccountCurrenciesFetcher): NonPortfolioCurrenciesFetcher

    @Binds
    @Singleton
    fun bindMoneyAccountActivationRepository(
        impl: DefaultMoneyAccountActivationRepository,
    ): MoneyAccountActivationRepository

    @Binds
    @Singleton
    fun bindMoneyAccountCurrencyFactory(impl: DefaultMoneyAccountCurrencyFactory): MoneyAccountCurrencyFactory

    @Binds
    @Singleton
    fun bindNonPortfolioCurrenciesProvider(impl: MoneyAccountCurrenciesProvider): NonPortfolioCurrenciesProvider

    @Binds
    @IntoSet
    fun bindMoneyAccountUserWalletDataCleaner(impl: MoneyAccountUserWalletDataCleaner): UserWalletDataCleaner

    companion object {

        @Provides
        @Singleton
        fun provideMoneyAccountStatusesStore(
            @ApplicationContext context: Context,
            scope: AppCoroutineScope,
            converter: MoneyAccountStatusValueDMConverter,
            dataStoreFactory: AppDataStoreFactory,
            userWalletsListRepository: UserWalletsListRepository,
        ): MoneyAccountStatusesStore {
            return MoneyAccountStatusesStore(
                runtimeStore = RuntimeSharedStore(),
                persistenceDataStore = dataStoreFactory.create(
                    serializer = KotlinxDataStoreSerializer(
                        defaultValue = emptyMap(),
                        serializer = MapSerializer(String.serializer(), MoneyAccountStatusValueDM.serializer()),
                        json = KotlinxDataStoreSerializer.jsonBuilder { classDiscriminator = "__type" },
                    ),
                    produceFile = { context.dataStoreFile(fileName = "money_account_statuses") },
                    scope = scope,
                ),
                converter = converter,
                userWalletsListRepository = userWalletsListRepository,
                scope = scope,
            )
        }

        @Provides
        @Singleton
        fun provideMoneyAccountStatusSupplier(
            factory: MoneyAccountStatusProducer.Factory,
        ): MoneyAccountStatusSupplier {
            return object : MoneyAccountStatusSupplier(
                factory = factory,
                keyCreator = { "money_account_status_${it.userWalletId.stringValue}_${it.currency}" },
            ) {}
        }

        @Provides
        @Singleton
        fun provideActivateMoneyAccountUseCase(
            repository: MoneyAccountActivationRepository,
        ): ActivateMoneyAccountUseCase {
            return ActivateMoneyAccountUseCase(repository = repository)
        }

        @Provides
        @Singleton
        fun provideIssueMoneyAccountUseCase(
            activateMoneyAccountUseCase: ActivateMoneyAccountUseCase,
            orderRepository: TangemPayOrderRepository,
            pollTangemPayAccountStatusesUseCase: PollTangemPayAccountStatusesUseCase,
            onboardingRepository: OnboardingRepository,
            analytics: AnalyticsEventHandler,
            appCoroutineScope: AppCoroutineScope,
        ): IssueMoneyAccountUseCase {
            return IssueMoneyAccountUseCase(
                activateMoneyAccountUseCase = activateMoneyAccountUseCase,
                orderRepository = orderRepository,
                pollTangemPayAccountStatusesUseCase = pollTangemPayAccountStatusesUseCase,
                onboardingRepository = onboardingRepository,
                analytics = analytics,
                appCoroutineScope = appCoroutineScope,
            )
        }

        @Provides
        @Singleton
        fun provideMoneyAccountOfferAnalyticsSender(
            getCustomerSummaryUseCase: GetCustomerSummaryUseCase,
            onboardingRepository: OnboardingRepository,
            analytics: AnalyticsEventHandler,
        ): MoneyAccountOfferAnalyticsSender {
            return MoneyAccountOfferAnalyticsSender(
                getCustomerSummaryUseCase = getCustomerSummaryUseCase,
                onboardingRepository = onboardingRepository,
                analytics = analytics,
            )
        }

        @Provides
        @Singleton
        fun provideSignAccountIssueWalletMessageUseCase(
            customerOrderRepository: CustomerOrderRepository,
            authDataSource: TangemPayAuthDataSource,
            userWalletsListRepository: UserWalletsListRepository,
            pollTangemPayAccountStatusesUseCase: PollTangemPayAccountStatusesUseCase,
            appCoroutineScope: AppCoroutineScope,
            locallyCompletedOrderStepsStore: LocallyCompletedOrderStepsStore,
        ): SignAccountIssueWalletMessageUseCase {
            return SignAccountIssueWalletMessageUseCase(
                repository = customerOrderRepository,
                authDataSource = authDataSource,
                userWalletsListRepository = userWalletsListRepository,
                pollTangemPayAccountStatusesUseCase = pollTangemPayAccountStatusesUseCase,
                appCoroutineScope = appCoroutineScope,
                locallyCompletedOrderStepsStore = locallyCompletedOrderStepsStore,
            )
        }

        @Provides
        @Singleton
        fun provideAcceptMoneyAccountTermsUseCase(
            orderRepository: TangemPayOrderRepository,
            pollTangemPayAccountStatusesUseCase: PollTangemPayAccountStatusesUseCase,
            appCoroutineScope: AppCoroutineScope,
            locallyCompletedOrderStepsStore: LocallyCompletedOrderStepsStore,
        ): AcceptMoneyAccountTermsUseCase {
            return AcceptMoneyAccountTermsUseCase(
                orderRepository = orderRepository,
                pollTangemPayAccountStatusesUseCase = pollTangemPayAccountStatusesUseCase,
                appCoroutineScope = appCoroutineScope,
                locallyCompletedOrderStepsStore = locallyCompletedOrderStepsStore,
            )
        }

        @Provides
        @Singleton
        fun provideCompleteMoneyAccountVerificationUseCase(
            orderRepository: TangemPayOrderRepository,
            pollTangemPayAccountStatusesUseCase: PollTangemPayAccountStatusesUseCase,
            appCoroutineScope: AppCoroutineScope,
        ): CompleteMoneyAccountVerificationUseCase {
            return CompleteMoneyAccountVerificationUseCase(
                orderRepository = orderRepository,
                pollTangemPayAccountStatusesUseCase = pollTangemPayAccountStatusesUseCase,
                appCoroutineScope = appCoroutineScope,
            )
        }

        @Provides
        @Singleton
        fun provideStartTangemPayOnboardingUseCase(
            activateMoneyAccountUseCase: ActivateMoneyAccountUseCase,
            createOnboardingOrderUseCase: CreateOnboardingOrderUseCase,
            pollTangemPayAccountStatusesUseCase: PollTangemPayAccountStatusesUseCase,
            userWalletsListRepository: UserWalletsListRepository,
            analytics: AnalyticsEventHandler,
            appCoroutineScope: AppCoroutineScope,
        ): StartTangemPayOnboardingUseCase {
            return StartTangemPayOnboardingUseCase(
                activateMoneyAccountUseCase = activateMoneyAccountUseCase,
                createOnboardingOrderUseCase = createOnboardingOrderUseCase,
                pollTangemPayAccountStatusesUseCase = pollTangemPayAccountStatusesUseCase,
                userWalletsListRepository = userWalletsListRepository,
                analytics = analytics,
                appCoroutineScope = appCoroutineScope,
            )
        }

        @Provides
        @Singleton
        fun provideGetMoneyAccountBalanceUseCase(
            singleNetworkStatusFetcher: SingleNetworkStatusFetcher,
            singleNetworkStatusSupplier: SingleNetworkStatusSupplier,
            singleQuoteStatusFetcher: SingleQuoteStatusFetcher,
            singleQuoteStatusSupplier: SingleQuoteStatusSupplier,
        ): GetMoneyAccountBalanceUseCase {
            return GetMoneyAccountBalanceUseCase(
                singleNetworkStatusFetcher = singleNetworkStatusFetcher,
                singleNetworkStatusSupplier = singleNetworkStatusSupplier,
                singleQuoteStatusFetcher = singleQuoteStatusFetcher,
                singleQuoteStatusSupplier = singleQuoteStatusSupplier,
            )
        }

        @Provides
        fun provideFetchTangemPayAccountStatusesUseCase(
            paymentAccountStatusFetcher: PaymentAccountStatusFetcher,
            moneyAccountStatusFetcher: MoneyAccountStatusFetcher,
        ): FetchTangemPayAccountStatusesUseCase {
            return FetchTangemPayAccountStatusesUseCase(
                paymentAccountStatusFetcher = paymentAccountStatusFetcher,
                moneyAccountStatusFetcher = moneyAccountStatusFetcher,
            )
        }

        @Provides
        fun providePollTangemPayAccountStatusesUseCase(
            getCustomerSummaryUseCase: GetCustomerSummaryUseCase,
            fetchTangemPayAccountStatusesUseCase: FetchTangemPayAccountStatusesUseCase,
        ): PollTangemPayAccountStatusesUseCase {
            return PollTangemPayAccountStatusesUseCase(
                getCustomerSummaryUseCase = getCustomerSummaryUseCase,
                fetchTangemPayAccountStatusesUseCase = fetchTangemPayAccountStatusesUseCase,
                timeSource = TimeSource.Monotonic,
            )
        }

        @Suppress("LongParameterList")
        @Provides
        fun provideRunTangemPayMainSyncUseCase(
            tangemPayWithdrawRepository: TangemPayWithdrawRepository,
            restoreActiveCardOrdersUseCase: RestoreActiveCardOrdersUseCase,
            restoreOrdersUseCase: RestoreOrdersUseCase,
            pollTangemPayAccountStatusesUseCase: PollTangemPayAccountStatusesUseCase,
            paymentAccountStatusSupplier: PaymentAccountStatusSupplier,
            reportMoonpayTransferSentUseCase: ReportMoonpayTransferSentUseCase,
        ): RunTangemPayMainSyncUseCase {
            return RunTangemPayMainSyncUseCase(
                tangemPayWithdrawRepository = tangemPayWithdrawRepository,
                restoreActiveCardOrdersUseCase = restoreActiveCardOrdersUseCase,
                restoreOrdersUseCase = restoreOrdersUseCase,
                pollTangemPayAccountStatusesUseCase = pollTangemPayAccountStatusesUseCase,
                paymentAccountStatusSupplier = paymentAccountStatusSupplier,
                reportMoonpayTransferSentUseCase = reportMoonpayTransferSentUseCase,
            )
        }

        @Provides
        fun provideRenewTangemPaySessionUseCase(
            produceTangemPayInitialDataUseCase: ProduceTangemPayInitialDataUseCase,
            fetchTangemPayAccountStatusesUseCase: FetchTangemPayAccountStatusesUseCase,
        ): RenewTangemPaySessionUseCase {
            return RenewTangemPaySessionUseCase(
                produceTangemPayInitialDataUseCase = produceTangemPayInitialDataUseCase,
                fetchTangemPayAccountStatusesUseCase = fetchTangemPayAccountStatusesUseCase,
            )
        }

        @Provides
        fun provideIsMoneyAccountPathOccupiedUseCase(
            singleAccountListSupplier: SingleAccountListSupplier,
        ): IsMoneyAccountPathOccupiedUseCase {
            return IsMoneyAccountPathOccupiedUseCase(singleAccountListSupplier = singleAccountListSupplier)
        }

        @Provides
        fun provideGetTangemPayProductsAvailabilityUseCase(
            isMoneyAccountPathOccupiedUseCase: IsMoneyAccountPathOccupiedUseCase,
            getCustomerSummaryUseCase: GetCustomerSummaryUseCase,
        ): GetTangemPayProductsAvailabilityUseCase {
            return GetTangemPayProductsAvailabilityUseCase(
                isMoneyAccountPathOccupiedUseCase = isMoneyAccountPathOccupiedUseCase,
                getCustomerSummaryUseCase = getCustomerSummaryUseCase,
            )
        }

        @Provides
        fun provideGetBankDetailsUseCase(
            onboardingRepository: OnboardingRepository,
            getOnrampFeesUseCase: GetOnrampFeesUseCase,
        ): GetBankDetailsUseCase {
            return GetBankDetailsUseCase(
                onboardingRepository = onboardingRepository,
                getOnrampFeesUseCase = getOnrampFeesUseCase,
            )
        }

        @Provides
        @MoneyAccountContributions
        fun provideMoneyAccountContributionProviders(
            yieldSupply: YieldSupplyBalanceProvider,
        ): List<BalanceContributionProvider> {
            return listOf(yieldSupply)
        }

        @Provides
        @MoneyAccountContributions
        fun provideMoneyAccountContributionFetchers(
            yieldSupply: YieldSupplyBalanceFetcher,
        ): List<BalanceContributionFetcher> {
            return listOf(yieldSupply)
        }
    }
}