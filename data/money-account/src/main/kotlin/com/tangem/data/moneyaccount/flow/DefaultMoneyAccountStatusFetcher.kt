package com.tangem.data.moneyaccount.flow

import arrow.core.Either
import arrow.core.getOrElse
import arrow.core.right
import com.tangem.core.local.connection.NetworkConnectionManager
import com.tangem.data.moneyaccount.contribution.MoneyAccountContributionsFetcher
import com.tangem.data.moneyaccount.store.MoneyAccountStatusesStore
import com.tangem.domain.core.utils.catchOn
import com.tangem.domain.models.StatusSource
import com.tangem.domain.models.account.Account
import com.tangem.domain.models.account.AccountStatus
import com.tangem.domain.models.account.MoneyAccountCurrency
import com.tangem.domain.models.account.MoneyAccountStatusValue
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.tangempay.TangemPayEligibilityType
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.moneyaccount.currency.MoneyAccountCurrencyFactory
import com.tangem.domain.moneyaccount.flow.MoneyAccountStatusFetcher
import com.tangem.domain.moneyaccount.usecase.GetMoneyAccountBalanceUseCase
import com.tangem.domain.tangempay.error.TangemPayApiError
import com.tangem.domain.tangempay.model.CachePolicy
import com.tangem.domain.tangempay.model.CustomerInfo
import com.tangem.domain.tangempay.repository.OnboardingRepository
import com.tangem.domain.tangempay.usecase.GetCustomerSummaryUseCase
import com.tangem.domain.tangempay.usecase.ResolveMoneyAccountStatusFromSummaryUseCase
import com.tangem.domain.tangempay.utils.isKycAdditionalInfoRequested
import com.tangem.domain.wallets.derivations.DerivationsRepository
import com.tangem.security.DeviceSecurityInfoProvider
import com.tangem.security.isSecurityExposed
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import com.tangem.utils.coroutines.runSuspendCatching
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject

