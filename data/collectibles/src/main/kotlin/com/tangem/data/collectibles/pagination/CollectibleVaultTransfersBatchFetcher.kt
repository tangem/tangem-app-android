package com.tangem.data.collectibles.pagination

import com.tangem.domain.collectibles.activitylog.CollectibleVaultTransfersListConfig
import com.tangem.domain.collectibles.models.CollectibleVaultTransfer
import com.tangem.domain.collectibles.models.CollectibleVaultTransfersPage
import com.tangem.pagination.BatchFetchResult
import com.tangem.pagination.exception.EndOfPaginationException
import com.tangem.pagination.fetcher.BatchFetcher
import com.tangem.utils.coroutines.runSuspendCatching

/**
 * Pages the vault's transfers with the cursor the chain's history returns, like
 * [CollectibleGachaMachineNftsBatchFetcher] does for the prize pool.
 *
 * @param fetchPage loads a single page: whose vault, the cursor of the previous page (`null` for the first one)
 *  and the page size.
 */
internal class CollectibleVaultTransfersBatchFetcher(
    private val batchSize: Int,
    private val fetchPage: suspend (
        config: CollectibleVaultTransfersListConfig,
        cursor: String?,
        limit: Int,
    ) -> CollectibleVaultTransfersPage,
) : BatchFetcher<CollectibleVaultTransfersListConfig, List<CollectibleVaultTransfer>> {

    private var lastConfig: CollectibleVaultTransfersListConfig? = null
    private var nextCursor: String? = null

    override suspend fun fetchFirst(
        requestParams: CollectibleVaultTransfersListConfig,
    ): BatchFetchResult<List<CollectibleVaultTransfer>> {
        lastConfig = requestParams
        nextCursor = null
        return runFetch(config = requestParams, cursor = null)
    }

    override suspend fun fetchNext(
        overrideRequestParams: CollectibleVaultTransfersListConfig?,
        lastResult: BatchFetchResult<List<CollectibleVaultTransfer>>,
    ): BatchFetchResult<List<CollectibleVaultTransfer>> {
        val config = overrideRequestParams
            ?: lastConfig
            ?: error("fetchFirst() must be called before fetchNext()")

        if (lastResult is BatchFetchResult.Success && (lastResult.isLast || nextCursor == null)) {
            return BatchFetchResult.Error(EndOfPaginationException())
        }

        lastConfig = config
        return runFetch(config = config, cursor = nextCursor)
    }

    private suspend fun runFetch(
        config: CollectibleVaultTransfersListConfig,
        cursor: String?,
    ): BatchFetchResult<List<CollectibleVaultTransfer>> = runSuspendCatching { fetchPage(config, cursor, batchSize) }
        .fold(
            onSuccess = { page ->
                nextCursor = page.nextCursor
                BatchFetchResult.Success(
                    data = page.transfers,
                    isEmpty = page.transfers.isEmpty(),
                    isLast = page.nextCursor == null,
                )
            },
            onFailure = { throwable -> BatchFetchResult.Error(throwable) },
        )
}