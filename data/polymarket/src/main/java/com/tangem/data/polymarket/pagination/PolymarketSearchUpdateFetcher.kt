package com.tangem.data.polymarket.pagination

import com.tangem.domain.polymarket.model.PolymarketEvent
import com.tangem.domain.polymarket.model.PolymarketSearchConfig
import com.tangem.domain.polymarket.model.PolymarketSearchUpdateRequest
import com.tangem.pagination.Batch
import com.tangem.pagination.BatchUpdateFetcher
import com.tangem.pagination.BatchUpdateResult

/**
 * Reads a search again from its first page, as far as it was loaded, and replaces the loaded pages together.
 *
 * The BFF serves pages of any size, empty ones included, and can answer with a later page than the one asked for,
 * so the read goes on from the page the answer names and a loaded page cannot be matched to a fresh one. The fresh
 * events all go to the first loaded page; a failed request propagates and leaves the pages as they are.
 */
internal class PolymarketSearchUpdateFetcher(
    private val batchSize: Int,
    private val fetchPage: suspend (config: PolymarketSearchConfig, page: Int, limit: Int) -> PolymarketSearchPage,
) : BatchUpdateFetcher<Int, List<PolymarketEvent>, PolymarketSearchUpdateRequest> {

    override suspend fun BatchUpdateFetcher.UpdateContext<Int, List<PolymarketEvent>>.fetchUpdateAsync(
        toUpdate: List<Batch<Int, List<PolymarketEvent>>>,
        updateRequest: PolymarketSearchUpdateRequest,
    ) {
        val firstKey = toUpdate.minOfOrNull { it.key } ?: return
        val loadedKeys = toUpdate.mapTo(mutableSetOf()) { it.key }
        val read = read(
            config = updateRequest.config,
            wanted = if (updateRequest.isListComplete) Int.MAX_VALUE else toUpdate.sumOf { it.data.size },
        )
        update { BatchUpdateResult.Success(data = replacedBy(read, loadedKeys, firstKey)) }
    }

    private fun List<Batch<Int, List<PolymarketEvent>>>.replacedBy(
        read: Read,
        loadedKeys: Set<Int>,
        firstKey: Int,
    ): List<Batch<Int, List<PolymarketEvent>>> {
        val loaded = filter { it.key in loadedKeys }.sortedBy { it.key }
        val events = read.events.values + loaded.flatMap { it.data }.tailBeyond(read)
        return loaded.map { current -> current.copy(data = if (current.key == firstKey) events else emptyList()) }
    }

    private suspend fun read(config: PolymarketSearchConfig, wanted: Int): Read {
        val events = LinkedHashMap<String, PolymarketEvent>()
        var nextPage: Int? = FIRST_PAGE
        var pagesWithoutNews = 0
        while (events.size < wanted && pagesWithoutNews <= MAX_PAGES_WITHOUT_NEWS) {
            val page = nextPage ?: break
            val fetched = fetchPage(config, page, batchSize)
            val knownBefore = events.size
            fetched.events.forEach { events.putIfAbsent(it.id, it) }
            pagesWithoutNews = if (events.size == knownBefore) pagesWithoutNews + 1 else 0
            nextPage = (maxOf(fetched.page, page) + 1).takeIf { fetched.hasNext }
        }
        return Read(events = events, isEndReached = nextPage == null)
    }

    /**
     * The loaded events that lie beyond the point the read stopped at: they are kept, unless the read reached the
     * end of the search or met none of the loaded events again.
     */
    private fun List<PolymarketEvent>.tailBeyond(read: Read): List<PolymarketEvent> {
        if (read.isEndReached) return emptyList()
        val lastReadAgain = indexOfLast { it.id in read.events }
        return if (lastReadAgain < 0) emptyList() else drop(lastReadAgain + 1)
    }

    private class Read(val events: Map<String, PolymarketEvent>, val isEndReached: Boolean)

    private companion object {
        const val FIRST_PAGE = 1
        const val MAX_PAGES_WITHOUT_NEWS = 5
    }
}

/** @property page the page the BFF served, which can be later than the one asked for */
internal data class PolymarketSearchPage(val events: List<PolymarketEvent>, val page: Int, val hasNext: Boolean)