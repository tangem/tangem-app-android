@file:OptIn(ExperimentalCoroutinesApi::class)

package com.tangem.domain.collectibles.activitylog

import arrow.core.Either
import arrow.core.getOrElse
import arrow.core.right
import com.tangem.domain.collectibles.account.repository.CollectiblesAccountRepository
import com.tangem.domain.collectibles.models.CollectibleActivityEvent
import com.tangem.domain.collectibles.models.CollectibleVaultTransfer
import com.tangem.domain.collectibles.models.CollectiblesActivityLogState
import com.tangem.domain.collectibles.models.CollectiblesActivityLogState.NextPage
import com.tangem.domain.collectibles.models.CollectiblesError
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.pagination.BatchAction
import com.tangem.pagination.BatchFetchResult
import com.tangem.pagination.PaginationStatus
import com.tangem.pagination.exception.EndOfPaginationException
import com.tangem.utils.logging.TangemLogger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.dropWhile
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.runningReduce
import java.math.BigDecimal
import java.time.Duration
import javax.inject.Inject

/**
 * The Packs activity log of one wallet.
 *
 * The vault's transfers are the backbone: they are paged, and the backend's events are mixed in only as far back as
 * the oldest loaded transfer, so the timeline never runs ahead of the chain. The newest page is cached on disk: a
 * visit shows it at once and replaces it with a fresh one, or keeps it when the refresh fails.
 */
