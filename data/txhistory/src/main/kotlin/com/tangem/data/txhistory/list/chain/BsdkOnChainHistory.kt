@file:OptIn(ExperimentalCoroutinesApi::class)

package com.tangem.data.txhistory.list.chain

import com.tangem.data.txhistory.list.EarnVaultTransfers
import com.tangem.data.txhistory.list.FinishedJointOperations
import com.tangem.data.txhistory.list.chain.BsdkOnChainHistory.Companion.AUTO_LOAD_MORE_TARGET_COUNT
import com.tangem.data.txhistory.list.mergeTxHistoryInfos
import com.tangem.domain.models.network.TxInfo
import com.tangem.domain.quotes.GetCurrencyUSDQuoteUseCase
import com.tangem.domain.txhistory.TxHistoryFeatureToggles
import com.tangem.domain.txhistory.list.HistoryTxListManager.HistoryEnvironment
import com.tangem.domain.txhistory.list.HistoryTxListManager.HistoryState
import com.tangem.domain.txhistory.model.TxHistoryInfo
import com.tangem.domain.txhistory.model.TxHistoryListBatchingContext
import com.tangem.domain.txhistory.model.TxHistoryListConfig
import com.tangem.domain.txhistory.models.PaginationWrapper
import com.tangem.domain.txhistory.repository.TxHistoryRepositoryV2
import com.tangem.pagination.BatchAction
import com.tangem.pagination.BatchFetchResult
import com.tangem.pagination.BatchListState
import com.tangem.pagination.PaginationStatus
import com.tangem.utils.annotations.RemoveWithToggle
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.*
import java.math.BigDecimal

private typealias HistoryTxBatchAction = BatchAction<Int, TxHistoryListConfig, Nothing>

/**
 * On-chain backbone backed by the blockchain SDK history, with the express history, the finished joint transfers and
 * the earn vault operations windowed to the loaded page.
 */
