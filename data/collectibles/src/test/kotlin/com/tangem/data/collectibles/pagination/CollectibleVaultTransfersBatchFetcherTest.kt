package com.tangem.data.collectibles.pagination

import com.google.common.truth.Truth.assertThat
import com.tangem.domain.collectibles.activitylog.CollectibleVaultTransfersListConfig
import com.tangem.domain.collectibles.models.CollectibleVaultTransfer
import com.tangem.domain.collectibles.models.CollectibleVaultTransfersPage
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.pagination.BatchFetchResult
import com.tangem.pagination.exception.EndOfPaginationException
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test
import java.math.BigDecimal
import java.time.Instant

internal class CollectibleVaultTransfersBatchFetcherTest {

    private val requestedCursors = mutableListOf<String?>()

    private val config = CollectibleVaultTransfersListConfig(userWalletId = UserWalletId("011"), vault = null)

    private fun createFetcher(
        pages: Map<String?, CollectibleVaultTransfersPage> = emptyMap(),
        onFetch: (String?) -> Unit = {},
    ) = CollectibleVaultTransfersBatchFetcher(
        batchSize = 50,
        fetchPage = { _, cursor, _ ->
            requestedCursors += cursor
            onFetch(cursor)
            pages[cursor] ?: error("no page for cursor $cursor")
        },
    )

    private fun createPage(
        transfers: List<CollectibleVaultTransfer> = listOf(createTransfer()),
        nextCursor: String? = null,
    ) = CollectibleVaultTransfersPage(transfers = transfers, nextCursor = nextCursor)

    private fun createTransfer() = CollectibleVaultTransfer(
        txHash = "hash",
        occurredAt = Instant.parse("2026-11-26T12:00:00Z"),
        isOutgoing = false,
        amount = BigDecimal("10"),
        counterpartyAddress = "sender",
    )

    @Test
    fun `GIVEN a next cursor WHEN fetchFirst THEN the first page is requested without a cursor and is not the last`() =
        runTest {
            // Arrange
            val fetcher = createFetcher(pages = mapOf(null to createPage(nextCursor = "c2")))

            // Act
            val actual = fetcher.fetchFirst(config)

            // Assert
            assertThat((actual as BatchFetchResult.Success).isLast).isFalse()
            assertThat(requestedCursors).containsExactly(null)
        }

    @Test
    fun `GIVEN no next cursor WHEN fetchFirst THEN result is the last one`() = runTest {
        // Arrange
        val fetcher = createFetcher(pages = mapOf(null to createPage(nextCursor = null)))

        // Act
        val actual = fetcher.fetchFirst(config)

        // Assert
        assertThat((actual as BatchFetchResult.Success).isLast).isTrue()
    }

    @Test
    fun `GIVEN a page with nothing to show WHEN fetchFirst THEN result is empty`() = runTest {
        // Arrange
        val fetcher = createFetcher(pages = mapOf(null to createPage(transfers = emptyList(), nextCursor = "c2")))

        // Act
        val actual = fetcher.fetchFirst(config)

        // Assert
        assertThat((actual as BatchFetchResult.Success).isEmpty).isTrue()
    }

    @Test
    fun `GIVEN a loaded page WHEN fetchNext THEN the next page is requested with its cursor`() = runTest {
        // Arrange
        val fetcher = createFetcher(
            pages = mapOf(null to createPage(nextCursor = "c2"), "c2" to createPage(nextCursor = null)),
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
        val fetcher = createFetcher(pages = mapOf(null to createPage(nextCursor = null)))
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
            pages = mapOf(null to createPage(nextCursor = "c2"), "c2" to createPage(nextCursor = null)),
            onFetch = { cursor ->
                if (cursor == "c2" && shouldFail) {
                    shouldFail = false
                    error("rpc")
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
}