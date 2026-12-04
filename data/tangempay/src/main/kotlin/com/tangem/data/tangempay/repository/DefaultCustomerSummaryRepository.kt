package com.tangem.data.tangempay.repository

import arrow.core.Either
import arrow.core.flatMap
import arrow.core.left
import arrow.core.right
import com.tangem.data.tangempay.analytics.TangemPayKycAnalyticsSender
import com.tangem.data.tangempay.analytics.TangemPayUserPropertiesSender
import com.tangem.data.tangempay.store.TangemPayCustomerSummaryStore
import com.tangem.data.tangempay.util.CustomerSummaryConverter
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.tangempay.model.CustomerSummary
import com.tangem.domain.tangempay.repository.CustomerSummaryRepository
import com.tangem.domain.tangempay.error.TangemPayApiError
import com.tangem.spend.datasource.tangempay.TangemPayApi
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
internal class DefaultCustomerSummaryRepository @Inject constructor(
    private val tangemPayApi: TangemPayApi,
    private val requestHelper: TangemPayRequestPerformer,
    private val customerSummaryStore: TangemPayCustomerSummaryStore,
    private val userPropertiesSender: TangemPayUserPropertiesSender,
    private val customerSummaryConverter: CustomerSummaryConverter,
    private val kycAnalyticsSender: TangemPayKycAnalyticsSender,
) : CustomerSummaryRepository {

    private val mutexes = ConcurrentHashMap<UserWalletId, Mutex>()

    override suspend fun fetch(userWalletId: UserWalletId): Either<TangemPayApiError, CustomerSummary> {
        val requestedAt = System.nanoTime()
        return mutexes.computeIfAbsent(userWalletId) { Mutex() }.withLock {
            val cache = customerSummaryStore.get().value[userWalletId]
                ?.takeIf { it.fetchedAt >= requestedAt }

            cache?.summary?.right() ?: request(userWalletId).onRight { summary ->
                val entry = TangemPayCustomerSummaryStore.Entry(
                    summary = summary,
                    fetchedAt = System.nanoTime(),
                )
                customerSummaryStore.update { cache -> cache + (userWalletId to entry) }
                userPropertiesSender.onSummaryFetched(userWalletId = userWalletId, summary = summary)
                kycAnalyticsSender.onSummaryFetched(userWalletId = userWalletId, summary = summary)
            }
        }
    }

    override fun getFromCache(userWalletId: UserWalletId): CustomerSummary? {
        return customerSummaryStore.get().value[userWalletId]?.summary
    }

    private suspend fun request(userWalletId: UserWalletId): Either<TangemPayApiError, CustomerSummary> {
        return requestHelper.performRequest(userWalletId) { authHeader ->
            tangemPayApi.getCustomerSummary(authHeader = authHeader)
        }.flatMap { response ->
            val result = response.result ?: return@flatMap TangemPayApiError.UnknownWithoutCode.left()
            customerSummaryConverter.convert(result).right()
        }
    }
}