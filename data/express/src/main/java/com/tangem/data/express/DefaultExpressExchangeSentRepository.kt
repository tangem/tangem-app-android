package com.tangem.data.express

import com.tangem.core.remote.response.ApiResponse
import com.tangem.core.remote.response.ApiResponseError
import com.tangem.core.remote.response.ApiResponseError.HttpException
import com.tangem.data.express.models.PendingExchangeSentDTO
import com.tangem.datasource.api.common.response.getOrThrow
import com.tangem.datasource.local.preferences.AppPreferencesStore
import com.tangem.datasource.local.preferences.utils.getObjectListSync
import com.tangem.domain.common.wallets.UserWalletsListRepository
import com.tangem.domain.express.ExpressErrorResolver
import com.tangem.domain.express.ExpressExchangeSentRepository
import com.tangem.domain.express.ExpressFeatureToggles
import com.tangem.domain.express.models.ExpressError
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.grow.datasource.express.ExpressUtils
import com.tangem.grow.datasource.express.TangemExpressApi
import com.tangem.grow.datasource.express.models.request.ExchangeSentRequestBody
import com.tangem.grow.datasource.express.models.response.ExchangeSentResponseBody
import com.tangem.grow.datasource.preferences.GrowPreferencesKeys
import com.tangem.utils.coroutines.AppCoroutineScope
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import com.tangem.utils.coroutines.runSuspendCatching
import com.tangem.utils.logging.TangemLogger
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import javax.inject.Inject
import kotlin.time.Duration.Companion.seconds

