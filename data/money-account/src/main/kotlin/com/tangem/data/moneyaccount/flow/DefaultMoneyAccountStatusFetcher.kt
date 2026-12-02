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
import com.tangem.domain.models.account.MoneyAccountStatusValue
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
import com.tangem.security.DeviceSecurityInfoProvider
import com.tangem.security.isSecurityExposed
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import com.tangem.utils.coroutines.runSuspendCatching
import kotlinx.coroutines.async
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
) : MoneyAccountStatusFetcher {

    private val mutexMap = ConcurrentHashMap<UserWalletId, Mutex>()

    override suspend fun invoke(params: MoneyAccountStatusFetcher.Params): Either<Throwable, Unit> {
        val userWalletId = params.userWalletId
        val mutex = mutexMap.getOrPut(userWalletId, ::Mutex)
        if (!mutex.tryLock()) {
            mutex.withLock {}
            return Unit.right()
        }
        return try {
            runFetching(userWalletId).map {}
        } finally {
            mutex.unlock()
        }
    }

    override suspend fun fetchStatus(userWalletId: UserWalletId): Either<Throwable, MoneyAccountStatusValue> =
        mutexMap.getOrPut(userWalletId, ::Mutex).withLock { runFetching(userWalletId) }

    private suspend fun runFetching(userWalletId: UserWalletId): Either<Throwable, MoneyAccountStatusValue> {
        val account = Account.Money(userWalletId = userWalletId)
        return Either.catchOn(dispatchers.default) {
            val value = fetch(userWalletId)
            moneyAccountStatusesStore.store(
                userWalletId = userWalletId,
                status = AccountStatus.Money(account = account, value = value),
            )
            value
        }.onLeft {
            runSuspendCatching {
                val cached = getCachedStatusOrNull(
                    userWalletId = userWalletId,
                    error = MoneyAccountStatusValue.Error.Unavailable,
                )
                moneyAccountStatusesStore.store(
                    userWalletId = userWalletId,
                    status = AccountStatus.Money(account = account, value = cached ?: MoneyAccountStatusValue.Empty),
                )
            }
        }
    }

    private suspend fun fetch(userWalletId: UserWalletId): MoneyAccountStatusValue {
        if (deviceSecurity.isSecurityExposed()) return MoneyAccountStatusValue.Error.ExposedDevice

        return onboardingRepository.hasTangemPayInWallet(userWalletId)
            .fold(
                ifLeft = { error ->
                    when (error) {
                        is TangemPayApiError.NotFound -> MoneyAccountStatusValue.Empty
                        else -> error.toCachedStatusOrDefault(
                            userWalletId = userWalletId,
                            defaultStatus = MoneyAccountStatusValue.Empty,
                        )
                    }
                },
                ifRight = { hasCustomer ->
                    if (!hasCustomer) return MoneyAccountStatusValue.Empty

                    val summary = getCustomerSummaryUseCase.invoke(userWalletId, CachePolicy.REFRESH)
                        .getOrElse { error ->
                            return error.toCachedStatusOrDefault(
                                userWalletId = userWalletId,
                                defaultStatus = MoneyAccountStatusValue.Empty,
                            )
                        }

                    when (val status = resolveMoneyAccountStatusFromSummaryUseCase(summary)) {
                        null -> fetchAccount(userWalletId)
                        else -> return status
                    }
                },
            )
    }

    private suspend fun fetchAccount(userWalletId: UserWalletId): MoneyAccountStatusValue = coroutineScope {
        val cryptoCurrency = moneyAccountCurrencyFactory.create(userWalletId)
        val balanceDeferred = async { getMoneyAccountBalanceUseCase.invoke(userWalletId, cryptoCurrency) }
        val contributionsDeferred = async { contributionsFetcher.fetch(userWalletId, cryptoCurrency) }
        val channelsDeferred = async { onboardingRepository.fetchCustomerEligibility(userWalletId) }
        val customerInfo = onboardingRepository.getCustomerInfo(userWalletId).getOrElse { error ->
            balanceDeferred.cancel()
            contributionsDeferred.cancel()
            channelsDeferred.cancel()
            return@coroutineScope error.toCachedStatusOrDefault(userWalletId, MoneyAccountStatusValue.Error.Unavailable)
        }
        val balance = balanceDeferred.await().getOrNull()
        val channels = channelsDeferred.await().getOrNull()
        val instance = customerInfo.moneyAccountProductInstance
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
                    error = null,
                    isBankOfframpAvailable = channels?.contains(TangemPayEligibilityType.BANK_OFFRAMP),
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

    private suspend fun TangemPayApiError.toCachedStatusOrDefault(
        userWalletId: UserWalletId,
        defaultStatus: MoneyAccountStatusValue,
    ): MoneyAccountStatusValue {
        return getCachedStatusOrNull(userWalletId = userWalletId, error = toAccountError()) ?: defaultStatus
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
        userWalletId: UserWalletId,
        error: MoneyAccountStatusValue.Error,
    ): MoneyAccountStatusValue? {
        return when (val cached = moneyAccountStatusesStore.getSyncOrNull(userWalletId)?.value) {
            is MoneyAccountStatusValue.Account -> cached.copySealed(source = StatusSource.ONLY_CACHE, error = error)
            is MoneyAccountStatusValue.Onboarding -> cached.copySealed(source = StatusSource.ONLY_CACHE)
            is MoneyAccountStatusValue.Error -> null
            null, is MoneyAccountStatusValue.Empty -> cached
        }
    }
}