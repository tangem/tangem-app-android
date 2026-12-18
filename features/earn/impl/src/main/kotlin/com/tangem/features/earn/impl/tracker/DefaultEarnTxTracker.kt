package com.tangem.features.earn.impl.tracker

import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.domain.account.status.utils.CryptoCurrencyOperations.getCryptoCurrency
import com.tangem.domain.account.supplier.SingleAccountListSupplier
import com.tangem.domain.common.wallets.UserWalletsListRepository
import com.tangem.domain.models.network.TxInfo
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.models.wallet.isLocked
import com.tangem.features.earn.impl.analytics.EarnTxResultAnalyticsEvent
import com.tangem.features.earn.impl.overview.EarnProductsRegistry
import com.tangem.features.earn.product.api.analytics.withOfferParams
import com.tangem.features.earn.product.api.product.EarnProduct
import com.tangem.features.earn.product.api.session.EarnSession
import com.tangem.features.earn.product.api.session.EarnStatusDetail
import com.tangem.features.earn.product.api.session.EarnTxRef
import com.tangem.features.earn.product.api.session.EarnTxStatus
import com.tangem.features.earn.product.api.session.EarnTxTracker
import com.tangem.features.txhistory.entity.TxHistoryContentUpdateEmitter
import com.tangem.utils.coroutines.AppCoroutineScope
import com.tangem.utils.coroutines.runSuspendCatching
import com.tangem.utils.logging.TangemLogger
import dagger.Lazy
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.seconds

