package com.tangem.features.collectibles.impl.machinedetails.model.transformer

import com.tangem.core.res.R
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.domain.collectibles.CollectibleGachaMachineNftsBatchListState
import com.tangem.domain.collectibles.models.CollectibleNft
import com.tangem.features.collectibles.impl.machinedetails.model.converter.CollectiblesPrizeConverter
import com.tangem.features.collectibles.impl.machinedetails.ui.state.CollectiblesMachineDetailsUM
import com.tangem.pagination.BatchFetchResult
import com.tangem.pagination.PaginationStatus
import com.tangem.utils.transformer.Transformer
import kotlinx.collections.immutable.toImmutableList

/**
 * Applies the pagination state of the prize pool; every other part of the screen stays as it is, and a state
 * that is not yet [CollectiblesMachineDetailsUM.Content] is left untouched — the machine has to arrive first.
 *
 * Pages accumulate: every loaded page stays on screen and only the footer says whether another is on its way or
 * failed to arrive.
 *
 * @property batchListState pagination state to render
 * @property onReloadClick retries the pool from its first page
 * @property onNextPageRetryClick retries the page that failed to load
 * @property onPrizeClick opens a collectible's details by its mint address
 */
internal class CollectiblesPrizePoolTransformer(
    private val batchListState: CollectibleGachaMachineNftsBatchListState,
    private val onReloadClick: () -> Unit,
    private val onNextPageRetryClick: () -> Unit,
    private val onPrizeClick: (nftAddress: String) -> Unit,
) : Transformer<CollectiblesMachineDetailsUM> {

    override fun transform(prevState: CollectiblesMachineDetailsUM): CollectiblesMachineDetailsUM {
        if (prevState !is CollectiblesMachineDetailsUM.Content) return prevState

        return prevState.copy(prizePool = transformPrizePool(prevPrizePool = prevState.prizePool))
    }

    private fun transformPrizePool(
        prevPrizePool: CollectiblesMachineDetailsUM.PrizePoolUM,
    ): CollectiblesMachineDetailsUM.PrizePoolUM {
        return when (val status = batchListState.status) {
            is PaginationStatus.None,
            is PaginationStatus.InitialLoading,
            -> if (prevPrizePool is CollectiblesMachineDetailsUM.PrizePoolUM.Error) {
                prevPrizePool.copy(isReloading = true)
            } else {
                CollectiblesMachineDetailsUM.PrizePoolUM.Loading
            }
            is PaginationStatus.InitialLoadingError -> CollectiblesMachineDetailsUM.PrizePoolUM.Error(
                message = resourceReference(R.string.collectibles_machine_prize_pool_load_error),
                onReloadClick = onReloadClick,
            )
            is PaginationStatus.NextBatchLoading -> toContent(
                nextPage = CollectiblesMachineDetailsUM.NextPageUM.Loading,
            )
            is PaginationStatus.Paginating -> toContent(nextPage = status.toNextPage())
            is PaginationStatus.EndOfPagination -> toContent(nextPage = CollectiblesMachineDetailsUM.NextPageUM.Idle)
        }
    }

    private fun PaginationStatus.Paginating<*>.toNextPage(): CollectiblesMachineDetailsUM.NextPageUM {
        return when (lastResult) {
            is BatchFetchResult.Error -> CollectiblesMachineDetailsUM.NextPageUM.Error(
                message = resourceReference(R.string.common_unable_to_load),
                onRetryClick = onNextPageRetryClick,
            )
            is BatchFetchResult.Success -> CollectiblesMachineDetailsUM.NextPageUM.Idle
        }
    }

    private fun toContent(nextPage: CollectiblesMachineDetailsUM.NextPageUM): CollectiblesMachineDetailsUM.PrizePoolUM {
        // The pool shifts as packs are opened, so a collectible that moved between two page requests arrives
        // twice; the copies would collide as lazy-list keys and crash the list.
        val nfts = batchListState.data
            .flatMap { batch -> batch.data }
            .distinctBy(CollectibleNft::nftAddress)

        // An empty pool is not a state the backend is expected to serve, so it is reported as a failure
        if (nfts.isEmpty()) {
            return CollectiblesMachineDetailsUM.PrizePoolUM.Error(
                message = resourceReference(R.string.collectibles_machine_prize_pool_load_error),
                onReloadClick = onReloadClick,
            )
        }

        val rows = nfts
            .map(CollectiblesPrizeConverter(onPrizeClick = onPrizeClick)::convert)
            .chunked(PRIZES_PER_ROW) { chunk ->
                CollectiblesMachineDetailsUM.PrizeRowUM(id = chunk.first().id, prizes = chunk.toImmutableList())
            }
            .toImmutableList()

        return CollectiblesMachineDetailsUM.PrizePoolUM.Content(rows = rows, nextPage = nextPage)
    }

    private companion object {
        const val PRIZES_PER_ROW = 2
    }
}