internal class BsdkOnChainHistory @AssistedInject constructor(
    private val repository: TxHistoryRepositoryV2,
    private val currencyUSDQuote: GetCurrencyUSDQuoteUseCase,
    private val finishedJointOperations: FinishedJointOperations,
    private val earnVaultTransfers: EarnVaultTransfers,
    private val txHistoryFeatureToggles: TxHistoryFeatureToggles,
    @Assisted private val env: HistoryEnvironment,
) : OnChainHistory {
    private val userWalletId get() = env.userWalletId
    private val currency get() = env.currency

    override val actions: Channel<Action> = Channel()

    override fun history(): Flow<HistoryState> {
        val actionsFlow = flow {
            // initial load
            emit(Action.Reload(shouldRefresh = false))
            // receive user actions
            actions.receiveAsFlow().collect { emit(it) }
        }
        val batchFlow = repository.getTxHistoryBatchFlow(
            context = TxHistoryListBatchingContext(
                actionsFlow = actionsFlow.map { it.toBatchAction() },
                coroutineScope = env.modelScope,
            ),
            batchSize = BATCH_SIZE,
        )
        val usdQuoteLoad = env.modelScope
            .async { env.currency.id.rawCurrencyId?.let { currencyUSDQuote.invoke(it) } }

        return batchFlow.state
            .map { batchState -> dropDust(batchState, usdQuote = usdQuoteLoad.await()) }
            .map(::dropAccountActivationsIfDisabled)
            .onEach { batchState -> autoLoadMoreUntilScrollable(batchState) }
            .flatMapLatest { batchState -> buildState(batchState) }
    }

    /**
     * Hides dust — incoming transactions worth less than [DUST_THRESHOLD_USD] — from the loaded backbone.
     *
     * always kept.
     */
    private fun dropDust(
        batchState: BatchListState<Int, PaginationWrapper<TxInfo>>,
        usdQuote: BigDecimal?,
    ): BatchListState<Int, PaginationWrapper<TxInfo>> {
        if (usdQuote == null) return batchState

        return batchState.copy(
            data = batchState.data.map { batch ->
                val items = batch.data.items.filterNot { isDust(it, usdQuote) }
                batch.copy(data = batch.data.copy(items = items))
            },
        )
    }

    @RemoveWithToggle(
        toggleName = "AND_19401_XRPL_ACCOUNT_ACTIVATION_ENABLED",
        description = "Remove together with its .map call in history()",
    )
    private fun dropAccountActivationsIfDisabled(
        batchState: BatchListState<Int, PaginationWrapper<TxInfo>>,
    ): BatchListState<Int, PaginationWrapper<TxInfo>> {
        if (txHistoryFeatureToggles.isAccountActivationEnabled) return batchState

        return batchState.copy(
            data = batchState.data.map { batch ->
                val items = batch.data.items.filterNot { it.type is TxInfo.TransactionType.AccountActivation }
                batch.copy(data = batch.data.copy(items = items))
            },
        )
    }

    /**
     * Dust is what the user never asked for and gains nothing from: a negligible credit landing on their address —
     * spam, an exchange remainder, a rounding leftover. What they sent themselves is always their own business, and an
     * approve carries no value at all (its worth is the allowance it grants, not its amount), so neither is ever dust.
     * Neither is a staking operation the user performed themselves: a claimed Tron reward is worth a fraction of a
     * cent, and cutting it would hide the very rows the staking history is made of. The same goes for an incentive
     * reward, however small: delivering it is the whole point of the claim. A Lending withdrawal is the user's own
     * operation too, and a full one reports no amount at all.
     */
    private fun isDust(txInfo: TxInfo, usdQuote: BigDecimal): Boolean = when {
        txInfo.isOutgoing -> false
        txInfo.type is TxInfo.TransactionType.Approve -> false
        txInfo.type is TxInfo.TransactionType.Staking -> false
        txInfo.type is TxInfo.TransactionType.IncentiveClaim -> false
        txInfo.type is TxInfo.TransactionType.Lending -> false
        else -> txInfo.amount * usdQuote < DUST_THRESHOLD_USD
    }

    /**
     * Keeps requesting the next page while the loaded on-chain backbone is too short to make the list scrollable
     * (fewer than [AUTO_LOAD_MORE_TARGET_COUNT] items) or the last page came back empty. Runs only in the
     * [PaginationStatus.Paginating] state, so it stops as soon as the backbone reaches [PaginationStatus.EndOfPagination].
     */
    private fun autoLoadMoreUntilScrollable(batchState: BatchListState<Int, PaginationWrapper<TxInfo>>) {
        val status = batchState.status as? PaginationStatus.Paginating ?: return
        val lastResult = status.lastResult as? BatchFetchResult.Success ?: return
        val loadedItemsCount = batchState.data.sumOf { batch -> batch.data.items.size }
        val shouldLoadMore = loadedItemsCount < AUTO_LOAD_MORE_TARGET_COUNT || lastResult.isEmpty
        if (shouldLoadMore) {
            sendAction(Action.LoadMore)
        }
    }

    private fun buildState(batchState: BatchListState<Int, PaginationWrapper<TxInfo>>): Flow<HistoryState> {
        val oldestLoadedTimestamp = oldestLoadedTimestamp(batchState)
        val mergedFlow: Flow<List<TxHistoryInfo>> = combine(
            flow = repository.getExpressHistory(
                userWalletId = userWalletId,
                currency = currency,
                fromOnChainTimestampMillis = oldestLoadedTimestamp,
            ),
            flow2 = finishedJointOperations.observe(
                userWalletId = userWalletId,
                currency = currency,
                fromFinishedAtMillis = oldestLoadedTimestamp,
            ),
            flow3 = earnVaultTransfers.observe(
                userWalletId = userWalletId,
                currency = currency,
                fromBlockTimeMillis = oldestLoadedTimestamp,
            ),
        ) { express, joint, vault ->
            val onChain = batchState.data
                .flatMap { it.data.items }
            mergeTxHistoryInfos(
                onChain = onChain,
                express = express,
                currency = currency,
                joint = joint,
                vault = vault,
            )
        }

        return when (batchState.status) {
            PaginationStatus.None,
            PaginationStatus.InitialLoading,
            -> flowOf(HistoryState.Loading)
            // Terminal initial failure: surface Error so the user can retry the on-chain page load.
            is PaginationStatus.InitialLoadingError -> flowOf(HistoryState.Error)
            PaginationStatus.NextBatchLoading -> mergedFlow.map { merged ->
                HistoryState.Content(merged, isLoadingMore = true, hasMore = true)
            }
            is PaginationStatus.Paginating<*> -> mergedFlow.map { merged ->
                if (merged.isEmpty()) {
                    HistoryState.Empty
                } else {
                    HistoryState.Content(merged, isLoadingMore = false, hasMore = true)
                }
            }
            PaginationStatus.EndOfPagination -> mergedFlow.map { merged ->
                if (merged.isEmpty()) {
                    HistoryState.Empty
                } else {
                    HistoryState.Content(merged, isLoadingMore = false, hasMore = false)
                }
            }
        }
    }

    private fun Action.toBatchAction(): HistoryTxBatchAction = when (this) {
        is Action.Reload -> BatchAction.Reload(listConfig(shouldRefresh = shouldRefresh))
        Action.LoadMore -> BatchAction.LoadMore(listConfig(shouldRefresh = false))
    }

    private fun listConfig(shouldRefresh: Boolean) = TxHistoryListConfig(
        userWalletId = userWalletId,
        currency = currency,
        shouldRefresh = shouldRefresh,
        shouldUseCacheWhenOffline = env.shouldUseCacheWhenOffline,
    )

    private fun oldestLoadedTimestamp(batchState: BatchListState<Int, PaginationWrapper<TxInfo>>): Long =
        batchState.data.asSequence()
            .flatMap { it.data.items.asSequence() }
            .minOfOrNull { it.timestampInMillis }
            ?: NO_LOWER_BOUND

    private companion object {
        const val BATCH_SIZE = 50
        const val NO_LOWER_BOUND = 0L

        /** Number of loaded items considered enough to make the list scrollable. */
        const val AUTO_LOAD_MORE_TARGET_COUNT = 20

        /** Fiat equivalent below which an incoming transaction is dust and is not worth a row in the history. */
        val DUST_THRESHOLD_USD: BigDecimal = BigDecimal("0.01")
    }

    @AssistedFactory
    interface Factory {
        fun create(env: HistoryEnvironment): BsdkOnChainHistory
    }
}