@Suppress("LongParameterList")
internal class DefaultMoneyAccountStatusFetcher @Inject constructor(
    private val moneyAccountStatusesStore: MoneyAccountStatusesStore,
    private val onboardingRepository: OnboardingRepository,
    private val dispatchers: CoroutineDispatcherProvider,
    private val getMoneyAccountBalanceUseCase: GetMoneyAccountBalanceUseCase,
    private val deviceSecurity: DeviceSecurityInfoProvider,
    private val moneyAccountCurrencyFactory: MoneyAccountCurrencyFactory,
    private val resolveMoneyAccountStatusFromSummaryUseCase: ResolveMoneyAccountStatusFromSummaryUseCase,
    private val getCustomerSummaryUseCase: GetCustomerSummaryUseCase,
    private val networkConnectionManager: NetworkConnectionManager,
    private val contributionsFetcher: MoneyAccountContributionsFetcher,
    private val derivationsRepository: DerivationsRepository,
) : MoneyAccountStatusFetcher {

    private val mutexMap = ConcurrentHashMap<UserWalletId, Mutex>()

    override suspend fun invoke(params: MoneyAccountStatusFetcher.Params): Either<Throwable, Unit> {
        val mutex = mutexMap.getOrPut(params.userWalletId, ::Mutex)
        if (!mutex.tryLock()) {
            mutex.withLock {}
            return Unit.right()
        }
        return try {
            runFetching(params)
        } finally {
            mutex.unlock()
        }
    }

    private suspend fun runFetching(params: MoneyAccountStatusFetcher.Params): Either<Throwable, Unit> {
        val userWalletId = params.userWalletId
        return Either.catchOn(dispatchers.default) {
            moneyAccountStatusesStore.store(
                statuses = fetchAccounts(userWalletId),
            )
        }.onLeft {
            runSuspendCatching {
                val statuses = MoneyAccountCurrency.entries.map { currency ->
                    val account = Account.Money(userWalletId = userWalletId, currency = currency)
                    val cached = getCachedStatusOrNull(
                        account = account,
                        error = MoneyAccountStatusValue.Error.Unavailable,
                    )
                    AccountStatus.Money(account = account, value = cached ?: MoneyAccountStatusValue.Empty)
                }
                moneyAccountStatusesStore.store(statuses = statuses)
            }
        }
    }

    private suspend fun fetchAccounts(userWalletId: UserWalletId): List<AccountStatus.Money> {
        val accounts = MoneyAccountCurrency.entries.map { Account.Money(userWalletId = userWalletId, currency = it) }

        if (deviceSecurity.isSecurityExposed()) {
            return accounts.map { AccountStatus.Money(it, MoneyAccountStatusValue.Error.ExposedDevice) }
        }

        return onboardingRepository.hasTangemPayInWallet(userWalletId)
            .fold(
                ifLeft = { error ->
                    accounts.map { account ->
                        AccountStatus.Money(
                            account = account,
                            value = when (error) {
                                is TangemPayApiError.NotFound -> MoneyAccountStatusValue.Empty
                                else -> error.toCachedStatusOrDefault(
                                    account = account,
                                    defaultStatus = MoneyAccountStatusValue.Empty,
                                )
                            },
                        )
                    }
                },
                ifRight = { hasCustomer ->
                    if (!hasCustomer) {
                        return accounts.map { AccountStatus.Money(it, MoneyAccountStatusValue.Empty) }
                    }

                    val summary = getCustomerSummaryUseCase.invoke(userWalletId, CachePolicy.REFRESH)
                        .getOrElse { error ->
                            return accounts.map { account ->
                                AccountStatus.Money(
                                    account = account,
                                    value = error.toCachedStatusOrDefault(
                                        account = account,
                                        defaultStatus = MoneyAccountStatusValue.Empty,
                                    ),
                                )
                            }
                        }

                    val resolved = accounts.associateWith { account ->
                        resolveMoneyAccountStatusFromSummaryUseCase(userWalletId, summary, account.currency)
                    }
                    val opened = fetchOpenedAccounts(userWalletId, resolved.filterValues { it == null }.keys)

                    accounts.map { account ->
                        AccountStatus.Money(account, resolved[account] ?: opened.getValue(account))
                    }
                },
            )
    }

    private suspend fun fetchOpenedAccounts(
        userWalletId: UserWalletId,
        accounts: Set<Account.Money>,
    ): Map<Account.Money, MoneyAccountStatusValue> {
        if (accounts.isEmpty()) return emptyMap()

        return coroutineScope {
            val customerInfo = async { onboardingRepository.getCustomerInfo(userWalletId) }
            accounts
                .map { account -> async { account to fetchOpenedAccount(account, customerInfo) } }
                .awaitAll()
                .toMap()
        }
    }

    private suspend fun fetchOpenedAccount(
        account: Account.Money,
        customerInfoDeferred: Deferred<Either<TangemPayApiError, CustomerInfo>>,
    ): MoneyAccountStatusValue = coroutineScope {
        val userWalletId = account.userWalletId
        val cryptoCurrency = moneyAccountCurrencyFactory.create(userWalletId, account.currency)
        val balanceDeferred = async {
            getMoneyAccountBalanceUseCase.invoke(userWalletId, account.currency, cryptoCurrency)
        }
        val contributionsDeferred = async { contributionsFetcher.fetch(userWalletId, cryptoCurrency) }
        val bankOfframpDeferred = async { isBankOfframpAvailable(account) }
        val derivationMissingDeferred = async { isDerivationMissing(userWalletId, cryptoCurrency) }
        val customerInfo = customerInfoDeferred.await().getOrElse { error ->
            balanceDeferred.cancel()
            contributionsDeferred.cancel()
            bankOfframpDeferred.cancel()
            derivationMissingDeferred.cancel()
            return@coroutineScope error.toCachedStatusOrDefault(account, MoneyAccountStatusValue.Error.Unavailable)
        }
        val balance = balanceDeferred.await().getOrNull()
        val isBankOfframpAvailable = bankOfframpDeferred.await()
        val isDerivationMissing = derivationMissingDeferred.await()
        val instance = customerInfo.accountProductInstance(account.currency)
        val isFormer = customerInfo.state == CustomerInfo.State.FORMER

        when {
            isFormer || instance?.status == CustomerInfo.ProductInstance.Status.DEACTIVATED -> {
                MoneyAccountStatusValue.Empty
            }
            instance?.status == CustomerInfo.ProductInstance.Status.ACTIVE -> {
                MoneyAccountStatusValue.Account.Active(
                    source = StatusSource.ACTUAL,
                    cryptoCurrency = cryptoCurrency,
                    balance = balance,
                    customerId = customerInfo.customerId,
                    productInstanceId = instance.id,
                    error = MoneyAccountStatusValue.Error.NotSynced.takeIf { isDerivationMissing },
                    isBankOfframpAvailable = isBankOfframpAvailable,
                    isKycAdditionalInfoRequired = customerInfo.isKycAdditionalInfoRequested,
                )
            }
            else -> MoneyAccountStatusValue.Onboarding.Activating(
                source = StatusSource.ACTUAL,
                customerId = customerInfo.customerId,
                step = MoneyAccountStatusValue.Onboarding.Activating.Step.ISSUING,
            )
        }
    }

    private suspend fun isDerivationMissing(userWalletId: UserWalletId, cryptoCurrency: CryptoCurrency): Boolean {
        return runSuspendCatching {
            derivationsRepository.findMissingDerivations(userWalletId, listOf(cryptoCurrency)).isNotEmpty()
        }.getOrElse { false }
    }

    private suspend fun isBankOfframpAvailable(account: Account.Money): Boolean? = when (account.currency) {
        MoneyAccountCurrency.USD -> onboardingRepository.fetchCustomerEligibility(account.userWalletId)
            .getOrNull()
            ?.contains(TangemPayEligibilityType.BANK_OFFRAMP)
        MoneyAccountCurrency.EUR -> true
    }

    private fun CustomerInfo.accountProductInstance(currency: MoneyAccountCurrency): CustomerInfo.ProductInstance? {
        return when (currency) {
            MoneyAccountCurrency.USD -> moneyAccountProductInstance
            MoneyAccountCurrency.EUR -> eurAccountProductInstance
        }
    }

    private suspend fun TangemPayApiError.toCachedStatusOrDefault(
        account: Account.Money,
        defaultStatus: MoneyAccountStatusValue,
    ): MoneyAccountStatusValue {
        return getCachedStatusOrNull(account = account, error = toAccountError()) ?: defaultStatus
    }

    private fun TangemPayApiError.toAccountError(): MoneyAccountStatusValue.Error {
        val isSessionExpired = this is TangemPayApiError.RefreshTokenExpired && networkConnectionManager.isOnlineSync
        return if (isSessionExpired) {
            MoneyAccountStatusValue.Error.NotSynced
        } else {
            MoneyAccountStatusValue.Error.Unavailable
        }
    }

    private suspend fun getCachedStatusOrNull(
        account: Account.Money,
        error: MoneyAccountStatusValue.Error,
    ): MoneyAccountStatusValue? {
        val cached = moneyAccountStatusesStore.getSyncOrNull(account.userWalletId, account.currency)?.value
        return when (cached) {
            is MoneyAccountStatusValue.Account -> cached.copySealed(source = StatusSource.ONLY_CACHE, error = error)
            is MoneyAccountStatusValue.Onboarding -> cached.copySealed(source = StatusSource.ONLY_CACHE)
            is MoneyAccountStatusValue.Error -> null
            null, is MoneyAccountStatusValue.Empty -> cached
        }
    }
}