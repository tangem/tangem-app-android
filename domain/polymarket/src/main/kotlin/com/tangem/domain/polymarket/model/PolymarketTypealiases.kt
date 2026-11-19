package com.tangem.domain.polymarket.model

import com.tangem.pagination.BatchAction
import com.tangem.pagination.BatchFlow
import com.tangem.pagination.BatchListState
import com.tangem.pagination.BatchingContext

typealias PolymarketEventsBatchingContext =
    BatchingContext<Int, PolymarketEventsListConfig, PolymarketEventsUpdateRequest>

typealias PolymarketEventsBatchAction = BatchAction<Int, PolymarketEventsListConfig, PolymarketEventsUpdateRequest>

typealias PolymarketEventsBatchFlow = BatchFlow<Int, PolymarketEventsBatch, PolymarketEventsUpdateRequest>

typealias PolymarketEventsBatchListState = BatchListState<Int, PolymarketEventsBatch>

typealias PolymarketSearchBatchingContext =
    BatchingContext<Int, PolymarketSearchConfig, PolymarketSearchUpdateRequest>

typealias PolymarketSearchBatchAction = BatchAction<Int, PolymarketSearchConfig, PolymarketSearchUpdateRequest>

typealias PolymarketSearchBatchFlow = BatchFlow<Int, List<PolymarketEvent>, PolymarketSearchUpdateRequest>

typealias PolymarketSearchBatchListState = BatchListState<Int, List<PolymarketEvent>>