@Suppress("LongParameterList")
@Singleton
internal class DefaultEarnTxTracker @Inject constructor(
    private val store: EarnTxStore,
    private val registry: Lazy<EarnProductsRegistry>,
    private val sessionFactories: Lazy<Map<String, @JvmSuppressWildcards EarnSession.Factory>>,
    private val userWalletsListRepository: UserWalletsListRepository,
    private val accountListSupplier: SingleAccountListSupplier,
    private val analyticsEventHandler: AnalyticsEventHandler,
    private val txHistoryContentUpdateEmitter: TxHistoryContentUpdateEmitter,
    private val appScope: AppCoroutineScope,
    private val clock: EarnTxClock,
) : EarnTxTracker {

    private val mutex = Mutex()
    private val trackedIds = mutableSetOf<String>()
    private val isWatchingUnlocks = AtomicBoolean(false)

    override fun onSent(ref: EarnTxRef) {
        appScope.launch {
            store.add(ref)
            track(ref)
        }
    }

    override fun resume() {
        appScope.launch { trackStored() }
    }

    private suspend fun trackStored(predicate: (EarnTxRef) -> Boolean = { true }) {
        store.all().filter(predicate).forEach { ref -> appScope.launch { track(ref) } }
    }

    private suspend fun track(ref: EarnTxRef) {
        if (!claim(ref.id)) return

        val isWaitingForWallet = try {
            runSuspendCatching { follow(ref) }
                .onFailure { TangemLogger.e("Earn tracker: tracking of ${ref.productId.value} failed, kept", it) }
                .getOrDefault(false)
        } finally {
            withContext(NonCancellable) { release(ref.id) }
        }
        // Started after the release: the first wallets emission may re-track this record at once
        if (isWaitingForWallet) watchUnlocks()
    }

    /** @return `true` when the record is kept until its wallet is loaded or unlocked */
    private suspend fun follow(ref: EarnTxRef): Boolean {
        // A journal read made before another tracking resolved this record must not report it again
        if (store.all().none { it.id == ref.id }) return false

        if (clock.now() - ref.createdAt > RECORD_TTL) {
            drop(ref, reason = "the result is still unknown after $RECORD_TTL")
            return false
        }

        val product = registry.get().find(ref.productId)
        val factory = sessionFactories.get()[ref.productId.productKey]
        if (product == null || factory == null) {
            drop(ref, reason = "the product or its session is unknown")
            return false
        }

        val wallets = withTimeoutOrNull(CURRENCY_TIMEOUT) {
            userWalletsListRepository.userWallets.filterNotNull().first()
        }
        if (wallets == null) return keepForWallet(ref, reason = "the wallets are not loaded")
        // The account list of a removed wallet never emits, it is only retried, so a removed wallet is checked here
        val wallet = wallets.firstOrNull { it.walletId == ref.userWalletId }
        if (wallet == null) {
            drop(ref, reason = "the wallet is removed")
            return false
        }
        if (wallet.isLocked) return keepForWallet(ref, reason = "the wallet is locked")

        val accountList = withTimeoutOrNull(CURRENCY_TIMEOUT) { accountListSupplier(ref.userWalletId).first() }
            ?: return keepForWallet(ref, reason = "the account list of the wallet is unavailable")
        val currency = accountList.getCryptoCurrency(ref.currencyId.value).getOrNull()
        if (currency == null) {
            drop(ref, reason = "the wallet has no such currency")
            return false
        }

        val sessionParams = EarnProduct.Params(
            userWalletId = ref.userWalletId,
            currency = currency,
            productId = ref.productId,
        )
        val status = factory.create(sessionParams)
            .track(ref)
            .firstOrNull { it.status != TxInfo.TransactionStatus.Unconfirmed || it.isAwaitingSettlement }

        report(ref = ref, product = product, params = sessionParams, status = status)
        return false
    }

    private suspend fun report(
        ref: EarnTxRef,
        product: EarnProduct,
        params: EarnProduct.Params,
        status: EarnTxStatus?,
    ) {
        val analytics = product.analytics(params)
        val event = when {
            status == null -> null
            // A queued withdrawal is accepted once its request is in progress; the settlement can take days
            status.isAwaitingSettlement || status.status == TxInfo.TransactionStatus.Confirmed ->
                EarnTxResultAnalyticsEvent.TransactionConfirmed(
                    category = analytics.category,
                    params = ref.analytics.params + ref.analytics.confirmedParams,
                )
            status.status == TxInfo.TransactionStatus.Failed -> EarnTxResultAnalyticsEvent.TransactionFailed(
                category = analytics.category,
                params = ref.analytics.params,
                errorCode = status.detail.toErrorCode(),
            )
            else -> null
        }
        if (event == null) {
            keep(ref, reason = "the result is unknown")
            return
        }

        reloadTokenHistory()
        refreshProduct(product, params)

        // Removed before sending: a crash in between loses the event instead of sending it twice
        store.remove(ref.id)
        if (!ref.analytics.isReported) return
        analyticsEventHandler.send(event.withOfferParams(analytics))
    }

    private fun EarnStatusDetail?.toErrorCode(): String = when (this) {
        is EarnStatusDetail.ErrorCode -> code
        EarnStatusDetail.Returned -> RETURNED
        is EarnStatusDetail.AwaitingSettlement,
        is EarnStatusDetail.Received,
        null,
        -> REVERTED
    }

    /**
     * The position is re-read only once the operation settles: read right after sending, the provider would not have
     * counted it yet and the balance would show the old position next to the new coin balance
     */
    private fun refreshProduct(product: EarnProduct, params: EarnProduct.Params) {
        appScope.launch {
            runSuspendCatching { product.refresh(params) }
                .onFailure { TangemLogger.e("Earn tracker: refresh of ${product.id.value} failed", it) }
                .onSuccess { result ->
                    result.onLeft { TangemLogger.e("Earn tracker: refresh of ${product.id.value} failed", it) }
                }
        }
    }

    /** A settled transaction leaves the pending rows, and the explorer lists it only a little later */
    private fun reloadTokenHistory() {
        appScope.launch {
            txHistoryContentUpdateEmitter.triggerUpdate()
            delay(EXPLORER_LAG)
            txHistoryContentUpdateEmitter.triggerUpdate()
        }
    }

    private suspend fun drop(ref: EarnTxRef, reason: String) {
        store.remove(ref.id)
        TangemLogger.e("Earn tracker: ${ref.productId.value} record dropped, $reason")
    }

    private fun keep(ref: EarnTxRef, reason: String) {
        TangemLogger.i("Earn tracker: ${ref.productId.value} record kept for the next start, $reason")
    }

    private fun keepForWallet(ref: EarnTxRef, reason: String): Boolean {
        TangemLogger.i("Earn tracker: ${ref.productId.value} record kept until its wallet is available, $reason")
        return true
    }

    /** A wallet that is loaded or unlocked later in the session gets its kept records tracked without a restart. */
    private fun watchUnlocks() {
        if (!isWatchingUnlocks.compareAndSet(false, true)) return

        appScope.launch {
            var unlocked = emptySet<UserWalletId>()
            userWalletsListRepository.userWallets
                .filterNotNull()
                .map { wallets -> wallets.filterNot { it.isLocked }.mapTo(mutableSetOf()) { it.walletId } }
                .collect { current ->
                    val newlyUnlocked = current - unlocked
                    unlocked = current
                    if (newlyUnlocked.isNotEmpty()) trackStored { ref -> ref.userWalletId in newlyUnlocked }
                }
        }
    }

    private suspend fun claim(id: String): Boolean = mutex.withLock { trackedIds.add(id) }

    private suspend fun release(id: String) {
        mutex.withLock { trackedIds.remove(id) }
    }

    private companion object {
        val CURRENCY_TIMEOUT = 30.seconds
        val RECORD_TTL = 7.days

        // The explorer may index a settled transaction a few seconds after the node reports it
        val EXPLORER_LAG = 10.seconds

        const val REVERTED = "Reverted"
        const val RETURNED = "Returned"
    }
}

private val EarnTxStatus.isAwaitingSettlement: Boolean
    get() = detail is EarnStatusDetail.AwaitingSettlement