@Suppress("LongParameterList")
internal class DefaultExpressExchangeSentRepository @Inject constructor(
    private val tangemExpressApi: TangemExpressApi,
    private val expressUtils: ExpressUtils,
    private val userWalletsListRepository: UserWalletsListRepository,
    private val appPreferencesStore: AppPreferencesStore,
    private val growPreferencesKeys: GrowPreferencesKeys,
    private val expressFeatureToggles: ExpressFeatureToggles,
    private val expressErrorResolver: ExpressErrorResolver,
    private val appScope: AppCoroutineScope,
    private val dispatchers: CoroutineDispatcherProvider,
) : ExpressExchangeSentRepository {

    private val inFlightMutex = Mutex()
    private val inFlightTxIds = mutableSetOf<String>()

    override suspend fun send(
        userWallet: UserWallet,
        txId: String,
        fromNetwork: String,
        fromAddress: String,
        payInAddress: String,
        txHash: String,
        payInExtraId: String?,
    ) {
        withContext(dispatchers.io) {
            val request = ExchangeSentRequestBody(
                txId = txId,
                fromNetwork = fromNetwork,
                fromAddress = fromAddress,
                payinAddress = payInAddress,
                payinExtraId = payInExtraId,
                txHash = txHash,
            )

            if (!expressFeatureToggles.isExchangeSentResendEnabled) {
                submit(userWallet = userWallet, request = request).getOrThrow()
                return@withContext
            }

            val pending = PendingExchangeSentDTO(userWalletId = userWallet.walletId.stringValue, request = request)
            // A failed write must not cost the hash its only attempt
            runSuspendCatching { store(pending) }
                .onFailure { TangemLogger.e("exchange-sent txId=$txId: storing the report failed", it) }

            // Another delivery of this report is already in flight, it settles the report
            val response = deliver(userWallet = userWallet, pending = pending) ?: return@withContext
            if (response is ApiResponse.Error && !response.cause.isRefusedByExpress()) {
                scheduleRetries(userWallet = userWallet, pending = pending)
            }
            response.getOrThrow()
        }
    }

    override suspend fun sendPending() {
        if (!expressFeatureToggles.isExchangeSentResendEnabled) return

        withContext(dispatchers.io) {
            runSuspendCatching { sendStored() }
                .onFailure { TangemLogger.e("exchange-sent: resending the stored reports failed", it) }
        }
    }

    private suspend fun sendStored() {
        val pendingList = appPreferencesStore.getObjectListSync<PendingExchangeSentDTO>(
            key = growPreferencesKeys.pendingExchangeSentKey,
        )
        if (pendingList.isEmpty()) return

        val userWallets = userWalletsListRepository.userWalletsSync()
        pendingList.forEach { pending ->
            val userWallet = userWallets.firstOrNull { it.walletId.stringValue == pending.userWalletId }
            if (userWallet == null) {
                remove(pending)
                TangemLogger.e("exchange-sent txId=${pending.request.txId}: report dropped, the wallet is removed")
                return@forEach
            }

            deliver(userWallet = userWallet, pending = pending)
        }
    }

    private fun scheduleRetries(userWallet: UserWallet, pending: PendingExchangeSentDTO) {
        appScope.launch {
            runSuspendCatching { retry(userWallet = userWallet, pending = pending) }
                .onFailure { TangemLogger.e("exchange-sent txId=${pending.request.txId}: retries failed", it) }
        }
    }

    private suspend fun retry(userWallet: UserWallet, pending: PendingExchangeSentDTO) {
        for (retryDelay in RETRY_DELAYS) {
            delay(retryDelay)
            if (!isStored(pending.request.txId)) return

            val response = deliver(userWallet = userWallet, pending = pending) ?: return
            val isSettled = when (response) {
                is ApiResponse.Success -> true
                is ApiResponse.Error -> response.cause.isRefusedByExpress()
            }
            if (isSettled) return
        }
    }

    /** @return `null` when this report is already being delivered */
    private suspend fun deliver(
        userWallet: UserWallet,
        pending: PendingExchangeSentDTO,
    ): ApiResponse<ExchangeSentResponseBody>? = withContext(dispatchers.io) {
        val txId = pending.request.txId
        if (!claim(txId)) return@withContext null

        try {
            val response = submit(userWallet = userWallet, request = pending.request)
            runSuspendCatching { settle(pending = pending, response = response) }
                .onFailure { TangemLogger.e("exchange-sent txId=$txId: updating the stored report failed", it) }
            response
        } finally {
            withContext(NonCancellable) { release(txId) }
        }
    }

    private suspend fun submit(
        userWallet: UserWallet,
        request: ExchangeSentRequestBody,
    ): ApiResponse<ExchangeSentResponseBody> = tangemExpressApi.exchangeSent(
        userWalletId = userWallet.walletId.stringValue,
        refCode = expressUtils.getRefCode(userWallet = userWallet),
        batchId = expressUtils.getBatchId(userWallet = userWallet),
        body = request,
    )

    private suspend fun settle(pending: PendingExchangeSentDTO, response: ApiResponse<ExchangeSentResponseBody>) {
        val txId = pending.request.txId
        when (response) {
            is ApiResponse.Success -> {
                remove(pending)
                TangemLogger.i("exchange-sent txId=$txId: accepted")
            }
            is ApiResponse.Error -> if (response.cause.isRefusedByExpress()) {
                remove(pending)
                TangemLogger.e("exchange-sent txId=$txId: refused, report dropped", response.cause)
            } else {
                TangemLogger.e("exchange-sent txId=$txId: failed, report kept", response.cause)
            }
        }
    }

    /**
     * Express refused the report only when it answered a 4xx with its own coded error. Any other failure may pass on
     * a later attempt: a 5xx, even with an Express body (2200 is its internal error), or an HTTP error with an empty
     * or foreign body (a gateway, a proxy).
     */
    private fun ApiResponseError.isRefusedByExpress(): Boolean =
        this is HttpException && !isServerError() && expressErrorResolver.resolve(this) !is ExpressError.UnknownError

    private suspend fun store(pending: PendingExchangeSentDTO) {
        appPreferencesStore.editData { preferences ->
            val stored = preferences.getObjectListOrDefault<PendingExchangeSentDTO>(
                key = growPreferencesKeys.pendingExchangeSentKey,
                default = emptyList(),
            )
            preferences.setObjectList(
                key = growPreferencesKeys.pendingExchangeSentKey,
                value = stored.filterNot { it.request.txId == pending.request.txId } + pending,
            )
        }
    }

    private suspend fun isStored(txId: String): Boolean = appPreferencesStore
        .getObjectListSync<PendingExchangeSentDTO>(key = growPreferencesKeys.pendingExchangeSentKey)
        .any { it.request.txId == txId }

    private suspend fun claim(txId: String): Boolean = inFlightMutex.withLock { inFlightTxIds.add(txId) }

    private suspend fun release(txId: String) {
        inFlightMutex.withLock { inFlightTxIds.remove(txId) }
    }

    private suspend fun remove(pending: PendingExchangeSentDTO) {
        appPreferencesStore.editData { preferences ->
            val stored = preferences.getObjectListOrDefault<PendingExchangeSentDTO>(
                key = growPreferencesKeys.pendingExchangeSentKey,
                default = emptyList(),
            )
            preferences.setObjectList(
                key = growPreferencesKeys.pendingExchangeSentKey,
                value = stored.filterNot { it.request.txId == pending.request.txId },
            )
        }
    }

    private companion object {
        /** Same schedule as iOS: a report that failed on its first attempt is retried 5 s, 30 s and 120 s later */
        val RETRY_DELAYS = listOf(5.seconds, 30.seconds, 120.seconds)
    }
}