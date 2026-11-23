package com.tangem.data.collectibles.pagination

import com.google.common.truth.Truth.assertThat
import com.tangem.data.collectibles.MachineFactory
import com.tangem.domain.collectibles.models.CollectibleGachaMachineNft
import com.tangem.domain.collectibles.models.CollectibleGachaMachineNftsListConfig
import com.tangem.domain.collectibles.models.CollectibleGachaMachineNftsPage
import com.tangem.pagination.BatchFetchResult
import com.tangem.pagination.exception.EndOfPaginationException
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test

internal class CollectibleGachaMachineNftsBatchFetcherTest {

    private val requestedCursors = mutableListOf<String?>()

    private fun createFetcher(
        batchSize: Int = 50,
        pages: Map<String?, CollectibleGachaMachineNftsPage> = emptyMap(),
        onFetch: (String?) -> Unit = {},
    ) = CollectibleGachaMachineNftsBatchFetcher(
        batchSize = batchSize,
        fetchPage = { _, cursor, _ ->
            requestedCursors += cursor
            onFetch(cursor)
            pages[cursor] ?: error("no page for cursor $cursor")
        },
    )

    private fun createPage(
        nfts: List<CollectibleGachaMachineNft> = listOf(MachineFactory.createNft()),
        nextCursor: String? = null,
        hasMore: Boolean = false,
    ) = CollectibleGachaMachineNftsPage(nfts = nfts, nextCursor = nextCursor, hasMore = hasMore)

    private val config = CollectibleGachaMachineNftsListConfig(externalId = "pokemon_50")

    @Test
    fun `GIVEN more pages WHEN fetchFirst THEN the first page is requested without a cursor`() = runTest {
        // Arrange
        val fetcher = createFetcher(pages = mapOf(null to createPage(nextCursor = "c2", hasMore = true)))

        // Act
        val actual = fetcher.fetchFirst(config)

        // Assert
        assertThat((actual as BatchFetchResult.Success).isLast).isFalse()
        assertThat(requestedCursors).containsExactly(null)
    }

    @Test
    fun `GIVEN no more pages WHEN fetchFirst THEN result is the last one`() = runTest {
        // Arrange
        val fetcher = createFetcher(pages = mapOf(null to createPage(hasMore = false)))

        // Act
        val actual = fetcher.fetchFirst(config)

        // Assert
        assertThat((actual as BatchFetchResult.Success).isLast).isTrue()
    }

    @Test
    fun `GIVEN more pages but no cursor WHEN fetchFirst THEN result is the last one`() = runTest {
        // Arrange
        val fetcher = createFetcher(pages = mapOf(null to createPage(nextCursor = null, hasMore = true)))

        // Act
        val actual = fetcher.fetchFirst(config)

        // Assert
        assertThat((actual as BatchFetchResult.Success).isLast).isTrue()
    }

    @Test
    fun `GIVEN an empty page WHEN fetchFirst THEN result is empty`() = runTest {
        // Arrange
        val fetcher = createFetcher(pages = mapOf(null to createPage(nfts = emptyList())))

        // Act
        val actual = fetcher.fetchFirst(config)

        // Assert
        assertThat((actual as BatchFetchResult.Success).isEmpty).isTrue()
    }

    @Test
    fun `GIVEN a loaded page WHEN fetchNext THEN the next page is requested with its cursor`() = runTest {
        // Arrange
        val fetcher = createFetcher(
            pages = mapOf(
                null to createPage(nextCursor = "c2", hasMore = true),
                "c2" to createPage(hasMore = false),
            ),
        )
        val first = fetcher.fetchFirst(config)

        // Act
        val actual = fetcher.fetchNext(overrideRequestParams = null, lastResult = first)

        // Assert
        assertThat((actual as BatchFetchResult.Success).isLast).isTrue()
        assertThat(requestedCursors).containsExactly(null, "c2").inOrder()
    }

    @Test
    fun `GIVEN the last page WHEN fetchNext THEN pagination ends without a request`() = runTest {
        // Arrange
        val fetcher = createFetcher(pages = mapOf(null to createPage(hasMore = false)))
        val first = fetcher.fetchFirst(config)
        requestedCursors.clear()

        // Act
        val actual = fetcher.fetchNext(overrideRequestParams = null, lastResult = first)

        // Assert
        assertThat((actual as BatchFetchResult.Error).throwable).isInstanceOf(EndOfPaginationException::class.java)
        assertThat(requestedCursors).isEmpty()
    }

    @Test
    fun `GIVEN a page that failed WHEN fetchNext THEN it is requested again with the same cursor`() = runTest {
        // Arrange
        var shouldFail = true
        val fetcher = createFetcher(
            pages = mapOf(
                null to createPage(nextCursor = "c2", hasMore = true),
                "c2" to createPage(hasMore = false),
            ),
            onFetch = { cursor ->
                if (cursor == "c2" && shouldFail) {
                    shouldFail = false
                    error("boom")
                }
            },
        )
        val first = fetcher.fetchFirst(config)
        val failed = fetcher.fetchNext(overrideRequestParams = null, lastResult = first)

        // Act
        val retried = fetcher.fetchNext(overrideRequestParams = null, lastResult = failed)

        // Assert
        assertThat(failed).isInstanceOf(BatchFetchResult.Error::class.java)
        assertThat(retried).isInstanceOf(BatchFetchResult.Success::class.java)
        assertThat(requestedCursors).containsExactly(null, "c2", "c2").inOrder()
    }

    @Test
    fun `GIVEN a new config WHEN fetchFirst THEN pagination restarts without a cursor`() = runTest {
        // Arrange
        val fetcher = createFetcher(pages = mapOf(null to createPage(nextCursor = "c2", hasMore = true)))
        fetcher.fetchFirst(config)

        // Act
        fetcher.fetchFirst(CollectibleGachaMachineNftsListConfig(externalId = "sports_25"))

        // Assert
        assertThat(requestedCursors).containsExactly(null, null).inOrder()
    }
}