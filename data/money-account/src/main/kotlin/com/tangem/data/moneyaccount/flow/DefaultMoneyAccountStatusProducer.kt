package com.tangem.data.moneyaccount.flow

import arrow.core.Option
import arrow.core.some
import com.tangem.core.local.connection.NetworkConnectionManager
import com.tangem.core.local.connection.mapOnConnectionLost
import com.tangem.data.moneyaccount.contribution.MoneyAccountContributionsResolver
import com.tangem.data.moneyaccount.store.MoneyAccountStatusesStore
import com.tangem.domain.core.flow.FlowProducerTools
import com.tangem.domain.models.StatusSource
import com.tangem.domain.models.account.Account
import com.tangem.domain.models.account.AccountStatus
import com.tangem.domain.models.account.MoneyAccountStatusValue
import com.tangem.domain.moneyaccount.flow.MoneyAccountStatusProducer
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map

internal class DefaultMoneyAccountStatusProducer @AssistedInject constructor(
    @Assisted private val params: MoneyAccountStatusProducer.Params,
    override val flowProducerTools: FlowProducerTools,
    private val moneyAccountStatusesStore: MoneyAccountStatusesStore,
    private val contributionsResolver: MoneyAccountContributionsResolver,
    private val networkConnectionManager: NetworkConnectionManager,
    private val dispatchers: CoroutineDispatcherProvider,
) : MoneyAccountStatusProducer {

    private val account = Account.Money(userWalletId = params.userWalletId, currency = params.currency)

    override val fallback: Option<AccountStatus.Money>
        get() = AccountStatus.Money(account = account, value = MoneyAccountStatusValue.Empty).some()

    override fun produce(): Flow<AccountStatus.Money> {
        return moneyAccountStatusesStore.get(userWalletId = params.userWalletId, currency = params.currency)
            .map { status -> status?.value ?: MoneyAccountStatusValue.Empty }
            .mapOnConnectionLost(networkConnectionManager) { value ->
                when (value) {
                    is MoneyAccountStatusValue.Account -> {
                        value.copySealed(source = StatusSource.ONLY_CACHE)
                    }
                    is MoneyAccountStatusValue.Onboarding -> {
                        value.copySealed(source = StatusSource.ONLY_CACHE)
                    }
                    else -> value
                }
            }
            .flatMapLatest { contributionsResolver.withContributions(userWalletId = params.userWalletId, value = it) }
            .map { AccountStatus.Money(account = account, value = it) }
            .flowOn(dispatchers.default)
    }

    @AssistedFactory
    interface Factory : MoneyAccountStatusProducer.Factory {
        override fun create(params: MoneyAccountStatusProducer.Params): DefaultMoneyAccountStatusProducer
    }
}