class CollectiblesActivityLogManager internal constructor(
    private val userWalletId: UserWalletId,
    private val repository: CollectiblesActivityLogRepository,
    private val accountRepository: CollectiblesAccountRepository,
    scope: CoroutineScope,
) {

    private val actions = MutableSharedFlow<CollectibleVaultTransfersBatchAction>(replay = 1)
    private val loadMoreLock = Mutex()
    private val historyEventsLoader = CollectibleHistoryEventsLoader(
        userWalletId = userWalletId,
        repository = repository,
        pageSize = HISTORY_PAGE_SIZE,
    )

    private val transfersBatchFlow = repository.getVaultTransfersBatchFlow(
        context = CollectibleVaultTransfersBatchingContext(actionsFlow = actions, coroutineScope = scope),
        batchSize = PAGE_SIZE,
    )

    val state: Flow<CollectiblesActivityLogState> = flow {
        repository.getCachedEvents(userWalletId)?.let { cached ->
            emit(
                CollectiblesActivityLogState.Content(
                    events = cached,
                    isRefreshing = true,
                    isRefreshFailed = false,
                    nextPage = NextPage.Idle,
                ),
            )
        }
        emitAll(
            transfersBatchFlow.state
                .map(::dropDust)
                .onEach(::loadMoreUntilScrollable)
                .mapLatest(::buildState),
        )
    }
        .runningReduce(::keepShownWhileRefreshing)
        .distinctUntilChanged()

    suspend fun refresh() {
        val config = CollectibleVaultTransfersListConfig(
            userWalletId = userWalletId,
            vault = accountRepository.getStatusSync(userWalletId)?.balance,
        )

        historyEventsLoader.reset()
        actions.emit(BatchAction.Reload(config))
    }

    suspend fun loadMore() {
        if (!loadMoreLock.tryLock()) return

        try {
            val failedState = transfersBatchFlow.state.value
                .takeIf { state -> state.status is PaginationStatus.InitialLoadingError }

            if (failedState != null) refresh()

            val status = transfersBatchFlow.state
                .dropWhile { state -> state === failedState }
                .first { state -> !state.status.isInitialLoad() }
                .status

            if (status is PaginationStatus.Paginating && status.hasMore()) {
                actions.emit(BatchAction.LoadMore())
            }
        } finally {
            loadMoreLock.unlock()
        }
    }

    private fun dropDust(batchState: CollectibleVaultTransfersBatchListState): CollectibleVaultTransfersBatchListState =
        batchState.copy(
            data = batchState.data.map { batch ->
                batch.copy(data = batch.data.filterNot { transfer -> transfer.isDust() })
            },
        )

    private fun CollectibleVaultTransfer.isDust(): Boolean = !isOutgoing && amount < DUST_THRESHOLD_USDC

    private suspend fun loadMoreUntilScrollable(batchState: CollectibleVaultTransfersBatchListState) {
        val status = batchState.status as? PaginationStatus.Paginating ?: return

        if (status.lastResult !is BatchFetchResult.Success || !status.hasMore()) return

        if (batchState.transfers().size < AUTO_LOAD_MORE_TARGET_COUNT) {
            actions.emit(BatchAction.LoadMore())
        }
    }

    private suspend fun buildState(batchState: CollectibleVaultTransfersBatchListState): CollectiblesActivityLogState {
        return when (val status = batchState.status) {
            PaginationStatus.None,
            PaginationStatus.InitialLoading,
            -> CollectiblesActivityLogState.Loading
            is PaginationStatus.InitialLoadingError -> {
                TangemLogger.e("Collectibles: activity log failed to load", status.throwable)
                CollectiblesActivityLogState.Error(status.throwable)
            }
            PaginationStatus.NextBatchLoading,
            is PaginationStatus.Paginating,
            PaginationStatus.EndOfPagination,
            -> {
                val transfers = batchState.transfers()
                val hasMore = status == PaginationStatus.NextBatchLoading ||
                    status is PaginationStatus.Paginating && status.hasMore()
                val historyEvents = historyEvents(transfers = transfers, hasMore = hasMore)
                val events = mergeCollectibleActivity(
                    transfers = transfers,
                    historyEvents = historyEvents.getOrElse { emptyList() },
                )

                repository.storeEvents(userWalletId = userWalletId, events = events, cachedCount = PAGE_SIZE)

                CollectiblesActivityLogState.Content(
                    events = events,
                    isRefreshing = false,
                    isRefreshFailed = historyEvents.isLeft(),
                    nextPage = status.toNextPage(),
                )
            }
        }
    }

    private fun keepShownWhileRefreshing(
        shown: CollectiblesActivityLogState,
        next: CollectiblesActivityLogState,
    ): CollectiblesActivityLogState {
        if (shown !is CollectiblesActivityLogState.Content) return next
        return when (next) {
            CollectiblesActivityLogState.Loading -> shown.copy(isRefreshing = true, nextPage = NextPage.Idle)
            is CollectiblesActivityLogState.Error -> shown.copy(isRefreshing = false, isRefreshFailed = true)
            is CollectiblesActivityLogState.Content -> next
        }
    }

    private suspend fun historyEvents(
        transfers: List<CollectibleVaultTransfer>,
        hasMore: Boolean,
    ): Either<CollectiblesError, List<CollectibleActivityEvent>> {
        val from = when {
            !hasMore -> null
            transfers.isEmpty() -> return emptyList<CollectibleActivityEvent>().right()
            else -> transfers.minOf(CollectibleVaultTransfer::occurredAt).minus(HISTORY_EVENT_SKEW)
        }

        return historyEventsLoader.eventsSince(from)
            .onLeft { error -> TangemLogger.e("Collectibles: activity log history events failed", error.cause) }
    }

    private fun CollectibleVaultTransfersBatchListState.transfers(): List<CollectibleVaultTransfer> =
        data.flatMap { batch -> batch.data }

    private fun PaginationStatus<*>.toNextPage(): NextPage = when {
        this == PaginationStatus.NextBatchLoading -> NextPage.Loading
        this is PaginationStatus.Paginating && lastResult.isFailure() -> NextPage.Failed
        else -> NextPage.Idle
    }

    private fun PaginationStatus.Paginating<*>.hasMore(): Boolean = when (val result = lastResult) {
        is BatchFetchResult.Success -> !result.isLast
        is BatchFetchResult.Error -> result.throwable !is EndOfPaginationException
    }

    private fun PaginationStatus<*>.isInitialLoad(): Boolean =
        this == PaginationStatus.None || this == PaginationStatus.InitialLoading

    private fun BatchFetchResult<*>.isFailure(): Boolean =
        this is BatchFetchResult.Error && throwable !is EndOfPaginationException

    class Factory @Inject constructor(
        private val repository: CollectiblesActivityLogRepository,
        private val accountRepository: CollectiblesAccountRepository,
    ) {

        fun create(userWalletId: UserWalletId, scope: CoroutineScope): CollectiblesActivityLogManager =
            CollectiblesActivityLogManager(
                userWalletId = userWalletId,
                repository = repository,
                accountRepository = accountRepository,
                scope = scope,
            )
    }

    private companion object {
        const val PAGE_SIZE = 50
        const val HISTORY_PAGE_SIZE = 75

        /** Number of loaded transfers considered enough to make the list scrollable. */
        const val AUTO_LOAD_MORE_TARGET_COUNT = 20

        val DUST_THRESHOLD_USDC: BigDecimal = BigDecimal("0.01")

        /** The backend may date an event before its block, so its window reaches a little past the oldest transfer. */
        val HISTORY_EVENT_SKEW: Duration = Duration.ofHours(1)
    }
}