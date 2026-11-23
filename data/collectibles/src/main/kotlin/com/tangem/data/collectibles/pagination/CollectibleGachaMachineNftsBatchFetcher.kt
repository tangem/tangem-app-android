package com.tangem.data.collectibles.pagination

import com.tangem.domain.collectibles.models.CollectibleGachaMachineNft
import com.tangem.domain.collectibles.models.CollectibleGachaMachineNftsListConfig
import com.tangem.domain.collectibles.models.CollectibleGachaMachineNftsPage
import com.tangem.pagination.BatchFetchResult
import com.tangem.pagination.exception.EndOfPaginationException
import com.tangem.pagination.fetcher.BatchFetcher
import com.tangem.utils.coroutines.runSuspendCatching

/**
 * Pages a machine's prize pool with the cursor the backend returns in the response body, like
 * [CollectibleGachaMachinesBatchFetcher] does for the machines list.
 *
 * @param fetchPage loads a single page: which machine, the cursor of the previous page (`null` for the first one)
 *  and the page size.
 */
internal class CollectibleGachaMachineNftsBatchFetcher(
    private val batchSize: Int,
    private val fetchPage: suspend (
        config: CollectibleGachaMachineNftsListConfig,
        cursor: String?,
        limit: Int,
    ) -> CollectibleGachaMachineNftsPage,
) : BatchFetcher<CollectibleGachaMachineNftsListConfig, List<CollectibleGachaMachineNft>> {

    private var lastConfig: CollectibleGachaMachineNftsListConfig? = null
    private var nextCursor: String? = null

    override suspend fun fetchFirst(
        requestParams: CollectibleGachaMachineNftsListConfig,
    ): BatchFetchResult<List<CollectibleGachaMachineNft>> {
        lastConfig = requestParams
        nextCursor = null
        return runFetch(config = requestParams, cursor = null)
    }

    override suspend fun fetchNext(
        overrideRequestParams: CollectibleGachaMachineNftsListConfig?,
        lastResult: BatchFetchResult<List<CollectibleGachaMachineNft>>,
    ): BatchFetchResult<List<CollectibleGachaMachineNft>> {
        val config = overrideRequestParams
            ?: lastConfig
            ?: error("fetchFirst() must be called before fetchNext()")

        if (lastResult is BatchFetchResult.Success && lastResult.isLast && overrideRequestParams == null) {
            return BatchFetchResult.Error(EndOfPaginationException())
        }

        if (lastResult is BatchFetchResult.Success && nextCursor == null) {
            return BatchFetchResult.Error(EndOfPaginationException())
        }

        lastConfig = config
        return runFetch(config = config, cursor = nextCursor)
    }

    private suspend fun runFetch(
        config: CollectibleGachaMachineNftsListConfig,
        cursor: String?,
    ): BatchFetchResult<List<CollectibleGachaMachineNft>> = runSuspendCatching { fetchPage(config, cursor, batchSize) }
        .fold(
            onSuccess = { fetched ->
                nextCursor = fetched.nextCursor

                BatchFetchResult.Success(
                    data = fetched.nfts,
                    isEmpty = fetched.nfts.isEmpty(),
                    isLast = !fetched.hasMore || fetched.nextCursor == null,
                )
            },
            onFailure = { throwable -> BatchFetchResult.Error(throwable) },
        )
}